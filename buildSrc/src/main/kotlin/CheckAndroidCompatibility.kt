import java.io.DataInputStream
import java.io.File
import java.util.zip.ZipFile
import javax.xml.parsers.SAXParserFactory
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.*
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

/** Checks compiled JVM code against the Android SDK's API database, which Android lint only runs on Android modules. */
@CacheableTask
abstract class CheckAndroidCompatibility : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val classes: ConfigurableFileCollection

    @get:Classpath
    abstract val libraries: ConfigurableFileCollection

    @get:Input
    abstract val minSdk: Property<Int>

    @get:Input
    abstract val sdkLocations: ListProperty<String>

    // Included so that changing the installed SDK's API data reruns the check.
    @get:Input
    abstract val sdkSignature: Property<String>

    @TaskAction
    fun check() {
        val platform = sdkLocations.get().asSequence().map { File(it) }
            .flatMap { (File(it, "platforms").listFiles() ?: emptyArray()).asSequence() }
            .filter { File(it, "data/api-versions.xml").isFile }
            .sortedWith(compareByDescending<File> { f ->
                Regex("[0-9]+(?:\\.[0-9]+)?").find(f.name)?.value?.toDoubleOrNull() ?: 0.0
            })
            .firstOrNull()
            ?: throw GradleException("Android SDK platform with data/api-versions.xml not found. Set ANDROID_HOME or sdk.dir in local.properties.")

        val api = readApi(File(platform, "data/api-versions.xml"))
        val own = linkedMapOf<String, ParsedClass>()
        classes.files.filter { it.exists() }.forEach { readFile(it, own) }
        if (own.isEmpty()) throw GradleException("No compiled classes found to check for Android compatibility.")

        val libraryIndex = mutableMapOf<String, () -> ByteArray>()
        val opened = mutableListOf<ZipFile>()
        fun index(file: File) {
            if (file.isDirectory) {
                file.walkTopDown().filter { it.isFile && it.name.endsWith(".class") }.forEach { f ->
                    val name = f.relativeTo(file).invariantSeparatorsPath.removeSuffix(".class")
                    if (!libraryIndex.containsKey(name)) libraryIndex[name] = { f.readBytes() }
                }
            } else if (file.isFile && file.name.endsWith(".jar")) {
                val zip = ZipFile(file)
                opened += zip
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement()
                    if (e.name.endsWith(".class") && !e.name.startsWith("META-INF/")) {
                        val name = e.name.removeSuffix(".class")
                        if (!libraryIndex.containsKey(name)) {
                            libraryIndex[name] = { zip.getInputStream(e).use { it.readBytes() } }
                        }
                    }
                }
            }
        }

        try {
            libraries.files.forEach(::index)
            val cache = mutableMapOf<String, ParsedClass?>()
            fun library(name: String): ParsedClass? =
                own[name] ?: cache.getOrPut(name) { libraryIndex[name]?.invoke()?.let(::parse) }

            // Android's string builders inherit public methods from a superclass omitted from api-versions.xml.
            val androidJar = File(platform, "android.jar")
            val androidZip = if (androidJar.isFile) ZipFile(androidJar).also { opened += it } else null
            val hidden = mutableMapOf<String, ParsedClass?>()
            fun hiddenAndroid(name: String): ParsedClass? = hidden.getOrPut(name) {
                androidZip?.getEntry(name + ".class")?.let { e -> androidZip.getInputStream(e).use { parse(it.readBytes()) } }
            }

            val minimum = minSdk.get().toDouble()
            val problems = sortedSetOf<String>()

            fun find(owner: String, kind: String, member: String, seen: MutableSet<String>): Double? {
                if (!seen.add(owner)) return null
                if (owner.startsWith("[")) {
                    if (kind == "method" && member == "clone()Ljava/lang/Object;") return 1.0
                    return find("java/lang/Object", kind, member, seen)
                }
                val parents: List<Parent>
                val compiled = library(owner)
                if (compiled != null) {
                    val key = if (kind == "field") "field:" + member else "method:" + member
                    if (key in compiled.members) return 1.0
                    parents = compiled.parents.map { Parent(it, 1.0) }
                } else {
                    val declared = api[owner]
                    if (declared != null) {
                        val direct = declared.members[kind + ":" + member]
                        if (direct != null) return maxOf(declared.since, direct)
                        val fromParents = declared.parents
                        if (member.startsWith("<init>")) return null
                        var best: Double? = null
                        for (p in fromParents) {
                            val found = find(p.name, kind, member, seen)
                            if (found != null) {
                                val value = maxOf(found, p.since, declared.since)
                                if (best == null || value < best) best = value
                            }
                        }
                        if (best == null || best > minimum) {
                            val actualParent = hiddenAndroid(owner)?.parents?.firstOrNull()
                            if (actualParent != null && actualParent !in api) {
                                val fallback = hiddenAndroid(actualParent)
                                if (fallback != null && (kind + ":" + member) in fallback.members) return declared.since
                            }
                        }
                        return best
                    } else {
                        return null
                    }
                }
                if (member.startsWith("<init>")) return null
                var best: Double? = null
                for (p in parents) {
                    val found = find(p.name, kind, member, seen)
                    if (found != null && (best == null || found < best)) best = found
                }
                return best
            }

            fun isJdk(name: String) =
                name.startsWith("java/") || name.startsWith("javax/") || name.startsWith("jdk/") ||
                    name.startsWith("sun/") || name.startsWith("com/sun/")

            fun level(value: Double): String =
                if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()

            for (c in own.values) {
                for (type in c.types) {
                    if (type in bootstraps || library(type) != null) continue
                    val declared = api[type]
                    if (declared != null) {
                        if (declared.since > minimum) {
                            problems += c.name + " -> " + type + " (requires API " + level(declared.since) + ")"
                        }
                    } else if (isJdk(type)) {
                        problems += c.name + " -> " + type + " (not available on Android)"
                    }
                }
                for (ref in c.refs) {
                    if (ref.owner in bootstraps) continue
                    val available = find(ref.owner, ref.kind, ref.member, mutableSetOf())
                    val description = c.name + " -> " + ref.owner + "." + ref.member
                    if (available != null) {
                        if (available > minimum) {
                            problems += description + " (requires API " + level(available) + ")"
                        }
                    } else if (isJdk(ref.owner) && library(ref.owner) == null && ref.owner in api) {
                        problems += description + " (not available on Android)"
                    }
                }
            }
            if (problems.isNotEmpty()) {
                throw GradleException(
                    "JVM code uses APIs unavailable on Android API " + minSdk.get() + ":\n" +
                        problems.joinToString("\n") { "  " + it },
                )
            }
            logger.lifecycle("Android API compatibility: " + own.size + " classes checked against API " + minSdk.get() + ".")
        } finally {
            opened.forEach { it.close() }
        }
    }

    private data class Parent(val name: String, val since: Double)
    private class ApiClass(val since: Double) {
        val parents = mutableListOf<Parent>()
        val members = mutableMapOf<String, Double>()
    }
    private data class Ref(val kind: String, val owner: String, val member: String)
    private class ParsedClass(
        val name: String,
        val parents: List<String>,
        val members: Set<String>,
        val types: Set<String>,
        val refs: List<Ref>,
    )

    private fun readApi(file: File): Map<String, ApiClass> {
        val result = mutableMapOf<String, ApiClass>()
        val factory = SAXParserFactory.newInstance()
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        factory.newSAXParser().parse(file, object : DefaultHandler() {
            var current: ApiClass? = null
            override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes) {
                val name = attributes.getValue("name") ?: return
                if (qName == "class") {
                    val c = ApiClass(attributes.getValue("since")?.toDoubleOrNull() ?: 1.0)
                    result[name] = c
                    current = c
                } else {
                    val c = current ?: return
                    val since = attributes.getValue("since")?.toDoubleOrNull()
                    when (qName) {
                        "extends", "implements" -> c.parents += Parent(name, since ?: 1.0)
                        "method", "field" -> c.members[qName + ":" + name] = since ?: c.since
                    }
                }
            }
            override fun endElement(uri: String?, localName: String?, qName: String) {
                if (qName == "class") current = null
            }
        })
        return result
    }

    private fun readFile(file: File, into: MutableMap<String, ParsedClass>) {
        if (file.isDirectory) {
            file.walkTopDown().filter { it.isFile && it.name.endsWith(".class") }.forEach {
                val c = parse(it.readBytes())
                into[c.name] = c
            }
        } else if (file.isFile && file.name.endsWith(".jar")) {
            ZipFile(file).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement()
                    if (e.name.endsWith(".class") && !e.name.startsWith("META-INF/")) {
                        val c = zip.getInputStream(e).use { parse(it.readBytes()) }
                        into[c.name] = c
                    }
                }
            }
        }
    }

    private fun parse(bytes: ByteArray): ParsedClass {
        val input = DataInputStream(bytes.inputStream())
        if (input.readInt() != 0xCAFEBABE.toInt()) throw GradleException("Invalid Java class file.")
        input.readUnsignedShort()
        input.readUnsignedShort()
        val count = input.readUnsignedShort()
        val utf = arrayOfNulls<String>(count)
        val tags = IntArray(count)
        val first = IntArray(count)
        val second = IntArray(count)
        var i = 1
        while (i < count) {
            val tag = input.readUnsignedByte()
            tags[i] = tag
            when (tag) {
                1 -> utf[i] = input.readUTF()
                3, 4 -> input.readInt()
                5, 6 -> { input.readLong(); i++ }
                7, 8, 16, 19, 20 -> first[i] = input.readUnsignedShort()
                9, 10, 11, 12, 17, 18 -> {
                    first[i] = input.readUnsignedShort()
                    second[i] = input.readUnsignedShort()
                }
                15 -> { input.readUnsignedByte(); input.readUnsignedShort() }
                else -> throw GradleException("Unknown class file constant pool tag " + tag)
            }
            i++
        }
        fun cls(index: Int): String = utf[first[index]]!!
        input.readUnsignedShort()
        val name = cls(input.readUnsignedShort())
        val parents = mutableListOf<String>()
        val superClass = input.readUnsignedShort()
        if (superClass != 0) parents += cls(superClass)
        repeat(input.readUnsignedShort()) { parents += cls(input.readUnsignedShort()) }

        val members = mutableSetOf<String>()
        for (kind in listOf("field", "method")) {
            repeat(input.readUnsignedShort()) {
                input.readUnsignedShort()
                val member = utf[input.readUnsignedShort()]!!
                val descriptor = utf[input.readUnsignedShort()]!!
                members += kind + ":" + member + if (kind == "method") descriptor else ""
                repeat(input.readUnsignedShort()) {
                    input.readUnsignedShort()
                    val length = input.readInt()
                    var remaining = length
                    while (remaining > 0) {
                        val skipped = input.skipBytes(remaining)
                        if (skipped > 0) remaining -= skipped
                        else { input.readByte(); remaining-- }
                    }
                }
            }
        }

        val types = linkedSetOf<String>()
        val refs = mutableListOf<Ref>()
        fun descriptor(value: String) {
            descriptorClass.findAll(value).forEach { types += it.groupValues[1] }
        }
        for (index in 1 until count) {
            when (tags[index]) {
                7 -> {
                    val type = cls(index)
                    if (type.startsWith("[")) descriptor(type) else types += type
                }
                9, 10, 11 -> {
                    val owner = cls(first[index])
                    val nt = second[index]
                    val member = utf[first[nt]]!!
                    val desc = utf[second[nt]]!!
                    descriptor(desc)
                    refs += if (tags[index] == 9) Ref("field", owner, member) else Ref("method", owner, member + desc)
                }
                16 -> descriptor(utf[first[index]]!!)
            }
        }
        return ParsedClass(name, parents, members, types, refs)
    }

    companion object {
        // D8 rewrites these compiler-generated bootstrap calls when it converts the JVM bytecode to DEX.
        private val bootstraps = setOf(
            "java/lang/invoke/LambdaMetafactory",
            "java/lang/invoke/StringConcatFactory",
            "java/lang/runtime/SwitchBootstraps",
            "java/lang/runtime/ObjectMethods",
        )
        private val descriptorClass = Regex("L([^;<>\\[]+);")
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.roborazzi) apply false
}

// The JVM modules shipped in the APK don't get Android lint's NewApi check.
subprojects {
    plugins.withId("org.jetbrains.kotlin.jvm") {
        val sourceSets = extensions.getByType<SourceSetContainer>()
        val main = sourceSets.named("main")
        val appBuild = rootProject.layout.projectDirectory.file("app/build.gradle.kts")
        val localProperties = rootProject.layout.projectDirectory.file("local.properties")
        val sdkEnvironment = providers.environmentVariable("ANDROID_HOME").orElse(providers.environmentVariable("ANDROID_SDK_ROOT"))
        val androidSdkRoot = providers.environmentVariable("ANDROID_SDK_ROOT")
        val localContents = providers.fileContents(localProperties).asText.orElse("")

        val sdkLocations = localContents.zip(sdkEnvironment.orElse("")) { local, env ->
            val properties = java.util.Properties().apply { load(local.reader()) }
            listOfNotNull(properties.getProperty("sdk.dir"), env.takeIf { it.isNotBlank() })
        }.zip(androidSdkRoot.orElse("")) { locations, extra ->
            (locations + listOf(extra).filter { it.isNotBlank() }).distinct()
        }

        val compatibility = tasks.register<CheckAndroidCompatibility>("checkAndroidCompatibility") {
            group = "verification"
            description = "Fails if this JVM module uses APIs missing from the app's minimum Android version."
            classes.from(main.map { it.output.classesDirs })
            libraries.from(main.map { it.compileClasspath })
            minSdk.set(providers.fileContents(appBuild).asText.map { text ->
                Regex("""minSdk\s*=\s*(\d+)""").find(text)?.groupValues?.get(1)?.toInt()
                    ?: throw GradleException("Could not find minSdk in app/build.gradle.kts")
            })
            this.sdkLocations.set(sdkLocations)
            sdkSignature.set(sdkLocations.map { locations ->
                locations.flatMap { location ->
                    (java.io.File(location).resolve("platforms").listFiles() ?: emptyArray()).mapNotNull { platform ->
                        val api = platform.resolve("data/api-versions.xml")
                        if (api.isFile) api.absolutePath + ":" + api.length() + ":" + api.lastModified() else null
                    }
                }.sorted().joinToString(";")
            })
        }
        tasks.named("test") { dependsOn(compatibility) }
        tasks.named("check") { dependsOn(compatibility) }
    }
}

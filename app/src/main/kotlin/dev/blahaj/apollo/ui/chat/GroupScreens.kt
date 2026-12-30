package dev.blahaj.apollo.ui.chat

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.blahaj.apollo.R
import dev.blahaj.apollo.client.GROUP_NAME_MAX
import dev.blahaj.apollo.client.GroupAccess
import dev.blahaj.apollo.client.Room
import dev.blahaj.apollo.client.UserProfile
import dev.blahaj.apollo.data.Photos
import dev.blahaj.apollo.data.groupSize
import dev.blahaj.apollo.data.roomTitle
import dev.blahaj.apollo.data.userMessage
import dev.blahaj.apollo.ui.LocalNavigator
import dev.blahaj.apollo.ui.LocalRepo
import dev.blahaj.apollo.ui.LocalSnackbar
import dev.blahaj.apollo.ui.components.ApolloTopBar
import dev.blahaj.apollo.ui.components.Avatar
import dev.blahaj.apollo.ui.components.ButtonLoading
import dev.blahaj.apollo.ui.components.CenterLoading
import dev.blahaj.apollo.ui.components.ConfirmDialog
import dev.blahaj.apollo.ui.components.DemoChip
import dev.blahaj.apollo.ui.components.EmptyState
import dev.blahaj.apollo.ui.components.LabeledField
import dev.blahaj.apollo.ui.components.RoomAvatar
import dev.blahaj.apollo.ui.components.SectionHeader
import dev.blahaj.apollo.ui.components.SegIcon
import dev.blahaj.apollo.ui.components.SegItem
import dev.blahaj.apollo.ui.events.FriendPickerSheet
import dev.blahaj.apollo.ui.home.rememberNow
import dev.blahaj.apollo.ui.nav.PageBackHandler
import dev.blahaj.apollo.ui.nav.Route
import dev.blahaj.apollo.ui.nav.pageInset
import dev.blahaj.apollo.ui.profile.ImageProcessing
import dev.blahaj.apollo.ui.profile.PhotoCache
import dev.blahaj.apollo.ui.stories.peopleNames
import java.util.UUID
import kotlinx.coroutines.launch

data class GroupMember(val id: String, val name: String, val detail: String, val profile: UserProfile?)

/** You first, then the others by name. */
fun groupMembers(room: Room, me: UserProfile, friends: List<UserProfile>): List<GroupMember> {
    fun detail(id: String, first: String?) = listOfNotNull(first, "Creator".takeIf { room.group?.creator == id }).joinToString(" · ")
    val others = room.members.filter { it.id != me.id }.map { ref ->
        val profile = ref.profile ?: friends.firstOrNull { it.id == ref.id }
        GroupMember(ref.id, profile?.name ?: "Someone", detail(ref.id, profile?.let { "@${it.username}" }), profile)
    }.sortedBy { it.name.lowercase() }
    val you = GroupMember(me.id, me.name, detail(me.id, "You"), me).takeIf { room.pastGroup != true }
    return listOfNotNull(you) + others
}

fun peopleCount(count: Int): String = if (count == 1) "1 person" else "$count people"

/** Asks before leaving, then goes back to the chat list. [onLeaving] is told while it happens: the chat may vanish before the page does. */
@Composable
fun LeaveGroupDialog(room: Room, title: String, onLeaving: (Boolean) -> Unit, onDismiss: () -> Unit) {
    val repo = LocalRepo.current
    val navigator = LocalNavigator.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    ConfirmDialog(
        title = "Leave $title?",
        body = "You won't get messages from this group any more.",
        confirm = "Leave",
        onConfirm = {
            if (!busy) {
                busy = true
                onLeaving(true)
                scope.launchToTheEnd {
                    repo.leaveGroup(room.id).fold(
                        onSuccess = {
                            navigator.backToTabs()
                            snackbar.show(if (repo.isDemo) "You left $title (demo)" else "You left $title")
                        },
                        onFailure = {
                            onLeaving(false)
                            onDismiss()
                            snackbar.show(it.userMessage())
                        },
                    )
                }
            }
        },
        onDismiss = onDismiss,
        destructive = true,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GroupGone(leaving: Boolean, onBack: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize()) {
        if (leaving) {
            CenterLoading(Modifier.fillMaxSize())
        } else {
            EmptyState(
                icon = R.drawable.ic_group_off,
                shape = MaterialShapes.SoftBurst,
                title = "Group not found",
                body = "You may no longer be in this group.",
                button = "Go back",
                onButton = onBack,
            )
        }
    }
}

@Composable
fun GroupDetailsScreen(roomId: String) {
    val repo = LocalRepo.current
    val navigator = LocalNavigator.current
    val snackbar = LocalSnackbar.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val me by repo.me.collectAsStateWithLifecycle()
    val state by repo.state.collectAsStateWithLifecycle()
    var busy by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var askLeave by remember { mutableStateOf(false) }
    var askPublic by remember { mutableStateOf(false) }
    var askReset by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var muting by remember { mutableStateOf(false) }
    val now = rememberNow()
    // The switch moves at once; the group's own value follows with the next sync.
    var shownPublic by remember { mutableStateOf<Boolean?>(null) }

    val currentMe = me ?: return
    val friends = state?.friends.orEmpty()
    val room = state?.rooms?.firstOrNull { it.id == roomId && (it.group != null || it.members.size > 1) }
    if (room == null) {
        GroupGone(leaving) { navigator.back() }
        return
    }
    val title = roomTitle(room, currentMe, friends)

    fun change(access: GroupAccess, done: String) {
        if (busy) return
        busy = true
        if (access != GroupAccess.ReplaceLink) shownPublic = access == GroupAccess.Open
        scope.launch {
            repo.setGroupAccess(roomId, access).fold(
                onSuccess = { snackbar.show(if (repo.isDemo) "$done (demo)" else done) },
                onFailure = { snackbar.show(it.userMessage()) },
            )
            shownPublic = null
            busy = false
        }
    }

    GroupDetailsContent(
        room = room,
        me = currentMe,
        friends = friends,
        isDemo = repo.isDemo,
        now = now,
        isPublic = shownPublic ?: (room.group?.isPublic == true),
        busy = busy,
        onBack = { navigator.back() },
        onEdit = { navigator.go(Route.EditGroup(roomId)) },
        onPublicChange = { public -> if (public) askPublic = true else change(GroupAccess.Close, "Only people in the group can see it now") },
        onShareLink = {
            if (!busy) {
                busy = true
                scope.launch {
                    repo.groupInviteLink(roomId).fold(
                        onSuccess = { link ->
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, "Join $title on Apollo: $link")
                            runCatching { context.startActivity(Intent.createChooser(send, "Share group link")) }
                        },
                        onFailure = { snackbar.show(it.userMessage()) },
                    )
                    busy = false
                }
            }
        },
        onResetLink = { askReset = true },
        onAdd = { adding = true },
        onNotifications = { muting = true },
        onMember = { id -> navigator.go(Route.Profile(id)) },
        onLeave = { askLeave = true },
    )

    if (askPublic) {
        ConfirmDialog(
            title = "Make this group public?",
            body = "Anyone with the invite link can join, and members can add their friends.",
            confirm = "Make public",
            onConfirm = {
                askPublic = false
                change(GroupAccess.Open, "The group is public")
            },
            onDismiss = { askPublic = false },
        )
    }
    if (askReset) {
        ConfirmDialog(
            title = "Reset invite link?",
            body = "The old link will stop working immediately. Members can share the new one.",
            confirm = "Reset",
            onConfirm = {
                askReset = false
                change(GroupAccess.ReplaceLink, "The group has a new link")
            },
            onDismiss = { askReset = false },
            destructive = true,
        )
    }
    if (muting) NotificationsSheet(room, currentMe, friends, now, onDismiss = { muting = false })
    if (askLeave) LeaveGroupDialog(room, title, onLeaving = { leaving = it }, onDismiss = { askLeave = false })
    if (adding) {
        val inGroup = room.members.mapTo(HashSet()) { it.id }
        FriendPickerSheet(
            title = "Add friends",
            friends = friends.filter { it.id !in inGroup },
            confirmLabel = "Add",
            emptyText = "All your friends are in this group.",
            onDismiss = { adding = false },
            onConfirm = { ids ->
                adding = false
                busy = true
                scope.launch {
                    // Apollo takes one friend at a time.
                    val added = ArrayList<String>()
                    var refused: Pair<String, String>? = null
                    for (id in ids) {
                        val name = friends.firstOrNull { it.id == id }?.name ?: "Someone"
                        repo.addToGroup(roomId, id).fold(
                            onSuccess = { added += name },
                            onFailure = { refused = name to it.userMessage() },
                        )
                    }
                    busy = false
                    snackbar.show(addedMessage(added, refused))
                }
            },
        )
    }
}

/** What to say after adding people one by one: who is in, and the first reason someone isn't. */
internal fun addedMessage(added: List<String>, refused: Pair<String, String>?): String = listOfNotNull(
    added.takeIf { it.isNotEmpty() }?.let { "Added ${peopleNames(it)}." },
    refused?.let { (name, reason) -> "$name wasn't added: $reason" },
).joinToString(" ")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupDetailsContent(
    room: Room,
    me: UserProfile,
    friends: List<UserProfile>,
    now: Long = 0,
    isPublic: Boolean = room.group?.isPublic == true,
    isDemo: Boolean = false,
    busy: Boolean = false,
    onBack: () -> Unit = {},
    onEdit: () -> Unit = {},
    onPublicChange: (Boolean) -> Unit = {},
    onShareLink: () -> Unit = {},
    onResetLink: () -> Unit = {},
    onAdd: () -> Unit = {},
    onNotifications: () -> Unit = {},
    onMember: (String) -> Unit = {},
    onLeave: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val creator = room.group?.creator == me.id
    val members = remember(room, me, friends) { groupMembers(room, me, friends) }
    Scaffold(
        containerColor = scheme.surface,
        topBar = {
            ApolloTopBar(title = "Group details", large = false, onBack = onBack, actions = { if (isDemo) DemoChip() })
        },
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = pageInset + 16.dp)
                .padding(bottom = 32.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(8.dp))
                RoomAvatar(room = room, me = me, friends = friends, size = 128.dp)
                Spacer(Modifier.height(16.dp))
                Text(
                    text = roomTitle(room, me, friends),
                    style = MaterialTheme.typography.headlineMediumEmphasized,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = peopleCount(groupSize(room, me.id)),
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onSurfaceVariant,
                )
                if (creator) {
                    Spacer(Modifier.height(16.dp))
                    FilledTonalButton(onClick = onEdit, shapes = ButtonDefaults.shapes()) {
                        Icon(painterResource(R.drawable.ic_edit), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text("Edit group")
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
            val rows = buildList<@Composable (Int, Int) -> Unit> {
                add { index, count ->
                    SegItem(
                        index = index,
                        count = count,
                        title = if (creator || isPublic) "Public group" else "Private group",
                        supporting = if (isPublic) {
                            "Anyone with the invite link can join, and members can add friends."
                        } else {
                            "Only people already in this chat can see and send messages."
                        },
                        leading = { SegIcon(if (isPublic) R.drawable.ic_public else R.drawable.ic_lock) },
                        trailing = if (creator) ({ Switch(checked = isPublic, onCheckedChange = null, enabled = !busy) }) else null,
                        onClick = if (creator && !busy) ({ onPublicChange(!isPublic) }) else null,
                    )
                }
                if (isPublic) {
                    add { index, count ->
                        SegItem(index, count, "Add friends", leading = { SegIcon(R.drawable.ic_person_add) }, onClick = onAdd)
                    }
                    add { index, count ->
                        SegItem(index, count, "Share invite link", leading = { SegIcon(R.drawable.ic_link) }, onClick = onShareLink)
                    }
                    if (creator) {
                        add { index, count ->
                            SegItem(index, count, "Reset invite link", leading = { SegIcon(R.drawable.ic_refresh) }, onClick = onResetLink)
                        }
                    }
                }
                add { index, count ->
                    SegItem(
                        index = index,
                        count = count,
                        title = "Notifications",
                        supporting = muteStatus(room, now).takeIf { room.isMuted(now) },
                        leading = { SegIcon(if (room.isMuted(now)) R.drawable.ic_notifications_off else R.drawable.ic_notifications) },
                        trailing = { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) },
                        onClick = onNotifications,
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                rows.forEachIndexed { index, row -> row(index, rows.size) }
            }
            Spacer(Modifier.height(8.dp))
            SectionHeader(title = "Members", modifier = Modifier.fillMaxWidth())
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                members.forEachIndexed { index, member ->
                    SegItem(
                        index = index,
                        count = members.size,
                        title = member.name,
                        supporting = member.detail.takeIf { it.isNotEmpty() },
                        leading = { Avatar(member.id, member.name, 40.dp, revision = member.profile?.revision) },
                        trailing = if (member.id == me.id) {
                            null
                        } else {
                            { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) }
                        },
                        onClick = if (member.id == me.id) null else ({ onMember(member.id) }),
                        verified = member.profile?.verified == true,
                    )
                }
            }
            if (room.pastGroup != true) {
                Spacer(Modifier.height(24.dp))
                TextButton(
                    onClick = onLeave,
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.textButtonColors(contentColor = scheme.error),
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    Icon(painterResource(R.drawable.ic_logout), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Leave group")
                }
            }
        }
    }
}

@Composable
fun EditGroupScreen(roomId: String) {
    val repo = LocalRepo.current
    val navigator = LocalNavigator.current
    val snackbar = LocalSnackbar.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val me by repo.me.collectAsStateWithLifecycle()
    val state by repo.state.collectAsStateWithLifecycle()
    val currentMe = me ?: return
    val room = state?.rooms?.firstOrNull { it.id == roomId }
    val group = room?.group
    if (group == null) {
        GroupGone(leaving = false) { navigator.back() }
        return
    }
    var name by rememberSaveable(roomId) { mutableStateOf(group.name.orEmpty()) }
    var photoPath by rememberSaveable(roomId) { mutableStateOf<String?>(null) }
    var removePhoto by rememberSaveable(roomId) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val photo by produceState<Bitmap?>(null, photoPath) { value = PhotoCache.usable(photoPath)?.let { Photos.decode(it, 512) } }
    LaunchedEffect(photoPath) { if (photoPath != null && PhotoCache.usable(photoPath) == null) photoPath = null }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val jpeg = ImageProcessing.processAvatar(context, uri)
                val file = PhotoCache.newFile(context, "avatars", "group-${UUID.randomUUID()}.jpg")
                if (jpeg == null || !PhotoCache.write(file, jpeg)) {
                    snackbar.show("Couldn't use that photo.")
                    return@launch
                }
                PhotoCache.delete(photoPath)
                photoPath = file.absolutePath
                removePhoto = false
            }
        }
    }
    val nameChanged = name.trim() != group.name.orEmpty()
    val removes = removePhoto && group.picture != null

    EditGroupContent(
        room = room,
        me = currentMe,
        friends = state?.friends.orEmpty(),
        name = name,
        photo = photo,
        photoRemoved = removePhoto,
        changed = nameChanged || photoPath != null || removes,
        saving = saving,
        isDemo = repo.isDemo,
        onName = { name = it },
        onPickPhoto = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        onRemovePhoto = {
            PhotoCache.delete(photoPath)
            photoPath = null
            removePhoto = true
        },
        onBack = {
            PhotoCache.delete(photoPath)
            navigator.back()
        },
        onSave = {
            saving = true
            scope.launch {
                val jpeg = photoPath?.let { PhotoCache.readBytes(PhotoCache.usable(it)) }
                repo.setGroupDetails(roomId, name.trim().takeIf { nameChanged }, jpeg, removePhoto = removes && jpeg == null).fold(
                    onSuccess = {
                        PhotoCache.delete(photoPath)
                        snackbar.show(if (repo.isDemo) "Group updated (demo)" else "Group updated")
                        navigator.back()
                    },
                    onFailure = { snackbar.show(it.userMessage()) },
                )
                saving = false
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditGroupContent(
    room: Room,
    me: UserProfile,
    friends: List<UserProfile>,
    name: String,
    photo: Bitmap? = null,
    photoRemoved: Boolean = false,
    changed: Boolean = false,
    saving: Boolean = false,
    isDemo: Boolean = false,
    onName: (String) -> Unit = {},
    onPickPhoto: () -> Unit = {},
    onRemovePhoto: () -> Unit = {},
    onBack: () -> Unit = {},
    onSave: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    var askDiscard by remember { mutableStateOf(false) }
    val tooLong = name.trim().length > GROUP_NAME_MAX
    PageBackHandler(enabled = changed && !askDiscard) { askDiscard = true }
    if (askDiscard) {
        ConfirmDialog(
            title = "Discard changes?",
            body = "Your edits won't be saved.",
            confirm = "Discard",
            onConfirm = {
                askDiscard = false
                onBack()
            },
            onDismiss = { askDiscard = false },
            destructive = true,
        )
    }
    Scaffold(
        containerColor = scheme.surface,
        topBar = {
            ApolloTopBar(
                title = "Edit group",
                large = false,
                onBack = { if (changed) askDiscard = true else onBack() },
                actions = {
                    if (isDemo) DemoChip()
                    Button(
                        onClick = onSave,
                        enabled = changed && !tooLong && !saving,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.padding(end = 8.dp),
                    ) { if (saving) ButtonLoading() else Text("Save") }
                },
            )
        },
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = pageInset + 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(modifier = Modifier.size(128.dp)) {
                if (photo != null) {
                    Image(
                        bitmap = photo.asImageBitmap(),
                        contentDescription = "New group photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(CircleShape),
                    )
                } else {
                    RoomAvatar(room = room, me = me, friends = friends, size = 128.dp, showPhoto = !photoRemoved)
                }
                FilledIconButton(
                    onClick = onPickPhoto,
                    enabled = !saving,
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.align(Alignment.BottomEnd).semantics { contentDescription = "Change group photo" },
                ) {
                    Icon(painterResource(R.drawable.ic_photo_camera), contentDescription = null, modifier = Modifier.size(20.dp))
                }
            }
            if (photo != null || (room.group?.picture != null && !photoRemoved)) {
                TextButton(onClick = onRemovePhoto, enabled = !saving, shapes = ButtonDefaults.shapes()) { Text("Remove photo") }
            }
            Spacer(Modifier.height(24.dp))
            LabeledField(
                label = "Group name",
                value = name,
                onValueChange = onName,
                placeholder = "Member names",
                helper = "Everyone in the group sees this name and photo. Clear the name to show member names.",
                error = if (tooLong) "Use $GROUP_NAME_MAX characters or fewer." else null,
                enabled = !saving,
            )
        }
    }
}

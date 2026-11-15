package net.sentinelsafeguard.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import net.sentinelsafeguard.app.R
import net.sentinelsafeguard.app.data.api.socialBoard
import net.sentinelsafeguard.app.data.api.socialConversations
import net.sentinelsafeguard.app.data.api.socialCreatePost
import net.sentinelsafeguard.app.data.api.socialCreateReply
import net.sentinelsafeguard.app.data.api.socialDeleteMessage
import net.sentinelsafeguard.app.data.api.socialDeletePost
import net.sentinelsafeguard.app.data.api.socialDeleteReply
import net.sentinelsafeguard.app.data.api.socialMarkRead
import net.sentinelsafeguard.app.data.api.socialMessageVisibility
import net.sentinelsafeguard.app.data.api.socialMessages
import net.sentinelsafeguard.app.data.api.socialNotifications
import net.sentinelsafeguard.app.data.api.socialOpenDm
import net.sentinelsafeguard.app.data.api.socialPeople
import net.sentinelsafeguard.app.data.api.socialPost
import net.sentinelsafeguard.app.data.api.socialPostVisibility
import net.sentinelsafeguard.app.data.api.socialReplyVisibility
import net.sentinelsafeguard.app.data.api.socialReport
import net.sentinelsafeguard.app.data.api.socialSendMessage
import net.sentinelsafeguard.app.data.api.socialSetPostFlags
import net.sentinelsafeguard.app.ui.theme.SentinelMuted

/**
 * Command Social — the native mirror of the web's `social` view
 * (SOCIAL-177; production head 178). One screen, tabbed exactly
 * like the web shell: Board | Groups | Messages | Reports
 * (Reports only for moderators). Portal (client) sessions get
 * EXACTLY Board + Messages (SocialLogic.tabsFor) — no group
 * management, no reports queue, no foreign DMs render at all.
 *
 * Refresh is the §11 model: fetch-on-view; a 20-second beat
 * while THIS screen is open refreshes the visible surface (open
 * conversation via the afterId delta, open post by refetch,
 * lists by refetch) and stops the moment the screen closes.
 * No other polling exists.
 *
 * Meetings/calls have NOT landed server-side — there is no call
 * or meeting surface here, not even a placeholder; the only
 * trace is the `meetings` toggle on the notification-prefs
 * screen (SocialAdminScreens.kt), which the prefs contract
 * ships. Notification payloads render title/body exactly as
 * delivered — they never carry message content (§17.2).
 */

private fun socialTime(epochSeconds: Long): String =
    if (epochSeconds > 0) formatEpochMs(epochSeconds * 1000) else ""

/** Author line: name + the web's "Team" chip for employees. */
@Composable
internal fun SocialAuthorLine(person: SocialPerson, timeSeconds: Long? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            person.displayName.ifBlank { "—" },
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
        if (person.isEmployee) {
            Spacer(Modifier.width(6.dp))
            MirrorChip(stringResource(R.string.social_team_chip))
        }
        if (timeSeconds != null && timeSeconds > 0) {
            Spacer(Modifier.width(6.dp))
            Text(
                socialTime(timeSeconds),
                color = SentinelMuted,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** The "⋮" overflow the web renders as a <select>: only the
 *  actions the server would honor are ever listed. */
@Composable
internal fun SocialOverflowMenu(actions: List<Pair<String, () -> Unit>>) {
    if (actions.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    val tick = rememberHapticTick()
    Box {
        OutlinedButton(onClick = { tick(); open = true }) { Text("⋮") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            actions.forEach { (label, act) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = { tick(); open = false; act() },
                )
            }
        }
    }
}

/** The report dialog (web socialOpenReport, copy verbatim):
 *  reason required; the server files it to the queue. */
@Composable
internal fun SocialReportDialog(
    targetKind: String,
    targetId: Int,
    onDismiss: () -> Unit,
    onFiled: (String) -> Unit,
) {
    val api = LocalSocialApi.current
    val scope = rememberCoroutineScope()
    var reason by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val reasonRequired = stringResource(R.string.social_report_reason_required)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.social_report_title)) },
        text = {
            Column {
                Text(stringResource(R.string.social_report_intro))
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = reason,
                    onValueChange = { if (it.length <= SocialLogic.REPORT_REASON_MAX) reason = it },
                    label = { Text(stringResource(R.string.social_report_reason_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                )
                error?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy,
                onClick = {
                    if (reason.isBlank()) {
                        error = reasonRequired
                        return@Button
                    }
                    busy = true
                    scope.launch {
                        runCatching { api.socialReport(targetKind, targetId, reason.trim()) }
                            .onSuccess { onFiled(Phase3Logic.str(it, "message")) }
                            .onFailure { busy = false; error = plainError(it, "") }
                    }
                },
            ) { Text(stringResource(R.string.social_report_submit)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.social_cancel)) }
        },
    )
}

@Composable
internal fun SocialConfirmDialog(
    title: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        confirmButton = {
            Button(onClick = onConfirm) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.social_cancel)) }
        },
    )
}

/** The API handle the Social composables share (the screen's
 *  view-model api), provided once at the section root. */
internal val LocalSocialApi = androidx.compose.runtime.staticCompositionLocalOf<net.sentinelsafeguard.app.data.api.SentinelApi> {
    error("Social section composed without an api")
}

@Composable
fun SocialScreen(
    viewModel: AppViewModel,
    nav: NavController,
    clientScope: Boolean,
) {
    val api = viewModel.api
    val scope = rememberCoroutineScope()
    val meRole = viewModel.me?.user?.role ?: ""
    val isAdmin = SocialLogic.isAdminRole(meRole)

    var tab by remember { mutableStateOf(SocialLogic.Tab.BOARD) }
    var conversations by remember { mutableStateOf<List<SocialConversation>>(emptyList()) }
    var canModerate by remember { mutableStateOf(false) }
    var notifications by remember { mutableStateOf<List<SocialNotification>>(emptyList()) }
    var notice by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableStateOf(0) }
    // Open surfaces (null = the tab's list).
    var openPostId by remember { mutableStateOf<Int?>(null) }
    var openConversationId by remember { mutableStateOf<Int?>(null) }

    suspend fun loadConversations() {
        runCatching { api.socialConversations() }.onSuccess { payload ->
            conversations = SocialLogic.conversations(payload)
            canModerate = SocialLogic.canModerate(payload)
        }
    }

    suspend fun loadNotifications() {
        runCatching { api.socialNotifications(limit = 5) }.onSuccess { payload ->
            notifications = SocialLogic.notifications(payload)
        }
    }

    LaunchedEffect(Unit) {
        loadConversations()
        loadNotifications()
    }
    // §11: the 20-second beat, alive only while this screen is.
    LaunchedEffect(Unit) {
        while (true) {
            delay(20_000)
            tick++
            loadConversations()
        }
    }

    val tabs = SocialLogic.tabsFor(clientScope, canModerate)
    if (tab !in tabs) tab = tabs.first()
    val unread = SocialLogic.unreadTotal(conversations)

    androidx.compose.runtime.CompositionLocalProvider(LocalSocialApi provides api) {
        Column(Modifier.fillMaxSize()) {
            MirrorHeader(
                title = stringResource(R.string.social_title),
                subtitle = stringResource(R.string.social_subtitle),
                actions = {
                    OutlinedButton(onClick = { nav.navigate("social/prefs") }) {
                        Text(stringResource(R.string.social_notif_settings_button))
                    }
                },
            )
            notice?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            if (notifications.isNotEmpty()) {
                MirrorCard(title = stringResource(R.string.social_notifications)) {
                    Column {
                        notifications.forEach { n ->
                            Column(Modifier.padding(vertical = 3.dp)) {
                                Text(n.title, fontWeight = FontWeight.SemiBold)
                                if (n.body.isNotBlank()) Text(n.body)
                                Text(
                                    socialTime(n.createdAt),
                                    color = SentinelMuted,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }
            ChipRow(
                options = tabs.map { t ->
                    t.name to when (t) {
                        SocialLogic.Tab.BOARD -> stringResource(R.string.social_tab_board)
                        SocialLogic.Tab.GROUPS -> stringResource(R.string.social_tab_groups)
                        SocialLogic.Tab.MESSAGES ->
                            stringResource(R.string.social_tab_messages) +
                                if (unread > 0) " ($unread)" else ""
                        SocialLogic.Tab.REPORTS -> stringResource(R.string.social_tab_reports)
                    }
                },
                selected = tab.name,
                onPick = { picked ->
                    tab = SocialLogic.Tab.valueOf(picked ?: tab.name)
                    openPostId = null
                    openConversationId = null
                },
            )
            when (tab) {
                SocialLogic.Tab.BOARD -> {
                    val pid = openPostId
                    if (pid == null) {
                        SocialBoardList(
                            tick = tick,
                            onOpenPost = { openPostId = it },
                            onNotice = { notice = it },
                        )
                    } else {
                        SocialPostThread(
                            postId = pid,
                            tick = tick,
                            onBack = { openPostId = null },
                            onNotice = { notice = it },
                        )
                    }
                }
                SocialLogic.Tab.GROUPS -> {
                    val cid = openConversationId
                    if (cid == null) {
                        SocialGroupsTab(
                            conversations = conversations,
                            canModerate = canModerate,
                            tick = tick,
                            onOpenConversation = { openConversationId = it },
                            onNotice = { notice = it; scope.launch { loadConversations() } },
                        )
                    } else {
                        SocialConversationThread(
                            conversationId = cid,
                            isAdmin = isAdmin,
                            tick = tick,
                            onBack = { openConversationId = null },
                            onNotice = { notice = it; scope.launch { loadConversations() } },
                        )
                    }
                }
                SocialLogic.Tab.MESSAGES -> {
                    val cid = openConversationId
                    if (cid == null) {
                        SocialMessagesTab(
                            conversations = SocialLogic.tabConversations(
                                conversations, SocialLogic.Tab.MESSAGES,
                            ),
                            clientScope = clientScope,
                            onOpenConversation = { openConversationId = it },
                            onNotice = { notice = it },
                            onOpenedDm = { id ->
                                openConversationId = id
                                scope.launch { loadConversations() }
                            },
                        )
                    } else {
                        SocialConversationThread(
                            conversationId = cid,
                            isAdmin = isAdmin,
                            clientScope = clientScope,
                            tick = tick,
                            onBack = {
                                openConversationId = null
                                scope.launch { loadConversations() }
                            },
                            onNotice = { notice = it; scope.launch { loadConversations() } },
                        )
                    }
                }
                SocialLogic.Tab.REPORTS -> SocialReportsTab(
                    tick = tick,
                    onNotice = { notice = it },
                )
            }
        }
    }
}

// ----- Board: list + thread (web socialBoardHtml / socialOpenPost) -----

@Composable
internal fun SocialBoardList(
    tick: Int,
    onOpenPost: (Int) -> Unit,
    onNotice: (String) -> Unit,
) {
    val api = LocalSocialApi.current
    val scope = rememberCoroutineScope()
    val tickHaptic = rememberHapticTick()
    var posts by remember { mutableStateOf<List<SocialPost>?>(null) }
    var canModerate by remember { mutableStateOf(false) }
    var nextCursor by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    var showNewPost by remember { mutableStateOf(false) }
    var reportFor by remember { mutableStateOf<SocialPost?>(null) }
    var deleteFor by remember { mutableStateOf<SocialPost?>(null) }

    suspend fun load() {
        runCatching { api.socialBoard() }
            .onSuccess { payload ->
                posts = SocialLogic.boardPosts(payload)
                canModerate = SocialLogic.canModerate(payload)
                nextCursor = SocialLogic.boardNextCursor(payload)
                failed = false
            }
            .onFailure { if (posts == null) failed = true }
    }
    LaunchedEffect(tick) { load() }

    fun act(block: suspend () -> JsonObject) {
        scope.launch {
            runCatching { block() }
                .onSuccess { onNotice(Phase3Logic.str(it, "message")); load() }
                .onFailure { onNotice(plainError(it, "")) }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            GradientPrimaryButton(
                text = stringResource(R.string.social_new_post),
                onClick = { tickHaptic(); showNewPost = true },
            )
        }
        when {
            posts == null && !failed -> LoadingBox(stringResource(R.string.social_loading))
            failed -> Text(
                stringResource(R.string.social_board_load_failed),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(16.dp),
            )
            posts.isNullOrEmpty() -> Text(
                stringResource(R.string.social_board_empty),
                color = SentinelMuted,
                modifier = Modifier.padding(16.dp),
            )
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(posts.orEmpty(), key = { it.id }) { post ->
                    SocialPostRow(
                        post = post,
                        canModerate = canModerate,
                        onOpen = { onOpenPost(post.id) },
                        onReport = { reportFor = post },
                        onDelete = { deleteFor = post },
                        onFlags = { pinned, locked ->
                            act { api.socialSetPostFlags(post.id, pinned = pinned, locked = locked) }
                        },
                        onVisibility = { state -> act { api.socialPostVisibility(post.id, state) } },
                    )
                }
                if (nextCursor != null) {
                    item {
                        OutlinedButton(
                            onClick = {
                                val cursor = nextCursor
                                scope.launch {
                                    runCatching { api.socialBoard(cursor = cursor) }
                                        .onSuccess { payload ->
                                            posts = posts.orEmpty() + SocialLogic.boardPosts(payload)
                                            nextCursor = SocialLogic.boardNextCursor(payload)
                                        }
                                        .onFailure { onNotice(plainError(it, "")) }
                                }
                            },
                            modifier = Modifier.padding(16.dp),
                        ) { Text(stringResource(R.string.social_load_more)) }
                    }
                }
            }
        }
    }

    if (showNewPost) {
        SocialNewPostDialog(
            onDismiss = { showNewPost = false },
            onPosted = { msg -> showNewPost = false; onNotice(msg); scope.launch { load() } },
        )
    }
    reportFor?.let { post ->
        SocialReportDialog(
            targetKind = "board_post",
            targetId = post.id,
            onDismiss = { reportFor = null },
            onFiled = { msg -> reportFor = null; onNotice(msg) },
        )
    }
    deleteFor?.let { post ->
        SocialConfirmDialog(
            title = stringResource(R.string.social_confirm_delete_post),
            confirmLabel = stringResource(R.string.social_delete),
            onDismiss = { deleteFor = null },
            onConfirm = {
                deleteFor = null
                act { api.socialDeletePost(post.id) }
            },
        )
    }
}

@Composable
private fun SocialPostRow(
    post: SocialPost,
    canModerate: Boolean,
    onOpen: () -> Unit,
    onReport: () -> Unit,
    onDelete: () -> Unit,
    onFlags: (Boolean?, Boolean?) -> Unit,
    onVisibility: (String) -> Unit,
) {
    val reportLabel = stringResource(R.string.social_report)
    val deleteLabel = stringResource(R.string.social_delete)
    val pinLabel = stringResource(if (post.pinned) R.string.social_unpin else R.string.social_pin)
    val lockLabel = stringResource(if (post.locked) R.string.social_unlock else R.string.social_lock)
    val hideLabel = stringResource(if (post.hidden) R.string.social_unhide else R.string.social_hide)
    MirrorCard(title = "") {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (post.title.isNotBlank()) {
                        Text(post.title, fontWeight = FontWeight.SemiBold)
                    }
                    SocialAuthorLine(post.author, post.createdAt)
                }
                SocialOverflowMenu(
                    buildList {
                        add(reportLabel to onReport)
                        if (SocialLogic.canDeletePost(post, canModerate)) {
                            add(deleteLabel to onDelete)
                        }
                        if (canModerate) {
                            add(pinLabel to { onFlags(!post.pinned, null) })
                            add(lockLabel to { onFlags(null, !post.locked) })
                            add(hideLabel to { onVisibility(if (post.hidden) "live" else "hidden") })
                        }
                    },
                )
            }
            SocialBodyText(hidden = post.hidden, deleted = post.deleted, body = post.body)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (post.pinned) MirrorChip(stringResource(R.string.social_pinned))
                if (post.locked) MirrorChip(stringResource(R.string.social_locked))
                if (post.hidden) MirrorChip(stringResource(R.string.social_hidden))
                if (post.deleted) MirrorChip(stringResource(R.string.social_deleted))
            }
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = onOpen) {
                Text(
                    pluralStringResource(
                        R.plurals.social_reply_count, post.replyCount, post.replyCount,
                    ),
                )
            }
        }
    }
}

/** Body rendering with the web's moderation stubs: a body the
 *  server withheld ("") under a hidden/deleted flag renders the
 *  stub line; a surviving body renders with its chips above. */
@Composable
internal fun SocialBodyText(hidden: Boolean, deleted: Boolean, body: String) {
    when (SocialLogic.bodyStub(hidden, deleted, body)) {
        SocialLogic.BodyStub.NONE ->
            if (body.isNotBlank()) Text(body)
        SocialLogic.BodyStub.REMOVED -> Text(
            stringResource(R.string.social_removed_by_moderation),
            color = SentinelMuted,
        )
        SocialLogic.BodyStub.DELETED -> Text(
            stringResource(R.string.social_deleted),
            color = SentinelMuted,
        )
    }
}

@Composable
private fun SocialNewPostDialog(
    onDismiss: () -> Unit,
    onPosted: (String) -> Unit,
) {
    val api = LocalSocialApi.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.social_new_post)) },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { if (it.length <= SocialLogic.POST_TITLE_MAX) title = it },
                    label = { Text(stringResource(R.string.social_post_title_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = body,
                    onValueChange = { if (it.length <= SocialLogic.POST_BODY_MAX) body = it },
                    label = { Text(stringResource(R.string.social_post_body_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                )
                error?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && title.isNotBlank(),
                onClick = {
                    busy = true
                    scope.launch {
                        runCatching { api.socialCreatePost(title.trim(), body.trim()) }
                            .onSuccess { onPosted(Phase3Logic.str(it, "message")) }
                            .onFailure { busy = false; error = plainError(it, "") }
                    }
                },
            ) { Text(stringResource(R.string.social_post_action)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.social_cancel)) }
        },
    )
}

@Composable
internal fun SocialPostThread(
    postId: Int,
    tick: Int,
    onBack: () -> Unit,
    onNotice: (String) -> Unit,
) {
    val api = LocalSocialApi.current
    val scope = rememberCoroutineScope()
    var post by remember { mutableStateOf<SocialPost?>(null) }
    var replies by remember { mutableStateOf<List<SocialReply>>(emptyList()) }
    var canModerate by remember { mutableStateOf(false) }
    var nextCursor by remember { mutableStateOf<Int?>(null) }
    var failed by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var reportTarget by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var deletePost by remember { mutableStateOf(false) }
    var deleteReply by remember { mutableStateOf<SocialReply?>(null) }

    suspend fun load() {
        runCatching { api.socialPost(postId) }
            .onSuccess { payload ->
                post = (payload["post"] as? JsonObject)?.let { SocialLogic.post(it) }
                replies = SocialLogic.threadReplies(payload)
                canModerate = SocialLogic.canModerate(payload)
                nextCursor = SocialLogic.threadNextCursor(payload)
                failed = false
            }
            .onFailure { if (post == null) failed = true }
    }
    // §11: an open post refreshes by refetch on the beat.
    LaunchedEffect(tick, postId) { load() }

    fun act(after: () -> Unit = {}, block: suspend () -> JsonObject) {
        scope.launch {
            runCatching { block() }
                .onSuccess {
                    onNotice(Phase3Logic.str(it, "message"))
                    after()
                    load()
                }
                .onFailure { onNotice(plainError(it, "")) }
        }
    }

    val reportLabel = stringResource(R.string.social_report)
    val deleteLabel = stringResource(R.string.social_delete)
    val current = post
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(onClick = onBack) { Text("← " + stringResource(R.string.social_tab_board)) }
            Spacer(Modifier.weight(1f))
            if (current != null) {
                val pinLabel =
                    stringResource(if (current.pinned) R.string.social_unpin else R.string.social_pin)
                val lockLabel =
                    stringResource(if (current.locked) R.string.social_unlock else R.string.social_lock)
                val hideLabel =
                    stringResource(if (current.hidden) R.string.social_unhide else R.string.social_hide)
                SocialOverflowMenu(
                    buildList {
                        add(reportLabel to { reportTarget = "board_post" to current.id })
                        if (SocialLogic.canDeletePost(current, canModerate)) {
                            add(deleteLabel to { deletePost = true })
                        }
                        if (canModerate) {
                            add(pinLabel to {
                                act { api.socialSetPostFlags(current.id, pinned = !current.pinned) }
                            })
                            add(lockLabel to {
                                act { api.socialSetPostFlags(current.id, locked = !current.locked) }
                            })
                            add(hideLabel to {
                                act {
                                    api.socialPostVisibility(
                                        current.id, if (current.hidden) "live" else "hidden",
                                    )
                                }
                            })
                        }
                    },
                )
            }
        }
        when {
            current == null && !failed -> LoadingBox(stringResource(R.string.social_loading))
            current == null -> Text(
                stringResource(R.string.social_board_load_failed),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(16.dp),
            )
            else -> {
                LazyColumn(Modifier.weight(1f)) {
                    item {
                        MirrorCard(title = "") {
                            Column {
                                if (current.title.isNotBlank()) {
                                    Text(
                                        current.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                SocialAuthorLine(current.author, current.createdAt)
                                SocialBodyText(current.hidden, current.deleted, current.body)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (current.pinned) MirrorChip(stringResource(R.string.social_pinned))
                                    if (current.locked) MirrorChip(stringResource(R.string.social_locked))
                                    if (current.hidden) MirrorChip(stringResource(R.string.social_hidden))
                                    if (current.deleted) MirrorChip(stringResource(R.string.social_deleted))
                                }
                            }
                        }
                    }
                    items(replies, key = { it.id }) { reply ->
                        val hideLabel =
                            stringResource(if (reply.hidden) R.string.social_unhide else R.string.social_hide)
                        MirrorCard(title = "") {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.weight(1f)) {
                                        SocialAuthorLine(reply.author, reply.createdAt)
                                    }
                                    SocialOverflowMenu(
                                        buildList {
                                            add(reportLabel to {
                                                reportTarget = "board_reply" to reply.id
                                            })
                                            if (SocialLogic.canDeleteReply(reply, canModerate)) {
                                                add(deleteLabel to { deleteReply = reply })
                                            }
                                            if (canModerate) {
                                                add(hideLabel to {
                                                    act {
                                                        api.socialReplyVisibility(
                                                            reply.id,
                                                            if (reply.hidden) "live" else "hidden",
                                                        )
                                                    }
                                                })
                                            }
                                        },
                                    )
                                }
                                SocialBodyText(reply.hidden, reply.deleted, reply.body)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (reply.hidden) MirrorChip(stringResource(R.string.social_hidden))
                                    if (reply.deleted) MirrorChip(stringResource(R.string.social_deleted))
                                }
                            }
                        }
                    }
                    if (nextCursor != null) {
                        item {
                            OutlinedButton(
                                onClick = {
                                    val cursor = nextCursor
                                    scope.launch {
                                        runCatching { api.socialPost(postId, cursor = cursor) }
                                            .onSuccess { payload ->
                                                replies = replies + SocialLogic.threadReplies(payload)
                                                nextCursor = SocialLogic.threadNextCursor(payload)
                                            }
                                            .onFailure { onNotice(plainError(it, "")) }
                                    }
                                },
                                modifier = Modifier.padding(16.dp),
                            ) { Text(stringResource(R.string.social_load_more)) }
                        }
                    }
                }
                if (current.locked) {
                    Text(
                        stringResource(R.string.social_locked_note),
                        color = SentinelMuted,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = {
                                if (it.length <= SocialLogic.REPLY_BODY_MAX) draft = it
                            },
                            label = { Text(stringResource(R.string.social_reply_hint)) },
                            modifier = Modifier.weight(1f),
                            minLines = 1,
                            maxLines = 4,
                        )
                        Spacer(Modifier.width(8.dp))
                        GradientPrimaryButton(
                            text = stringResource(R.string.social_reply_action),
                            enabled = draft.isNotBlank(),
                            onClick = {
                                val text = draft.trim()
                                draft = ""
                                act { api.socialCreateReply(postId, text) }
                            },
                        )
                    }
                }
            }
        }
    }

    reportTarget?.let { (kind, id) ->
        SocialReportDialog(
            targetKind = kind,
            targetId = id,
            onDismiss = { reportTarget = null },
            onFiled = { msg -> reportTarget = null; onNotice(msg) },
        )
    }
    if (deletePost && current != null) {
        SocialConfirmDialog(
            title = stringResource(R.string.social_confirm_delete_post),
            confirmLabel = stringResource(R.string.social_delete),
            onDismiss = { deletePost = false },
            onConfirm = {
                deletePost = false
                act(after = onBack) { api.socialDeletePost(current.id) }
            },
        )
    }
    deleteReply?.let { reply ->
        SocialConfirmDialog(
            title = stringResource(R.string.social_confirm_delete_reply),
            confirmLabel = stringResource(R.string.social_delete),
            onDismiss = { deleteReply = null },
            onConfirm = {
                deleteReply = null
                act { api.socialDeleteReply(reply.id) }
            },
        )
    }
}

// ----- Messages: DM list + people directory (web socialMessagesHtml) -----

@Composable
internal fun SocialMessagesTab(
    conversations: List<SocialConversation>,
    clientScope: Boolean,
    onOpenConversation: (Int) -> Unit,
    onNotice: (String) -> Unit,
    onOpenedDm: (Int) -> Unit,
) {
    val api = LocalSocialApi.current
    val scope = rememberCoroutineScope()
    var people by remember { mutableStateOf<List<SocialPerson>?>(null) }
    var peopleFailed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching { api.socialPeople() }
            .onSuccess { people = SocialLogic.people(it); peopleFailed = false }
            .onFailure { peopleFailed = true }
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            MirrorCard(title = "") {
                Text(stringResource(R.string.social_dm_privacy))
            }
        }
        item {
            Text(
                stringResource(R.string.social_your_conversations),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
            )
        }
        if (conversations.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.social_no_dms),
                    color = SentinelMuted,
                    modifier = Modifier.padding(16.dp),
                )
            }
        } else {
            items(conversations, key = { it.id }) { conv ->
                SocialConversationRow(conv, onOpen = { onOpenConversation(conv.id) })
            }
        }
        item {
            Text(
                stringResource(R.string.social_start_conversation),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
            )
        }
        when {
            people == null && !peopleFailed -> item {
                LoadingBox(stringResource(R.string.social_loading_people))
            }
            peopleFailed -> item {
                Text(
                    stringResource(R.string.social_people_load_failed),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(16.dp),
                )
            }
            people.isNullOrEmpty() -> item {
                Text(
                    stringResource(R.string.social_no_people),
                    color = SentinelMuted,
                    modifier = Modifier.padding(16.dp),
                )
            }
            else -> items(people.orEmpty(), key = { it.id }) { person ->
                MirrorCard(title = "") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { SocialAuthorLine(person) }
                        // canDm drives the affordance (the §3.3
                        // policy, computed server-side): no canDm,
                        // NO button — the server's hint stands in
                        // its place. Never a dead control.
                        if (person.canDm) {
                            GradientPrimaryButton(
                                text = stringResource(R.string.social_message_button),
                                onClick = {
                                    scope.launch {
                                        runCatching { api.socialOpenDm(person.id) }
                                            .onSuccess { payload ->
                                                val conv = (payload["conversation"] as? JsonObject)
                                                    ?.let { SocialLogic.conversation(it) }
                                                val msg = Phase3Logic.str(payload, "message")
                                                if (msg.isNotBlank()) onNotice(msg)
                                                if (conv != null) onOpenedDm(conv.id)
                                            }
                                            .onFailure { onNotice(plainError(it, "")) }
                                    }
                                },
                            )
                        } else if (!person.dmHint.isNullOrBlank()) {
                            Text(
                                person.dmHint,
                                color = SentinelMuted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SocialConversationRow(
    conversation: SocialConversation,
    onOpen: () -> Unit,
) {
    MirrorCard(title = "") {
        Column(
            Modifier
                .fillMaxWidth()
                .sentinelClickable(onClick = onOpen),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    conversation.displayTitle(),
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (conversation.kind == "dm") {
                    MirrorChip(stringResource(R.string.social_direct_message))
                }
                if (conversation.archived) {
                    Spacer(Modifier.width(6.dp))
                    MirrorChip(stringResource(R.string.social_archived))
                }
            }
            conversation.lastMessage?.let { lm ->
                Text(
                    if (lm.authorName.isNotBlank()) "${lm.authorName}: ${lm.body}" else lm.body,
                    color = SentinelMuted,
                    maxLines = 2,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (conversation.lastMessageAt > 0) {
                    Text(
                        socialTime(conversation.lastMessageAt),
                        color = SentinelMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (conversation.unreadCount > 0) {
                    Text(
                        pluralStringResource(
                            R.plurals.social_unread_count,
                            conversation.unreadCount,
                            conversation.unreadCount,
                        ),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

// ----- Conversation thread (web socialOpenConversation) -----

@Composable
internal fun SocialConversationThread(
    conversationId: Int,
    isAdmin: Boolean,
    tick: Int,
    onBack: () -> Unit,
    onNotice: (String) -> Unit,
    clientScope: Boolean = false,
) {
    val api = LocalSocialApi.current
    val scope = rememberCoroutineScope()
    var conversation by remember { mutableStateOf<SocialConversation?>(null) }
    var messages by remember { mutableStateOf<List<SocialMessage>>(emptyList()) }
    var hasMoreBefore by remember { mutableStateOf(false) }
    var canModerate by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var reportConv by remember { mutableStateOf(false) }
    var reportMessage by remember { mutableStateOf<SocialMessage?>(null) }
    var deleteMessage by remember { mutableStateOf<SocialMessage?>(null) }

    suspend fun loadInitial() {
        runCatching { api.socialMessages(conversationId) }
            .onSuccess { payload ->
                conversation = (payload["conversation"] as? JsonObject)
                    ?.let { SocialLogic.conversation(it) }
                messages = SocialLogic.messages(payload)
                hasMoreBefore = Phase3Logic.bool(payload, "hasMoreBefore") ?: false
                canModerate = SocialLogic.canModerate(payload)
                failed = false
                val newest = messages.lastOrNull()?.id
                if (newest != null) {
                    runCatching { api.socialMarkRead(conversationId, newest) }
                }
            }
            .onFailure { if (conversation == null) failed = true }
    }

    /** §11 delta: only messages after the newest one held. */
    suspend fun loadDelta() {
        val newest = messages.lastOrNull()?.id ?: return
        runCatching { api.socialMessages(conversationId, afterId = newest) }
            .onSuccess { payload ->
                val fresh = SocialLogic.messages(payload)
                if (fresh.isNotEmpty()) {
                    messages = messages + fresh
                    runCatching {
                        api.socialMarkRead(conversationId, fresh.last().id)
                    }
                }
                (payload["conversation"] as? JsonObject)?.let {
                    conversation = SocialLogic.conversation(it)
                }
            }
    }

    LaunchedEffect(conversationId) { loadInitial() }
    LaunchedEffect(tick) { if (conversation != null) loadDelta() }

    fun act(reload: Boolean = true, block: suspend () -> JsonObject) {
        scope.launch {
            runCatching { block() }
                .onSuccess {
                    onNotice(Phase3Logic.str(it, "message"))
                    if (reload) loadInitial()
                }
                .onFailure { onNotice(plainError(it, "")) }
        }
    }

    val reportLabel = stringResource(R.string.social_report)
    val deleteLabel = stringResource(R.string.social_delete)
    val conv = conversation
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(onClick = onBack) {
                Text("← " + stringResource(R.string.social_tab_messages))
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    conv?.displayTitle() ?: "",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                // A client's group thread reads as the group it
                // is — the named room above, its members (per the
                // payload) here — distinct from a DM's single-
                // counterpart presentation. Excluded rows are
                // not members in effect and never render.
                if (clientScope && conv != null && conv.kind == "group") {
                    val memberNames = conv.members
                        .filter { !it.excluded }
                        .map { it.person.displayName }
                        .filter { it.isNotBlank() }
                    if (memberNames.isNotEmpty()) {
                        Text(
                            memberNames.joinToString(" · "),
                            color = SentinelMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else if (conv.memberCount > 0) {
                        Text(
                            stringResource(R.string.social_members_count, conv.memberCount),
                            color = SentinelMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            if (conv != null) {
                SocialOverflowMenu(
                    listOf(reportLabel to { reportConv = true }),
                )
            }
        }
        when {
            conv == null && !failed -> LoadingBox(stringResource(R.string.social_loading))
            conv == null -> Text(
                stringResource(R.string.social_messages_load_failed),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(16.dp),
            )
            else -> {
                LazyColumn(Modifier.weight(1f)) {
                    if (hasMoreBefore) {
                        item {
                            OutlinedButton(
                                onClick = {
                                    val oldest = messages.firstOrNull()?.id
                                    if (oldest != null) {
                                        scope.launch {
                                            runCatching {
                                                api.socialMessages(
                                                    conversationId, beforeId = oldest,
                                                )
                                            }.onSuccess { payload ->
                                                messages =
                                                    SocialLogic.messages(payload) + messages
                                                hasMoreBefore =
                                                    Phase3Logic.bool(payload, "hasMoreBefore")
                                                        ?: false
                                            }.onFailure { onNotice(plainError(it, "")) }
                                        }
                                    }
                                },
                                modifier = Modifier.padding(16.dp),
                            ) { Text(stringResource(R.string.social_load_earlier)) }
                        }
                    }
                    items(messages, key = { it.id }) { msg ->
                        val hideLabel =
                            stringResource(if (msg.hidden) R.string.social_unhide else R.string.social_hide)
                        MirrorCard(title = "") {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.weight(1f)) {
                                        SocialAuthorLine(msg.author, msg.createdAt)
                                    }
                                    SocialOverflowMenu(
                                        buildList {
                                            add(reportLabel to { reportMessage = msg })
                                            if (SocialLogic.canDeleteMessage(msg, canModerate)) {
                                                add(deleteLabel to { deleteMessage = msg })
                                            }
                                            if (SocialLogic.canSetMessageVisibility(
                                                    msg, conv.kind, canModerate,
                                                )
                                            ) {
                                                add(hideLabel to {
                                                    act {
                                                        api.socialMessageVisibility(
                                                            conversationId, msg.id,
                                                            if (msg.hidden) "live" else "hidden",
                                                        )
                                                    }
                                                })
                                            }
                                        },
                                    )
                                }
                                SocialBodyText(msg.hidden, msg.deleted, msg.body)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (msg.hidden) MirrorChip(stringResource(R.string.social_hidden))
                                    if (msg.deleted) MirrorChip(stringResource(R.string.social_deleted))
                                }
                            }
                        }
                    }
                }
                when (SocialLogic.composerBlockedReason(conv, isAdmin)) {
                    SocialLogic.ComposerBlock.ARCHIVED -> Text(
                        stringResource(R.string.social_group_archived_note),
                        color = SentinelMuted,
                        modifier = Modifier.padding(16.dp),
                    )
                    SocialLogic.ComposerBlock.ADMINS_ONLY -> Text(
                        stringResource(R.string.social_only_admins_post),
                        color = SentinelMuted,
                        modifier = Modifier.padding(16.dp),
                    )
                    SocialLogic.ComposerBlock.NONE -> Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = {
                                if (it.length <= SocialLogic.MESSAGE_BODY_MAX) draft = it
                            },
                            label = { Text(stringResource(R.string.social_message_hint)) },
                            modifier = Modifier.weight(1f),
                            minLines = 1,
                            maxLines = 4,
                        )
                        Spacer(Modifier.width(8.dp))
                        GradientPrimaryButton(
                            text = stringResource(R.string.social_send),
                            enabled = draft.isNotBlank(),
                            onClick = {
                                val text = draft.trim()
                                draft = ""
                                scope.launch {
                                    runCatching { api.socialSendMessage(conversationId, text) }
                                        .onSuccess { payload ->
                                            val sent = (payload["chatMessage"] as? JsonObject)
                                                ?.let { SocialLogic.message(it) }
                                            if (sent != null) {
                                                messages = messages + sent
                                                runCatching {
                                                    api.socialMarkRead(conversationId, sent.id)
                                                }
                                            } else {
                                                loadInitial()
                                            }
                                        }
                                        .onFailure { onNotice(plainError(it, "")) }
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (reportConv && conv != null) {
        SocialReportDialog(
            targetKind = "conversation",
            targetId = conv.id,
            onDismiss = { reportConv = false },
            onFiled = { msg -> reportConv = false; onNotice(msg) },
        )
    }
    reportMessage?.let { msg ->
        SocialReportDialog(
            targetKind = "message",
            targetId = msg.id,
            onDismiss = { reportMessage = null },
            onFiled = { filed -> reportMessage = null; onNotice(filed) },
        )
    }
    deleteMessage?.let { msg ->
        SocialConfirmDialog(
            title = stringResource(R.string.social_confirm_delete_message),
            confirmLabel = stringResource(R.string.social_delete),
            onDismiss = { deleteMessage = null },
            onConfirm = {
                deleteMessage = null
                act { api.socialDeleteMessage(conversationId, msg.id) }
            },
        )
    }
}

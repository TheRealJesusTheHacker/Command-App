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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import net.sentinelsafeguard.app.R
import net.sentinelsafeguard.app.data.api.socialAddMembers
import net.sentinelsafeguard.app.data.api.socialArchiveGroup
import net.sentinelsafeguard.app.data.api.socialConversations
import net.sentinelsafeguard.app.data.api.socialCreateGroup
import net.sentinelsafeguard.app.data.api.socialDmExceptions
import net.sentinelsafeguard.app.data.api.socialExcludeFromAuto
import net.sentinelsafeguard.app.data.api.socialGrantDmException
import net.sentinelsafeguard.app.data.api.socialGroupsAdmin
import net.sentinelsafeguard.app.data.api.socialIncludeInAuto
import net.sentinelsafeguard.app.data.api.socialMute
import net.sentinelsafeguard.app.data.api.socialNotificationPrefs
import net.sentinelsafeguard.app.data.api.socialPeople
import net.sentinelsafeguard.app.data.api.socialRemoveMember
import net.sentinelsafeguard.app.data.api.socialRenameGroup
import net.sentinelsafeguard.app.data.api.socialReportAction
import net.sentinelsafeguard.app.data.api.socialReportReview
import net.sentinelsafeguard.app.data.api.socialReports
import net.sentinelsafeguard.app.data.api.socialRevokeDmException
import net.sentinelsafeguard.app.data.api.socialSetNotificationPref
import net.sentinelsafeguard.app.data.api.socialSetPostPolicy
import net.sentinelsafeguard.app.data.api.socialUnarchiveGroup
import net.sentinelsafeguard.app.data.api.socialUnmute
import net.sentinelsafeguard.app.ui.theme.SentinelMuted

/**
 * Command Social — the staff-only surfaces of the section
 * (SOCIAL-177): the Groups tab with its admin-gated management
 * card, the moderation Reports tab (queue, the §8.3 review door,
 * mutes, DM exceptions), and the notification-prefs screen.
 * None of this composes for a portal (client) session — the
 * parent screen's tab set (SocialLogic.tabsFor) never offers
 * these tabs to a client, and every twin behind them is
 * admin-gated server-side as well. All copy is resource-backed.
 */

// ----- Groups tab: my groups + the Group admin door -----

@Composable
internal fun SocialGroupsTab(
    conversations: List<SocialConversation>,
    canModerate: Boolean,
    tick: Int,
    onOpenConversation: (Int) -> Unit,
    onNotice: (String) -> Unit,
) {
    var showManage by remember { mutableStateOf(false) }
    if (showManage) {
        SocialManageGroups(
            onBack = { showManage = false },
            onNotice = onNotice,
        )
        return
    }
    val groups = SocialLogic.tabConversations(
        conversations, SocialLogic.Tab.GROUPS, clientScope = false,
    )
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Text(
                stringResource(R.string.social_my_groups),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
            )
        }
        if (groups.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.social_no_groups),
                    color = SentinelMuted,
                    modifier = Modifier.padding(16.dp),
                )
            }
        } else {
            items(groups, key = { it.id }) { conv ->
                SocialConversationRow(conv, onOpen = { onOpenConversation(conv.id) })
            }
        }
        if (canModerate) {
            item {
                MirrorCard(title = stringResource(R.string.social_group_admin)) {
                    GradientPrimaryButton(
                        text = stringResource(R.string.social_manage_groups),
                        onClick = { showManage = true },
                    )
                }
            }
        }
    }
}

// ----- Group management (GET /groups is admin-only server-side) -----

@Composable
internal fun SocialManageGroups(
    onBack: () -> Unit,
    onNotice: (String) -> Unit,
) {
    val api = LocalSocialApi.current
    val scope = rememberCoroutineScope()
    var groups by remember { mutableStateOf<List<SocialConversation>?>(null) }
    var people by remember { mutableStateOf<List<SocialPerson>>(emptyList()) }
    var failed by remember { mutableStateOf(false) }
    // Create form state.
    var title by remember { mutableStateOf("") }
    var membershipMode by remember { mutableStateOf("explicit") }
    var postPolicy by remember { mutableStateOf("members") }
    var initialMembers by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var renameFor by remember { mutableStateOf<SocialConversation?>(null) }
    var removeFor by remember { mutableStateOf<Pair<SocialConversation, SocialPerson>?>(null) }

    suspend fun load() {
        runCatching { api.socialGroupsAdmin() }
            .onSuccess { groups = SocialLogic.groupsAdmin(it); failed = false }
            .onFailure { if (groups == null) failed = true }
        runCatching { api.socialPeople() }
            .onSuccess { people = SocialLogic.people(it) }
    }
    LaunchedEffect(Unit) { load() }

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
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(onClick = onBack) {
                Text("← " + stringResource(R.string.social_tab_groups))
            }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                MirrorCard(title = stringResource(R.string.social_create_group)) {
                    Column {
                        val titleRequired = stringResource(R.string.social_group_title_required)
                        OutlinedTextField(
                            value = title,
                            onValueChange = {
                                if (it.length <= SocialLogic.GROUP_TITLE_MAX) title = it
                            },
                            label = { Text(stringResource(R.string.social_group_title_hint)) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.social_membership_label),
                            color = SentinelMuted,
                            style = MaterialTheme.typography.labelLarge,
                        )
                        ChipRow(
                            options = listOf(
                                "explicit" to stringResource(R.string.social_membership_explicit),
                                "auto_employee" to stringResource(R.string.social_membership_auto),
                            ),
                            selected = membershipMode,
                            onPick = { it?.let { picked -> membershipMode = picked } },
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.social_post_policy_label),
                            color = SentinelMuted,
                            style = MaterialTheme.typography.labelLarge,
                        )
                        ChipRow(
                            options = listOf(
                                "members" to stringResource(R.string.social_policy_members),
                                "admins" to stringResource(R.string.social_policy_admins),
                            ),
                            selected = postPolicy,
                            onPick = { it?.let { picked -> postPolicy = picked } },
                        )
                        if (membershipMode == "explicit") {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                stringResource(R.string.social_initial_members),
                                color = SentinelMuted,
                                style = MaterialTheme.typography.labelLarge,
                            )
                            people.forEach { person ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = person.id in initialMembers,
                                        onCheckedChange = { checked ->
                                            initialMembers =
                                                if (checked) initialMembers + person.id
                                                else initialMembers - person.id
                                        },
                                    )
                                    SocialAuthorLine(person)
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        GradientPrimaryButton(
                            text = stringResource(R.string.social_create_action),
                            enabled = title.isNotBlank(),
                            onClick = {
                                if (title.isBlank()) {
                                    onNotice(titleRequired)
                                } else {
                                    // The form clears only on
                                    // success — a refusal keeps the
                                    // admin's input (the web's
                                    // behavior on a failed create).
                                    val newTitle = title.trim()
                                    val newMembers =
                                        if (membershipMode == "explicit") {
                                            initialMembers.toList()
                                        } else {
                                            emptyList()
                                        }
                                    scope.launch {
                                        runCatching {
                                            api.socialCreateGroup(
                                                newTitle, membershipMode,
                                                postPolicy, newMembers,
                                            )
                                        }.onSuccess {
                                            onNotice(Phase3Logic.str(it, "message"))
                                            title = ""
                                            initialMembers = emptySet()
                                            load()
                                        }.onFailure { onNotice(plainError(it, "")) }
                                    }
                                }
                            },
                        )
                    }
                }
            }
            when {
                groups == null && !failed -> item {
                    LoadingBox(stringResource(R.string.social_loading))
                }
                failed -> item {
                    Text(
                        stringResource(R.string.social_groups_load_failed),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp),
                    )
                }
                groups.isNullOrEmpty() -> item {
                    Text(
                        stringResource(R.string.social_no_groups_admin),
                        color = SentinelMuted,
                        modifier = Modifier.padding(16.dp),
                    )
                }
                else -> items(groups.orEmpty(), key = { it.id }) { group ->
                    SocialManageGroupRow(
                        group = group,
                        people = people,
                        onRename = { renameFor = group },
                        onArchiveToggle = {
                            act {
                                if (group.archived) api.socialUnarchiveGroup(group.id)
                                else api.socialArchiveGroup(group.id)
                            }
                        },
                        onPolicySwitch = {
                            act {
                                api.socialSetPostPolicy(
                                    group.id,
                                    if (group.postPolicy == "admins") "members" else "admins",
                                )
                            }
                        },
                        onRemoveMember = { person -> removeFor = group to person },
                        onExcludeToggle = { person, exclude ->
                            act {
                                if (exclude) api.socialExcludeFromAuto(group.id, person.id)
                                else api.socialIncludeInAuto(group.id, person.id)
                            }
                        },
                        onAddMember = { person ->
                            act { api.socialAddMembers(group.id, listOf(person.id)) }
                        },
                    )
                }
            }
        }
    }

    renameFor?.let { group ->
        var name by remember(group.id) { mutableStateOf(group.title) }
        AlertDialog(
            onDismissRequest = { renameFor = null },
            title = { Text(stringResource(R.string.social_rename_group)) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= SocialLogic.GROUP_TITLE_MAX) name = it },
                    label = { Text(stringResource(R.string.social_group_title_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank(),
                    onClick = {
                        renameFor = null
                        act { api.socialRenameGroup(group.id, name.trim()) }
                    },
                ) { Text(stringResource(R.string.social_rename)) }
            },
            dismissButton = {
                TextButton(onClick = { renameFor = null }) {
                    Text(stringResource(R.string.social_cancel))
                }
            },
        )
    }
    removeFor?.let { (group, person) ->
        SocialConfirmDialog(
            title = stringResource(R.string.social_confirm_remove_member),
            confirmLabel = stringResource(R.string.social_remove_member),
            onDismiss = { removeFor = null },
            onConfirm = {
                removeFor = null
                act { api.socialRemoveMember(group.id, person.id) }
            },
        )
    }
}

@Composable
private fun SocialManageGroupRow(
    group: SocialConversation,
    people: List<SocialPerson>,
    onRename: () -> Unit,
    onArchiveToggle: () -> Unit,
    onPolicySwitch: () -> Unit,
    onRemoveMember: (SocialPerson) -> Unit,
    onExcludeToggle: (SocialPerson, Boolean) -> Unit,
    onAddMember: (SocialPerson) -> Unit,
) {
    MirrorCard(title = group.title) {
        Column {
            Text(
                stringResource(
                    R.string.social_group_meta,
                    group.membershipMode,
                    group.postPolicy,
                    stringResource(R.string.social_members_count, group.memberCount),
                    if (group.archived) " · " + stringResource(R.string.social_archived) else "",
                ),
                color = SentinelMuted,
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onRename) {
                    Text(stringResource(R.string.social_rename))
                }
                OutlinedButton(onClick = onArchiveToggle) {
                    Text(
                        stringResource(
                            if (group.archived) R.string.social_unarchive
                            else R.string.social_archive,
                        ),
                    )
                }
                OutlinedButton(onClick = onPolicySwitch) {
                    Text(stringResource(R.string.social_posts_switch, group.postPolicy))
                }
            }
            Spacer(Modifier.height(6.dp))
            if (group.members.isEmpty()) {
                Text(
                    stringResource(R.string.social_no_members_yet),
                    color = SentinelMuted,
                )
            } else {
                group.members.forEach { member ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SocialAuthorLine(member.person)
                                if (member.excluded) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        stringResource(R.string.social_excluded_suffix),
                                        color = SentinelMuted,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }
                        if (group.membershipMode == "auto_employee") {
                            OutlinedButton(
                                onClick = { onExcludeToggle(member.person, !member.excluded) },
                            ) {
                                Text(
                                    stringResource(
                                        if (member.excluded) R.string.social_include
                                        else R.string.social_exclude,
                                    ),
                                )
                            }
                        } else {
                            OutlinedButton(onClick = { onRemoveMember(member.person) }) {
                                Text(stringResource(R.string.social_remove_member))
                            }
                        }
                    }
                }
            }
            if (group.membershipMode == "auto_employee") {
                Text(
                    stringResource(R.string.social_auto_membership_note),
                    color = SentinelMuted,
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                val memberIds = group.members.map { it.person.id }.toSet()
                val outsiders = people.filter { it.id !in memberIds }
                if (outsiders.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    outsiders.forEach { person ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { SocialAuthorLine(person) }
                            OutlinedButton(onClick = { onAddMember(person) }) {
                                Text(
                                    stringResource(
                                        R.string.social_add_member, person.displayName,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ----- Reports tab: queue + review + mutes + DM exceptions -----

@Composable
internal fun SocialReportsTab(
    tick: Int,
    onNotice: (String) -> Unit,
) {
    val api = LocalSocialApi.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("open") }
    var reports by remember { mutableStateOf<List<SocialReport>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var people by remember { mutableStateOf<List<SocialPerson>>(emptyList()) }
    var reviewFor by remember { mutableStateOf<SocialReport?>(null) }
    var actionFor by remember { mutableStateOf<Pair<SocialReport, String>?>(null) }

    suspend fun loadQueue() {
        runCatching { api.socialReports(status) }
            .onSuccess { reports = SocialLogic.reports(it); failed = false }
            .onFailure { if (reports == null) failed = true }
    }
    LaunchedEffect(status) { loadQueue() }
    LaunchedEffect(Unit) {
        runCatching { api.socialPeople() }
            .onSuccess { people = SocialLogic.people(it) }
    }

    if (reviewFor != null) {
        SocialReportReview(
            report = reviewFor!!,
            onBack = { reviewFor = null },
            onNotice = onNotice,
        )
        return
    }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Text(
                stringResource(R.string.social_reports_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
            )
            ChipRow(
                options = SocialLogic.REPORT_STATUSES.map { s ->
                    s to stringResource(
                        when (s) {
                            "escalated" -> R.string.social_status_escalated
                            "actioned" -> R.string.social_status_actioned
                            "dismissed" -> R.string.social_status_dismissed
                            else -> R.string.social_status_open
                        },
                    )
                },
                selected = status,
                onPick = { it?.let { picked -> status = picked } },
            )
        }
        when {
            reports == null && !failed -> item {
                LoadingBox(stringResource(R.string.social_loading))
            }
            failed -> item {
                Text(
                    stringResource(R.string.social_reports_load_failed),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(16.dp),
                )
            }
            reports.isNullOrEmpty() -> item {
                Text(
                    stringResource(R.string.social_no_reports),
                    color = SentinelMuted,
                    modifier = Modifier.padding(16.dp),
                )
            }
            else -> items(reports.orEmpty(), key = { it.id }) { report ->
                SocialReportRow(
                    report = report,
                    onReview = { reviewFor = report },
                    onAction = { action -> actionFor = report to action },
                )
            }
        }
        item {
            SocialMutesCard(people = people, onNotice = onNotice)
        }
        item {
            SocialDmExceptionsCard(people = people, onNotice = onNotice)
        }
    }

    actionFor?.let { (report, action) ->
        SocialReportActionDialog(
            report = report,
            action = action,
            onDismiss = { actionFor = null },
            onDone = { msg ->
                actionFor = null
                onNotice(msg)
                scope.launch { loadQueue() }
            },
        )
    }
}

@Composable
private fun SocialReportRow(
    report: SocialReport,
    onReview: () -> Unit,
    onAction: (String) -> Unit,
) {
    MirrorCard(title = "") {
        Column {
            Text(
                "${stringResource(SocialKindLabel(report.targetKind))} · #${report.targetId}",
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                stringResource(
                    R.string.social_reported_by,
                    report.reporter.displayName,
                    report.status,
                    socialTimeOrEmpty(report.createdAt),
                ),
                color = SentinelMuted,
                style = MaterialTheme.typography.bodySmall,
            )
            if (report.reason.isNotBlank()) Text(report.reason)
            report.target?.let { t ->
                val label = when {
                    t.title.isNotBlank() -> t.title
                    t.excerpt.isNotBlank() -> t.excerpt
                    t.person != null -> t.person.displayName
                    t.author != null -> t.author.displayName
                    else -> stringResource(R.string.social_author_unknown)
                }
                Text(
                    stringResource(
                        R.string.social_target_line,
                        stringResource(SocialKindLabel(report.targetKind)),
                        label,
                    ),
                    color = SentinelMuted,
                )
            }
            if (report.resolution.isNotBlank()) {
                Text(stringResource(R.string.social_resolution_line, report.resolution))
            }
            if (SocialLogic.reportActionsOpen(report)) {
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (SocialLogic.reportReviewable(report)) {
                        OutlinedButton(onClick = onReview) {
                            Text(stringResource(R.string.social_review))
                        }
                    }
                    SocialOverflowMenu(
                        listOf(
                            stringResource(R.string.social_action_dismiss) to { onAction("dismiss") },
                            stringResource(R.string.social_action_hide) to { onAction("hide") },
                            stringResource(R.string.social_action_delete) to { onAction("delete") },
                            stringResource(R.string.social_action_mute) to { onAction("mute") },
                            stringResource(R.string.social_action_escalate) to { onAction("escalate") },
                        ),
                    )
                }
            }
        }
    }
}

internal fun SocialKindLabel(targetKind: String): Int = when (targetKind) {
    "board_post" -> R.string.social_kind_board_post
    "board_reply" -> R.string.social_kind_board_reply
    "message" -> R.string.social_kind_message
    "conversation" -> R.string.social_kind_conversation
    else -> R.string.social_kind_user
}

internal fun socialTimeOrEmpty(epochSeconds: Long): String =
    if (epochSeconds > 0) formatEpochMs(epochSeconds * 1000) else ""

@Composable
private fun SocialReportActionDialog(
    report: SocialReport,
    action: String,
    onDismiss: () -> Unit,
    onDone: (String) -> Unit,
) {
    val api = LocalSocialApi.current
    val scope = rememberCoroutineScope()
    var resolution by remember { mutableStateOf("") }
    var hours by remember { mutableStateOf("24") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val titleRes = when (action) {
        "hide" -> R.string.social_action_hide
        "delete" -> R.string.social_action_delete
        "mute" -> R.string.social_action_mute
        "escalate" -> R.string.social_action_escalate
        else -> R.string.social_action_dismiss
    }
    val confirmRes = when (action) {
        "hide" -> R.string.social_hide
        "delete" -> R.string.social_delete
        "mute" -> R.string.social_mute_author
        "escalate" -> R.string.social_escalate
        else -> R.string.social_dismiss
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(titleRes)) },
        text = {
            Column {
                if (action == "mute") {
                    OutlinedTextField(
                        value = hours,
                        onValueChange = { v -> hours = v.filter { it.isDigit() }.take(5) },
                        label = { Text(stringResource(R.string.social_mute_hours)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = resolution,
                    onValueChange = { resolution = it },
                    label = { Text(stringResource(R.string.social_resolution_hint)) },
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
                    busy = true
                    scope.launch {
                        runCatching {
                            api.socialReportAction(
                                report.id,
                                action,
                                resolution = resolution.trim().ifBlank { null },
                                muteHours = if (action == "mute") {
                                    hours.toIntOrNull() ?: 24
                                } else {
                                    null
                                },
                            )
                        }.onSuccess { onDone(Phase3Logic.str(it, "message")) }
                            .onFailure { busy = false; error = plainError(it, "") }
                    }
                },
            ) { Text(stringResource(confirmRes)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.social_cancel)) }
        },
    )
}

/** The §8.3 review door: report + the bounded DM context the
 *  server serves (soft-deleted rows included and flagged). */
@Composable
private fun SocialReportReview(
    report: SocialReport,
    onBack: () -> Unit,
    onNotice: (String) -> Unit,
) {
    val api = LocalSocialApi.current
    var context by remember { mutableStateOf<List<SocialMessage>?>(null) }
    var targetMessageId by remember { mutableStateOf(0) }
    var failed by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(report.id) {
        runCatching { api.socialReportReview(report.id) }
            .onSuccess { payload ->
                context = SocialLogic.reviewMessages(payload)
                targetMessageId = Phase3Logic.int(payload, "targetMessageId") ?: 0
            }
            .onFailure { failed = plainError(it, "") }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(onClick = onBack) {
                Text("← " + stringResource(R.string.social_tab_reports))
            }
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.social_review_title, report.id),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                MirrorCard(title = "") {
                    Column {
                        Text(
                            "${stringResource(SocialKindLabel(report.targetKind))} · #${report.targetId}",
                            fontWeight = FontWeight.SemiBold,
                        )
                        SocialAuthorLine(report.reporter, report.createdAt)
                        if (report.reason.isNotBlank()) Text(report.reason)
                    }
                }
                Text(
                    stringResource(R.string.social_conversation_context),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
                )
            }
            when {
                failed != null -> item {
                    Text(
                        failed ?: "",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp),
                    )
                }
                context == null -> item { LoadingBox(stringResource(R.string.social_loading)) }
                context.isNullOrEmpty() -> item {
                    Text(
                        stringResource(R.string.social_no_review_messages),
                        color = SentinelMuted,
                        modifier = Modifier.padding(16.dp),
                    )
                }
                else -> items(context.orEmpty(), key = { it.id }) { msg ->
                    MirrorCard(title = "") {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) {
                                    SocialAuthorLine(msg.author, msg.createdAt)
                                }
                                if (msg.id == targetMessageId) {
                                    MirrorChip(stringResource(R.string.social_review))
                                }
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
        }
    }
}

// ----- Mutes card -----

@Composable
internal fun SocialPersonMenu(
    label: String,
    people: List<SocialPerson>,
    selectedId: Int?,
    onPick: (Int) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val tick = rememberHapticTick()
    val selected = people.firstOrNull { it.id == selectedId }
    Column {
        Text(label, color = SentinelMuted, style = MaterialTheme.typography.labelLarge)
        Box {
            OutlinedButton(onClick = { open = true }) {
                Text(selected?.displayName ?: "—")
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                people.forEach { person ->
                    DropdownMenuItem(
                        text = { Text(person.displayName) },
                        onClick = { tick(); onPick(person.id); open = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun SocialMutesCard(
    people: List<SocialPerson>,
    onNotice: (String) -> Unit,
) {
    val api = LocalSocialApi.current
    val scope = rememberCoroutineScope()
    var personId by remember { mutableStateOf<Int?>(null) }
    var hours by remember { mutableStateOf("24") }
    var reason by remember { mutableStateOf("") }
    val pickFirst = stringResource(R.string.social_pick_person_first)

    fun act(block: suspend () -> JsonObject) {
        scope.launch {
            runCatching { block() }
                .onSuccess { onNotice(Phase3Logic.str(it, "message")) }
                .onFailure { onNotice(plainError(it, "")) }
        }
    }

    MirrorCard(title = stringResource(R.string.social_mutes_title)) {
        Column {
            SocialPersonMenu(
                label = stringResource(R.string.social_person_label),
                people = people,
                selectedId = personId,
                onPick = { personId = it },
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = hours,
                onValueChange = { v -> hours = v.filter { it.isDigit() }.take(5) },
                label = { Text(stringResource(R.string.social_hours_label)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = reason,
                onValueChange = { if (it.length <= SocialLogic.MUTE_REASON_MAX) reason = it },
                label = { Text(stringResource(R.string.social_reason_label)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GradientPrimaryButton(
                    text = stringResource(R.string.social_mute),
                    onClick = {
                        val id = personId
                        if (id == null) {
                            onNotice(pickFirst)
                        } else {
                            act {
                                api.socialMute(
                                    id,
                                    reason = reason.trim().ifBlank { null },
                                    muteHours = hours.toIntOrNull(),
                                )
                            }
                        }
                    },
                )
                OutlinedButton(
                    onClick = {
                        val id = personId
                        if (id == null) onNotice(pickFirst) else act { api.socialUnmute(id) }
                    },
                ) { Text(stringResource(R.string.social_unmute)) }
            }
        }
    }
}

// ----- DM exceptions card (§3.6 links) -----

@Composable
private fun SocialDmExceptionsCard(
    people: List<SocialPerson>,
    onNotice: (String) -> Unit,
) {
    val api = LocalSocialApi.current
    val scope = rememberCoroutineScope()
    var exceptions by remember { mutableStateOf<List<SocialDmException>>(emptyList()) }
    var clientId by remember { mutableStateOf<Int?>(null) }
    var employeeId by remember { mutableStateOf<Int?>(null) }
    var revokeFor by remember { mutableStateOf<SocialDmException?>(null) }
    val pickPair = stringResource(R.string.social_pick_pair_first)

    suspend fun load() {
        runCatching { api.socialDmExceptions() }
            .onSuccess { exceptions = SocialLogic.dmExceptions(it) }
    }
    LaunchedEffect(Unit) { load() }

    fun act(block: suspend () -> JsonObject) {
        scope.launch {
            runCatching { block() }
                .onSuccess { onNotice(Phase3Logic.str(it, "message")); load() }
                .onFailure { onNotice(plainError(it, "")) }
        }
    }

    MirrorCard(title = stringResource(R.string.social_dm_exceptions_title)) {
        Column {
            Text(stringResource(R.string.social_dm_exceptions_intro), color = SentinelMuted)
            Spacer(Modifier.height(8.dp))
            SocialPersonMenu(
                label = stringResource(R.string.social_client_label),
                people = people.filter { !it.isEmployee },
                selectedId = clientId,
                onPick = { clientId = it },
            )
            Spacer(Modifier.height(8.dp))
            SocialPersonMenu(
                label = stringResource(R.string.social_employee_label),
                people = people.filter { it.isEmployee },
                selectedId = employeeId,
                onPick = { employeeId = it },
            )
            Spacer(Modifier.height(10.dp))
            GradientPrimaryButton(
                text = stringResource(R.string.social_grant_exception),
                onClick = {
                    val c = clientId
                    val e = employeeId
                    if (c == null || e == null) {
                        onNotice(pickPair)
                    } else {
                        act { api.socialGrantDmException(c, e) }
                    }
                },
            )
            Spacer(Modifier.height(10.dp))
            if (exceptions.isEmpty()) {
                Text(
                    stringResource(R.string.social_no_exceptions),
                    color = SentinelMuted,
                )
            } else {
                exceptions.forEach { ex ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${ex.client.displayName} ↔ ${ex.employee.displayName}")
                            Text(
                                stringResource(
                                    R.string.social_granted_by,
                                    ex.grantedBy.displayName,
                                    socialTimeOrEmpty(ex.createdAt),
                                ) + if (!ex.live) {
                                    " · " + stringResource(R.string.social_exception_revoked)
                                } else {
                                    ""
                                },
                                color = SentinelMuted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (ex.live) {
                            OutlinedButton(onClick = { revokeFor = ex }) {
                                Text(stringResource(R.string.social_revoke))
                            }
                        }
                    }
                }
            }
        }
    }

    revokeFor?.let { ex ->
        SocialConfirmDialog(
            title = stringResource(R.string.social_confirm_revoke_exception),
            confirmLabel = stringResource(R.string.social_revoke),
            onDismiss = { revokeFor = null },
            onConfirm = {
                revokeFor = null
                act { api.socialRevokeDmException(ex.id) }
            },
        )
    }
}

// ----- Notification prefs (route social/prefs) -----

/**
 * The five category toggles (GET/POST /notification-prefs). The
 * `meetings` toggle is the ONLY meetings trace in this release —
 * it ships because the prefs contract carries the category;
 * meetings themselves land in Phase 3. The moderation toggle
 * renders only for moderators (the server refuses it for
 * everyone else).
 */
@Composable
fun SocialNotificationPrefsScreen(
    viewModel: AppViewModel,
    nav: NavController,
) {
    val api = viewModel.api
    val scope = rememberCoroutineScope()
    var prefs by remember { mutableStateOf<Map<String, Boolean>?>(null) }
    var canModerate by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        runCatching { api.socialConversations() }
            .onSuccess { canModerate = SocialLogic.canModerate(it) }
        runCatching { api.socialNotificationPrefs() }
            .onSuccess { prefs = SocialLogic.notifPrefs(it); failed = false }
            .onFailure { failed = true }
    }

    Column(Modifier.fillMaxSize()) {
        MirrorHeader(title = stringResource(R.string.social_notif_settings_title))
        notice?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        when {
            prefs == null && !failed -> LoadingBox(stringResource(R.string.social_loading))
            failed -> Text(
                stringResource(R.string.social_notif_load_failed),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(16.dp),
            )
            else -> {
                val current = prefs.orEmpty()
                MirrorCard(title = stringResource(R.string.social_notifications)) {
                    Column {
                        SocialLogic.visibleNotifCategories(canModerate).forEach { category ->
                            val labelRes = when (category) {
                                "dm_messages" -> R.string.social_notif_dm_messages
                                "dm_calls" -> R.string.social_notif_dm_calls
                                "meetings" -> R.string.social_notif_meetings
                                "board" -> R.string.social_notif_board
                                else -> R.string.social_notif_moderation
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    stringResource(labelRes),
                                    modifier = Modifier.weight(1f),
                                )
                                Switch(
                                    checked = current[category] ?: true,
                                    onCheckedChange = { enabled ->
                                        prefs = current + (category to enabled)
                                        scope.launch {
                                            runCatching {
                                                api.socialSetNotificationPref(category, enabled)
                                            }.onSuccess {
                                                notice = Phase3Logic.str(it, "message")
                                            }.onFailure {
                                                notice = plainError(it, "")
                                                prefs = current
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

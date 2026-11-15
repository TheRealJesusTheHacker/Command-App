package net.sentinelsafeguard.app.ui

import kotlinx.serialization.json.JsonObject
import net.sentinelsafeguard.app.ui.Phase3Logic.arr
import net.sentinelsafeguard.app.ui.Phase3Logic.bool
import net.sentinelsafeguard.app.ui.Phase3Logic.int
import net.sentinelsafeguard.app.ui.Phase3Logic.long
import net.sentinelsafeguard.app.ui.Phase3Logic.obj
import net.sentinelsafeguard.app.ui.Phase3Logic.str

/**
 * Command Social (1.7.7) — pure logic and payload models for the
 * native Social section (Board / groups / DMs / moderation /
 * notifications), mirroring the web GUI at
 * command.sentinelsafeguard.net (production head 178; contract
 * of record COMMAND-SOCIAL-2026-11-15 DESIGN.md §7 + BUILD-RECORD
 * relay package). Every rule is enforced server-side on the
 * /api/app/social/ twins; the functions here only decide what
 * the app renders — and never render a control the server would
 * refuse (canDm gating, moderator affordances, the archived /
 * admins-only composer states the server itself declares).
 *
 * Payload shapes are the server's serializers verbatim
 * (_social_person / _social_post / _social_reply /
 * _social_message / _social_conversation / _social_report).
 * Timestamps are epoch SECONDS, as served.
 */

data class SocialPerson(
    val id: Int,
    val displayName: String,
    val structureRole: String,
    val role: String,
    val canDm: Boolean,
    val dmHint: String?,
) {
    val isEmployee: Boolean get() = structureRole == "employee"
}

data class SocialPost(
    val id: Int,
    val author: SocialPerson,
    val title: String,
    val body: String,
    val pinned: Boolean,
    val locked: Boolean,
    val hidden: Boolean,
    val deleted: Boolean,
    val replyCount: Int,
    val lastActivityAt: Long,
    val createdAt: Long,
    val updatedAt: Long,
    val mine: Boolean,
)

data class SocialReply(
    val id: Int,
    val postId: Int,
    val author: SocialPerson,
    val body: String,
    val hidden: Boolean,
    val deleted: Boolean,
    val createdAt: Long,
    val mine: Boolean,
)

data class SocialMessage(
    val id: Int,
    val conversationId: Int,
    val author: SocialPerson,
    val body: String,
    val hidden: Boolean,
    val deleted: Boolean,
    val createdAt: Long,
    val mine: Boolean,
)

data class SocialLastMessage(
    val body: String,
    val authorName: String,
    val createdAt: Long,
)

data class SocialMember(
    val person: SocialPerson,
    val excluded: Boolean,
)

data class SocialConversation(
    val id: Int,
    val kind: String,
    val title: String,
    val counterpart: SocialPerson?,
    val lastMessage: SocialLastMessage?,
    val lastMessageAt: Long,
    val unreadCount: Int,
    val archived: Boolean,
    val postPolicy: String,
    val membershipMode: String,
    val memberCount: Int,
    val members: List<SocialMember>,
    val mine: Boolean,
) {
    /** The web's title rule: a DM reads as its other person. */
    fun displayTitle(): String =
        if (kind == "dm") counterpart?.displayName?.ifBlank { title } ?: title else title
}

data class SocialReportTarget(
    val title: String,
    val excerpt: String,
    val author: SocialPerson?,
    val postId: Int?,
    val conversationId: Int?,
    val person: SocialPerson?,
    val deleted: Boolean,
)

data class SocialReport(
    val id: Int,
    val reporter: SocialPerson,
    val targetKind: String,
    val targetId: Int,
    val conversationId: Int?,
    val reason: String,
    val status: String,
    val resolution: String,
    val handledBy: SocialPerson?,
    val handledAt: Long,
    val createdAt: Long,
    val target: SocialReportTarget?,
)

data class SocialDmException(
    val id: Int,
    val client: SocialPerson,
    val employee: SocialPerson,
    val grantedBy: SocialPerson,
    val createdAt: Long,
    val revokedAt: Long,
    val live: Boolean,
)

data class SocialNotification(
    val id: Int,
    val kind: String,
    val title: String,
    val body: String,
    val refType: String,
    val refId: Int,
    val createdAt: Long,
)

object SocialLogic {

    // Phase3Logic's tolerant reads are nullable for numbers and
    // booleans; the serializers always carry these fields, so a
    // missing one defaults to the zero value of its kind.
    private fun i(o: JsonObject?, key: String): Int = int(o, key) ?: 0
    private fun l(o: JsonObject?, key: String): Long = long(o, key) ?: 0L
    private fun b(o: JsonObject?, key: String): Boolean = bool(o, key) ?: false

    // ----- parsing (server serializers, verbatim field names) -----

    fun person(o: JsonObject?): SocialPerson {
        if (o == null) return SocialPerson(0, "", "", "", false, null)
        return SocialPerson(
            id = i(o, "id"),
            displayName = str(o, "displayName"),
            structureRole = str(o, "structureRole"),
            role = str(o, "role"),
            canDm = b(o, "canDm"),
            dmHint = str(o, "dmHint").ifBlank { null },
        )
    }

    fun post(o: JsonObject): SocialPost = SocialPost(
        id = i(o, "id"),
        author = person(obj(o, "author")),
        title = str(o, "title"),
        body = str(o, "body"),
        pinned = b(o, "pinned"),
        locked = b(o, "locked"),
        hidden = b(o, "hidden"),
        deleted = b(o, "deleted"),
        replyCount = i(o, "replyCount"),
        lastActivityAt = l(o, "lastActivityAt"),
        createdAt = l(o, "createdAt"),
        updatedAt = l(o, "updatedAt"),
        mine = b(o, "mine"),
    )

    fun reply(o: JsonObject): SocialReply = SocialReply(
        id = i(o, "id"),
        postId = i(o, "postId"),
        author = person(obj(o, "author")),
        body = str(o, "body"),
        hidden = b(o, "hidden"),
        deleted = b(o, "deleted"),
        createdAt = l(o, "createdAt"),
        mine = b(o, "mine"),
    )

    fun message(o: JsonObject): SocialMessage = SocialMessage(
        id = i(o, "id"),
        conversationId = i(o, "conversationId"),
        author = person(obj(o, "author")),
        body = str(o, "body"),
        hidden = b(o, "hidden"),
        deleted = b(o, "deleted"),
        createdAt = l(o, "createdAt"),
        mine = b(o, "mine"),
    )

    fun conversation(o: JsonObject): SocialConversation {
        val lm = obj(o, "lastMessage")
        val members = arr(o, "members").map { m ->
            SocialMember(
                person = person(m),
                excluded = b(m, "excluded"),
            )
        }
        return SocialConversation(
            id = i(o, "id"),
            kind = str(o, "kind"),
            title = str(o, "title"),
            counterpart = obj(o, "counterpart")?.let { person(it) },
            lastMessage = lm?.let {
                SocialLastMessage(
                    body = str(it, "body"),
                    authorName = str(it, "authorName"),
                    createdAt = l(it, "createdAt"),
                )
            },
            lastMessageAt = l(o, "lastMessageAt"),
            unreadCount = i(o, "unreadCount"),
            archived = b(o, "archived"),
            postPolicy = str(o, "postPolicy"),
            membershipMode = str(o, "membershipMode"),
            memberCount = i(o, "memberCount"),
            members = members,
            mine = b(o, "mine"),
        )
    }

    fun report(o: JsonObject): SocialReport {
        val t = obj(o, "targetSummary")
        return SocialReport(
            id = i(o, "id"),
            reporter = person(obj(o, "reporter")),
            targetKind = str(o, "targetKind"),
            targetId = i(o, "targetId"),
            conversationId = int(o, "conversationId"),
            reason = str(o, "reason"),
            status = str(o, "status"),
            resolution = str(o, "resolution"),
            handledBy = obj(o, "handledBy")?.let { person(it) },
            handledAt = l(o, "handledAt"),
            createdAt = l(o, "createdAt"),
            target = t?.let {
                SocialReportTarget(
                    title = str(it, "title"),
                    excerpt = str(it, "excerpt"),
                    author = obj(it, "author")?.let { p -> person(p) },
                    postId = int(it, "postId"),
                    conversationId = int(it, "conversationId"),
                    person = obj(it, "person")?.let { p -> person(p) },
                    deleted = b(it, "deleted"),
                )
            },
        )
    }

    fun dmException(o: JsonObject): SocialDmException = SocialDmException(
        id = i(o, "id"),
        client = person(obj(o, "client")),
        employee = person(obj(o, "employee")),
        grantedBy = person(obj(o, "grantedBy")),
        createdAt = l(o, "createdAt"),
        revokedAt = l(o, "revokedAt"),
        live = b(o, "live"),
    )

    fun notification(o: JsonObject): SocialNotification = SocialNotification(
        id = i(o, "id"),
        kind = str(o, "kind"),
        title = str(o, "title"),
        body = str(o, "body"),
        refType = str(o, "refType"),
        refId = i(o, "refId"),
        createdAt = l(o, "createdAt"),
    )

    fun boardPosts(payload: JsonObject): List<SocialPost> =
        arr(payload, "posts").map(::post)

    fun boardNextCursor(payload: JsonObject): String? =
        str(payload, "nextCursor").ifBlank { null }

    fun threadReplies(payload: JsonObject): List<SocialReply> =
        arr(payload, "replies").map(::reply)

    fun threadNextCursor(payload: JsonObject): Int? = int(payload, "nextCursor")

    fun conversations(payload: JsonObject): List<SocialConversation> =
        arr(payload, "conversations").map(::conversation)

    fun messages(payload: JsonObject): List<SocialMessage> =
        arr(payload, "messages").map(::message)

    fun people(payload: JsonObject): List<SocialPerson> =
        arr(payload, "people").map(::person)

    fun groupsAdmin(payload: JsonObject): List<SocialConversation> =
        arr(payload, "conversations").map(::conversation)

    fun reports(payload: JsonObject): List<SocialReport> =
        arr(payload, "reports").map(::report)

    fun reviewMessages(payload: JsonObject): List<SocialMessage> =
        arr(payload, "messages").map(::message)

    fun dmExceptions(payload: JsonObject): List<SocialDmException> =
        arr(payload, "exceptions").map(::dmException)

    fun notifications(payload: JsonObject): List<SocialNotification> =
        arr(payload, "notifications").map(::notification)

    fun canModerate(payload: JsonObject): Boolean = b(payload, "canModerate")

    /** Notification prefs: the server's category map, booleans
     *  as served (every category defaults ON server-side, so an
     *  absent key reads as ON). */
    fun notifPrefs(payload: JsonObject): Map<String, Boolean> {
        val cats = obj(payload, "categories") ?: return emptyMap()
        return NOTIF_CATEGORIES.associateWith { bool(cats, it) ?: true }
    }

    // ----- section structure (the role-surface law) -----

    enum class Tab { BOARD, GROUPS, MESSAGES, REPORTS }

    /** Staff sessions get the full section (Reports only for
     *  moderators — the server 403s the queue for everyone else,
     *  so the tab renders only when a payload said canModerate).
     *  Portal (client) sessions get EXACTLY Board + Messages: no
     *  Groups tab, no Reports tab, no group management anywhere. */
    fun tabsFor(clientScope: Boolean, canModerate: Boolean): List<Tab> =
        if (clientScope) {
            listOf(Tab.BOARD, Tab.MESSAGES)
        } else {
            buildList {
                add(Tab.BOARD)
                add(Tab.GROUPS)
                add(Tab.MESSAGES)
                if (canModerate) add(Tab.REPORTS)
            }
        }

    /** The conversations a tab lists. Messages lists exactly
     *  what the conversations twin returned — the twin returns
     *  only the conversations the session may see, so membership
     *  IS the boundary and the app never re-filters by kind
     *  (mirror ruling, Live 2026-11-15: member clients see their
     *  own groups on both surfaces; 1.7.7's app-side DM-only
     *  portal filter overreached and is superseded). */
    fun tabConversations(
        conversations: List<SocialConversation>,
        tab: Tab,
    ): List<SocialConversation> = when (tab) {
        Tab.GROUPS -> conversations.filter { it.kind == "group" }
        Tab.MESSAGES -> conversations
        else -> emptyList()
    }

    /** The unread badge on the Messages tab: every listed
     *  conversation counts, member group rooms included. */
    fun unreadTotal(conversations: List<SocialConversation>): Int =
        conversations.sumOf { it.unreadCount }

    // ----- affordances (never a control the server refuses) -----

    fun canDeletePost(post: SocialPost, canModerate: Boolean): Boolean =
        post.mine || canModerate

    fun canDeleteReply(reply: SocialReply, canModerate: Boolean): Boolean =
        reply.mine || canModerate

    fun canDeleteMessage(message: SocialMessage, canModerate: Boolean): Boolean =
        message.mine || canModerate

    /** Moderator visibility on a message exists only in GROUP
     *  conversations — the server refuses DM-conversation
     *  messages by construction (§8.2), so the control never
     *  renders in a DM. Own messages are never visibility targets
     *  (the web's rule too). */
    fun canSetMessageVisibility(
        message: SocialMessage,
        conversationKind: String,
        canModerate: Boolean,
    ): Boolean = canModerate && !message.mine && conversationKind == "group"

    /** The composer state the server declares: archived groups
     *  are read-only for everyone; an admins-policy group refuses
     *  non-admin posts (the twin says so, in words, on send). */
    fun composerBlockedReason(
        conversation: SocialConversation,
        isAdmin: Boolean,
    ): ComposerBlock = when {
        conversation.archived -> ComposerBlock.ARCHIVED
        conversation.kind == "group" && conversation.postPolicy == "admins" && !isAdmin ->
            ComposerBlock.ADMINS_ONLY
        else -> ComposerBlock.NONE
    }

    enum class ComposerBlock { NONE, ARCHIVED, ADMINS_ONLY }

    /** The web's role rule for admin surfaces (postPolicy
     *  gating, group management): OWNER and Admin are admins. */
    fun isAdminRole(role: String): Boolean =
        role.equals("OWNER", ignoreCase = true) || role.equals("Admin", ignoreCase = true)

    // ----- content stubs (the web's hidden/deleted rendering) -----

    enum class BodyStub { NONE, REMOVED, DELETED }

    /** A body the reader may not see arrives as "" from the
     *  server; the web renders its moderation stub in its place.
     *  A deleted row with a surviving body (moderator/author
     *  view) still shows the body with its marker — stub NONE. */
    fun bodyStub(hidden: Boolean, deleted: Boolean, body: String): BodyStub = when {
        body.isNotEmpty() -> BodyStub.NONE
        deleted -> BodyStub.DELETED
        hidden -> BodyStub.REMOVED
        else -> BodyStub.NONE
    }

    // ----- moderation queue -----

    /** The web's status filter row (the server's vocabulary). */
    val REPORT_STATUSES: List<String> = listOf("open", "escalated", "actioned", "dismissed")

    /** Action buttons render only while a report is live (the
     *  web's rule; the server refuses re-actioning closed rows
     *  with "That report is already closed."). */
    fun reportActionsOpen(report: SocialReport): Boolean =
        report.status == "open" || report.status == "escalated"

    /** The review door exists for DM content (message /
     *  conversation targets) only. */
    fun reportReviewable(report: SocialReport): Boolean =
        report.targetKind == "message" || report.targetKind == "conversation"

    /** Report actions, in the web dialog's order. */
    val REPORT_ACTIONS: List<String> =
        listOf("dismiss", "hide", "delete", "mute", "escalate")

    // ----- notification prefs -----

    /** The five categories, in the server's order. `meetings`
     *  ships in the prefs contract even though meetings
     *  themselves land in Phase 3 — the toggle is the only
     *  meetings trace in this release, by the brief. */
    val NOTIF_CATEGORIES: List<String> =
        listOf("dm_messages", "dm_calls", "meetings", "board", "moderation")

    /** The moderation category exists only for moderators (the
     *  server refuses it for everyone else — never render a
     *  toggle that cannot save). */
    fun visibleNotifCategories(canModerate: Boolean): List<String> =
        NOTIF_CATEGORIES.filter { it != "moderation" || canModerate }

    /** Caps the server enforces (DESIGN §7.4) — the composers
     *  cap input at the same lengths so a send is never refused
     *  for length. */
    const val POST_TITLE_MAX = 120
    const val POST_BODY_MAX = 5_000
    const val REPLY_BODY_MAX = 2_000
    const val MESSAGE_BODY_MAX = 2_000
    const val GROUP_TITLE_MAX = 80
    const val REPORT_REASON_MAX = 500
    const val MUTE_REASON_MAX = 200
}

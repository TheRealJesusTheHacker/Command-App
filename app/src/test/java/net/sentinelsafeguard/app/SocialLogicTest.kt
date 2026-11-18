package net.sentinelsafeguard.app

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import net.sentinelsafeguard.app.ui.SocialConversation
import net.sentinelsafeguard.app.ui.SocialLogic
import net.sentinelsafeguard.app.ui.SocialMessage
import net.sentinelsafeguard.app.ui.SocialPerson
import net.sentinelsafeguard.app.ui.SocialPost
import net.sentinelsafeguard.app.ui.SocialReply
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SOCIAL-177 pins for the Command Social mirror's pure logic:
 * the server serializers parse field-for-field, and the role
 * surfaces follow the hard law — staff get the full section,
 * portal (client) sessions get EXACTLY Board + Messages + the
 * people directory (Messages lists the twin's conversations as
 * returned: own DMs + member group rooms — membership is the
 * boundary, per the 2026-11-15 mirror ruling), and no
 * affordance renders that the server would refuse (canDm,
 * moderator visibility, composer blocks).
 * Fixtures mirror the production serializers (_social_person /
 * _social_post / _social_conversation / _social_report) as
 * captured in the COMMAND-SOCIAL-2026-11-15 build record.
 */
class SocialLogicTest {

    private fun body(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject
    private fun person(text: String): SocialPerson = SocialLogic.person(body(text))
    private fun post(text: String): SocialPost = SocialLogic.post(body(text))
    private fun conv(text: String): SocialConversation = SocialLogic.conversation(body(text))

    private val employeeJson =
        """{"id":2,"displayName":"Skyler","structureRole":"employee","role":"OWNER"}"""
    private val clientJson =
        """{"id":5,"displayName":"Rebecca","structureRole":"client","role":"Client"}"""

    @Test
    fun personParsesEmployeeAndClientShapes() {
        val emp = person("""{"id":2,"displayName":"Skyler","structureRole":"employee","role":"OWNER","canDm":true}""")
        assertEquals(2, emp.id)
        assertEquals("Skyler", emp.displayName)
        assertTrue(emp.isEmployee)
        assertTrue(emp.canDm)
        assertNull(emp.dmHint)

        val client = person(
            """{"id":5,"displayName":"Rebecca","structureRole":"client","role":"Client","canDm":false,"dmHint":"Direct messages open once you share a group with this person."}""",
        )
        assertFalse(client.isEmployee)
        assertFalse(client.canDm)
        assertEquals(
            "Direct messages open once you share a group with this person.",
            client.dmHint,
        )
    }

    @Test
    fun personBlankHintBecomesNull() {
        val p = person("""{"id":9,"displayName":"X","structureRole":"client","role":"Client","canDm":true,"dmHint":""}""")
        assertNull(p.dmHint)
    }

    @Test
    fun postParsesEverySerializerField() {
        val p = post(
            """{"id":11,"author":$employeeJson,"title":"Hello","body":"World","pinned":true,"locked":false,"hidden":false,"deleted":false,"replyCount":3,"lastActivityAt":1700000100,"createdAt":1700000000,"updatedAt":1700000100,"mine":false}""",
        )
        assertEquals(11, p.id)
        assertEquals("Skyler", p.author.displayName)
        assertEquals("Hello", p.title)
        assertEquals("World", p.body)
        assertTrue(p.pinned)
        assertFalse(p.locked)
        assertEquals(3, p.replyCount)
        assertEquals(1700000100L, p.lastActivityAt)
        assertFalse(p.mine)
    }

    @Test
    fun boardCursorIsTheServerStringOrNull() {
        assertEquals(
            "1:1700000100:11",
            SocialLogic.boardNextCursor(body("""{"nextCursor":"1:1700000100:11"}""")),
        )
        assertNull(SocialLogic.boardNextCursor(body("""{"nextCursor":""}""")))
        assertNull(SocialLogic.boardNextCursor(body("""{}""")))
    }

    @Test
    fun threadCursorIsAnIntOrNull() {
        assertEquals(55, SocialLogic.threadNextCursor(body("""{"nextCursor":55}""")))
        assertNull(SocialLogic.threadNextCursor(body("""{"nextCursor":null}""")))
    }

    @Test
    fun dmConversationReadsAsItsCounterpart() {
        val c = conv(
            """{"id":21,"kind":"dm","title":"","counterpart":$clientJson,"lastMessage":{"body":"hi there","authorName":"Rebecca","createdAt":1700000200},"lastMessageAt":1700000200,"unreadCount":2,"archived":false,"postPolicy":"members","membershipMode":"explicit","memberCount":2,"members":[],"mine":false}""",
        )
        assertEquals("Rebecca", c.displayTitle())
        assertEquals("hi there", c.lastMessage?.body)
        assertEquals(2, c.unreadCount)
    }

    @Test
    fun groupConversationParsesMembersAndExcludedFlags() {
        val c = conv(
            """{"id":22,"kind":"group","title":"War Room","counterpart":null,"lastMessage":null,"lastMessageAt":0,"unreadCount":0,"archived":true,"postPolicy":"admins","membershipMode":"auto_employee","memberCount":2,"members":[{"id":2,"displayName":"Skyler","structureRole":"employee","role":"OWNER","excluded":false},{"id":3,"displayName":"Omid","structureRole":"employee","role":"STAFF","excluded":true}],"mine":true}""",
        )
        assertEquals("War Room", c.displayTitle())
        assertTrue(c.archived)
        assertEquals("admins", c.postPolicy)
        assertEquals(2, c.members.size)
        assertFalse(c.members[0].excluded)
        assertTrue(c.members[1].excluded)
        assertNull(c.lastMessage)
    }

    @Test
    fun reportParsesTargetSummaryNullables() {
        val r = SocialLogic.report(
            body(
                """{"id":31,"reporter":$clientJson,"targetKind":"message","targetId":99,"conversationId":21,"reason":"spam","status":"open","resolution":"","handledBy":null,"handledAt":0,"createdAt":1700000300,"targetSummary":{"excerpt":"buy now","author":$employeeJson,"conversationId":21,"deleted":false}}""",
            ),
        )
        assertEquals(31, r.id)
        assertEquals("message", r.targetKind)
        assertEquals(21, r.conversationId)
        assertNull(r.handledBy)
        assertEquals("buy now", r.target?.excerpt)
        assertNull(r.target?.postId)
        assertEquals("Skyler", r.target?.author?.displayName)
    }

    @Test
    fun staffTabsAreFullSectionAndReportsNeedsModerator() {
        assertEquals(
            listOf(SocialLogic.Tab.BOARD, SocialLogic.Tab.GROUPS, SocialLogic.Tab.MESSAGES),
            SocialLogic.tabsFor(clientScope = false, canModerate = false),
        )
        assertEquals(
            listOf(
                SocialLogic.Tab.BOARD, SocialLogic.Tab.GROUPS,
                SocialLogic.Tab.MESSAGES, SocialLogic.Tab.REPORTS,
            ),
            SocialLogic.tabsFor(clientScope = false, canModerate = true),
        )
    }

    @Test
    fun portalTabsAreExactlyBoardAndMessages() {
        // Even a (never-issued) moderator flag must not widen the
        // portal set: EXACTLY Board + Messages.
        assertEquals(
            listOf(SocialLogic.Tab.BOARD, SocialLogic.Tab.MESSAGES),
            SocialLogic.tabsFor(clientScope = true, canModerate = true),
        )
        assertEquals(
            listOf(SocialLogic.Tab.BOARD, SocialLogic.Tab.MESSAGES),
            SocialLogic.tabsFor(clientScope = true, canModerate = false),
        )
    }

    @Test
    fun portalMessagesListShowsOwnDmsAndMemberGroups() {
        // Mirror ruling (Live, 2026-11-15), replacing 1.7.7's
        // portalMessagesListShowsOwnDmsOnly: member clients see
        // their own groups on both surfaces. The conversations
        // twin returns only what the session may see — membership
        // is the boundary — so Messages lists the payload as
        // returned, with NO app-side filter by kind, and member
        // group unread counts in the badge like any other row.
        val dm = conv("""{"id":21,"kind":"dm","title":"","counterpart":$clientJson,"lastMessage":null,"lastMessageAt":0,"unreadCount":1,"archived":false,"postPolicy":"members","membershipMode":"explicit"}""")
        val group = conv("""{"id":22,"kind":"group","title":"Room","counterpart":null,"lastMessage":null,"lastMessageAt":0,"unreadCount":4,"archived":false,"postPolicy":"members","membershipMode":"explicit"}""")
        val both = listOf(dm, group)
        assertEquals(
            listOf(21, 22),
            SocialLogic.tabConversations(both, SocialLogic.Tab.MESSAGES)
                .map { it.id },
        )
        assertEquals(
            listOf(22),
            SocialLogic.tabConversations(both, SocialLogic.Tab.GROUPS)
                .map { it.id },
        )
        // The badge counts every listed conversation — the
        // member group's 4 unread included (1.7.7's DM-only
        // portal count of 1 is superseded by the same ruling).
        assertEquals(5, SocialLogic.unreadTotal(both))
    }

    @Test
    fun deleteAffordancesAreMineOrModerator() {
        val mine = post("""{"id":1,"author":$employeeJson,"title":"","body":"b","mine":true}""")
        val theirs = post("""{"id":2,"author":$employeeJson,"title":"","body":"b","mine":false}""")
        assertTrue(SocialLogic.canDeletePost(mine, canModerate = false))
        assertFalse(SocialLogic.canDeletePost(theirs, canModerate = false))
        assertTrue(SocialLogic.canDeletePost(theirs, canModerate = true))

        val myReply = SocialLogic.reply(
            body("""{"id":3,"postId":1,"author":$employeeJson,"body":"r","mine":true}"""),
        )
        val theirReply = SocialLogic.reply(
            body("""{"id":4,"postId":1,"author":$employeeJson,"body":"r","mine":false}"""),
        )
        assertTrue(SocialLogic.canDeleteReply(myReply, canModerate = false))
        assertFalse(SocialLogic.canDeleteReply(theirReply, canModerate = false))
        assertTrue(SocialLogic.canDeleteReply(theirReply, canModerate = true))
    }

    @Test
    fun messageVisibilityIsGroupOnlyModeratorOnlyNotMine() {
        fun msg(mine: Boolean) = SocialMessage(
            id = 1, conversationId = 9, author = SocialLogic.person(body(employeeJson)),
            body = "x", hidden = false, deleted = false, createdAt = 0, mine = mine,
        )
        assertTrue(SocialLogic.canSetMessageVisibility(msg(mine = false), "group", canModerate = true))
        // §8.2: DM-conversation messages are refused server-side
        // by construction — the control must not render there.
        assertFalse(SocialLogic.canSetMessageVisibility(msg(mine = false), "dm", canModerate = true))
        assertFalse(SocialLogic.canSetMessageVisibility(msg(mine = true), "group", canModerate = true))
        assertFalse(SocialLogic.canSetMessageVisibility(msg(mine = false), "group", canModerate = false))
    }

    @Test
    fun composerBlocksArchivedAndAdminsOnlyGroups() {
        fun conv(kind: String, archived: Boolean, policy: String) = SocialConversation(
            id = 1, kind = kind, title = "t", counterpart = null, lastMessage = null,
            lastMessageAt = 0, unreadCount = 0, archived = archived, postPolicy = policy,
            membershipMode = "explicit", memberCount = 0, members = emptyList(), mine = false,
        )
        assertEquals(
            SocialLogic.ComposerBlock.ARCHIVED,
            SocialLogic.composerBlockedReason(conv("group", true, "members"), isAdmin = true),
        )
        assertEquals(
            SocialLogic.ComposerBlock.ADMINS_ONLY,
            SocialLogic.composerBlockedReason(conv("group", false, "admins"), isAdmin = false),
        )
        assertEquals(
            SocialLogic.ComposerBlock.NONE,
            SocialLogic.composerBlockedReason(conv("group", false, "admins"), isAdmin = true),
        )
        assertEquals(
            SocialLogic.ComposerBlock.NONE,
            SocialLogic.composerBlockedReason(conv("dm", false, "admins"), isAdmin = false),
        )
    }

    @Test
    fun adminRoleVocabulary() {
        assertTrue(SocialLogic.isAdminRole("OWNER"))
        assertTrue(SocialLogic.isAdminRole("Admin"))
        assertFalse(SocialLogic.isAdminRole("STAFF"))
        assertFalse(SocialLogic.isAdminRole("Client"))
        assertFalse(SocialLogic.isAdminRole(""))
    }

    @Test
    fun bodyStubMatrix() {
        assertEquals(
            SocialLogic.BodyStub.NONE,
            SocialLogic.bodyStub(hidden = false, deleted = false, body = "text"),
        )
        // A surviving body (moderator/author view) renders as text.
        assertEquals(
            SocialLogic.BodyStub.NONE,
            SocialLogic.bodyStub(hidden = true, deleted = false, body = "text"),
        )
        assertEquals(
            SocialLogic.BodyStub.REMOVED,
            SocialLogic.bodyStub(hidden = true, deleted = false, body = ""),
        )
        assertEquals(
            SocialLogic.BodyStub.DELETED,
            SocialLogic.bodyStub(hidden = false, deleted = true, body = ""),
        )
        assertEquals(
            SocialLogic.BodyStub.DELETED,
            SocialLogic.bodyStub(hidden = true, deleted = true, body = ""),
        )
    }

    @Test
    fun reportActionAndReviewGates() {
        fun report(status: String, kind: String) = SocialLogic.report(
            body(
                """{"id":1,"reporter":$clientJson,"targetKind":"$kind","targetId":2,"reason":"r","status":"$status","resolution":"","handledBy":null,"handledAt":0,"createdAt":1,"targetSummary":null}""",
            ),
        )
        assertTrue(SocialLogic.reportActionsOpen(report("open", "message")))
        assertTrue(SocialLogic.reportActionsOpen(report("escalated", "message")))
        assertFalse(SocialLogic.reportActionsOpen(report("actioned", "message")))
        assertFalse(SocialLogic.reportActionsOpen(report("dismissed", "message")))
        // The review door is DM content only.
        assertTrue(SocialLogic.reportReviewable(report("open", "message")))
        assertTrue(SocialLogic.reportReviewable(report("open", "conversation")))
        assertFalse(SocialLogic.reportReviewable(report("open", "board_post")))
        assertFalse(SocialLogic.reportReviewable(report("open", "user")))
    }

    @Test
    fun notifCategoriesOrderAndModerationGate() {
        assertEquals(
            listOf("dm_messages", "board", "moderation"),
            SocialLogic.NOTIF_CATEGORIES,
        )
        assertEquals(
            listOf("dm_messages", "board"),
            SocialLogic.visibleNotifCategories(canModerate = false),
        )
        assertEquals(
            SocialLogic.NOTIF_CATEGORIES,
            SocialLogic.visibleNotifCategories(canModerate = true),
        )
    }

    @Test
    fun notifPrefsParseServerCategoryMap() {
        val prefs = SocialLogic.notifPrefs(
            body("""{"categories":{"dm_messages":true,"board":true,"moderation":false,"unknown_category":false}}"""),
        )
        assertEquals(true, prefs["dm_messages"])
        assertEquals(true, prefs["board"])
        assertEquals(false, prefs["moderation"])
        // The projection is the whole contract: a category the
        // app does not know never enters the map — it cannot be
        // rendered and cannot be posted back.
        assertEquals(3, prefs.size)
        assertFalse(prefs.containsKey("unknown_category"))
    }

    @Test
    fun dmExceptionParsesLiveFlag() {
        val ex = SocialLogic.dmException(
            body(
                """{"id":7,"client":$clientJson,"employee":$employeeJson,"grantedBy":$employeeJson,"createdAt":1700000400,"revokedAt":0,"live":true}""",
            ),
        )
        assertEquals(7, ex.id)
        assertEquals("Rebecca", ex.client.displayName)
        assertTrue(ex.live)
        assertEquals(0L, ex.revokedAt)
    }

    @Test
    fun notificationParsesAsDelivered() {
        val n = SocialLogic.notification(
            body(
                """{"id":3,"kind":"social_dm","title":"New message from Skyler","body":"Skyler sent you a direct message.","refType":"conversation","refId":21,"createdAt":1700000500}""",
            ),
        )
        assertEquals("social_dm", n.kind)
        assertEquals("New message from Skyler", n.title)
        assertEquals(21, n.refId)
    }

    @Test
    fun replyParsesMineAndFlags() {
        val r: SocialReply = SocialLogic.reply(
            body("""{"id":8,"postId":11,"author":$clientJson,"body":"agreed","hidden":true,"deleted":false,"createdAt":1700000600,"mine":true}"""),
        )
        assertEquals(11, r.postId)
        assertTrue(r.hidden)
        assertTrue(r.mine)
    }
}

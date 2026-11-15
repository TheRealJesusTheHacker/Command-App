package net.sentinelsafeguard.app

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import net.sentinelsafeguard.app.config.ApiConfig
import net.sentinelsafeguard.app.data.api.ApiException
import net.sentinelsafeguard.app.data.api.HttpResponse
import net.sentinelsafeguard.app.data.api.SentinelApi
import net.sentinelsafeguard.app.data.api.socialAddMembers
import net.sentinelsafeguard.app.data.api.socialArchiveGroup
import net.sentinelsafeguard.app.data.api.socialBoard
import net.sentinelsafeguard.app.data.api.socialConversations
import net.sentinelsafeguard.app.data.api.socialCreateGroup
import net.sentinelsafeguard.app.data.api.socialCreatePost
import net.sentinelsafeguard.app.data.api.socialCreateReply
import net.sentinelsafeguard.app.data.api.socialDeleteMessage
import net.sentinelsafeguard.app.data.api.socialDeletePost
import net.sentinelsafeguard.app.data.api.socialDeleteReply
import net.sentinelsafeguard.app.data.api.socialDmExceptions
import net.sentinelsafeguard.app.data.api.socialGrantDmException
import net.sentinelsafeguard.app.data.api.socialGroupsAdmin
import net.sentinelsafeguard.app.data.api.socialMarkRead
import net.sentinelsafeguard.app.data.api.socialMessageVisibility
import net.sentinelsafeguard.app.data.api.socialMessages
import net.sentinelsafeguard.app.data.api.socialMute
import net.sentinelsafeguard.app.data.api.socialNotificationPrefs
import net.sentinelsafeguard.app.data.api.socialNotifications
import net.sentinelsafeguard.app.data.api.socialOpenDm
import net.sentinelsafeguard.app.data.api.socialPeople
import net.sentinelsafeguard.app.data.api.socialPost
import net.sentinelsafeguard.app.data.api.socialPostVisibility
import net.sentinelsafeguard.app.data.api.socialRemoveMember
import net.sentinelsafeguard.app.data.api.socialRenameGroup
import net.sentinelsafeguard.app.data.api.socialReplyVisibility
import net.sentinelsafeguard.app.data.api.socialReport
import net.sentinelsafeguard.app.data.api.socialReportAction
import net.sentinelsafeguard.app.data.api.socialReportReview
import net.sentinelsafeguard.app.data.api.socialReports
import net.sentinelsafeguard.app.data.api.socialRevokeDmException
import net.sentinelsafeguard.app.data.api.socialSendMessage
import net.sentinelsafeguard.app.data.api.socialSetNotificationPref
import net.sentinelsafeguard.app.data.api.socialSetPostFlags
import net.sentinelsafeguard.app.data.api.socialSetPostPolicy
import net.sentinelsafeguard.app.data.api.socialExcludeFromAuto
import net.sentinelsafeguard.app.data.api.socialIncludeInAuto
import net.sentinelsafeguard.app.data.api.socialUnarchiveGroup
import net.sentinelsafeguard.app.data.api.socialUnmute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * SOCIAL-177 wire-contract pins for the /api/app/social/ twins
 * (production head 178): every method's verb, path and body keys
 * match the twin dispatch table in the server; refusals surface
 * the server's exact words through BOTH error shapes (the twins'
 * {"error": …} Denied body and the house {"message": …} body);
 * and the mute body carries `muteHours` — the key the handler
 * reads (the web shell's `hours` key is ignored server-side; the
 * app does not repeat that quirk).
 */
class SocialContractTest {

    private fun apiWith(
        status: Int = 200,
        responseBody: String = """{"ok":true}""",
    ): Pair<SentinelApi, FakeTransport> {
        val transport = FakeTransport { HttpResponse(status, responseBody) }
        val api = SentinelApi(ApiConfig("https://command.example.test", "", ""), transport)
            .also { it.deviceToken = "device-token" }
        return api to transport
    }

    private fun bodyOf(transport: FakeTransport, index: Int = 0) =
        Json.parseToJsonElement(transport.requests[index].body ?: "{}").jsonObject

    @Test
    fun boardEndpointsHitTheTwinPaths() = runTest {
        val (api, t) = apiWith()
        api.socialBoard()
        api.socialBoard(cursor = "1:1700000100:11", limit = 20)
        api.socialPost(11)
        api.socialPost(11, cursor = 55)
        api.socialCreatePost("T", "B")
        api.socialCreateReply(11, "R")
        api.socialDeletePost(11)
        api.socialDeleteReply(8)
        assertEquals(
            listOf(
                "GET /api/app/social/board",
                "GET /api/app/social/board?cursor=1%3A1700000100%3A11&limit=20",
                "GET /api/app/social/board/11",
                "GET /api/app/social/board/11?cursor=55",
                "POST /api/app/social/board",
                "POST /api/app/social/board/11/replies",
                "POST /api/app/social/board/11/delete",
                "POST /api/app/social/board/replies/8/delete",
            ),
            t.requests.map { "${it.method} ${it.path}" },
        )
        val create = bodyOf(t, 4)
        assertEquals("T", create["title"]?.toString()?.trim('"'))
        assertEquals("B", create["body"]?.toString()?.trim('"'))
    }

    @Test
    fun flagsBodyCarriesOnlyTheChangedFlag() = runTest {
        val (api, t) = apiWith()
        api.socialSetPostFlags(11, pinned = true)
        api.socialSetPostFlags(11, locked = false)
        val first = bodyOf(t, 0)
        assertTrue(first.containsKey("pinned"))
        assertFalse(first.containsKey("locked"))
        val second = bodyOf(t, 1)
        assertFalse(second.containsKey("pinned"))
        assertTrue(second.containsKey("locked"))
        assertEquals("/api/app/social/board/11/flags", t.requests[0].path)
    }

    @Test
    fun visibilityBodiesCarryTheServerVocabulary() = runTest {
        val (api, t) = apiWith()
        api.socialPostVisibility(11, "hidden")
        api.socialReplyVisibility(8, "live")
        api.socialMessageVisibility(21, 99, "deleted")
        assertEquals("/api/app/social/board/11/visibility", t.requests[0].path)
        assertEquals("/api/app/social/board/replies/8/visibility", t.requests[1].path)
        assertEquals("/api/app/social/conversations/21/visibility", t.requests[2].path)
        val msgBody = bodyOf(t, 2)
        assertEquals("99", msgBody["messageId"]?.toString())
        assertEquals("deleted", msgBody["state"]?.toString()?.trim('"'))
    }

    @Test
    fun conversationEndpointsAndPagingArgs() = runTest {
        val (api, t) = apiWith()
        api.socialConversations()
        api.socialMessages(21)
        api.socialMessages(21, beforeId = 40)
        api.socialMessages(21, afterId = 90, limit = 50)
        api.socialSendMessage(21, "hello")
        api.socialMarkRead(21)
        api.socialMarkRead(21, 99)
        api.socialDeleteMessage(21, 99)
        assertEquals(
            listOf(
                "GET /api/app/social/conversations",
                "GET /api/app/social/conversations/21/messages",
                "GET /api/app/social/conversations/21/messages?beforeId=40",
                "GET /api/app/social/conversations/21/messages?afterId=90&limit=50",
                "POST /api/app/social/conversations/21/messages",
                "POST /api/app/social/conversations/21/read",
                "POST /api/app/social/conversations/21/read",
                "POST /api/app/social/conversations/21/delete-message",
            ),
            t.requests.map { "${it.method} ${it.path}" },
        )
        // Read with no id = "up to newest": the key stays absent.
        assertFalse(bodyOf(t, 5).containsKey("messageId"))
        assertEquals("99", bodyOf(t, 6)["messageId"]?.toString())
        assertEquals("99", bodyOf(t, 7)["messageId"]?.toString())
    }

    @Test
    fun peopleAndDmOpen() = runTest {
        val (api, t) = apiWith()
        api.socialPeople()
        api.socialOpenDm(5)
        assertEquals("GET /api/app/social/people", "${t.requests[0].method} ${t.requests[0].path}")
        assertEquals("POST /api/app/social/dm", "${t.requests[1].method} ${t.requests[1].path}")
        assertEquals("5", bodyOf(t, 1)["userId"]?.toString())
    }

    @Test
    fun groupAdminEndpoints() = runTest {
        val (api, t) = apiWith()
        api.socialGroupsAdmin()
        api.socialCreateGroup("Room", "explicit", "members", listOf(2, 5))
        api.socialAddMembers(22, listOf(7))
        api.socialRemoveMember(22, 7)
        api.socialRenameGroup(22, "New name")
        api.socialArchiveGroup(22)
        api.socialUnarchiveGroup(22)
        api.socialSetPostPolicy(22, "admins")
        api.socialExcludeFromAuto(22, 3)
        api.socialIncludeInAuto(22, 3)
        assertEquals(
            listOf(
                "GET /api/app/social/groups",
                "POST /api/app/social/groups",
                "POST /api/app/social/groups/22/members",
                "POST /api/app/social/groups/22/remove-member",
                "POST /api/app/social/groups/22/rename",
                "POST /api/app/social/groups/22/archive",
                "POST /api/app/social/groups/22/unarchive",
                "POST /api/app/social/groups/22/post-policy",
                "POST /api/app/social/groups/22/exclude",
                "POST /api/app/social/groups/22/include",
            ),
            t.requests.map { "${it.method} ${it.path}" },
        )
        val create = bodyOf(t, 1)
        assertEquals("explicit", create["membershipMode"]?.toString()?.trim('"'))
        assertEquals("members", create["postPolicy"]?.toString()?.trim('"'))
        assertEquals("[2,5]", create["memberIds"]?.toString())
        assertEquals("[7]", bodyOf(t, 2)["userIds"]?.toString())
    }

    @Test
    fun moderationEndpoints() = runTest {
        val (api, t) = apiWith()
        api.socialReport("message", 99, "spam")
        api.socialReports()
        api.socialReports("escalated")
        api.socialReportReview(31)
        api.socialReportAction(31, "mute", resolution = "warned", muteHours = 48)
        api.socialReportAction(31, "dismiss")
        assertEquals(
            listOf(
                "POST /api/app/social/report",
                "GET /api/app/social/reports?status=open",
                "GET /api/app/social/reports?status=escalated",
                "GET /api/app/social/reports/31/review",
                "POST /api/app/social/reports/31/action",
                "POST /api/app/social/reports/31/action",
            ),
            t.requests.map { "${it.method} ${it.path}" },
        )
        val filed = bodyOf(t, 0)
        assertEquals("message", filed["targetKind"]?.toString()?.trim('"'))
        assertEquals("99", filed["targetId"]?.toString())
        val action = bodyOf(t, 4)
        assertEquals("mute", action["action"]?.toString()?.trim('"'))
        assertEquals("48", action["muteHours"]?.toString())
        // A bare action carries no optional keys at all.
        val bare = bodyOf(t, 5)
        assertFalse(bare.containsKey("resolution"))
        assertFalse(bare.containsKey("muteHours"))
    }

    @Test
    fun muteSendsMuteHoursTheKeyTheHandlerReads() = runTest {
        val (api, t) = apiWith()
        api.socialMute(5, reason = "caps", muteHours = 24)
        api.socialMute(5)
        api.socialUnmute(5)
        val timed = bodyOf(t, 0)
        assertEquals("24", timed["muteHours"]?.toString())
        assertFalse(timed.containsKey("hours"))
        assertEquals("caps", timed["reason"]?.toString()?.trim('"'))
        val indefinite = bodyOf(t, 1)
        assertFalse(indefinite.containsKey("muteHours"))
        assertFalse(indefinite.containsKey("reason"))
        assertEquals("/api/app/social/unmute", t.requests[2].path)
    }

    @Test
    fun dmExceptionGrantAndRevokeShareOnePost() = runTest {
        val (api, t) = apiWith()
        api.socialDmExceptions()
        api.socialGrantDmException(5, 2)
        api.socialRevokeDmException(7)
        assertEquals("GET /api/app/social/dm-exceptions", "${t.requests[0].method} ${t.requests[0].path}")
        val grant = bodyOf(t, 1)
        assertEquals("5", grant["clientUserId"]?.toString())
        assertEquals("2", grant["employeeUserId"]?.toString())
        val revoke = bodyOf(t, 2)
        assertEquals("7", revoke["exceptionId"]?.toString())
        assertFalse(revoke.containsKey("clientUserId"))
    }

    @Test
    fun notificationEndpoints() = runTest {
        val (api, t) = apiWith()
        api.socialNotificationPrefs()
        api.socialSetNotificationPref("meetings", false)
        api.socialNotifications()
        api.socialNotifications(limit = 5)
        assertEquals(
            listOf(
                "GET /api/app/social/notification-prefs",
                "POST /api/app/social/notification-prefs",
                "GET /api/app/social/notifications",
                "GET /api/app/social/notifications?limit=5",
            ),
            t.requests.map { "${it.method} ${it.path}" },
        )
        val set = bodyOf(t, 1)
        assertEquals("meetings", set["category"]?.toString()?.trim('"'))
        assertEquals("false", set["enabled"]?.toString())
    }

    @Test
    fun twinDeniedErrorKeySurfacesVerbatim() = runTest {
        val (api, _) = apiWith(
            status = 403,
            responseBody = """{"error":"Direct messages between clients are not part of the workspace structure."}""",
        )
        try {
            api.socialOpenDm(5)
            fail("a 403 must throw")
        } catch (e: ApiException) {
            assertEquals(403, e.status)
            assertEquals(
                "Direct messages between clients are not part of the workspace structure.",
                e.message,
            )
        }
    }

    @Test
    fun houseMessageKeyStillSurfacesVerbatim() = runTest {
        val (api, _) = apiWith(
            status = 403,
            responseBody = """{"message":"Only a moderator can mute another user."}""",
        )
        try {
            api.socialMute(5)
            fail("a 403 must throw")
        } catch (e: ApiException) {
            assertEquals("Only a moderator can mute another user.", e.message)
        }
    }

    @Test
    fun muteRefusalNamesTheActiveMute() = runTest {
        // The already-muted refusal is a 200-shaped server answer
        // in words, not an error — it rides the message key of a
        // success body. (Pinned as documentation of the shape;
        // the UI renders payload messages verbatim.)
        val (api, _) = apiWith(
            responseBody = """{"ok":true,"message":"That person is already muted."}""",
        )
        val payload = api.socialMute(5, muteHours = 24)
        assertEquals("That person is already muted.", payload["message"]?.toString()?.trim('"'))
    }
}

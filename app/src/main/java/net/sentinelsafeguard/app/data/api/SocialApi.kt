package net.sentinelsafeguard.app.data.api

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Command Social twins (SOCIAL-177; production migration head
 * 178, contract of record: COMMAND-SOCIAL-2026-11-15 DESIGN.md
 * §7.6 + BUILD-RECORD relay package). Every method rides the
 * house twin pattern: device-token auth via [SentinelApi.callJson],
 * payloads identical to the web shapes, and every rule enforced
 * server-side inside the handlers — these methods are transport,
 * never policy. A refusal arrives as HTTP 403 {"error": "…"} and
 * surfaces verbatim through callJson (the server's plain words,
 * e.g. the mute and DM-policy sentences, are the UI copy).
 *
 * Meetings/calls have NOT landed server-side (Phase 3 not
 * started): there is deliberately NO call or meeting method
 * here. The only meeting trace in the contract is the
 * `meetings` notification-pref category, carried by
 * [socialNotificationPrefs] / [socialSetNotificationPref].
 */

private fun JsonObject.toBodyS(): String = toString()

private fun queryOf(vararg pairs: Pair<String, Any?>): String {
    val parts = pairs.mapNotNull { (k, v) ->
        v?.let { "$k=${java.net.URLEncoder.encode(it.toString(), "UTF-8")}" }
    }
    return if (parts.isEmpty()) "" else "?" + parts.joinToString("&")
}

// ----- Board -----

suspend fun SentinelApi.socialBoard(cursor: String? = null, limit: Int? = null): JsonObject =
    callJson("GET", "/api/app/social/board" + queryOf("cursor" to cursor, "limit" to limit))

suspend fun SentinelApi.socialPost(postId: Int, cursor: Int? = null, limit: Int? = null): JsonObject =
    callJson(
        "GET",
        "/api/app/social/board/$postId" + queryOf("cursor" to cursor, "limit" to limit),
    )

suspend fun SentinelApi.socialCreatePost(title: String, body: String): JsonObject =
    callJson(
        "POST", "/api/app/social/board",
        buildJsonObject {
            put("title", title)
            put("body", body)
        }.toBodyS(),
    )

suspend fun SentinelApi.socialCreateReply(postId: Int, body: String): JsonObject =
    callJson(
        "POST", "/api/app/social/board/$postId/replies",
        buildJsonObject { put("body", body) }.toBodyS(),
    )

suspend fun SentinelApi.socialDeletePost(postId: Int): JsonObject =
    callJson("POST", "/api/app/social/board/$postId/delete", "{}")

suspend fun SentinelApi.socialDeleteReply(replyId: Int): JsonObject =
    callJson("POST", "/api/app/social/board/replies/$replyId/delete", "{}")

/** Moderator-only pin/lock (server-gated); only the flags being
 *  changed ride the body — an absent flag is left as it stands. */
suspend fun SentinelApi.socialSetPostFlags(
    postId: Int,
    pinned: Boolean? = null,
    locked: Boolean? = null,
): JsonObject =
    callJson(
        "POST", "/api/app/social/board/$postId/flags",
        buildJsonObject {
            pinned?.let { put("pinned", it) }
            locked?.let { put("locked", it) }
        }.toBodyS(),
    )

/** Moderator visibility for Board content: state ∈
 *  hidden | live | deleted (the server's vocabulary). */
suspend fun SentinelApi.socialPostVisibility(postId: Int, state: String): JsonObject =
    callJson(
        "POST", "/api/app/social/board/$postId/visibility",
        buildJsonObject { put("state", state) }.toBodyS(),
    )

suspend fun SentinelApi.socialReplyVisibility(replyId: Int, state: String): JsonObject =
    callJson(
        "POST", "/api/app/social/board/replies/$replyId/visibility",
        buildJsonObject { put("state", state) }.toBodyS(),
    )

// ----- Conversations & messages -----

suspend fun SentinelApi.socialConversations(): JsonObject =
    callJson("GET", "/api/app/social/conversations")

/** One page of a conversation. [beforeId] pages older history;
 *  [afterId] is the §11 refresh delta form. */
suspend fun SentinelApi.socialMessages(
    conversationId: Int,
    beforeId: Int? = null,
    afterId: Int? = null,
    limit: Int? = null,
): JsonObject =
    callJson(
        "GET",
        "/api/app/social/conversations/$conversationId/messages" +
            queryOf("beforeId" to beforeId, "afterId" to afterId, "limit" to limit),
    )

suspend fun SentinelApi.socialSendMessage(conversationId: Int, body: String): JsonObject =
    callJson(
        "POST", "/api/app/social/conversations/$conversationId/messages",
        buildJsonObject { put("body", body) }.toBodyS(),
    )

/** Advances the read marker (monotonic server-side). A null
 *  [messageId] reads "up to the newest message". */
suspend fun SentinelApi.socialMarkRead(conversationId: Int, messageId: Int? = null): JsonObject =
    callJson(
        "POST", "/api/app/social/conversations/$conversationId/read",
        buildJsonObject {
            messageId?.let { put("messageId", it) }
        }.toBodyS(),
    )

suspend fun SentinelApi.socialDeleteMessage(conversationId: Int, messageId: Int): JsonObject =
    callJson(
        "POST", "/api/app/social/conversations/$conversationId/delete-message",
        buildJsonObject { put("messageId", messageId) }.toBodyS(),
    )

/** Moderator visibility for a GROUP message (the server refuses
 *  DM-conversation messages by construction — §8.2). */
suspend fun SentinelApi.socialMessageVisibility(
    conversationId: Int,
    messageId: Int,
    state: String,
): JsonObject =
    callJson(
        "POST", "/api/app/social/conversations/$conversationId/visibility",
        buildJsonObject {
            put("messageId", messageId)
            put("state", state)
        }.toBodyS(),
    )

// ----- People & DM opening -----

suspend fun SentinelApi.socialPeople(): JsonObject =
    callJson("GET", "/api/app/social/people")

/** Opens (or returns) the DM with [userId]. The §3.3 policy is
 *  evaluated server-side; a refusal's plain words surface. */
suspend fun SentinelApi.socialOpenDm(userId: Int): JsonObject =
    callJson(
        "POST", "/api/app/social/dm",
        buildJsonObject { put("userId", userId) }.toBodyS(),
    )

// ----- Groups (admin-gated server-side, as on web) -----

suspend fun SentinelApi.socialGroupsAdmin(): JsonObject =
    callJson("GET", "/api/app/social/groups")

suspend fun SentinelApi.socialCreateGroup(
    title: String,
    membershipMode: String,
    postPolicy: String,
    memberIds: List<Int>,
): JsonObject =
    callJson(
        "POST", "/api/app/social/groups",
        buildJsonObject {
            put("title", title)
            put("membershipMode", membershipMode)
            put("postPolicy", postPolicy)
            put("memberIds", buildJsonArray { memberIds.forEach { add(it) } })
        }.toBodyS(),
    )

suspend fun SentinelApi.socialAddMembers(groupId: Int, userIds: List<Int>): JsonObject =
    callJson(
        "POST", "/api/app/social/groups/$groupId/members",
        buildJsonObject {
            put("userIds", buildJsonArray { userIds.forEach { add(it) } })
        }.toBodyS(),
    )

suspend fun SentinelApi.socialRemoveMember(groupId: Int, userId: Int): JsonObject =
    callJson(
        "POST", "/api/app/social/groups/$groupId/remove-member",
        buildJsonObject { put("userId", userId) }.toBodyS(),
    )

suspend fun SentinelApi.socialRenameGroup(groupId: Int, title: String): JsonObject =
    callJson(
        "POST", "/api/app/social/groups/$groupId/rename",
        buildJsonObject { put("title", title) }.toBodyS(),
    )

suspend fun SentinelApi.socialArchiveGroup(groupId: Int): JsonObject =
    callJson("POST", "/api/app/social/groups/$groupId/archive", "{}")

suspend fun SentinelApi.socialUnarchiveGroup(groupId: Int): JsonObject =
    callJson("POST", "/api/app/social/groups/$groupId/unarchive", "{}")

suspend fun SentinelApi.socialSetPostPolicy(groupId: Int, postPolicy: String): JsonObject =
    callJson(
        "POST", "/api/app/social/groups/$groupId/post-policy",
        buildJsonObject { put("postPolicy", postPolicy) }.toBodyS(),
    )

suspend fun SentinelApi.socialExcludeFromAuto(groupId: Int, userId: Int): JsonObject =
    callJson(
        "POST", "/api/app/social/groups/$groupId/exclude",
        buildJsonObject { put("userId", userId) }.toBodyS(),
    )

suspend fun SentinelApi.socialIncludeInAuto(groupId: Int, userId: Int): JsonObject =
    callJson(
        "POST", "/api/app/social/groups/$groupId/include",
        buildJsonObject { put("userId", userId) }.toBodyS(),
    )

// ----- Reports & moderation (admin-gated except filing) -----

/** File a report. [targetKind] ∈ board_post | board_reply |
 *  message | conversation | user (the server's vocabulary). */
suspend fun SentinelApi.socialReport(targetKind: String, targetId: Int, reason: String): JsonObject =
    callJson(
        "POST", "/api/app/social/report",
        buildJsonObject {
            put("targetKind", targetKind)
            put("targetId", targetId)
            put("reason", reason)
        }.toBodyS(),
    )

/** The moderation queue. [status] ∈ open (open+escalated) |
 *  escalated | actioned | dismissed | all. */
suspend fun SentinelApi.socialReports(status: String = "open"): JsonObject =
    callJson("GET", "/api/app/social/reports" + queryOf("status" to status))

/** The §8.3 review door: a live report on DM content serves a
 *  bounded context window (and writes an audit row server-side
 *  on every serve). Refused for non-DM targets and dismissed
 *  reports — the refusal's words surface. */
suspend fun SentinelApi.socialReportReview(reportId: Int): JsonObject =
    callJson("GET", "/api/app/social/reports/$reportId/review")

/** [action] ∈ dismiss | hide | delete | mute | escalate. */
suspend fun SentinelApi.socialReportAction(
    reportId: Int,
    action: String,
    resolution: String? = null,
    muteHours: Int? = null,
): JsonObject =
    callJson(
        "POST", "/api/app/social/reports/$reportId/action",
        buildJsonObject {
            put("action", action)
            resolution?.takeIf { it.isNotBlank() }?.let { put("resolution", it) }
            muteHours?.let { put("muteHours", it) }
        }.toBodyS(),
    )

/** Direct mute. NB the handler reads `muteHours` — the web
 *  shell's mute form sends `hours`, which the handler does not
 *  read (a web-side quirk, recorded in the 1.7.7 record); the
 *  app sends the name the handler reads. A null [muteHours]
 *  mutes until an admin lifts it. */
suspend fun SentinelApi.socialMute(
    userId: Int,
    reason: String? = null,
    muteHours: Int? = null,
): JsonObject =
    callJson(
        "POST", "/api/app/social/mute",
        buildJsonObject {
            put("userId", userId)
            reason?.takeIf { it.isNotBlank() }?.let { put("reason", it) }
            muteHours?.let { put("muteHours", it) }
        }.toBodyS(),
    )

suspend fun SentinelApi.socialUnmute(userId: Int): JsonObject =
    callJson(
        "POST", "/api/app/social/unmute",
        buildJsonObject { put("userId", userId) }.toBodyS(),
    )

suspend fun SentinelApi.socialDmExceptions(): JsonObject =
    callJson("GET", "/api/app/social/dm-exceptions")

/** Grant a §3.6 client↔employee DM exception link. */
suspend fun SentinelApi.socialGrantDmException(clientUserId: Int, employeeUserId: Int): JsonObject =
    callJson(
        "POST", "/api/app/social/dm-exceptions",
        buildJsonObject {
            put("clientUserId", clientUserId)
            put("employeeUserId", employeeUserId)
        }.toBodyS(),
    )

/** Revoke rides the same POST with an exceptionId (the twin
 *  dispatch maps it to the revoke handler). */
suspend fun SentinelApi.socialRevokeDmException(exceptionId: Int): JsonObject =
    callJson(
        "POST", "/api/app/social/dm-exceptions",
        buildJsonObject { put("exceptionId", exceptionId) }.toBodyS(),
    )

// ----- Notifications -----

suspend fun SentinelApi.socialNotificationPrefs(): JsonObject =
    callJson("GET", "/api/app/social/notification-prefs")

/** [category] ∈ dm_messages | dm_calls | meetings | board |
 *  moderation (the server's keys; default ON, overrides only). */
suspend fun SentinelApi.socialSetNotificationPref(category: String, enabled: Boolean): JsonObject =
    callJson(
        "POST", "/api/app/social/notification-prefs",
        buildJsonObject {
            put("category", category)
            put("enabled", enabled)
        }.toBodyS(),
    )

/** The actor's own social notifications, newest first. Payloads
 *  carry names + context only, never message content (§17.2) —
 *  render title/body exactly as delivered. */
suspend fun SentinelApi.socialNotifications(limit: Int? = null): JsonObject =
    callJson("GET", "/api/app/social/notifications" + queryOf("limit" to limit))

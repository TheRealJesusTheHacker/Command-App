package net.sentinelsafeguard.app

import java.io.File
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import net.sentinelsafeguard.app.data.FieldSyncEntry
import net.sentinelsafeguard.app.data.FieldSyncLogic
import net.sentinelsafeguard.app.data.FieldSyncStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.7.36 — estate audit E2-H1 (High) + E2 M-2 regression pins.
 *
 * H-1: the field-sync queue lived in plaintext preferences
 * and survived sign-out and 401, so a second account on the
 * same phone could view the first account's queued field
 * writes and flush them under its own token. M-2: the 401
 * path wiped none of the account-bound local stores the
 * manual sign-out wiped (AUDIT-171 M-03).
 *
 * The fix, pinned here: per-account ENCRYPTED queue storage
 * (Keystore-backed, the SecureStore pattern), every entry
 * stamped with its creating account and flush refusing
 * foreign entries, the legacy plaintext queue dropped, and
 * ONE session-end wipe called by both sign-out paths.
 * Android storage cannot run in this harness, so storage
 * and wiring are pinned by source scan in the Audit171
 * guard style; everything pure is pinned by behavior.
 */
class SecurityFix1736Test {

    private fun src(path: String): String =
        File("app/src/main/java/net/sentinelsafeguard/app/$path").readText()

    private fun entry(
        key: String,
        accountId: Int = 0,
        status: FieldSyncStatus = FieldSyncStatus.PENDING,
    ): FieldSyncEntry = FieldSyncEntry(
        key = key,
        kind = "note",
        payload = buildJsonObject {
            put("ticketId", 5)
            put("text", "fixture")
        },
        clientTs = 1_700_000_000_000L,
        status = status,
        accountId = accountId,
    )

    // ---- (e) the queue file name carries the account namespace ----

    @Test
    fun queueFileNameIsNamespacedPerAccount() {
        assertEquals(
            "sentinel_field_sync_queue",
            FieldSyncLogic.LEGACY_FILE_NAME,
        )
        assertEquals(
            "sentinel_field_sync_queue_",
            FieldSyncLogic.FILE_PREFIX,
        )
        val mine = FieldSyncLogic.fileNameFor(7)
        val other = FieldSyncLogic.fileNameFor(8)
        assertTrue(mine.startsWith(FieldSyncLogic.FILE_PREFIX))
        assertTrue(
            mine.startsWith(FieldSyncLogic.LEGACY_FILE_NAME + "_"),
        )
        assertNotEquals(FieldSyncLogic.LEGACY_FILE_NAME, mine)
        assertNotEquals(mine, other)
        // Stable per account — the same account reopens its file.
        assertEquals(mine, FieldSyncLogic.fileNameFor(7))
        // The raw id never appears in the file name.
        assertFalse(FieldSyncLogic.fileNameFor(424242).contains("424242"))
    }

    // ---- (d) flush refuses foreign-account entries ----

    @Test
    fun flushPartitionSeparatesForeignEntries() {
        val entries = listOf(
            entry("k1", accountId = 7),
            entry("k2", accountId = 9),
            entry("k3", accountId = 7, status = FieldSyncStatus.REJECTED),
            entry("k4"), // unbound — refused like any foreign entry
        )
        assertEquals(
            listOf("k1", "k3"),
            FieldSyncLogic.flushableEntries(entries, 7).map { it.key },
        )
        assertEquals(
            listOf("k2", "k4"),
            FieldSyncLogic.foreignEntries(entries, 7).map { it.key },
        )
        assertEquals(
            emptyList<FieldSyncEntry>(),
            FieldSyncLogic.flushableEntries(entries, 42),
        )
    }

    @Test
    fun flushDropsForeignEntriesBeforeSendingInSource() {
        val queue = src("data/FieldSyncQueue.kt")
        val flushBody = queue
            .substringAfter("suspend fun flush(")
            .substringBefore("companion object")
        assertTrue(flushBody.contains("FieldSyncLogic.foreignEntries"))
        assertTrue(flushBody.contains("FieldSyncLogic.flushableEntries"))
        assertTrue(flushBody.contains("Diagnostics.note"))
        // The foreign drop happens before the first push.
        assertTrue(
            flushBody.indexOf("foreignEntries") <
                flushBody.indexOf("api.fieldSyncPush"),
        )
    }

    // ---- account binding: stamped, serialized, never on the wire ----

    @Test
    fun accountBindingRoundTripsThroughStorage() {
        val entries = listOf(
            entry("k1", accountId = 7),
            entry("k2", accountId = 7).copy(
                status = FieldSyncStatus.SUPERSEDED,
                detail = "kept",
                serverRefId = 44,
            ),
        )
        val back = FieldSyncLogic.deserializeEntries(
            FieldSyncLogic.serializeEntries(entries),
        )
        assertEquals(entries, back)
        assertEquals(7, back[0].accountId)
    }

    @Test
    fun unboundEntryDeserializesUnboundAndIsRefused() {
        // An entry with no recorded binding (the pre-fix
        // serialization shape) reads as accountId 0 and is
        // foreign to every real account — fail-closed.
        val legacyShape =
            "[{\"key\":\"k1\",\"kind\":\"note\",\"payload\":{}," +
                "\"clientTs\":1,\"status\":\"PENDING\"}]"
        val back = FieldSyncLogic.deserializeEntries(legacyShape)
        assertEquals(1, back.size)
        assertEquals(0, back[0].accountId)
        assertEquals(
            back,
            FieldSyncLogic.foreignEntries(back, 7),
        )
        assertEquals(
            emptyList<FieldSyncEntry>(),
            FieldSyncLogic.flushableEntries(back, 7),
        )
    }

    @Test
    fun pushBodyCarriesNoAccountBinding() {
        // The server contract body is unchanged: the binding
        // is a local storage fact, never a wire field.
        val body = FieldSyncLogic.buildPushBody(
            listOf(entry("k1", accountId = 7)),
        )
        assertFalse(body.toString().contains("accountId"))
        assertTrue(body.toString().contains("\"actions\""))
    }

    @Test
    fun enqueueStampsTheBoundAccountInSource() {
        val queue = src("data/FieldSyncQueue.kt")
        assertTrue(queue.contains("entry.copy(accountId = accountId)"))
        // Unbound enqueue drops with a note — it never stores.
        assertTrue(queue.contains("no account bound yet"))
    }

    // ---- (c) the queue's persistence is the encrypted store ----

    @Test
    fun queueStorageIsEncryptedPerAccount() {
        val queue = src("data/FieldSyncQueue.kt")
        assertTrue(queue.contains("EncryptedSharedPreferences.create"))
        assertTrue(queue.contains("MasterKey"))
        assertTrue(queue.contains("AES256_GCM"))
        assertTrue(queue.contains("FieldSyncLogic.fileNameFor"))
        // The pre-fix plain store construction is gone; the
        // one plain-prefs read left is the legacy drop.
        assertFalse(queue.contains("getSharedPreferences(FILE_NAME"))
        assertTrue(
            queue.contains("getSharedPreferences(\n                    LEGACY_FILE_NAME") ||
                queue.contains("LEGACY_FILE_NAME, Context.MODE_PRIVATE"),
        )
        assertTrue(queue.contains("deleteSharedPreferences"))
    }

    @Test
    fun legacyPlaintextQueueIsDroppedNotMigrated() {
        val queue = src("data/FieldSyncQueue.kt")
        assertTrue(queue.contains("fun dropLegacyPlaintext"))
        assertTrue(queue.contains("fun wipeAll"))
        // wipeAll recognizes queue files by the namespace
        // prefix, whichever account they belong to.
        assertTrue(queue.contains("FieldSyncLogic.FILE_PREFIX"))
        assertTrue(queue.contains("name.startsWith(FieldSyncLogic.FILE_PREFIX)"))
    }

    // ---- (a) + (b) one wipe, all stores, both session-end paths ----

    @Test
    fun sessionEndWipeCoversAllStores() {
        val vm = src("ui/AppViewModel.kt")
        assertTrue(vm.contains("private fun wipeLocalAccountData()"))
        val wipeBody = vm
            .substringAfter("private fun wipeLocalAccountData()")
            .substringBefore("/** Sign out")
        assertTrue(wipeBody.contains("DraftStore"))
        assertTrue(wipeBody.contains("OfflineQueue"))
        assertTrue(wipeBody.contains("FieldSyncQueue.wipeAll"))
        assertTrue(wipeBody.contains("\"updates\""))
    }

    @Test
    fun bothSessionEndPathsCallTheOneWipe() {
        val vm = src("ui/AppViewModel.kt")
        // Definition + exactly two call sites.
        assertEquals(3, vm.split("wipeLocalAccountData()").size - 1)
        val deadBody = vm
            .substringAfter("private fun handleTokenDead()")
            .substringBefore("private fun wipeLocalAccountData")
        assertTrue(deadBody.contains("wipeLocalAccountData()"))
        val signOutBody = vm
            .substringAfter("fun signOut(")
            .substringBefore("fun checkForUpdate")
        assertTrue(signOutBody.contains("wipeLocalAccountData()"))
    }

    // ---- the binding's source: /me, persisted in the session store ----

    @Test
    fun accountBindingIsPersistedFromMe() {
        val vm = src("ui/AppViewModel.kt")
        assertTrue(vm.contains("secure.accountId = response.user.id"))
        val secure = src("data/SecureStore.kt")
        assertTrue(secure.contains("var accountId"))
        assertTrue(secure.contains("KEY_ACCOUNT_ID"))
        // The binding shares the session store, so clearAll
        // at session end takes it with the token.
        assertTrue(secure.contains("fun clearAll()"))
    }
}

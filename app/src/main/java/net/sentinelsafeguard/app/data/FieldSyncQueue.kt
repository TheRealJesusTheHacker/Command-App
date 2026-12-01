package net.sentinelsafeguard.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import net.sentinelsafeguard.app.data.api.SentinelApi
import net.sentinelsafeguard.app.data.api.fieldSyncPush
import net.sentinelsafeguard.app.util.Diagnostics

/**
 * APP-PARITY-B3 (1.7.34): the client queue producer for the
 * b4g offline-queue ingest — POST /api/app/pipeline-field/
 * sync-push (contract §3.12: the route predates the parity
 * program and is functionally proven server-side; the missing
 * piece was always this producer).
 *
 * The server's semantics, from the handler itself
 * (a_b4gsyncpush / _b4g_sync_one):
 * - the queue arrives IN ORDER as {actions:[{key, kind,
 *   payload, clientTs}]}; each key applies EXACTLY ONCE — a
 *   replay returns the recorded receipt and changes nothing;
 * - kinds: note {ticketId, text}, checklist {runId, index,
 *   done, note?}, timer_start {ticketId, description?} (the
 *   clientTs IS the field start time), timer_stop {entryId |
 *   startKey | ticketId} (clientTs is the field stop time),
 *   photo {ticketId, sha256} — a claim matched by content
 *   hash against bytes that ride /api/app/photos/upload;
 * - receipt fates: applied → the entry's job is done;
 *   superseded → server state won and the record lives
 *   server-side (evidence is never lost); rejected → a final
 *   verdict, also recorded server-side; awaiting_upload →
 *   the photo bytes have not landed yet, NOTHING is recorded
 *   server-side, so the entry stays queued for the next push.
 *
 * Client discipline mirrors [OfflineQueue] (AUDIT-171 B-08):
 * an action is queued ONLY when the server never answered
 * (a transport failure — see [OfflineLogic.shouldQueue]); a
 * refusal the server DID answer is shown to the person, never
 * queued for a later silent replay. Superseded and rejected
 * entries are KEPT on the phone with the server's own detail
 * until a person dismisses them — never silently dropped.
 *
 * E2-H1 (1.7.36): storage and binding. The 1.7.34/1.7.35
 * queue lived in PLAINTEXT preferences and was wiped on
 * neither sign-out nor the 401 path, so a second account on
 * the same phone inherited the first account's queued writes
 * and could flush them under its own token. Now:
 * - the queue persists in EncryptedSharedPreferences (the
 *   [SecureStore] pattern: Keystore MasterKey, AES256_GCM)
 *   in a file namespaced per account — see
 *   [FieldSyncLogic.fileNameFor];
 * - every entry is stamped at enqueue with the account id
 *   that created it ([FieldSyncEntry.accountId], persisted
 *   by [SecureStore] from /api/app/me), and flush drops any
 *   entry bound to a different account — a surviving entry
 *   can never replay under another account's token;
 * - both session-end paths wipe every queue file via
 *   [FieldSyncQueue.wipeAll] (AppViewModel's shared wipe);
 * - the legacy plaintext queue is DROPPED on sight, never
 *   migrated: its entries belong to an unknown prior
 *   session state, and attributing them to whichever
 *   account signed in next would repeat the defect.
 * Queue semantics — ordering, idempotency keys, receipt
 * fates — are unchanged from 1.7.34.
 */

enum class FieldSyncStatus { PENDING, SUPERSEDED, REJECTED }

data class FieldSyncEntry(
    val key: String,
    val kind: String,
    val payload: JsonObject,
    val clientTs: Long,
    val status: FieldSyncStatus = FieldSyncStatus.PENDING,
    val detail: String? = null,
    val serverRefId: Int? = null,
    /** E2-H1: the /me user id of the account that queued
     *  this entry, stamped by [FieldSyncQueue.enqueue].
     *  0 = unbound (never written by 1.7.36+; a deserialized
     *  entry with no recorded binding reads as 0 and flush
     *  refuses it — fail-closed). Never sent to the server:
     *  the sync-push body shape is unchanged. */
    val accountId: Int = 0,
)

/** One receipt from POST /api/app/pipeline-field/sync-push. */
data class FieldSyncReceipt(
    val key: String,
    val kind: String = "",
    val status: String = "",
    val detail: String = "",
    val serverRefId: Int? = null,
    val ticketId: Int? = null,
    val replayed: Boolean = false,
)

object FieldSyncLogic {

    /** Server contract: a sync-push batch is at most this many. */
    const val MAX_BATCH: Int = 100

    /** The handler's kind vocabulary (B4G_SYNC_KINDS). */
    val KINDS: Set<String> =
        setOf("note", "checklist", "timer_start", "timer_stop", "photo")

    /** E2-H1: every per-account queue file name starts with
     *  this prefix — the session-end wipe recognizes queue
     *  files by it, whichever account they belong to. */
    const val FILE_PREFIX: String = "sentinel_field_sync_queue_"

    /** E2-H1: the pre-1.7.36 PLAINTEXT queue file name. Kept
     *  only so the legacy store can be found and dropped. */
    const val LEGACY_FILE_NAME: String = "sentinel_field_sync_queue"

    /**
     * The encrypted queue file for [accountId]: the account
     * namespace with a hashed suffix — the raw id never
     * appears in the file name, and two accounts never share
     * a file. Stable per account across runs.
     */
    fun fileNameFor(accountId: Int): String =
        FILE_PREFIX + sha256Hex("field-sync-account:$accountId")
            .substring(0, 16)

    private fun sha256Hex(text: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /** E2-H1: entries bound to [accountId] — the only entries
     *  a flush under that account's session may send. */
    fun flushableEntries(
        entries: List<FieldSyncEntry>,
        accountId: Int,
    ): List<FieldSyncEntry> = entries.filter { it.accountId == accountId }

    /** E2-H1: entries bound to any OTHER account (including
     *  unbound, accountId 0). Flush drops these, with a
     *  diagnostics note — they never replay under the
     *  current session's token. */
    fun foreignEntries(
        entries: List<FieldSyncEntry>,
        accountId: Int,
    ): List<FieldSyncEntry> = entries.filter { it.accountId != accountId }

    /** A fresh idempotency key (the handler caps keys at 120). */
    fun newKey(): String = "fsq-" + java.util.UUID.randomUUID().toString()

    /** Enqueues [entry], deduped by key: an existing entry with
     *  the same key is replaced in place and returns to PENDING. */
    fun enqueue(
        entries: List<FieldSyncEntry>,
        entry: FieldSyncEntry,
    ): List<FieldSyncEntry> {
        val index = entries.indexOfFirst { it.key == entry.key }
        if (index < 0) return entries + entry
        val copy = entries.toMutableList()
        copy[index] = entry.copy(
            status = FieldSyncStatus.PENDING, detail = null, serverRefId = null,
        )
        return copy
    }

    /** The next batch to send: pending entries only, in order. */
    fun nextBatch(
        entries: List<FieldSyncEntry>,
        limit: Int = MAX_BATCH,
    ): List<FieldSyncEntry> =
        entries.filter { it.status == FieldSyncStatus.PENDING }.take(limit)

    /** The exact sync-push body: {"actions":[{key,kind,payload,clientTs}]}. */
    fun buildPushBody(batch: List<FieldSyncEntry>): JsonObject = buildJsonObject {
        put("actions", JsonArray(batch.map { entry ->
            buildJsonObject {
                put("key", entry.key)
                put("kind", entry.kind)
                put("payload", entry.payload)
                put("clientTs", entry.clientTs)
            }
        }))
    }

    /** Parses the receipts array of a sync-push response. */
    fun parseReceipts(response: JsonObject): List<FieldSyncReceipt> {
        val array = response["receipts"] as? JsonArray ?: return emptyList()
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val key = (obj["key"] as? JsonPrimitive)?.contentOrNull
                ?: return@mapNotNull null
            FieldSyncReceipt(
                key = key,
                kind = (obj["kind"] as? JsonPrimitive)?.contentOrNull ?: "",
                status = (obj["status"] as? JsonPrimitive)?.contentOrNull ?: "",
                detail = (obj["detail"] as? JsonPrimitive)?.contentOrNull ?: "",
                serverRefId = (obj["serverRefId"] as? JsonPrimitive)?.intOrNull,
                ticketId = (obj["ticketId"] as? JsonPrimitive)?.intOrNull,
                replayed = (obj["replayed"] as? JsonPrimitive)?.booleanOrNull ?: false,
            )
        }
    }

    /**
     * Applies [receipts] to [entries]: applied entries are
     * removed; superseded / rejected entries are KEPT, marked,
     * with the server's detail recorded; awaiting_upload
     * entries stay PENDING (nothing was recorded server-side)
     * with the waiting reason noted; unreceipted entries are
     * untouched.
     */
    fun applyReceipts(
        entries: List<FieldSyncEntry>,
        receipts: List<FieldSyncReceipt>,
    ): List<FieldSyncEntry> {
        if (receipts.isEmpty()) return entries
        val byKey = receipts.associateBy { it.key }
        val out = ArrayList<FieldSyncEntry>(entries.size)
        for (entry in entries) {
            val receipt = byKey[entry.key]
            when (receipt?.status) {
                null -> out.add(entry)
                "applied" -> Unit // Server has it — the entry's job is done.
                "superseded" -> out.add(
                    entry.copy(
                        status = FieldSyncStatus.SUPERSEDED,
                        detail = receipt.detail,
                        serverRefId = receipt.serverRefId,
                    )
                )
                "rejected" -> out.add(
                    entry.copy(
                        status = FieldSyncStatus.REJECTED,
                        detail = receipt.detail,
                        serverRefId = receipt.serverRefId,
                    )
                )
                "awaiting_upload" -> out.add(
                    entry.copy(detail = receipt.detail),
                )
                else -> out.add(entry)
            }
        }
        return out
    }

    fun serializeEntry(entry: FieldSyncEntry): JsonObject = buildJsonObject {
        put("key", entry.key)
        put("kind", entry.kind)
        put("payload", entry.payload)
        put("clientTs", entry.clientTs)
        put("status", entry.status.name)
        entry.detail?.let { put("detail", it) }
        entry.serverRefId?.let { put("serverRefId", it) }
        put("accountId", entry.accountId)
    }

    fun deserializeEntry(obj: JsonObject): FieldSyncEntry? {
        val key = (obj["key"] as? JsonPrimitive)?.contentOrNull ?: return null
        val kind = (obj["kind"] as? JsonPrimitive)?.contentOrNull ?: return null
        val payload = obj["payload"] as? JsonObject ?: JsonObject(emptyMap())
        val status = runCatching {
            FieldSyncStatus.valueOf(
                (obj["status"] as? JsonPrimitive)?.contentOrNull ?: "PENDING"
            )
        }.getOrDefault(FieldSyncStatus.PENDING)
        return FieldSyncEntry(
            key = key,
            kind = kind,
            payload = payload,
            clientTs = (obj["clientTs"] as? JsonPrimitive)?.longOrNull ?: 0L,
            status = status,
            detail = (obj["detail"] as? JsonPrimitive)?.contentOrNull,
            serverRefId = (obj["serverRefId"] as? JsonPrimitive)?.intOrNull,
            // No recorded binding reads as 0 (unbound) and
            // flush refuses it — fail-closed (E2-H1).
            accountId = (obj["accountId"] as? JsonPrimitive)?.intOrNull ?: 0,
        )
    }

    fun serializeEntries(entries: List<FieldSyncEntry>): String =
        buildJsonArray { for (entry in entries) add(serializeEntry(entry)) }.toString()

    fun deserializeEntries(text: String?): List<FieldSyncEntry> {
        if (text.isNullOrBlank()) return emptyList()
        val array = runCatching { Json.parseToJsonElement(text).jsonArray }
            .getOrNull() ?: return emptyList()
        return array.mapNotNull { element ->
            (element as? JsonObject)?.let { deserializeEntry(it) }
        }
    }
}

/** What one [FieldSyncQueue.flush] did, in plain counts. */
data class FieldFlushReport(
    val sent: Int,
    val applied: Int,
    val kept: Int,
    val remaining: Int,
)

/**
 * Encrypted, per-account field sync queue (E2-H1) — the
 * one-JSON-array-under-one-key discipline of [OfflineQueue],
 * persisted through EncryptedSharedPreferences in a file
 * namespaced by the signed-in account (see
 * [FieldSyncLogic.fileNameFor]).
 *
 * The account binding rides [SecureStore]: AppViewModel
 * persists the /me user id there at every successful /me,
 * and it shares the session's lifetime exactly (the store
 * is cleared at sign-out and at 401). While no account is
 * bound — before the install's first successful /me — the
 * queue fails closed: reads are empty, enqueues are dropped
 * with a diagnostics note, flush sends nothing. An entry
 * that cannot be attributed to the signed-in account is
 * never stored at all; storing it unbound is the leak this
 * release closes.
 */
class FieldSyncQueue(context: Context) {

    private val appContext: Context = context.applicationContext
    private val secure = SecureStore(appContext)

    private var cachedPrefs: SharedPreferences? = null
    private var cachedName: String? = null

    init {
        dropLegacyPlaintext(appContext)
    }

    /** The account this session is bound to, or null before
     *  the install's first successful /me lands. */
    private fun boundAccountId(): Int? = secure.accountId?.takeIf { it > 0 }

    /** The current account's encrypted queue file, or null
     *  while unbound. */
    private fun prefs(): SharedPreferences? {
        val accountId = boundAccountId() ?: return null
        val name = FieldSyncLogic.fileNameFor(accountId)
        val cached = cachedPrefs
        if (cached != null && cachedName == name) return cached
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        val created = EncryptedSharedPreferences.create(
            appContext,
            name,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
        cachedPrefs = created
        cachedName = name
        return created
    }

    fun entries(): List<FieldSyncEntry> {
        val prefs = prefs() ?: return emptyList()
        return FieldSyncLogic.deserializeEntries(prefs.getString(KEY_ENTRIES, null))
    }

    fun pending(): List<FieldSyncEntry> =
        entries().filter { it.status == FieldSyncStatus.PENDING }

    fun kept(): List<FieldSyncEntry> =
        entries().filter { it.status != FieldSyncStatus.PENDING }

    fun enqueue(entry: FieldSyncEntry) {
        val accountId = boundAccountId()
        if (accountId == null) {
            // Fail closed (E2-H1): an entry that cannot be
            // bound to the signed-in account is never stored.
            // The drop is noted, never silent.
            Diagnostics.note(
                "FieldSyncQueue.enqueue",
                "dropped a ${entry.kind} action: no account bound yet",
            )
            return
        }
        saveAll(
            FieldSyncLogic.enqueue(
                entries(), entry.copy(accountId = accountId),
            )
        )
    }

    fun enqueue(
        kind: String,
        payload: JsonObject,
        clientTs: Long = System.currentTimeMillis(),
        key: String = FieldSyncLogic.newKey(),
    ): FieldSyncEntry {
        val entry = FieldSyncEntry(
            key = key, kind = kind, payload = payload, clientTs = clientTs,
        )
        enqueue(entry)
        return entry
    }

    /** The pending timer_start for [ticketId], if one rides the
     *  queue — a queued stop chains to it by startKey. */
    fun pendingTimerStart(ticketId: Int): FieldSyncEntry? =
        pending().firstOrNull { entry ->
            entry.kind == "timer_start" &&
                (entry.payload["ticketId"] as? JsonPrimitive)?.intOrNull == ticketId
        }

    /** A person dismisses a kept (superseded / rejected) entry. */
    fun dismiss(key: String) {
        saveAll(entries().filterNot { it.key == key })
    }

    fun saveAll(entries: List<FieldSyncEntry>) {
        val prefs = prefs() ?: return
        prefs.edit().putString(
            KEY_ENTRIES, FieldSyncLogic.serializeEntries(entries),
        ).apply()
    }

    fun clear() {
        val prefs = prefs() ?: return
        prefs.edit().remove(KEY_ENTRIES).apply()
    }

    /**
     * Pushes pending entries in order, in batches of at most
     * [FieldSyncLogic.MAX_BATCH], until the queue drains or a
     * batch makes no recorded progress (awaiting_upload alone
     * records nothing server-side — those entries wait for
     * their photo bytes, not for another push). A transport
     * failure propagates; entries already answered stay
     * answered.
     *
     * E2-H1: before the first batch, entries bound to a
     * different account are dropped with a diagnostics note —
     * defense in depth behind the per-account file and the
     * session-end wipe, so a surviving entry can never replay
     * under this session's token.
     */
    suspend fun flush(api: SentinelApi): FieldFlushReport {
        val accountId = boundAccountId()
            ?: return FieldFlushReport(
                sent = 0, applied = 0, kept = 0, remaining = 0,
            )
        val foreign = FieldSyncLogic.foreignEntries(entries(), accountId)
        if (foreign.isNotEmpty()) {
            Diagnostics.note(
                "FieldSyncQueue.flush",
                "dropped ${foreign.size} queued action(s) bound to " +
                    "another account",
            )
            saveAll(FieldSyncLogic.flushableEntries(entries(), accountId))
        }
        var sent = 0
        var applied = 0
        while (true) {
            val current = entries()
            val batch = FieldSyncLogic.nextBatch(current)
            if (batch.isEmpty()) break
            val response = api.fieldSyncPush(FieldSyncLogic.buildPushBody(batch))
            sent += batch.size
            val receipts = FieldSyncLogic.parseReceipts(response)
            val updated = FieldSyncLogic.applyReceipts(current, receipts)
            saveAll(updated)
            applied += receipts.count { it.status == "applied" }
            val progressed = receipts.any {
                it.status in setOf("applied", "superseded", "rejected")
            }
            if (!progressed) break
        }
        val all = entries()
        return FieldFlushReport(
            sent = sent,
            applied = applied,
            kept = all.count { it.status != FieldSyncStatus.PENDING },
            remaining = all.count { it.status == FieldSyncStatus.PENDING },
        )
    }

    companion object {
        /** The pre-1.7.36 plaintext file name (E2-H1). Kept
         *  only so the legacy store can be found and dropped,
         *  and so the session-end wipe can recognize it. */
        const val LEGACY_FILE_NAME: String = FieldSyncLogic.LEGACY_FILE_NAME

        private const val KEY_ENTRIES = "entries"

        /**
         * E2-H1: the 1.7.34/1.7.35 queue lived in PLAINTEXT
         * preferences under [LEGACY_FILE_NAME]. Its entries
         * belong to an unknown prior session state, so they
         * are DROPPED — never migrated into a named account's
         * encrypted store. Runs on every queue construction;
         * a no-op once the legacy file is gone.
         */
        fun dropLegacyPlaintext(context: Context) {
            val app = context.applicationContext
            runCatching {
                val file = java.io.File(
                    java.io.File(app.applicationInfo.dataDir, "shared_prefs"),
                    "$LEGACY_FILE_NAME.xml",
                )
                if (!file.exists()) return@runCatching
                val legacy = app.getSharedPreferences(
                    LEGACY_FILE_NAME, Context.MODE_PRIVATE,
                )
                if (legacy.all.isNotEmpty()) {
                    Diagnostics.note(
                        "FieldSyncQueue",
                        "dropped the legacy plaintext field-sync " +
                            "queue (E2-H1)",
                    )
                }
                legacy.edit().clear().apply()
                app.deleteSharedPreferences(LEGACY_FILE_NAME)
            }
        }

        /**
         * E2-H1 / E2 M-2: removes EVERY field-sync queue file
         * on the device — the legacy plaintext file and every
         * per-account encrypted file, whichever accounts they
         * belong to. Called by the session-end wipe in
         * AppViewModel on BOTH sign-out paths, so no account's
         * queued writes survive for the next account on this
         * phone.
         */
        fun wipeAll(context: Context) {
            val app = context.applicationContext
            dropLegacyPlaintext(app)
            runCatching {
                val dir = java.io.File(
                    app.applicationInfo.dataDir, "shared_prefs",
                )
                dir.listFiles()?.forEach { file ->
                    val name = file.name.removeSuffix(".xml")
                    if (name.startsWith(FieldSyncLogic.FILE_PREFIX)) {
                        runCatching { app.deleteSharedPreferences(name) }
                    }
                }
            }
        }
    }
}

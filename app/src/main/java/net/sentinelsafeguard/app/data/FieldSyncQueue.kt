package net.sentinelsafeguard.app.data

import android.content.Context
import android.content.SharedPreferences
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
 * SharedPreferences-backed field sync queue — the same
 * one-JSON-array-under-one-key discipline as [OfflineQueue].
 */
class FieldSyncQueue(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    fun entries(): List<FieldSyncEntry> =
        FieldSyncLogic.deserializeEntries(prefs.getString(KEY_ENTRIES, null))

    fun pending(): List<FieldSyncEntry> =
        entries().filter { it.status == FieldSyncStatus.PENDING }

    fun kept(): List<FieldSyncEntry> =
        entries().filter { it.status != FieldSyncStatus.PENDING }

    fun enqueue(entry: FieldSyncEntry) {
        saveAll(FieldSyncLogic.enqueue(entries(), entry))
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
        prefs.edit().putString(
            KEY_ENTRIES, FieldSyncLogic.serializeEntries(entries),
        ).apply()
    }

    fun clear() {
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
     */
    suspend fun flush(api: SentinelApi): FieldFlushReport {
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
        const val FILE_NAME = "sentinel_field_sync_queue"
        private const val KEY_ENTRIES = "entries"
    }
}

package net.sentinelsafeguard.app.data

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import net.sentinelsafeguard.app.util.VersionCompare

/**
 * In-app update check (Desktop 1.1.0, the owner's update
 * standard: check + recommend + update button) against the
 * site's versions feed — the feed the site generates from the
 * hosted shelf bytes on every release
 * (https://sentinelsafeguard.net/api/versions.json, schema 1),
 * the same feed the Mail app checks.
 *
 * The feed's contract, read from the live feed and the site's
 * own shape: `apps` is keyed by product slug; each entry carries
 * name, versionName, file / download URL, size, sha256, notes,
 * date, plus a top-level productsPage URL, which is the download
 * hand-off — the app never downloads or installs anything
 * itself, it hands the user to the page.
 *
 * The DESKTOP entry rides under the slug "command-desktop".
 * Today the feed carries Android editions only (verified
 * against the live feed 2026-12-02: ogre, command, mail,
 * academy, offleash, aegis, hermes), so until the desktop row
 * is published with a release, the check honestly reports
 * NO SIGNAL and offers the products page — it never pretends
 * the Android "command" version number says anything about
 * this desktop build (the Mail desktop checker's doctrine,
 * carried over). When the entry exists, desktop versions are
 * compared by NAME through the shared VersionCompare — the
 * desktop line has no feed versionCode, and name comparison
 * is the honest comparison for it.
 *
 * The fetch is plain HTTPS with the platform's default TLS
 * (public data, no credentials). Parsing and evaluation are
 * pure and unit-tested; the network half is a thin shell that
 * fails quiet — a failed check never nags and never blocks.
 */
object DesktopUpdateCheck {

    const val FEED_URL = "https://sentinelsafeguard.net/api/versions.json"
    const val PRODUCT_SLUG = "command-desktop"
    const val PRODUCTS_PAGE_URL = "https://sentinelsafeguard.net/products"

    data class FeedEntry(
        val versionName: String?,
        val notes: String?,
        val date: String?,
        val downloadUrl: String?,
        val productsPage: String?,
    )

    sealed interface Result {
        /** The feed carries a strictly newer desktop build.
         *  [downloadUrl] is the hand-off target when the entry
         *  names one, else the products page. */
        data class Available(
            val versionName: String?,
            val notes: String?,
            val downloadUrl: String?,
        ) : Result

        /** The feed's desktop build is this build (or older). */
        data object Current : Result

        /** The feed has no desktop entry yet — no honest signal
         *  about this edition; offer the products page. */
        data object NoSignal : Result

        /** The check itself failed (network, malformed feed). */
        data class Failed(val reason: String) : Result
    }

    /** The Command Desktop entry out of a feed document, or
     *  null when the document is not the feed / carries no
     *  desktop entry. Pure, and total: any malformed shape is
     *  "no entry", never an exception. */
    fun parseFeed(jsonText: String): FeedEntry? = runCatching {
        val root = Json.parseToJsonElement(jsonText).jsonObject
        val apps = root["apps"] as? JsonObject ?: return null
        val entry = apps[PRODUCT_SLUG] as? JsonObject ?: return null
        FeedEntry(
            versionName = entry["versionName"]?.jsonPrimitive?.content,
            notes = entry["notes"]?.jsonPrimitive?.content,
            date = entry["date"]?.jsonPrimitive?.content,
            downloadUrl = (entry["downloadUrl"] ?: entry["apkUrl"] ?: entry["url"])
                ?.jsonPrimitive?.content,
            productsPage = root["productsPage"]?.jsonPrimitive?.content,
        )
    }.getOrNull()

    /** Feed entry + this build's version name → verdict. Pure. */
    fun evaluate(entry: FeedEntry?, myVersionName: String): Result {
        if (entry == null) return Result.NoSignal
        val feedName = entry.versionName?.takeIf { it.isNotBlank() }
            ?: return Result.NoSignal
        return if (VersionCompare.isNewer(feedName, myVersionName)) {
            Result.Available(
                versionName = feedName,
                notes = entry.notes,
                downloadUrl = entry.downloadUrl ?: entry.productsPage,
            )
        } else {
            Result.Current
        }
    }

    /** Fetch + evaluate. Blocking; call off the main thread. */
    fun fetch(myVersionName: String): Result {
        val text = try {
            val conn = (URL(FEED_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/json")
            }
            conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } catch (e: Exception) {
            return Result.Failed(e.message ?: e.javaClass.simpleName)
        }
        return evaluate(parseFeed(text), myVersionName)
    }
}

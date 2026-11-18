package net.sentinelsafeguard.app.data

import java.util.Locale

/**
 * PRODUCTS-179: the public download catalog — the app builds
 * published on https://sentinelsafeguard.net/products (the
 * Downloads cards), baked into the app in this ONE structured
 * file so a future release wave edits exactly one place.
 *
 * Facts discipline: every entry states the version, exact byte
 * size, and full SHA-256 of the build the public URL serves.
 * Non-Ogre entries were taken from the live /products page at
 * build time and verified against the shelf (page prefix +
 * live Content-Length + the archived artifact's full hash all
 * agree). The Ogre entries carry the 2026-11-17 release wave,
 * conformed to the Product Repos lane's verified table with
 * the live page agreeing on every row — see the note on the
 * Ogre entry, including the resolved Windows .exe build.
 *
 * The 28-project Developer catalog is deliberately NOT here:
 * it is badge-gated on the web and has no app twin by standing
 * ruling; this surface carries the public app downloads only.
 */
data class ProductBuild(
    /** "Android" / "Linux desktop" / "Windows desktop" — the
     *  page's platform words. */
    val platform: String,
    /** "APK" / ".deb package" / ".exe installer" — the page's
     *  format words. */
    val format: String,
    val version: String,
    val sizeBytes: Long,
    /** Full lowercase hex SHA-256 of the served file. */
    val sha256: String,
    /** Absolute public URL of the build (the page's link). */
    val url: String,
)

data class Product(
    /** Stable key ("ogre", "command", "mail", "academy",
     *  "offleash") — never rendered. */
    val id: String,
    /** The product name exactly as the page heads its card. */
    val name: String,
    /** The page's one-line description of the product. */
    val blurb: String,
    val builds: List<ProductBuild>,
)

object ProductsCatalog {

    const val PAGE_URL = "https://sentinelsafeguard.net/products"

    private const val DOWNLOADS = "https://sentinelsafeguard.net/static/downloads"

    val PRODUCTS: List<Product> = listOf(
        // OGRE WAVE — COMPLETE (2026-11-17), conformed to the
        // Product Repos lane's verified table; the live page
        // agrees on all three rows (header: "Current builds as
        // of November 17, 2026") and the shelf Content-Lengths
        // match the table byte-for-byte (209,949,834 /
        // 257,267,552 / 221,100,433). THE WINDOWS .EXE BLOCK
        // IS RESOLVED: the Desktop 1.1.0 .exe now exists. The
        // owner cancelled the Windows-host wait ("Find a
        // way"); the Product Repos lane built it via Wine +
        // Windows JDK 17 jpackage (the app-image verified
        // genuinely 1.1.0 — launcher version resources, the
        // 1.1.0 payload jar, the Favorites/import/default-
        // browser code, and a Windows PE32+/MZ tor.exe). WiX
        // cannot run under that Wine (no 32-bit loader), so
        // the verified image was wrapped with NSIS per the
        // lane's fallback plan. Live on /products (site
        // commit 2e55b74) and pull-verified byte-for-byte.
        // HONEST CAVEAT, carried with the row: the Windows
        // build's own window has not yet been seen open —
        // Wine cannot render it in that environment (Compose
        // font failure under Wine's DirectWrite); the
        // page-load proof stands on the same-source .deb. A
        // launch on the owner's TUF closes that last proof.
        // (Record: OGRE-1.3.0-RECORD.md §5.)
        // ANDROID ROW — 1.3.1 (2026-11-17, later wave): the
        // Tor bug hunt + persistent-tabs release the owner
        // ordered — tabs now persist across leave/close
        // (normal and Tor; private stays ephemeral by
        // design). Conformed to the lane's verified 1.3.1
        // table; the live page agrees. Same byte count as
        // 1.3.0 (209,949,834), different hash — verified,
        // not a copy error.
        Product(
            id = "ogre",
            name = "Ogre Browser",
            blurb = "A privacy-first browser: strict tracking protection, HTTPS-only browsing, bundled ad blocking, and Tor tabs that fail closed rather than leak.",
            builds = listOf(
                ProductBuild(
                    platform = "Android",
                    format = "APK",
                    version = "1.3.1",
                    sizeBytes = 209_949_834,
                    sha256 = "0c2a2f0fad9f9d123b0f0047705d5ee62998ed783220ad103e90b36b84b5c8d8",
                    url = "$DOWNLOADS/Ogre-Browser-1.3.1.apk",
                ),
                ProductBuild(
                    platform = "Linux desktop",
                    format = ".deb package",
                    version = "1.1.0",
                    sizeBytes = 257_267_552,
                    sha256 = "56c4d4e848a93c93066ff9a5da3c5d03d5a7271273014b2a6d1af0e488259fd9",
                    url = "$DOWNLOADS/Ogre-Browser-Desktop-1.1.0.deb",
                ),
                ProductBuild(
                    platform = "Windows desktop",
                    format = ".exe installer",
                    version = "1.1.0",
                    sizeBytes = 221_100_433,
                    sha256 = "9ba20caddff4d439bd03ca8c6958f242fa6712f41e2e68dc1fb1699182293c9d",
                    url = "$DOWNLOADS/Ogre-Browser-Desktop-1.1.0.exe",
                ),
            ),
        ),
        Product(
            id = "command",
            name = "Command App",
            blurb = "Sentinel Command in a native app — clients, tickets, scheduling, money, and the CToS OSINT suite, mirroring the Command console.",
            builds = listOf(
                ProductBuild(
                    platform = "Android",
                    format = "APK",
                    version = "1.7.11",
                    sizeBytes = 4_538_257,
                    sha256 = "be8db1c1c849085267d5c7444fc54bce79838d7b13d2787b80fd0c439e00b3b6",
                    url = "$DOWNLOADS/Command-App-1.7.11.apk",
                ),
                ProductBuild(
                    platform = "Linux desktop",
                    format = ".deb package",
                    version = "1.0.1",
                    sizeBytes = 91_629_388,
                    sha256 = "2356193d64c79dd3e9687978413db3c1cfbb64d94f57c362c36775b32e742567",
                    url = "$DOWNLOADS/Command-App-Desktop-1.0.1.deb",
                ),
                ProductBuild(
                    platform = "Windows desktop",
                    format = ".exe installer",
                    version = "1.0.1",
                    sizeBytes = 48_593_920,
                    sha256 = "00824123792ecc41aabd3f67e710892eefc26ab5762ee150b150970ca6a7bfd9",
                    url = "$DOWNLOADS/Command-App-Desktop-1.0.1.exe",
                ),
            ),
        ),
        Product(
            id = "mail",
            name = "Sentinel Mail App",
            blurb = "Sentinel Mail, focused: a single-account client for reading and sending your Sentinel mailbox — one account, done well.",
            builds = listOf(
                ProductBuild(
                    platform = "Android",
                    format = "APK",
                    version = "1.2.2",
                    sizeBytes = 2_727_718,
                    sha256 = "fbbb6afb932503026f27f04a1f2e03d7946ea377f709ec83125305765e90d8be",
                    url = "$DOWNLOADS/Sentinel-Mail-App-1.2.2.apk",
                ),
                ProductBuild(
                    platform = "Linux desktop",
                    format = ".deb package",
                    version = "1.0.2",
                    sizeBytes = 43_093_288,
                    sha256 = "b17a0225220e7cc41f5d429e8d61126b36fd56f1e4b5a3591e4dbd0aa5c9dabe",
                    url = "$DOWNLOADS/Sentinel-Mail-Desktop-1.0.2.deb",
                ),
                ProductBuild(
                    platform = "Windows desktop",
                    format = ".exe installer",
                    version = "1.0.2",
                    sizeBytes = 51_047_936,
                    sha256 = "c718445ba5c4174921b913bd3932da9e9a71fce89ecbecd263602ac47fa71674",
                    url = "$DOWNLOADS/Sentinel-Mail-Desktop-1.0.2.exe",
                ),
            ),
        ),
        Product(
            id = "academy",
            name = "Sentinel Academy App",
            blurb = "Sentinel Academy in an app — the course catalog, lessons in order, and an honest certificate when you finish.",
            builds = listOf(
                ProductBuild(
                    platform = "Android",
                    format = "APK",
                    version = "1.1.3",
                    sizeBytes = 1_723_616,
                    sha256 = "a5b3d3732840734b285828bb59c79fe9509aa5ba077b62b9f03faff4d9176c45",
                    url = "$DOWNLOADS/Sentinel-Academy-App-1.1.3.apk",
                ),
                ProductBuild(
                    platform = "Linux desktop",
                    format = ".deb package",
                    version = "1.0.3",
                    sizeBytes = 89_186_212,
                    sha256 = "fb8e893f71c61f791cb02359da0f0f17ca20bb3a52b104bf40fd67720426af20",
                    url = "$DOWNLOADS/Sentinel-Academy-Desktop-1.0.3.deb",
                ),
                ProductBuild(
                    platform = "Windows desktop",
                    format = ".exe installer",
                    version = "1.0.3",
                    sizeBytes = 48_003_584,
                    sha256 = "ae92690bcbe18420a9bb1f4bacc3311d9ba662b77f83b9e96baf888562f17545",
                    url = "$DOWNLOADS/Sentinel-Academy-Desktop-1.0.3.exe",
                ),
            ),
        ),
        Product(
            id = "offleash",
            name = "OffLeash",
            blurb = "A music player for Android — music with the leash off.",
            builds = listOf(
                ProductBuild(
                    platform = "Android",
                    format = "APK",
                    version = "0.10.1",
                    sizeBytes = 20_977_565,
                    sha256 = "4383825e4ecdc982d48970d3042aacca83ba40ccbb14c65de2eab96db571c1c2",
                    url = "$DOWNLOADS/OffLeash-0.10.1.apk",
                ),
            ),
        ),
    )

    /** Every (product, build) pair, in catalog order. */
    fun allBuilds(): List<Pair<Product, ProductBuild>> =
        PRODUCTS.flatMap { product -> product.builds.map { product to it } }

    /** The page's size presentation: decimal megabytes, one
     *  decimal ("209.9 MB", "4.5 MB", "21.0 MB"). */
    fun formatSize(sizeBytes: Long): String =
        String.format(Locale.US, "%.1f MB", sizeBytes / 1_000_000.0)

    /** The page's hash presentation: the first 16 hex chars
     *  and an ellipsis. The data file always carries the full
     *  hash; only the display is shortened. */
    fun shortSha(sha256: String): String = sha256.take(16) + "…"

    /**
     * A catalog URL may reach the intent resolver only when it
     * is an absolute https URL on the estate's own host — the
     * AUDIT-171 M-05 discipline, tightened to the one host this
     * catalog may ever point at. The catalog is baked in, never
     * server-supplied, but the gate is pinned by test so a bad
     * future edit fails the suite instead of shipping.
     */
    fun openableUrl(raw: String?): String? {
        val u = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
        if (!u.startsWith("https://")) return null
        val host = u.removePrefix("https://")
            .substringBefore('/').substringBefore('?').substringBefore('#')
        if (host != "sentinelsafeguard.net") return null
        return u
    }
}

package net.sentinelsafeguard.app

import net.sentinelsafeguard.app.data.ProductsCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PRODUCTS-179: the baked-in public download catalog
 * (data/ProductsCatalog.kt) is pinned like a contract — a
 * future release wave edits that one file, and these tests
 * are what keep an edit honest: every entry complete, every
 * hash a full SHA-256, every URL a well-formed estate
 * downloads URL that the external-open gate accepts, and the
 * Ogre release wave present at its new versions.
 */
class ProductsCatalogTest {

    @Test
    fun catalogShapeIsThePagesDownloadsCards() {
        // The five Downloads cards of /products, in page order.
        assertEquals(
            listOf("ogre", "command", "mail", "academy", "offleash"),
            ProductsCatalog.PRODUCTS.map { it.id },
        )
        assertEquals(
            listOf(
                "Ogre Browser", "Command App", "Sentinel Mail App",
                "Sentinel Academy App", "OffLeash",
            ),
            ProductsCatalog.PRODUCTS.map { it.name },
        )
        ProductsCatalog.PRODUCTS.forEach { product ->
            assertTrue("${product.id} blurb", product.blurb.isNotBlank())
            assertTrue("${product.id} builds", product.builds.isNotEmpty())
        }
    }

    @Test
    fun everyBuildCarriesCompleteFacts() {
        val shaShape = Regex("^[0-9a-f]{64}$")
        ProductsCatalog.allBuilds().forEach { (product, build) ->
            val where = "${product.id}/${build.platform}"
            assertTrue("$where version", build.version.isNotBlank())
            assertTrue("$where size", build.sizeBytes > 0)
            assertTrue("$where sha shape", shaShape.matches(build.sha256))
            assertTrue(
                "$where url",
                build.url.startsWith(
                    "https://sentinelsafeguard.net/static/downloads/",
                ),
            )
            // The URL's file name carries the build's version —
            // a version edited without its URL (or the reverse)
            // fails here, not on a user's phone.
            val fileName = build.url.substringAfterLast('/')
            assertTrue("$where file name", fileName.contains(build.version))
            // Every catalog URL passes the external-open gate.
            assertEquals("$where gate", build.url, ProductsCatalog.openableUrl(build.url))
        }
    }

    @Test
    fun ogreEntriesConformToTheVerifiedTable() {
        // The 2026-11-17 release wave, pinned to the Product
        // Repos lane's verified table (the live page agrees on
        // every row). THE WINDOWS ROW IS 1.1.0 — the block
        // that held it at 1.0.2 through 1.7.9/1.7.10 is
        // RESOLVED: the owner cancelled the Windows-host wait
        // and the lane built the .exe via Wine + Windows
        // JDK 17 jpackage, NSIS-wrapped (WiX cannot run under
        // that Wine); it is live on /products and
        // pull-verified byte-for-byte. The honest caveat
        // rides with the row in ProductsCatalog.kt (the
        // Windows build's own window not yet seen open;
        // proof stands on the same-source .deb).
        // THE ANDROID ROW IS 1.3.7 (2026-11-18 wave) —
        // the TOR-SPACE CHROME fix, superseding 1.3.6
        // the same day: Tor space's toolbar was a
        // separate hand-maintained copy (TorAddressBar)
        // whose menu carried only 3 of the 10 spec
        // entries, with no route at all to History,
        // Downloads, or Clear browsing data; the copy
        // is deleted and both spaces now render one
        // shared SentinelChromeBar driven by the
        // pinned model, so the spaces cannot diverge
        // again (8 new TorChromeTest pins on the Ogre
        // side; Ogre suite 231/231). Conformed to the
        // Product Repos lane's verified 1.3.7 table;
        // the byte count is UNCHANGED from 1.3.6
        // (209,986,698), the hash is the
        // discriminator.
        // (The chain it supersedes: 1.3.6 was the
        // owner's ICON COLOR build — the 3-dot menu
        // button emerald green, the shield an emerald
        // OUTLINE at rest and SOLID emerald when
        // active (bound to the existing blocked-count
        // condition; #00E676 lineage), PLUS the
        // Recommendation tab inside Favorites carrying
        // eight bundled, non-editable Sentinel links
        // (main site, /products, /trust, Command,
        // Academy, demo, Yelp, Sentinel Mail at
        // https://mail.sentinelsafeguard.net); both
        // spaces, chrome only, Tor logic untouched;
        // 1.3.5 was the
        // owner's TOOLBAR build — a dedicated
        // Favorites star button beside the shield and
        // a 3-dot menu holding Favorites, Settings,
        // and About, in both normal and Tor spaces;
        // 1.3.4 was Tor incident ROUND 3 — the owner's
        // 1.3.3 retest ran the full recovery ladder and
        // BOTH engine processes died at the identical
        // point (LIBS_READY → EXITED ~50ms later) with
        // no profile directory present, exonerating the
        // profile, so its ladder embeds a startup-
        // configuration VARIANT MATRIX (V1 profile
        // directory created before engine start; V2
        // no -profile argument; V3 V1 + minimal
        // settings), one variant per :tor process
        // across the automatic recycles (cap 3), the
        // winner self-persisting app-version-gated,
        // evidence appended per attempt — and the
        // incident CLOSED on that build: the owner
        // confirmed Tor Connected on his phone
        // 2026-11-18 ~10:10 CT, the Tor Project
        // checker confirming ~10:12 CT, the first
        // confirmed on-device Tor connection in the
        // browser's history; 1.3.3 was ROUND 2 — the
        // recovery ladder for the one-shot GeckoThread
        // EXITED at 0ms; 1.3.2 was the Tor prefs-batch
        // incident fix — the batch dispatched before
        // the engine thread reached RUNNING and
        // silently parked; and the 1.3.1 row before
        // that was the Tor bug hunt + persistent-tabs
        // release.)
        // THE DESKTOP ROWS ARE 1.5.0 (2026-11-19 wave) —
        // PARITY RELEASE D, "Blocking depth II": cosmetic
        // filtering — 47,201 compiled rules (generic +
        // host-scoped hides, style rules, procedural
        // chains) applied in-page including to dynamically
        // inserted content, gated per-site by Shields;
        // cosmetic hides counted as their own labeled
        // Shields-panel row ("Page elements hidden
        // (cosmetic)"), never inside the blocked count;
        // desktop suite 246/246 (17 new
        // CosmeticFiltering150 pins) and the real-page
        // proof was an A/B against 1.4.0 on the packaged
        // .deb (a list-target element visible under 1.4.0
        // — display=flex, height 250 — rendered hidden
        // under 1.5.0 — display=none, height 0; a
        // dynamically inserted element hidden too; a
        // control element untouched), conformed to the
        // lane's verified 1.5.0 table. Shipped source
        // e7154af: the implementation commit (1fa45b8)
        // bumped the project version but left
        // packageVersion at "1.4.0"; the packaging gate
        // caught it, the mis-stamped first package build
        // was discarded unshipped, and a one-line fix is
        // the shipped tree. With D the Desktop Parity
        // Program (A–D) is COMPLETE — the About delta
        // list holds only the named remainder: NF-2
        // find-in-page match count (the program's one
        // true engine-block), the NF-1 residuals
        // (scriptlets, dynamic filtering, redirect/csp
        // options, deep procedural chains — counted and
        // named, never faked), the Tor fingerprint line
        // shared with Android, no background-media
        // service, and the credential-storage honesty
        // note.
        // (The chain it supersedes: 1.4.0 was PARITY
        // RELEASE C, "Blocking depth I" — NF-1
        // decomposition step one: 134,170 scoped network
        // rules compiled from the bundled uBO 1.76.0
        // lists (path/type/party/domain/method scoping,
        // exceptions at the same granularity,
        // important-precedence; the 99,790-host list
        // kept as fast path with scoped exceptions
        // honored over it), query-parameter stripping
        // (click-id set + utm_ family + 232 removeparam
        // directives), Sec-GPC on every request,
        // fingerprinting and cryptomining shield
        // categories; desktop suite 229/229 and the
        // real-page proof discriminative; 1.3.0 was
        // PARITY RELEASE B, "Session & Home parity" — audit
        // item 5 tab persistence (NORMAL+TOR tabs
        // persist and restore; PRIVATE proven never to
        // reach the session file at byte level;
        // clear-on-exit governance wired), item 4 Home
        // favorites section (the favorites bar
        // deliberately kept — removing a working
        // surface would break the owner's standard),
        // item 8 tile-form quick actions on both homes
        // (the Tor home excludes History — Tor writes
        // none), item 10 dismissible Home
        // default-browser banner, and the Tor
        // bootstrap deadline aligned 120 s → 90 s;
        // desktop suite 209/209 and the real-page
        // proof passed including a kill-and-relaunch
        // session restore (the proof also caught a
        // dark-on-dark banner defect pre-ship, fixed
        // inside the release); 1.2.0 was PARITY
        // RELEASE A, "Chrome parity" — Slice 0 re-sync
        // to the Android 1.3.6 source line (bab2aae) and
        // audit items 1–3 (navigation star in both
        // windows, menu in the phone's order, emerald
        // shield face from the shared ChromeLogic,
        // two-tab Favorites with the Recommendation
        // links); 1.1.2 was ICON
        // UNIFICATION — the desktop/Windows icon became
        // the phone icon exactly (the .deb's installed
        // icon pixel-diff 0.0; the .exe's icon frame
        // byte-identical to ogre-icon-256.png); 1.1.1 was
        // the desktop Tor fix release the owner approved
        // (D-01 .onion gate in the single load funnel,
        // D-02 WebRTC guard fail-closed for Tor space,
        // D-03 real SOCKS probe, D-04 session wipe, D-05
        // stop/start generation guard).) The window-proof
        // caveat carries unchanged: the Windows build's
        // own window has never been seen open.
        val ogre = ProductsCatalog.PRODUCTS.first { it.id == "ogre" }
        assertEquals(3, ogre.builds.size)
        val byPlatform = ogre.builds.associateBy { it.platform }

        val android = byPlatform["Android"]
        assertNotNull(android)
        assertEquals("1.3.7", android!!.version)
        assertEquals(209_986_698L, android.sizeBytes)
        assertEquals(
            "a793cbe84b34e5cf270d07f59e83cf02047162cd89dfd17b2414cf1479128bf5",
            android.sha256,
        )
        assertEquals(
            "https://sentinelsafeguard.net/static/downloads/Ogre-Browser-1.3.7.apk",
            android.url,
        )

        val linux = byPlatform["Linux desktop"]
        assertNotNull(linux)
        assertEquals("1.5.0", linux!!.version)
        assertEquals(260_552_272L, linux.sizeBytes)
        assertEquals(
            "10bd8d784f0b9e07ba93c4455a2c3ac709b78c524d148a0cf239d2055ccb70dc",
            linux.sha256,
        )
        assertEquals(
            "https://sentinelsafeguard.net/static/downloads/Ogre-Browser-Desktop-1.5.0.deb",
            linux.url,
        )

        val windows = byPlatform["Windows desktop"]
        assertNotNull(windows)
        assertEquals("1.5.0", windows!!.version)
        assertEquals(214_315_872L, windows.sizeBytes)
        assertEquals(
            "ef6caa1e7993751f4ee2d6f9ae9e0e635b15f540646bbe03d4daf214e9f033db",
            windows.sha256,
        )
        assertEquals(
            "https://sentinelsafeguard.net/static/downloads/Ogre-Browser-Desktop-1.5.0.exe",
            windows.url,
        )
    }

    @Test
    fun urlGateRefusesEverythingButEstateHttps() {
        assertEquals(
            ProductsCatalog.PAGE_URL,
            ProductsCatalog.openableUrl(ProductsCatalog.PAGE_URL),
        )
        assertNull(ProductsCatalog.openableUrl(null))
        assertNull(ProductsCatalog.openableUrl(""))
        assertNull(ProductsCatalog.openableUrl("   "))
        // Plain http never opens.
        assertNull(
            ProductsCatalog.openableUrl(
                "http://sentinelsafeguard.net/static/downloads/Command-App-1.7.8.apk",
            ),
        )
        // Another host never opens, even over https.
        assertNull(
            ProductsCatalog.openableUrl(
                "https://example.com/static/downloads/Command-App-1.7.8.apk",
            ),
        )
        // A look-alike host never opens.
        assertNull(
            ProductsCatalog.openableUrl(
                "https://sentinelsafeguard.net.evil.example/products",
            ),
        )
        // Non-web schemes never open.
        assertNull(ProductsCatalog.openableUrl("intent://scan/#Intent;scheme=zxing;end"))
        assertNull(ProductsCatalog.openableUrl("file:///sdcard/Download/x.apk"))
    }

    @Test
    fun displayFormsMatchThePage() {
        // The page's size presentation (decimal MB, one decimal).
        assertEquals("210.0 MB", ProductsCatalog.formatSize(209_986_698))
        assertEquals("260.6 MB", ProductsCatalog.formatSize(260_552_272))
        assertEquals("214.3 MB", ProductsCatalog.formatSize(214_315_872))
        assertEquals("4.5 MB", ProductsCatalog.formatSize(4_538_257))
        assertEquals("21.0 MB", ProductsCatalog.formatSize(20_977_565))
        assertEquals("48.0 MB", ProductsCatalog.formatSize(48_003_584))
        // The page's hash presentation: 16 hex chars + ellipsis;
        // the full hash stays in the data (pinned above).
        val sha = ProductsCatalog.PRODUCTS.first { it.id == "command" }
            .builds.first().sha256
        assertEquals(sha.take(16) + "…", ProductsCatalog.shortSha(sha))
        assertEquals(17, ProductsCatalog.shortSha(sha).length)
    }
}

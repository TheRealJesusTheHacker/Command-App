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
        // ANDROID ROW — 1.3.2 (2026-11-18 wave): the fix
        // for the on-device Tor failure the owner hit that
        // morning ("Tor failed — prefs batch did not
        // answer within 15s"). Root cause proven from the
        // shipped GeckoView 160 bytecode: the Tor prefs
        // batch was dispatched before the engine thread
        // reached RUNNING and the event dispatcher
        // silently parked it; the fix waits for exact
        // RUNNING before any dispatch, retries the batch
        // bounded on timeout, and puts sub-stage timing
        // on the failure card. Long-standing (present
        // since 1.2.2), NOT a 1.3.1 regression. Conformed
        // to the lane's verified 1.3.2 table; the live
        // page agrees and the shelf Content-Length
        // matches byte-for-byte (209,966,218); the file
        // was pull-verified from the public URL. THE
        // INCIDENT STAYS OPEN until the owner confirms
        // Tor connects on his phone. (Record:
        // OGRE-1.3.2-RECORD.md.)
        // ANDROID ROW — 1.3.3 (2026-11-18, same day —
        // SUPERSEDES the 1.3.2 row above; shipped while
        // this catalog wave was in flight): Tor incident
        // ROUND 2. The owner's 1.3.2 retest failed one
        // layer deeper — the :tor engine was EXITED at
        // 0ms. Bytecode verdict: GeckoThread launch is
        // one-shot — once EXITED the engine can never
        // restart in-process, and nothing recycled the
        // :tor process, so every re-entry retried
        // against a dead engine; prime suspect for the
        // first exit is the persisted Tor profile
        // (locks/corruption from processes killed
        // mid-startup since 1.2.x). 1.3.3 adds the
        // recovery ladder: terminal-state check before
        // any create, Tor profile wipe, a single
        // automatic :tor process recycle per open
        // (max 1, no loop) with Tor space re-entering
        // itself, and full trajectory/forensics
        // evidence on the failure card. Ogre tests
        // 180/180. Conformed to the lane's verified
        // 1.3.3 table; the live page agrees and the
        // shelf Content-Length matches (209,966,218 —
        // the byte count coincides with 1.3.2's; the
        // hash is the discriminator). THE INCIDENT
        // REMAINS OPEN until the owner confirms
        // Connected on his phone. (Record:
        // OGRE-1.3.3-RECORD.md.)
        // ANDROID ROW — 1.3.4 (2026-11-18, same day —
        // SUPERSEDES the 1.3.3 row above): Tor incident
        // ROUND 3. The owner's 1.3.3 retest ran the full
        // recovery ladder and BOTH engine processes died
        // at the identical point — LIBS_READY → EXITED
        // ~50ms later — with the forensics showing NO
        // profile directory present in either run, so
        // the profile theory is exonerated; the death is
        // deterministic in native startup right after
        // library load. Round 3 stops guessing single
        // configurations: the ladder now embeds a
        // startup-configuration VARIANT MATRIX — V1 the
        // profile directory created before engine start,
        // V2 no -profile argument, V3 V1 + minimal
        // settings — one variant per :tor process across
        // the automatic recycles (cap 3), the winning
        // variant self-persists (app-version-gated),
        // and evidence appends per attempt. Ogre suite
        // 207/207. Conformed to the lane's verified
        // 1.3.4 table; the live page agrees and the
        // shelf Content-Length matches (209,966,218 —
        // the byte count coincides with 1.3.2/1.3.3's;
        // the hash is the discriminator). (Record:
        // OGRE-1.3.4-RECORD.md.)
        // CLOSURE — corrected in the 1.7.16 wave (as
        // shipped in 1.7.15 this block still read
        // "THE INCIDENT REMAINS OPEN until the owner
        // confirms Connected on his phone"): the
        // owner CONFIRMED Tor Connected on his phone
        // 2026-11-18 ~10:10 CT (screenshot, "Tor
        // connected" header), with the Tor Project
        // checker confirming at ~10:12 CT
        // ("Congratulations. This browser is
        // configured to use Tor") — the FIRST
        // confirmed on-device Tor connection in the
        // browser's history. The round-3 variant
        // matrix found the working startup
        // configuration, which self-persists. THE
        // INCIDENT IS CLOSED.
        // ANDROID ROW — 1.3.5 (2026-11-18, same day —
        // SUPERSEDES the 1.3.4 row above): the owner's
        // TOOLBAR build — a dedicated Favorites star
        // button beside the shield and a 3-dot menu
        // holding Favorites, Settings, and About, in
        // both normal and Tor spaces (in Tor space
        // Favorites opens a read-only in-space list;
        // Settings/About return to the main window).
        // Chrome only — Tor logic untouched, and Tor
        // stays CLOSED on the 1.3.4 proof (closure
        // note above); by the 1.3.4 design the
        // persisted winning variant resets on the
        // version step, so the first Tor open after
        // updating re-walks the search and re-persists
        // the winner under 1.3.5 — restarts on that
        // first open are variants advancing, not
        // crashes. Ogre suite 214/214. Conformed to
        // the Live lane's verified 1.3.5 table; the
        // live page agrees and the shelf
        // Content-Length matches (209,966,218 — the
        // byte count coincides with 1.3.2/1.3.3/
        // 1.3.4's; the hash is the discriminator);
        // the file was pull-verified from the public
        // URL. (Record: OGRE-1.3.5-RECORD.md.)
        // ANDROID ROW — 1.3.6 (2026-11-18, same day —
        // SUPERSEDES the 1.3.5 row above): the owner's
        // ICON COLOR build — the 3-dot menu button is
        // emerald green; the shield is an emerald
        // OUTLINE at rest and SOLID emerald when
        // active (the active state bound to the
        // existing blocked-count condition that
        // already drives the shield's protection
        // indication; #00E676 lineage) — PLUS the
        // Recommendation tab inside Favorites
        // (Recomendaciones in Spanish) carrying
        // eight bundled, non-editable Sentinel links
        // shipped with the app: the main site,
        // /products, /trust, Command, Academy, the
        // demo, the Yelp listing, and Sentinel Mail
        // at https://mail.sentinelsafeguard.net (the
        // Command and Mail entries carry the owner's
        // rulings of 2026-11-18 — both are login-
        // gated, so the links expose nothing). Both
        // spaces (normal + Tor), a recommended link
        // opening under the space's rules; chrome
        // only — Tor logic untouched, and Tor stays
        // CLOSED on the 1.3.4 proof (closure note
        // above); the 1.3.5 toolbar layout is
        // owner-confirmed and unchanged. Ogre suite
        // 223/223. Conformed to the Product Repos
        // lane's verified 1.3.6 table; the live page
        // agrees and the shelf Content-Length matches
        // (209,986,698 — a NEW byte count, breaking
        // the 1.3.2–1.3.5 coincidence; the hash is
        // the discriminator as always); the file was
        // pull-verified from the public URL. (Spec:
        // OGRE-1.3.6-SPEC.md; record:
        // OGRE-1.3.6-RECORD.md.)
        // ANDROID ROW — 1.3.7 (2026-11-18, same day —
        // SUPERSEDES the 1.3.6 row above): the TOR-SPACE
        // CHROME fix. The owner reported Tor space
        // showed a stripped UI — URL bar and a new-tab
        // button only: no shield, no star, no menu, no
        // Settings. Root cause: Tor space's toolbar was
        // a separate hand-maintained copy (TorAddressBar)
        // whose menu carried only 3 of the 10 spec
        // entries, with no route at all to History,
        // Downloads, or Clear browsing data. The fix is
        // STRUCTURAL: the copy is deleted — both spaces
        // now render one shared SentinelChromeBar driven
        // by the pinned model, so the spaces cannot
        // diverge again. 8 new TorChromeTest pins lock
        // the ten menu entries, menu identity across
        // spaces, and button composition in both spaces.
        // Ogre suite 231/231. Conformed to the Product
        // Repos lane's verified 1.3.7 table; the live
        // page agrees and the shelf Content-Length
        // matches (209,986,698 — the byte count
        // coincides with 1.3.6's; the hash is the
        // discriminator); the file was pull-verified
        // from the public URL. The Ogre-Browser catalog
        // pair was rebuilt in the same ship under the
        // currency rule (combined HEAD bca01cd). Tor
        // connectivity itself was never in question —
        // the incident stays CLOSED on the 1.3.4 proof.
        // (Site commit 377b9cc.)
        // DESKTOP ROWS — 1.1.1 (2026-11-18 wave): the
        // desktop Tor fix release the owner approved —
        // D-01 .onion gate in the single load funnel
        // (proven live on the packaged .deb: an onion
        // address in a normal tab routes to Tor space,
        // never loads direct), D-02 WebRTC guard
        // fail-closed for Tor space (applied only on
        // set + read-back of the guard; failure closes
        // the session), D-03 real SOCKS probe before
        // engine start, D-04 session-dir wipe on exit,
        // D-05 stop/start generation guard. Desktop
        // suite 122/122. Conformed to the lane's
        // verified 1.1.1 table; the live page agrees
        // (header: "Current builds as of November 18,
        // 2026") and the shelf Content-Lengths match
        // byte-for-byte (257,272,156 / 230,397,262);
        // both files pull-verified from the public
        // URLs. The window-proof caveat above CARRIES
        // UNCHANGED for the 1.1.1 Windows build: its
        // own window has not yet been seen open — Wine
        // cannot render it in that environment; the
        // page-load proof stands on the same-source
        // .deb; a launch on the owner's TUF closes
        // that proof. (Record: OGRE-DESKTOP-1.1.1-
        // RECORD.md.)
        // DESKTOP ROWS — 1.1.2 (2026-11-18 wave —
        // SUPERSEDES the 1.1.1 rows above): ICON
        // UNIFICATION — the desktop/Windows icon is
        // now the phone icon exactly (the .deb's
        // installed icon pixel-diff 0.0 against it;
        // the .exe's icon frame byte-identical to
        // ogre-icon-256.png). It carries the 1.1.1
        // Tor fixes (D-01–D-05) forward unchanged.
        // Conformed to the Product Repos lane's
        // verified 1.1.2 table; the live page agrees
        // and the shelf Content-Lengths match
        // byte-for-byte (257,823,652 / 230,717,932);
        // both files pull-verified from the public
        // URLs. The window-proof caveat CARRIES
        // UNCHANGED for the 1.1.2 Windows build: its
        // own window has never been seen open — Wine
        // cannot render it in that environment; the
        // page-load proof stands on the same-source
        // .deb; a launch on the owner's TUF closes
        // that proof.
        // DESKTOP ROWS — 1.2.0 (2026-11-18 wave —
        // SUPERSEDES the 1.1.2 rows above): PARITY
        // RELEASE A, "Chrome parity". Slice 0 re-syncs
        // the desktop's shared snapshot to the Android
        // 1.3.6 source line (bab2aae); audit items 1–3
        // closed: the navigation star stands in BOTH
        // windows (the old toggle star is gone), the
        // main menu follows the phone's order (the
        // desktop's Reopen/Zoom entries deliberately
        // kept), the Tor window gained the star and
        // the full menu — with an in-space read-only
        // Favorites surface loading through Tor and
        // Settings/About handed to the main window
        // over a sequenced surface channel; the
        // emerald shield face comes from the shared
        // ChromeLogic in both windows (emerald outline
        // at rest, solid emerald when blocking, bound
        // to the blocked-count condition); Favorites
        // carries two tabs, the second holding the
        // eight bundled Recommendation links (ES
        // "Recomendaciones"). Desktop suite 192/192
        // (9 new ChromeParity120Test pins render-
        // checking both windows). The REAL-PAGE PROOF
        // PASSED on the packaged .deb: Home rendered
        // with the emerald outline shield, the star,
        // and the 3-dot menu; a locally served page
        // loaded through the omnibox; the shield
        // flipped SOLID emerald with badge "1" — the
        // active-state binding working live.
        // Conformed to the Product Repos lane's
        // verified 1.2.0 table; the live page agrees
        // and the shelf Content-Lengths match
        // byte-for-byte (257,918,808 / 211,655,201);
        // both files pull-verified from the public
        // URLs. The window-proof caveat CARRIES
        // UNCHANGED for the 1.2.0 Windows build: its
        // own window has never been seen open — Wine
        // cannot render it in that environment; the
        // page-load proof stands on the same-source
        // .deb; a launch on the owner's TUF closes
        // that proof. (Site commit 73ce30c; record:
        // OGRE-DESKTOP-1.2.0-RECORD.md.)
        // DESKTOP ROWS — 1.3.0 (2026-11-18 wave —
        // SUPERSEDES the 1.2.0 rows above): PARITY
        // RELEASE B, "Session & Home parity". Audit
        // item 5 TAB PERSISTENCE: NORMAL+TOR tabs now
        // persist and restore across launches, PRIVATE
        // is proven never to reach the session file at
        // byte level, and clear-on-exit governance is
        // wired. Item 4 HOME FAVORITES section lands —
        // and the favorites bar is deliberately KEPT:
        // removing a working surface would break the
        // owner's standard. Item 8: TILE-FORM quick
        // actions on both homes (the Tor home's set
        // excludes History — Tor writes none). Item
        // 10: a DISMISSIBLE Home default-browser
        // banner. The Tor bootstrap deadline is aligned
        // to the phone's: 120 s → 90 s. Desktop suite
        // 209/209 (13 new SessionPersistence130Test
        // pins + 4 DefaultBrowserTest). The REAL-PAGE
        // PROOF PASSED including the hard form: a
        // seeded session restored, the app was KILLED
        // and relaunched, and the session restored
        // again and rendered — and the proof caught a
        // real defect pre-ship (the banner's text was
        // dark-on-dark), fixed inside the release and
        // re-proven. Conformed to the Product Repos
        // lane's verified 1.3.0 table; the live page
        // data agrees and the shelf Content-Lengths
        // match byte-for-byte (257,947,312 /
        // 211,693,544); both files pull-verified from
        // the public URLs. The window-proof caveat
        // CARRIES UNCHANGED for the 1.3.0 Windows
        // build: its own window has never been seen
        // open — Wine cannot render it in that
        // environment; the page-load proof stands on
        // the same-source .deb; a launch on the
        // owner's TUF closes that proof. (Site commit
        // 62e5148; record: OGRE-DESKTOP-1.3.0-
        // RECORD.md.)
        // DESKTOP ROWS — 1.4.0 (2026-11-19 wave —
        // SUPERSEDES the 1.3.0 rows above): PARITY
        // RELEASE C, "Blocking depth I" — NF-1
        // decomposition step one: 134,170 scoped
        // network rules compiled from the bundled
        // uBO 1.76.0 lists (path/type/party/domain/
        // method scoping, exceptions at the same
        // granularity, important-precedence; the
        // 99,790-host list kept as fast path with
        // scoped exceptions honored over it),
        // query-parameter stripping (the click-id
        // set + the utm_ family + 232 removeparam
        // directives), Sec-GPC sent on every
        // request, and the fingerprinting and
        // cryptomining shield categories. Desktop
        // suite 229/229. The REAL-PAGE PROOF was
        // DISCRIMINATIVE: the proof-server log shows
        // Sec-GPC sent where 1.3.0 sent none, and a
        // script covered only by path-scoped rules
        // was blocked while a control script loaded
        // — the shield solid at badge 2. Conformed
        // to the Product Repos lane's verified
        // 1.4.0 table; the live page data agrees
        // and the shelf Content-Lengths match
        // byte-for-byte (260,053,272 /
        // 213,834,065); both files pull-verified
        // from the public URLs. The window-proof
        // caveat CARRIES UNCHANGED for the 1.4.0
        // Windows build: its own window has never
        // been seen open — Wine cannot render it in
        // that environment; the page-load proof
        // stands on the same-source .deb; a launch
        // on the owner's TUF closes that proof.
        // (Site commit f1aac1d.)
        // DESKTOP ROWS — 1.5.0 (2026-11-19 wave —
        // SUPERSEDES the 1.4.0 rows above): PARITY
        // RELEASE D, "Blocking depth II" — cosmetic
        // filtering: 47,201 compiled rules (generic +
        // host-scoped hides, style rules, procedural
        // chains) applied in-page including to
        // dynamically inserted content, gated per-site
        // by Shields; cosmetic hides counted as their
        // own labeled Shields-panel row ("Page
        // elements hidden (cosmetic)"), never inside
        // the blocked count. Desktop suite 246/246
        // (17 new CosmeticFiltering150 pins). The
        // REAL-PAGE PROOF on the packaged .deb was
        // an A/B against 1.4.0: a list-target element
        // visible under 1.4.0 (display=flex, height
        // 250) rendered hidden under 1.5.0
        // (display=none, height 0); a dynamically
        // inserted element hidden too; a control
        // element untouched. Shipped source e7154af —
        // DISCLOSURE: the implementation commit
        // (1fa45b8) bumped the project version but
        // left packageVersion at "1.4.0"; the
        // packaging gate caught it, the mis-stamped
        // first package build was discarded
        // unshipped, and a one-line fix (e7154af) is
        // the shipped tree. With D the DESKTOP
        // PARITY PROGRAM (A–D) is COMPLETE: the
        // About delta list now holds only the named
        // remainder — NF-2 find-in-page match count
        // (the program's one true engine-block), the
        // NF-1 residuals (scriptlets, dynamic
        // filtering, redirect/csp options, deep
        // procedural chains — counted and named,
        // never faked), the Tor fingerprint line
        // shared with Android, no background-media
        // service, and the credential-storage
        // honesty note. Conformed to the Product
        // Repos lane's verified 1.5.0 table; the
        // live page data agrees and the shelf
        // Content-Lengths match byte-for-byte
        // (260,552,272 / 214,315,872). The
        // window-proof caveat CARRIES UNCHANGED for
        // the 1.5.0 Windows build: its own window
        // has never been seen open — Wine cannot
        // render it in that environment; the
        // page-load proof stands on the same-source
        // .deb; a launch on the owner's TUF closes
        // that proof. (Site commit 7a48547.)
        Product(
            id = "ogre",
            name = "Ogre Browser",
            blurb = "A privacy-first browser: strict tracking protection, HTTPS-only browsing, bundled ad blocking, and Tor tabs that fail closed rather than leak.",
            builds = listOf(
                ProductBuild(
                    platform = "Android",
                    format = "APK",
                    version = "1.3.7",
                    sizeBytes = 209_986_698,
                    sha256 = "a793cbe84b34e5cf270d07f59e83cf02047162cd89dfd17b2414cf1479128bf5",
                    url = "$DOWNLOADS/Ogre-Browser-1.3.7.apk",
                ),
                ProductBuild(
                    platform = "Linux desktop",
                    format = ".deb package",
                    version = "1.5.0",
                    sizeBytes = 260_552_272,
                    sha256 = "10bd8d784f0b9e07ba93c4455a2c3ac709b78c524d148a0cf239d2055ccb70dc",
                    url = "$DOWNLOADS/Ogre-Browser-Desktop-1.5.0.deb",
                ),
                ProductBuild(
                    platform = "Windows desktop",
                    format = ".exe installer",
                    version = "1.5.0",
                    sizeBytes = 214_315_872,
                    sha256 = "ef6caa1e7993751f4ee2d6f9ae9e0e635b15f540646bbe03d4daf214e9f033db",
                    url = "$DOWNLOADS/Ogre-Browser-Desktop-1.5.0.exe",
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
                    version = "1.7.24",
                    sizeBytes = 4_538_257,
                    sha256 = "f2ce777e7adbe23437d7b106d613c13063338bddf719ea725007ddc0033ad18f",
                    url = "$DOWNLOADS/Command-App-1.7.24.apk",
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

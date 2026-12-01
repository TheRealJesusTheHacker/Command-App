import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// ---------------------------------------------------------------------------
// Release signing — the owner's custodied key only, never the debug key
// (Sphinx pattern, secret names per the Command App repo's CI secrets).
//
// Signing material comes ONLY from the environment; nothing secret is
// stored in this repo:
//   SENTINEL_APP_KEYSTORE           path to the owner's PKCS12 keystore file
//   SENTINEL_APP_KEYSTORE_PASSWORD  keystore password
//   SENTINEL_APP_KEY_ALIAS          key alias inside the keystore
//   SENTINEL_APP_KEY_PASSWORD       key password
//
// All four set  -> release builds sign with the owner's key.
// Some set      -> configuration fails: a half-set signing setup is a
//                  mistake, not a mode. No fallback key exists.
// None set      -> release builds stay UNSIGNED (compile proof only);
//                  the signed* tasks below refuse to run.
// ---------------------------------------------------------------------------
val signingEnvNames = listOf(
    "SENTINEL_APP_KEYSTORE",
    "SENTINEL_APP_KEYSTORE_PASSWORD",
    "SENTINEL_APP_KEY_ALIAS",
    "SENTINEL_APP_KEY_PASSWORD",
)
val signingEnv = signingEnvNames.associateWith { System.getenv(it) }
val presentSigningEnv = signingEnv.filterValues { !it.isNullOrBlank() }
val releaseSigningReady = presentSigningEnv.size == signingEnvNames.size

if (presentSigningEnv.isNotEmpty() && !releaseSigningReady) {
    throw GradleException(
        "Command App release signing is only partly configured. Set all four of " +
            signingEnvNames.joinToString(", ") + " — or none of them. " +
            "A signed build needs the owner's custodied keystore; there is no fallback key."
    )
}

// Cloudflare Access service-auth values arrive with the Access layer.
// They are build-time values (env or -P properties), never committed,
// and they are NEVER written into the app in plaintext: the
// generateGateConfig task below seals them (AES-GCM) into a generated
// source file, and the app unseals them at runtime via GateCrypto.
// Empty values keep the app compiling and its non-network tests
// passing before the Access layer lands; the backend device token is
// the identity either way (spec §3.1) — these headers are a gate key.
val cfAccessClientId: String =
    providers.environmentVariable("SENTINEL_APP_CF_ACCESS_CLIENT_ID").orNull
        ?: providers.gradleProperty("cfAccessClientId").orNull ?: ""
val cfAccessClientSecret: String =
    providers.environmentVariable("SENTINEL_APP_CF_ACCESS_CLIENT_SECRET").orNull
        ?: providers.gradleProperty("cfAccessClientSecret").orNull ?: ""

// Where the sealed gate config source is generated (build dir —
// ephemeral, never committed; /app/build/ is git-ignored).
val gateConfigOutDir = layout.buildDirectory.dir("generated/source/gateconfig")

android {
    namespace = "net.sentinelsafeguard.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "net.sentinelsafeguard.commandapp"
        minSdk = 26
        targetSdk = 35
        // 1.4.0 RELEASE (Do All Program, 2026-11-07): the full
        // polish + features + security build over 1.3.0 — wider
        // M-08 morphs, inline validation, pull damping, sliding
        // chip indicator, swipe surfaces, notification-permission
        // explanation, draft preservation, offline sync queue,
        // selfhost push consumption, voice-note playback,
        // backup-bundle download, U-04 updater verification,
        // phone-automation surfaces, native Live Intel maps
        // (OSMDroid), and the alive/premium design elevation
        // (Skyler's mid-run correction: not flat — alive,
        // premium, professional, Sentinel). versionCode 104
        // steps over 1.3.0's 103 so it upgrades in place.
        // Hotfix 1.4.1 (owner report 2026-11-07): the permission
        // state model — a decided-denied POST_NOTIFICATIONS now
        // routes the explainer's button to Android's notification
        // settings instead of a prompt that never appears, and
        // the grant state is re-read on resume. versionCode 105
        // steps over 104 so it upgrades in place.
        // 1.5.0 (2026-11-07): the OSINT deck wires Command's nine
        // new live server legs — subdomain finder, DNS explorer,
        // IP intelligence (map plot when the payload carries
        // coordinates), site inspector, Wayback snapshot browser,
        // BTC/ETH wallet lookups, the two-corpus email breach
        // battery, server-side username variations and the new
        // dork template keys. versionCode 106 steps over 105 so
        // it upgrades in place.
        // Hotfix 1.5.1 (2026-11-08): the push-registration latch.
        // A registration made against the pre-activation server
        // latched registered=true forever, so the device never
        // re-registered once push actually activated. Now the
        // registration records its versionCode and a stale (or
        // unrecorded — every pre-1.5.1 install) registration
        // heals once per version, and sign-out resets the state.
        // versionCode 107 steps over 106 so it upgrades in place.
        // 1.5.2 (2026-11-08): two features from Sentinel Live's
        // Elevation Program relay bundle. F4: the app Settings
        // mirror the server-side push event preferences
        // (GET/POST /api/app/push/prefs — one store with the
        // web actions; the server's values are rendered, never
        // a local copy). F3: OSINT pivot actions in the deck —
        // server-offered chained runs from a completed result,
        // purpose carried by the server, lineage shown.
        // versionCode 108 steps over 107 so it upgrades in place.
        // 1.5.3 (2026-11-08, owner order — LOGO RULE): the launcher
        // icon is now Skyler's real Sentinel Safeguard logo (the
        // icon-sentinel-logo package, generated from
        // your_files/brand/sentinel-safeguard-logo.jpg), replacing
        // the drawn shield-and-checkmark vector foreground, which
        // is retired and pinned absent by LauncherIconTest. The
        // notification small icon likewise becomes a silhouette
        // mechanically derived from the real logo's triangle
        // emblem. versionCode 109 steps over 108 so it upgrades
        // in place.
        // 1.5.4 (2026-11-09): three pieces from Sentinel Live's
        // role-structure window. (A) Native website analytics:
        // a Dashboard card + full view over GET
        // /api/app/analytics — the web analyticssummary payload
        // byte-for-byte, admin:read-gated server-side; the app
        // renders only server values and hides the card whole
        // on the gate's 403. (B) structureRole ("employee" /
        // "client", additive on pub_user/pub_self) is parsed
        // and shown as a quiet chip in Settings; routing still
        // follows the server's role. (C) The retired-role
        // cleanup: production can no longer mint "Family" or
        // "Tourist" accounts, so the portal-by-Family branch,
        // the refused-by-Tourist shell, the directory's "Demo
        // access" section/filter and the role picker's retired
        // options are removed; unrecognized role strings land
        // in ONE defensive default (the portal shell — least
        // privilege), logged, never the Command shell.
        // versionCode 110 steps over 109 so it upgrades in place.
        // 1.5.5 (2026-11-09): client-portal parity for the
        // Combined window's two delivered sections + honest
        // auto-delivered brief labeling. (A) The getmyportal
        // payload's threatBriefs ({id, period, title, body,
        // deliveredAt}) and monthlyReports ({id, period, body,
        // deliveredAt}) sections render natively in the portal's
        // Your Documents view — read-only bodies, no download
        // control (the payload carries no document field), the
        // honest empty lines when nothing is delivered, absent
        // keys degrading to the same empty state as web's
        // `|| []` reads. (B) Staff brief rows: state "sent"
        // with sentBy carried as an explicit null (the engine
        // now delivers briefs to the portal at generation) is
        // labeled "Delivered automatically" — never blank,
        // never a fabricated sender; a real sentBy, a draft,
        // or a payload with no sentBy key gets no note.
        // versionCode 111 steps over 110 so it upgrades in place.
        // 1.6.0 (2026-11-09, owner order — THE RENAME): the app
        // is renamed completely, repo and all: Sentinel App ->
        // Command App. GitHub repo TheRealJesusTheHacker/Sentinel-App
        // -> TheRealJesusTheHacker/Command-App; applicationId
        // net.sentinelsafeguard.app -> net.sentinelsafeguard.commandapp
        // (same custody signer — this is a new package identity,
        // NOT an in-place upgrade: it installs fresh beside the old
        // app, and old-package data does not migrate); launcher
        // label + all app chrome now read "Command App"; the
        // hosted file pattern is Command-App-<version>.apk. The
        // Kotlin namespace/source package stays
        // net.sentinelsafeguard.app — internal organization only;
        // Android identity is the applicationId. Full mapping in
        // the PROGRAM-RECORD rename addendum. versionCode 112.
        // 1.6.1 (2026-11-09, Feature Wave mirror): the app
        // consumes the wave's new payload fields — the owner's
        // While You Slept dashboard card + briefing audio
        // (Items 7/22), the staff client-health score block
        // (Item 14), the stage-ordered photo timeline on ticket
        // profile + portal progress (Item 23), booking prep
        // lists (Item 26), and the two new Pipeline lead
        // sources (Item 13). Strictly additive: every surface
        // renders only when its payload carries the new field.
        // Full detail in the PROGRAM-RECORD 1.6.1 addendum.
        // versionCode 113 steps over 112 so it upgrades in place.
        // 1.6.2 (2026-11-09): the briefing-audio read moves to
        // the canonical app route (GET /api/app/wysaudio) now
        // that the server ships the wrap; the /actions device
        // arm 1.6.1 rode stays live server-side, uncalled by
        // the app. The audio contract fixtures flip to the
        // live shapes (owner available / unavailable, the
        // wrap's 403 and 401 bodies). Everything else is
        // 1.6.1's surface, unchanged. Full detail in the
        // PROGRAM-RECORD 1.6.2 addendum. versionCode 114 steps
        // over 113 so it upgrades in place.
        // 1.6.3 (2026-11-10, owner order): the Mail tab and the
        // entire direct mail engine are REMOVED from the
        // Command App — the app no longer interacts with the
        // mail side of the server at all. The Sentinel Mail App
        // and browser webmail are the only mail clients now; the
        // mail server itself is untouched. Gone: the mail
        // screens, the data/mail engine package (with its SPKI
        // pinning), the mail library dependencies, the
        // mailbox credential store, the Settings mail section,
        // the PollWorker mailbox unread check and the "New mail"
        // notification channel / category / toggle. Command-API
        // surfaces that merely
        // carry email-shaped data (client contact addresses, the
        // client-depth mail bridge, invoice recipientEmail) are
        // Command mirror data, not the mail engine, and stay.
        // Full detail in the PROGRAM-RECORD 1.6.3 addendum.
        // versionCode 115 steps over 114 so it upgrades in place.
        // 1.6.4 (2026-11-10, owner ruling): the client-depth
        // mail bridge KEPT by 1.6.3 now goes too — the "Mail
        // with this client" card, the clientMail /
        // clientMailThread API functions and their contract
        // test are removed. The owner's direction is that mail
        // lives in the Sentinel Mail App and browser webmail
        // only, and the bridge's live data feed was never
        // provisioned, so the card had no live purpose. The
        // server endpoint itself is untouched (this is an
        // app-side removal), and the mirror can regain a
        // correspondence surface later only as its own scoped
        // decision. Full detail in the PROGRAM-RECORD 1.6.4
        // addendum. versionCode 116 steps over 115 so it
        // upgrades in place.
        // 1.6.5 (2026-11-11, owner ruling): ONE vocabulary
        // change — "Active Partner" joins MirrorVocab's
        // CLIENT_STAGES immediately after "Active Client".
        // A partner is not a client: clients receive services
        // from Sentinel; partners trade services mutually.
        // The app learns the stage FIRST (owner's sequencing)
        // so the server-side stage, when it lands, renders on
        // the pipeline board with no gap. Nothing else moves:
        // no features, no other vocabulary, no mail (the
        // separation stands), no auth changes. versionCode
        // 117 steps over 116 so it upgrades in place.
        // 1.7.0 (2026-11-11, CTOS-APP): the native "OSINT
        // tools" section — CToS Wave 1 in the OSINT view, on
        // the /api/app/osint/ctos/* twins of the web ctos*
        // actions (same handler cores, same osint gate): the
        // case bar (create / open / export / clear / delete),
        // case files with type-filtered findings and manual
        // records, the full Wave 1 tool deck with native
        // forms and structured results (profiler statuses stay
        // honest — unknown is never a negative), the File Hash
        // Generator computed on-device exactly as web computes
        // it in the browser, and a premium-sources card showing
        // configured state only (keys are entered in web
        // Command settings; the app never accepts one).
        // versionCode 118 steps over 117 so it upgrades in
        // place over 1.6.5.
        // 1.7.1 (2026-11-11, AUDIT-171): the full bug-hunt +
        // security-audit + polish fix pass over 1.7.0. Security:
        // the self-updater fails CLOSED (a version payload with
        // no SHA-256 is a refusal, and the downloaded APK's
        // signer must match the installed app's before install);
        // FLAG_SECURE; the client save can no longer carry a
        // tier field (T-1). Push: deep links land on their
        // target, batches no longer collapse, seen-id memory is
        // recorded before the ACK, sign-out unregisters.
        // OSINT [OSINT]: the five CToS command builders and the
        // OPSEC profile panel are real (they never reach the
        // server run path), the printable case report has its
        // screen, gated tools are badged, server URLs pass an
        // http/https allowlist. Offline: the ticket form queues
        // on transport failure and flushes via /api/app/sync.
        // Polish: every Material 3 colour role is set (no
        // baseline purple anywhere), error text meets 4.5:1,
        // Today loads in parallel with honest retry states.
        // Suites 554 → 593 green; staging rehearsal 18/18.
        // versionCode 119 steps over 118 so it upgrades in
        // place over 1.7.0.
        //
        // 1.7.2 (TIER Phase B wiring): the client record's
        // server-computed tierState is parsed everywhere and is
        // the source of truth for tier display + charge gating
        // (the record's `tier` key stays the triage tag, never
        // billing). The profile Tier card gains the owner-only
        // grant control at the AUDIT-171 seam: three-state
        // Family / Friends / Standard, rendered only for the
        // OWNER role, writing via POST /api/app/clients/{id}/tier
        // with the server's refusal messages verbatim and the
        // fresh record applied on success. S-2: the OPSEC
        // profile panel saves via POST /api/app/osint/ctos/
        // profile, sending only changed fields (absent =
        // preserve). versionCode 120 steps over 119 so it
        // upgrades in place over 1.7.1.
        //
        // 1.7.3 (W-5 key-status): the OSINT deck's "Source API
        // keys" card becomes the full key-status surface. Key
        // state is a tri-state (Configured / Not configured /
        // Status unavailable) read from the workspace payload's
        // keySources strict booleans — a value that is not a
        // strict boolean, and a payload with no keySources at
        // all, render "Status unavailable", never a guessed
        // state. Not-configured sources carry one honest line
        // on what a key unlocks and that keys are set in web
        // Command settings; the app still never asks for,
        // accepts, or stores a key (values are web-only by
        // design). versionCode 121 steps over 120 so it
        // upgrades in place over 1.7.2.
        //
        // 1.7.4 (PERFECTION MIRROR): the app side of Live's
        // Perfection Program relays R-1/R-3/R-5. R-1 (F-C1):
        // CToS cases are creator-scoped server-side — the
        // workspace list arrives scoped and renders verbatim,
        // and every case-scoped call maps the server's
        // unknown-id refusal ("That CToS case does not
        // exist.", 403) to the deleted-case end state (leave
        // the case view / un-aim the tool panel / refresh the
        // list with the server's sentence as the notice) —
        // never an error dump, never a sign-in signal. R-3:
        // verified by grep — the app calls only the twins
        // (GET /api/app/analytics, GET /api/app/wysaudio); no
        // bare /actions path exists in the tree. R-5 (W-2):
        // the server's unpaged totals (casesTotal /
        // findingsTotal / artifactsTotal) head the case list
        // and the case detail's sections; the app sends no
        // paging params (load-all — the defaults reproduce
        // the full payloads), so no partial page can be
        // dressed as the whole set. versionCode 122 steps
        // over 121 so it upgrades in place over 1.7.3.
        //
        // 1.7.5 (COMMAND PULSE + R-6 ASYNC RUNS): the Today
        // surface gains the Command Pulse — a native ECG line
        // whose tempo is the server-computed queue bpm from
        // GET /api/app/today/panels' top-level `pulse` object,
        // rendered VERBATIM (never recomputed client-side),
        // captioned from the same counts ("Queue pulse · {open}
        // open · {urgent} urgent"); reduced motion draws the
        // flat line with the numeric readout, and absent counts
        // draw flat with an honest unavailable state — never an
        // invented rhythm. And the OSINT tool panels now ride
        // the R-6 async run twins for network tools: POST
        // /api/app/osint/ctos/tools/<tool>/async starts a run
        // (202, runId) after every server-side pre-run gate,
        // GET /api/app/osint/ctos/runs/<runId> polls its own
        // state (running / done / error in the server's words);
        // local-compute tools keep the sync twin. versionCode
        // 123 steps over 122 so it upgrades in place over 1.7.4.
        //
        // 1.7.6 (CTOS TRIO PARITY): the app side of Main's CToS
        // completion trio, deployed-verified in production
        // 2026-11-14 (server.py eab33b57…, registry 35 → 37).
        // The Composite Profiler and the AI Analyst arrive
        // through the EXISTING twins — the deck is driven by
        // the server's registry metadata, so both tools list
        // with their real names and purposes and run sync/async
        // exactly like the rest; no new endpoints, no contract
        // changes. What is new here: both group under Profiler;
        // the composite's Identity Graph parses natively
        // (nodes with verbatim {tool, source, status}
        // provenance and the server's categorical corroboration
        // confidence — never a score) and renders node-by-node
        // ahead of the generic data shaping; the analyst's
        // `configured` state is read with the key-status
        // strict-literal discipline, and its no-key
        // not_configured result renders as the DESIGNED state
        // (nothing generated, next step = a provider key the
        // Owner sets in web Command settings — keys never enter
        // through this app) rather than an error; the run body
        // is one suite-pinned construction whose caseId binding
        // both dispatch paths resolve through the identical
        // F-C1 mutate scoping check (the Analyst requires it);
        // and the key-status surface gains Anthropic / OpenAI
        // labels + unlock lines in the same strict style.
        // YouTube DL did NOT ship server-side (containment) and
        // has NO surface here. versionCode 124 steps over 123
        // so it upgrades in place over 1.7.5.
        //
        // 1.7.7 (COMMAND SOCIAL): the native mirror of the web's
        // Social section (production head 178, migration 0178) —
        // "The Board" joins the staff drawer (Team & Assets) and
        // the portal's Messages & Alerts run. Staff sessions get
        // the full section: Board (posts, replies, pin/lock,
        // moderator visibility), groups incl. admin management,
        // DMs, the moderation queue with the §8.3 review door,
        // mutes and DM exceptions. Portal sessions get EXACTLY
        // Board + own DMs + the people directory (canDm-gated —
        // no canDm, no DM control, the server's hint instead).
        // All rules ride the /api/app/social/* twins and are
        // enforced server-side; notification payloads render
        // exactly as delivered (never message content). Every Social string is
        // resource-backed from birth for the full-Spanish pass.
        // Social push kinds (social_dm / social_board /
        // social_report) route to the section on their own
        // quiet-bound SOCIAL channel. versionCode 125 steps
        // over 124 so it upgrades in place over 1.7.6.
        //
        // 1.7.8 (SOCIAL CONFORM): portal Messages conforms to
        // the mirror ruling (Live, 2026-11-15) — member clients
        // see their own groups on BOTH surfaces. 1.7.7 filtered
        // client group rooms out of the portal Messages list
        // app-side; the ruling supersedes: the one-client-per-
        // group invariant caps membership, it does not bar
        // clients, and the conversations twin already returns
        // only what the session may see — membership IS the
        // boundary. The filter is out: portal Messages lists
        // own DMs + member group rooms, member-group unread
        // counts in the badge, group threads honor the same
        // payload states as the staff build (post policy,
        // archived read-only notes, payload-only affordances —
        // a client never gets moderation controls), and a
        // portal group thread reads as the named room with its
        // members. NO Groups tab, no group management, no
        // Reports for portal; the staff shell is unchanged.
        // versionCode 126 steps over 125 so it upgrades in
        // place over 1.7.7.
        //
        // 1.7.9 (PRODUCTS): a native Products surface in BOTH
        // shells carrying the public download catalog from
        // sentinelsafeguard.net/products — the Sentinel apps
        // and desktop editions with their published versions,
        // exact sizes and full SHA-256 hashes, each build
        // opening its public download URL EXTERNALLY
        // (ACTION_VIEW through an https + estate-host gate;
        // no WebView, no in-app download). The catalog is
        // baked into data/ProductsCatalog.kt — ONE structured
        // file, so future release waves edit one place. This
        // wave carries the Ogre release (Android 1.3.0,
        // Desktop 1.1.0) onto the app alongside the site, per
        // the owner's 2026-11-17 order. The 28-project
        // Developer catalog stays web-only (badge-gated; no
        // app twin by standing ruling). No existing screen's
        // behavior changes; the /api/app/version self-update
        // channel is untouched. Every Products string is
        // resource-backed from birth for the full-Spanish
        // pass. versionCode 127 steps over 126 so it upgrades
        // in place over 1.7.8.
        //
        // 1.7.10 (RAMP-180): the Ramp Phase 1 mirror — a native
        // Admin → Ramp panel (owner-only: status, write-only
        // Developer App credentials, Production/Sandbox,
        // Test connection, Sync now) and the read-only Finance
        // view after Invoices (accounts + balances, banking /
        // card activity, transfers, bills), riding the
        // /api/app/ramp/… twins of the web actions. The
        // credentials are write-only in the app exactly as on
        // the web: masked, sent once, cleared on save, never
        // read back, logged, or persisted. The Products
        // catalog's Command row also conforms to the published
        // 1.7.9 build (the conform deferred by the 1.7.9 wave).
        // Every Ramp string is resource-backed from birth for
        // the full-Spanish pass. versionCode 128 steps over
        // 127 so it upgrades in place over 1.7.9.
        //
        // 1.7.11: a DATA-ONLY catalog conform — no behavior
        // changes. The Ogre Desktop 1.1.0 .exe now exists
        // (the block recorded in 1.7.9/1.7.10 is resolved:
        // built via Wine + Windows JDK 17 jpackage and
        // NSIS-wrapped, live on /products, pull-verified),
        // so the Products catalog's Ogre Windows row carries
        // 1.1.0; the Command Android row conforms to the
        // published 1.7.10 build. versionCode 129 steps over
        // 128 so it upgrades in place over 1.7.10.
        //
        // 1.7.12: a DATA-ONLY catalog conform — no behavior
        // changes. Ogre Browser Android 1.3.1 shipped to
        // /products (the Tor bug hunt + persistent-tabs
        // release), so the Products catalog's Ogre Android
        // row carries 1.3.1; the Command Android row
        // conforms to the published 1.7.11 build.
        // versionCode 130 steps over 129 so it upgrades in
        // place over 1.7.11.
        //
        // 1.7.13: a DATA-ONLY catalog conform — no behavior
        // changes. Ogre Browser Desktop 1.1.1 shipped to
        // /products (the desktop Tor fix release: D-01
        // .onion gate, D-02 WebRTC fail-closed, D-03–D-05),
        // so the Products catalog's Ogre Desktop rows carry
        // 1.1.1 (the window-proof caveat carries unchanged);
        // the Command Android row conforms to the published
        // 1.7.12 build. versionCode 131 steps over 130 so
        // it upgrades in place over 1.7.12.
        //
        // 1.7.14: a DATA-ONLY catalog conform — no behavior
        // changes. Ogre Browser Android 1.3.3 shipped to
        // /products mid-wave, superseding 1.3.2 (Tor
        // incident round 2: the :tor engine was EXITED at
        // 0ms on the owner's retest and GeckoThread launch
        // is one-shot, so 1.3.3 adds the recovery ladder —
        // terminal-state check, profile wipe, a single
        // :tor process recycle per open, forensics on the
        // failure card), so the Products catalog's Ogre
        // Android row carries 1.3.3; the Command Android
        // row conforms to the published 1.7.13 build.
        // versionCode 132 steps over 131 so it upgrades in
        // place over 1.7.13.
        //
        // 1.7.15: a DATA-ONLY catalog conform — no behavior
        // changes. Ogre Browser Android 1.3.4 shipped to
        // /products (Tor incident round 3: the owner's
        // 1.3.3 retest proved both engine processes die at
        // the identical point — LIBS_READY → EXITED ~50ms
        // later — with no profile directory present,
        // exonerating the profile, so the recovery ladder
        // now embeds a startup-configuration variant
        // matrix — V1 profile dir created before engine
        // start, V2 no -profile argument, V3 V1 + minimal
        // settings — one variant per :tor process across
        // the automatic recycles, the winner
        // self-persisting), so the Products catalog's
        // Ogre Android row carries 1.3.4; the Command
        // Android row conforms to the published 1.7.14
        // build. versionCode 133 steps over 132 so it
        // upgrades in place over 1.7.14.
        //
        // 1.7.16: a DATA-ONLY catalog conform — no behavior
        // changes. Ogre Browser Android 1.3.5 shipped to
        // /products (the owner's toolbar build: a dedicated
        // Favorites star beside the shield and a 3-dot menu
        // holding Favorites, Settings, and About, in both
        // normal and Tor spaces; chrome only — it carries
        // the Tor fix that 1.3.4 closed on the owner's
        // on-device confirmation), so the Products
        // catalog's Ogre Android row carries 1.3.5; the
        // 1.3.4 note's stale "incident remains open" line
        // is corrected to the recorded closure; the
        // Command Android row conforms to the published
        // 1.7.15 build. versionCode 134 steps over 133 so
        // it upgrades in place over 1.7.15.
        //
        // 1.7.17: a DATA-ONLY catalog conform — no behavior
        // changes. Ogre Browser Android 1.3.6 shipped to
        // /products (the owner's icon color build: the
        // 3-dot menu button emerald green, the shield an
        // emerald outline at rest and solid emerald when
        // active, bound to the existing blocked-count
        // condition — plus the Recommendation tab inside
        // Favorites carrying eight bundled, non-editable
        // Sentinel links), so the Products catalog's Ogre
        // Android row carries 1.3.6; the Command Android
        // row conforms to the published 1.7.16 build.
        // versionCode 135 steps over 134 so it upgrades
        // in place over 1.7.16.
        //
        // 1.7.18: the meetings/calling REMOVAL release
        // (owner decision 2026-11-18 — the feature is out
        // of Command entirely and permanently, gone, not
        // disabled). The server retired the two Social
        // notification-pref categories the same day; this
        // build removes the two toggles from the prefs
        // screen, their strings, and their category
        // handling: NOTIF_CATEGORIES carries exactly the
        // three surviving keys and notifPrefs projects any
        // payload onto them, so an unknown category is
        // ignored — never rendered, never posted back.
        // Nothing else changes. versionCode 136 steps
        // over 135 so it upgrades in place over 1.7.17.
        //
        // 1.7.19: a DATA-ONLY catalog conform — no behavior
        // changes. Ogre Browser Desktop 1.1.2 shipped to
        // /products (icon unification: the desktop/Windows
        // icon is now the phone icon exactly; it carries
        // the 1.1.1 Tor fixes forward), so the Products
        // catalog's Ogre Desktop rows carry 1.1.2; the
        // Command Android row conforms to the published
        // 1.7.18 build. versionCode 137 steps over 136 so
        // it upgrades in place over 1.7.18.
        //
        // 1.7.20: a DATA-ONLY catalog conform — no behavior
        // changes. Ogre Browser Android 1.3.7 shipped to
        // /products (the Tor-space chrome fix: the separate
        // hand-maintained Tor toolbar copy is deleted and
        // both spaces now render one shared
        // SentinelChromeBar), so the Products catalog's
        // Ogre Android row carries 1.3.7; the Command
        // Android row conforms to the published 1.7.19
        // build. versionCode 138 steps over 137 so it
        // upgrades in place over 1.7.19.
        //
        // 1.7.21: a DATA-ONLY catalog conform — no behavior
        // changes. Ogre Browser Desktop 1.2.0 shipped to
        // /products (Parity Release A, "Chrome parity":
        // the Slice 0 re-sync to the Android 1.3.6 source
        // line plus the navigation star in both windows,
        // the emerald shield face from the shared
        // ChromeLogic, and the two-tab Favorites with the
        // eight bundled Recommendation links), so the
        // Products catalog's Ogre Desktop rows carry
        // 1.2.0; the Command Android row conforms to the
        // published 1.7.20 build. versionCode 139 steps
        // over 138 so it upgrades in place over 1.7.20.
        //
        // 1.7.22: a DATA-ONLY catalog conform — no behavior
        // changes. Ogre Browser Desktop 1.3.0 shipped to
        // /products (Parity Release B, "Session & Home
        // parity": tab persistence with PRIVATE proven
        // never to reach the session file, the Home
        // favorites section and tile-form quick actions,
        // the dismissible default-browser banner, and the
        // Tor bootstrap deadline aligned to 90 s), so the
        // Products catalog's Ogre Desktop rows carry
        // 1.3.0; the Command Android row conforms to the
        // published 1.7.21 build. versionCode 140 steps
        // over 139 so it upgrades in place over 1.7.21.
        //
        // 1.7.23: a DATA-ONLY catalog conform — no behavior
        // changes. Ogre Browser Desktop 1.4.0 shipped to
        // /products (Parity Release C, "Blocking depth I":
        // NF-1 decomposition step one — 134,170 scoped
        // network rules compiled from the bundled uBO
        // 1.76.0 lists with the 99,790-host list kept as
        // fast path, query-parameter stripping, Sec-GPC
        // on every request, and the fingerprinting and
        // cryptomining shield categories), so the
        // Products catalog's Ogre Desktop rows carry
        // 1.4.0; the Command Android row conforms to the
        // published 1.7.22 build. versionCode 141 steps
        // over 140 so it upgrades in place over 1.7.22.
        //
        // 1.7.24: a DATA-ONLY catalog conform — no behavior
        // changes. Ogre Browser Desktop 1.5.0 shipped to
        // /products (Parity Release D, "Blocking depth II":
        // cosmetic filtering — 47,201 compiled rules
        // applied in-page including to dynamically
        // inserted content, gated per-site by Shields,
        // cosmetic hides counted as their own labeled
        // Shields-panel row; the Desktop Parity Program
        // (A–D) is complete), so the Products catalog's
        // Ogre Desktop rows carry 1.5.0; the Command
        // Android row conforms to the published 1.7.23
        // build. versionCode 142 steps over 141 so it
        // upgrades in place over 1.7.23.
        //
        // 1.7.25: ROUTE-PLANNING native — the client
        // Locations editor (address form + Latitude/
        // Longitude fields, the coordinate status line,
        // Fill-from-address riding the geocode twin, and
        // the provenance send-rules: untouched pair
        // omitted, fill asserts 'auto', hand edit records
        // 'manual', deliberate clear sent as the clear)
        // and the Day route planner surface (date pick,
        // stops in payload order, mapped/unmapped counts,
        // the payload's own mapNote/method/driveNote)
        // against the live /api/app twins (migration head
        // 181). The Products catalog's Command Android row
        // conforms to the published 1.7.24 build.
        // versionCode 143 steps over 142 so it upgrades
        // in place over 1.7.24.
        //
        // 1.7.26: the PRODUCTS surface is REMOVED — the
        // owner's order (2026-11-20): the public download
        // catalog lives on the public site only; Command
        // does not carry a second place to download the
        // same builds. Surface AND dead code go, the
        // 1.7.18 standard: both shells' Products nav
        // entries, the Products screen and its routes,
        // data/ProductsCatalog.kt (catalog data + the
        // openableUrl gate), the products_* strings, and
        // the nav icon. The app's self-update channel
        // (GET /api/app/version) is untouched — it was
        // never the Products surface. Everything else is
        // behavior-identical to 1.7.25. versionCode 144
        // steps over 143 so it upgrades in place over
        // 1.7.25.
        //
        // 1.7.27: GRIEVANCE-2026-11-21 — the native twins of
        // the web's Grievance and Grievance Tickets views,
        // built against the live production contract
        // (server.py 96851fa4…, migration 0182_grievances):
        // the filing form + the filer's own rows for every
        // employee-structure account, and the admin queue
        // (standing counts, status filter, full detail, the
        // status + action-taken handle form) for OWNER/Admin
        // sessions. Grievances are employee matters in their
        // own store — no service-ticket surface is touched.
        // versionCode 145 steps over 144 so it upgrades in
        // place over 1.7.26.
        //
        // 1.7.28: SOC2-G07-2026-11-25 — self-serve account
        // recovery reaches the app: "Forgot your passphrase?"
        // on the sign-in screen (the pre-auth forgotpassword
        // twin; the server's one unified anti-enumeration
        // answer renders verbatim), and recovery-code
        // regeneration — per-account since the G-07 deploy —
        // surfaced in Settings (Command shell) and My Profile
        // (portal shell), the same flow the Admin console has
        // always carried. versionCode 146 steps over 145 so
        // it upgrades in place over 1.7.27.
        //
        // 1.7.29: STRIPE-APP-2026-11-25 — the Stripe panel
        // REPLACES the Ramp panel (owner-approved 2026-11-25):
        // the server retired Ramp (migration 185 dropped its
        // tables; its app twins answer 404), so the Ramp API,
        // logic, screens, nav entries, strings and tests are
        // REMOVED — no code path remains — and the native
        // twins of the web's Admin → Stripe panel (owner-only:
        // public status with the mode shown plainly, three
        // write-only credential fields + two-step removal,
        // Test connection) and the Finance view after Invoices
        // (balance / payouts / charges / customers / invoices
        // read live, each section carrying its own refusal,
        // TEST data always labeled) take the same seats.
        // versionCode 147 steps over 146 so it upgrades in
        // place over 1.7.28.
        //
        // 1.7.31: PARITY-1731-2026-11-30 — the app-only parity
        // completions, first release of the owner's "do them
        // all" parity program (audit of record:
        // PARITY-AUDIT-APP-SIDE-2026-11-30). Everything rides
        // endpoints already live and already in the API layer:
        // (1) DEFECT FIX — the Warranty claims card's vault-file
        // field shipped wired to nothing; its Attach button now
        // posts formFileId to the first claim and renders the
        // claim's attached documents. (2) MY DEVICES — Settings
        // gains the full enrolled-device list with per-device
        // revoke (the current device revokes via sign-out, the
        // safer faithful option). (3) DEAD WRITES WIRED — Staff
        // & Gear training completion + equipment mileage
        // link/unlink (the unlink wrapper now carries the
        // linkId body the handler actually reads), Pipeline &
        // Field per-count scan + the photo-overlay editor on
        // ticket photos. (4) AUDIT EXPORT — the oversight
        // export payload carries the full CSV; the card shares
        // the real file bytes and drops the web-only wording.
        // Findings held for server batches (no invented UI):
        // sync-push (no b4g offline queue exists in the app),
        // invoice complete-payment (the Stripe session id
        // never rides an app payload), the Today DEFCON band
        // (no app payload carries it). 1.7.30 was RESERVED
        // for the ownership-transfer release — this build IS
        // that release (OWNERSHIP-TRANSFER-2026-11-30): the
        // transfer flow on the account surfaces (Settings +
        // My Profile), holder-only by the status payload.
        // versionCode 149 steps over 148 (1.7.31, already in
        // the field) so this build upgrades in place over
        // both 1.7.29 and 1.7.31 even though its versionName
        // sorts lower — Android orders updates by
        // versionCode alone.
        // 1.7.32: APP-PARITY-B1-2026-11-30 — parity Batch 1
        // (people & access), the app mirrors of the frozen
        // contract (APP-PARITY-CONTRACT-2026-11-30 §1):
        // (1) PARTNERS — a staff Partners surface (list +
        // profile) in the Clients area, partner-kind only,
        // riding /api/app/partners(+/{id}); partners never
        // ride the Clients list and carry no tier surface.
        // (2) BADGE WRITE — the member profile's Badges card
        // grants/revokes Admin / Verified / Dev for an OWNER
        // viewer (the server's owner lock is untouched); the
        // Owner badge stays transfer-only — no owner control.
        // (3) ONBOARDING QUEUE — staff review list with
        // approve (applies in one server transaction) and
        // reject (the note is required; the client sees it).
        // (4) USER-ADMIN — Send reset link / Reissue setup /
        // Reset TOTP in the member Moderation card, each
        // behind a plain confirm. (5) OWN-ACCOUNT SECURITY —
        // Settings → Sign-in & security gains Change
        // passphrase + TOTP enroll/confirm; the forced flows
        // now run IN the app under the contract's route-aware
        // confinement (the web-deferral notice is gone).
        // (6) PRE-AUTH LEGS — the sign-in screen gains
        // Redeem invite / Activate account / Recovery-code
        // reset, unauthenticated, unified refusals verbatim.
        // 1.7.33: APP-PARITY-B2-2026-11-30 — parity Batch 2
        // (work & money depth), the app mirrors of the frozen
        // contract (APP-PARITY-CONTRACT-2026-11-30 §2):
        // (1) TICKET TEMPLATES — CRUD + apply (to-ticket
        // renders a draft and saves nothing; to-client creates
        // the ticket), seated with the ticket form + profile.
        // (2) BULK TICKETS — board multi-select with status /
        // assign / tag operations and per-record outcomes.
        // (3) SERVICE PLANS — list/edit/delete, evaluate,
        // draft create-ticket, the owner-only set-live switch,
        // and the per-ticket time & billing rollup (Family
        // rollups render the server's refusal, never a zero).
        // (4) UNIFIED TIMELINE — the client's merged cross-kind
        // stream with kind filter + paging. (5) REGISTERS —
        // Networks CRUD (no credential fields by design) +
        // Licenses / Warranties save/delete on the client
        // profile. (6) LOCATIONS — delete + the location-
        // grouped records view with assign-location. (7)
        // PROPOSALS — create/edit drafts + the single read in
        // Pipeline & Packets. (8) CHANGE REQUESTS — staff
        // create/edit with book-priced lines. (9) ENGAGEMENTS
        // — report generate + publish toggle. (10) STAFF
        // AUTHORIZATIONS — list / verify / mark-awaiting.
        // (11) CLIENT IMPORT — direct import + batch rollback
        // behind a confirm naming the batch. (12) §2.12 — the
        // invoice complete-payment action, gated on the detail
        // payload's stripeSessionId. versionCode 151 steps
        // over 150 so it upgrades in place.
        // 1.7.34: APP-PARITY-B3-2026-11-30 — parity Batch 3
        // (portal & platform flows), the app mirrors of the
        // frozen contract (APP-PARITY-CONTRACT-2026-11-30 §3):
        // (1) PORTAL MY — retainer, maintenance windows,
        // emergency contacts, locations, site profiles,
        // checklists in the portal shell. (2) BOOKING +
        // WIZARD — slots → book → my bookings → cancel, and
        // the four-step onboarding wizard (save → submit).
        // (3) SUBCONTRACTOR — own jobs (assignment-scoped) +
        // binary upload; portal shared secrets with honest
        // burn-on-view. (4) DEVELOPER — projects list +
        // bundle download, badge-gated. (5) CF ACCESS admin —
        // owner-only status / write-only token / reconcile.
        // (6) PLATFORM — website-ticket sync (status, not
        // refusal) + search-health view. (7) AUTOMATIONS —
        // config edit + dismiss + the drafts rendered as
        // full rows. (8) PARTIALS — sign-off edit/delete,
        // contract audit export, signature update/delete,
        // saved-view rename, backup download on the app twin
        // route, asset-import batch fetch, field sync status,
        // staff packet document, lead ingest, calendar-sync
        // RUN, tab-matrix read. (9) CTOS SETTINGS — key /
        // proxy / gate writes (write-only secrets). (10)
        // DEFCON band on Today. (11) SYNC-PUSH producer —
        // the field queue for timers / checklists / photos /
        // notes with per-action idempotency keys + receipts.
        // versionCode 152 steps over 151 so it upgrades in
        // place.
        versionCode = 152
        versionName = "1.7.34"

        buildConfigField("String", "API_BASE_URL", "\"https://command.sentinelsafeguard.net\"")
        // The CF Access values are deliberately NOT build config
        // fields — plaintext BuildConfig strings are readable from
        // the APK with `strings`. They travel sealed instead; see
        // the generateGateConfig task and config/GateCrypto.kt.
    }

    sourceSets {
        getByName("main") {
            java.srcDir(gateConfigOutDir)
        }
    }

    flavorDimensions += "line"

    productFlavors {
        create("standard") {
            dimension = "line"
            applicationId = "net.sentinelsafeguard.commandapp"
        }
        create("hunt") {
            dimension = "line"
            applicationId = "net.sentinelsafeguard.commandapp.hunt"
            // hunt18 TEST build (GUI elevation): installs as an
            // update over every earlier hunt build — the pre-release
            // hunt series ran versionCode 1..17 and the 1.0.0 head's
            // hunt flavor would carry the shared 100 — so the hunt
            // flavor steps to 101 here. The standard flavor keeps
            // the release fields in defaultConfig untouched.
            versionCode = 101
            versionNameSuffix = "-hunt18"
        }
    }

    signingConfigs {
        if (releaseSigningReady) {
            create("release") {
                storeFile = file(signingEnv.getValue("SENTINEL_APP_KEYSTORE")!!)
                storePassword = signingEnv.getValue("SENTINEL_APP_KEYSTORE_PASSWORD")
                keyAlias = signingEnv.getValue("SENTINEL_APP_KEY_ALIAS")
                keyPassword = signingEnv.getValue("SENTINEL_APP_KEY_PASSWORD")
                storeType = "PKCS12"
            }
        }
    }

    buildTypes {
        release {
            // Obfuscation + shrinking for every release build (both
            // flavors — the signed hunt APK is a release build). The
            // keep rules in proguard-rules.pro are deliberate and
            // enumerated; the mapping file R8 emits is archived by
            // CI as a build artifact and is NEVER committed (it is
            // the deobfuscation key for release crash reports).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (releaseSigningReady) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    packaging {
        resources {
            excludes += listOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/NOTICE.md",
                "META-INF/LICENSE.md",
                "META-INF/INDEX.LIST",
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Gate config generator — seals the CF Access values into source.
//
// Runs before every Kotlin compile. Reads the key fragments out of
// config/GateCrypto.kt (the single source of truth, so the sealer here
// and the unsealer at runtime cannot drift apart on material), seals
// the two build-time values with AES-GCM (the "gate-config v1" format
// GateCrypto documents), round-trip-checks its own output, and writes
// GeneratedGateConfig.kt into the build directory. With no values
// configured it seals empty strings, and the app then behaves as
// "Access not configured" — the state it ships in until the Access
// layer lands. JDK crypto only, the same java.* APIs the runtime
// side uses; no new dependency on either side.
// ---------------------------------------------------------------------------
val generateGateConfig by tasks.registering {
    group = "build"
    description = "Seals the Cloudflare Access gate values into GeneratedGateConfig.kt (AES-GCM blobs, never plaintext)."
    val outDir = gateConfigOutDir.get().asFile
    outputs.dir(outDir)
    doLast {
        val gateCryptoSource =
            file("src/main/java/net/sentinelsafeguard/app/config/GateCrypto.kt")
        val fragments = Regex("""FRAGMENT_\d+ = "([A-Za-z0-9+/=]+)"""")
            .findAll(gateCryptoSource.readText())
            .map { it.groupValues[1] }
            .toList()
        if (fragments.size != 3) {
            throw GradleException(
                "Gate config generation failed: expected 3 FRAGMENT_n constants " +
                    "in GateCrypto.kt, found ${fragments.size}. The fragment lines " +
                    "are part of the gate-config v1 contract — see GateCrypto.kt."
            )
        }
        val key = javax.crypto.spec.SecretKeySpec(
            MessageDigest.getInstance("SHA-256")
                .digest(fragments.joinToString(":").toByteArray(Charsets.UTF_8)),
            "AES",
        )
        fun seal(plain: String): String {
            val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                javax.crypto.Cipher.ENCRYPT_MODE, key,
                javax.crypto.spec.GCMParameterSpec(128, iv),
            )
            return Base64.getEncoder()
                .encodeToString(iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8)))
        }
        fun unseal(blob: String): String {
            val raw = Base64.getDecoder().decode(blob)
            val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                javax.crypto.Cipher.DECRYPT_MODE, key,
                javax.crypto.spec.GCMParameterSpec(128, raw.copyOfRange(0, 12)),
            )
            return String(cipher.doFinal(raw.copyOfRange(12, raw.size)), Charsets.UTF_8)
        }
        val idBlob = seal(cfAccessClientId)
        val secretBlob = seal(cfAccessClientSecret)
        if (unseal(idBlob) != cfAccessClientId || unseal(secretBlob) != cfAccessClientSecret) {
            throw GradleException("Gate config generation failed its own round-trip check.")
        }
        outDir.mkdirs()
        File(outDir, "GeneratedGateConfig.kt").writeText(
            """
            package net.sentinelsafeguard.app.config

            /**
             * GENERATED by the generateGateConfig Gradle task — do not edit,
             * do not commit. The values are AES-GCM-sealed blobs ("gate-config
             * v1"); GateCrypto unseals them at runtime. See HARDENING.md.
             */
            internal object GeneratedGateConfig {
                const val CF_ACCESS_CLIENT_ID_BLOB: String = "$idBlob"
                const val CF_ACCESS_CLIENT_SECRET_BLOB: String = "$secretBlob"
            }
            """.trimIndent() + "\n"
        )
    }
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    dependsOn(generateGateConfig)
}

val verifyReleaseSigning by tasks.registering {
    group = "verification"
    description = "Fails unless the owner's release signing is fully configured in the environment."
    doLast {
        if (!releaseSigningReady) {
            throw GradleException(
                "No signed Command App build can be made here: the signing environment is not set. " +
                    "Set SENTINEL_APP_KEYSTORE, SENTINEL_APP_KEYSTORE_PASSWORD, " +
                    "SENTINEL_APP_KEY_ALIAS and SENTINEL_APP_KEY_PASSWORD from the owner's " +
                    "custodied keystore secrets, then run the signed task again. Unsigned and " +
                    "debug-signed builds are compile proofs only — never releases."
            )
        }
    }
}

tasks.register("signedHuntRelease") {
    group = "build"
    description = "Builds the signed HUNT release APK with the owner's keystore (refuses without it)."
    dependsOn(verifyReleaseSigning, "assembleHuntRelease")
}

tasks.register("signedStandardRelease") {
    group = "build"
    description = "Builds the signed standard release APK with the owner's keystore (refuses without it)."
    dependsOn(verifyReleaseSigning, "assembleStandardRelease")
}

tasks.configureEach {
    if (name == "assembleHuntRelease" || name == "assembleStandardRelease") {
        mustRunAfter(verifyReleaseSigning)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.navigation:navigation-compose:2.7.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    // Command API client
    implementation("com.squareup.okhttp3:okhttp:4.12.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // On-device security: Keystore-backed encrypted storage + biometrics
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("androidx.biometric:biometric:1.1.0")

    // Notification polling
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    // Live Intel maps (1.4.0): OSMDroid — native map view, keyless
    // tile layers (OSM streets / Esri satellite / CARTO dark),
    // Apache-2.0. Hash-locked in gradle/verification-metadata.xml
    // like every other dependency.
    implementation("org.osmdroid:osmdroid-android:6.1.20")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
}

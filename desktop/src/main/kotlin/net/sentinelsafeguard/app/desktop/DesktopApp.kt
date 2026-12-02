package net.sentinelsafeguard.app.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import java.io.IOException
import java.net.ProtocolException
import java.net.SocketException
import java.net.URI
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import net.sentinelsafeguard.app.config.AppConfig
import net.sentinelsafeguard.app.data.DesktopStore
import net.sentinelsafeguard.app.data.DesktopUpdateCheck
import net.sentinelsafeguard.app.data.api.ApiException
import net.sentinelsafeguard.app.data.api.LoginResult
import net.sentinelsafeguard.app.data.api.OkHttpTransport
import net.sentinelsafeguard.app.data.api.SentinelApi
import net.sentinelsafeguard.app.data.api.SignedOutException
import net.sentinelsafeguard.app.data.api.analytics
import net.sentinelsafeguard.app.data.api.bookingAdmin
import net.sentinelsafeguard.app.data.api.ctosCase
import net.sentinelsafeguard.app.data.api.ctosCreateCase
import net.sentinelsafeguard.app.data.api.ctosDeleteCase
import net.sentinelsafeguard.app.data.api.ctosWorkspace
import net.sentinelsafeguard.app.data.api.invoices
import net.sentinelsafeguard.app.data.api.liveFlights
import net.sentinelsafeguard.app.data.api.liveGeoData
import net.sentinelsafeguard.app.data.api.liveThreatData
import net.sentinelsafeguard.app.data.api.osintCreateSearch
import net.sentinelsafeguard.app.data.api.osintDetect
import net.sentinelsafeguard.app.data.api.osintWorkspace
import net.sentinelsafeguard.app.data.api.pushAck
import net.sentinelsafeguard.app.data.api.pushPoll
import net.sentinelsafeguard.app.data.api.wysAudio
import net.sentinelsafeguard.app.ui.AnalyticsLogic
import net.sentinelsafeguard.app.ui.IntelMapLogic
import net.sentinelsafeguard.app.ui.Phase3Logic
import net.sentinelsafeguard.app.ui.TierLogic
import net.sentinelsafeguard.app.ui.TileMap
import net.sentinelsafeguard.app.ui.Wave161Logic
import net.sentinelsafeguard.app.ui.theme.SentinelDangerBright
import net.sentinelsafeguard.app.ui.theme.SentinelMuted
import net.sentinelsafeguard.app.ui.theme.SentinelOutline
import net.sentinelsafeguard.app.ui.theme.SentinelSurfaceLow

// ---------------------------------------------------------------------------
// Command App Desktop — native Compose Desktop UI (desktop port #3).
// Navigation is the app's own small back-stack (decision of record:
// the phone's androidx.navigation-compose is Android-only; CMP's
// navigation artifact was not needed — screen parity is the
// requirement, and every screen below is reachable in <=2 taps from
// the rail, mirroring the phone's drawer sections). Screens speak
// to the SAME production host and the SAME /api/app/* twins as the
// phone, through the phone's own shared SentinelApi + logic layer
// compiled verbatim into this build.
//
// Desktop 1.1.0 (visual-parity makeover, owner verdict
// 2026-12-02): the UI now draws on the phone's Emerald Depth
// design system (ui.theme port) through the shared DesktopUi
// component kit — drawer rail with the real logo and identity
// header, tier-filled cards, stat bands, chips — replacing the
// ad-hoc styling on default Material surfaces. Behavior, flows
// and endpoints are unchanged from 1.0.2.
// ---------------------------------------------------------------------------

enum class Screen {
    Today, Dashboard, Clients, ClientDetail, Tickets, TicketDetail,
    Money, Booking, Osint, Ctos, LiveIntel, Analytics, Settings, About,
}

class Session(
    val store: DesktopStore,
    transport: net.sentinelsafeguard.app.data.api.HttpTransport =
        OkHttpTransport(AppConfig.api.baseUrl),
) {
    val api = SentinelApi(AppConfig.api, transport)
    var me: net.sentinelsafeguard.app.data.api.MeResponse? by mutableStateOf(null)
    var screen by mutableStateOf(Screen.Today)
    var backStack = mutableListOf<Screen>()
    var selectedClientId by mutableStateOf<Int?>(null)
    var selectedTicketId by mutableStateOf<Int?>(null)
    var notice by mutableStateOf<String?>(null)
    var pollEvents by mutableStateOf(0)

    /** Update-standard state (1.1.0): the last versions-feed
     *  verdict for this desktop build; null until the first
     *  check completes. Failed checks stay quiet outside
     *  Settings. */
    var update by mutableStateOf<DesktopUpdateCheck.Result?>(null)
    var updateDismissed by mutableStateOf(false)

    fun go(s: Screen) {
        if (s != screen) { backStack.add(screen); screen = s }
    }

    fun back() {
        screen = if (backStack.isNotEmpty()) backStack.removeAt(backStack.lastIndex) else Screen.Today
    }

    fun signOutLocal() {
        api.deviceToken = null
        store.clearAll()
        me = null
        screen = Screen.Today
        backStack.clear()
    }
}

fun errText(e: Throwable): String = when (e) {
    is SignedOutException -> "Your sign-in has ended. Please sign in again."
    // Server-sent messages are user-facing by design — keep as-is.
    is ApiException -> e.message
    // F2 (hunt 2026-11-14): transport failures get plain language,
    // never raw exception text (SSL details, proxy wording, DNS
    // strings all leaked through e.message before this mapping).
    is SSLException ->
        "There was a problem making a secure connection. Please try again."
    is UnknownHostException ->
        "Could not reach the server. Check your internet connection and try again."
    is ProtocolException ->
        "There was a problem connecting to the server. Please try again."
    is SocketException ->
        "There was a problem connecting to the server. Check your connection and try again."
    is IOException ->
        "There was a problem connecting to the server. Check your connection and try again."
    else -> "Something went wrong. Please try again."
}

/** Hand a URL to the OS browser (the update standard's hand-off:
 *  the app never downloads or installs anything itself). */
fun openUrl(url: String) {
    runCatching { java.awt.Desktop.getDesktop().browse(URI(url)) }
}

@Composable
fun DesktopApp(store: DesktopStore) {
    val session = remember { Session(store) }
    val scope = rememberCoroutineScope()
    var locked by remember { mutableStateOf(store.hasPin() && store.deviceToken != null) }

    LaunchedEffect(Unit) {
        val token = store.deviceToken
        if (!token.isNullOrBlank()) {
            session.api.deviceToken = token
            session.api.onSignedOut = { session.signOutLocal() }
            runCatching { session.api.me() }
                .onSuccess { m ->
                    session.me = m
                    // F6: persist the session expiry the server
                    // reports for this device so later launches can
                    // honor it (see DesktopStore.deviceToken).
                    m.device?.expiresAt?.takeIf { it > 0 }
                        ?.let { session.store.sessionExpiresAt = it }
                }
                .onFailure { if (it is SignedOutException) session.signOutLocal() }
        }
    }

    // Update standard (1.1.0): one quiet check at launch against
    // the site versions feed. Only an Available verdict surfaces
    // (banner + Settings); failures stay silent here.
    LaunchedEffect(Unit) {
        val result = withContext(Dispatchers.IO) {
            DesktopUpdateCheck.fetch(DesktopVersion.NAME)
        }
        session.update = result
    }

    // SELFHOST push: long-poll while the app is OPEN only. Nothing
    // is delivered while the app is closed and nothing claims it.
    LaunchedEffect(session.me) {
        if (session.me == null) return@LaunchedEffect
        var since = store.pref("push_since")?.toLongOrNull() ?: 0L
        while (true) {
            runCatching {
                val out = session.api.pushPoll(since, 0)
                val events = Phase3Logic.arr(out, "events")
                if (events.isNotEmpty()) {
                    session.pollEvents += events.size
                    val ids = events.mapNotNull { Phase3Logic.int(it, "id")?.toString() }
                    val maxId = events.mapNotNull { Phase3Logic.long(it, "id") }.maxOrNull()
                    if (maxId != null) { since = maxId; store.setPref("push_since", since.toString()) }
                    if (ids.isNotEmpty()) runCatching { session.api.pushAck(ids) }
                }
            }
            delay(60_000)
        }
    }

    if (locked && store.hasPin()) {
        PinUnlock(store) { locked = false }
        return
    }

    if (session.me == null) {
        SignIn(session) { /* me set inside */ }
        return
    }

    CommandShell(session)
}

/** The signed-in frame: drawer rail + content, exactly as
 *  DesktopApp shows it. Split out so the preview-render test
 *  can compose the genuine frame around a fake-transport
 *  session with canned payloads. */
@Composable
fun CommandShell(session: Session) {
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxSize()) {
        // Drawer rail — the phone's drawer language: real logo +
        // identity header, grouped icon navigation, the active
        // section filled with the top tier.
        Column(
            Modifier.width(236.dp).fillMaxHeight()
                .background(SentinelSurfaceLow)
                .padding(horizontal = 12.dp, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painterResource("images/sentinel_logo.jpg"),
                    contentDescription = "Sentinel Safeguard",
                    modifier = Modifier.size(46.dp).clip(MaterialTheme.shapes.medium),
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        "COMMAND",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        session.me?.user?.displayName ?: "",
                        style = MaterialTheme.typography.labelMedium,
                        color = SentinelMuted,
                    )
                }
            }
            session.me?.user?.role?.takeIf { it.isNotBlank() }?.let { role ->
                Spacer(Modifier.height(8.dp))
                StatusChip(role, ChipTone.GOOD)
            }
            Spacer(Modifier.height(14.dp))
            val railScroll = rememberScrollState()
            Box(Modifier.weight(1f)) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(railScroll)
                        .padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    RailItem(Icons.Filled.Today, "Today", session.screen == Screen.Today) { session.go(Screen.Today) }
                    RailItem(Icons.Filled.Dashboard, "Dashboard", session.screen == Screen.Dashboard) { session.go(Screen.Dashboard) }
                    SectionLabel("Work")
                    RailItem(Icons.Filled.People, "Clients", session.screen == Screen.Clients || session.screen == Screen.ClientDetail) { session.go(Screen.Clients) }
                    RailItem(Icons.Filled.ConfirmationNumber, "Tickets", session.screen == Screen.Tickets || session.screen == Screen.TicketDetail) { session.go(Screen.Tickets) }
                    RailItem(Icons.Filled.Payments, "Money desk", session.screen == Screen.Money) { session.go(Screen.Money) }
                    RailItem(Icons.Filled.EventAvailable, "Booking", session.screen == Screen.Booking) { session.go(Screen.Booking) }
                    SectionLabel("Intel")
                    RailItem(Icons.Filled.TravelExplore, "OSINT", session.screen == Screen.Osint) { session.go(Screen.Osint) }
                    RailItem(Icons.Filled.Terminal, "CToS tools", session.screen == Screen.Ctos) { session.go(Screen.Ctos) }
                    RailItem(Icons.Filled.Radar, "Live Intel", session.screen == Screen.LiveIntel) { session.go(Screen.LiveIntel) }
                    RailItem(Icons.Filled.Analytics, "Analytics", session.screen == Screen.Analytics) { session.go(Screen.Analytics) }
                    SectionLabel("System")
                    RailItem(Icons.Filled.Settings, "Settings", session.screen == Screen.Settings) { session.go(Screen.Settings) }
                    RailItem(Icons.Filled.Info, "About", session.screen == Screen.About) { session.go(Screen.About) }
                }
                PlainScrollbar(railScroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
            }
            if (session.pollEvents > 0) {
                Text(
                    "${session.pollEvents} update(s) arrived while the app is open (self-hosted poll).",
                    style = MaterialTheme.typography.labelSmall,
                    color = SentinelMuted,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = {
                scope.launch { runCatching { session.api.logout() }; session.signOutLocal() }
            }) {
                Icon(Icons.Filled.Logout, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(8.dp))
                Text("Sign out")
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(SentinelOutline))
        Box(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
            Column(Modifier.fillMaxSize()) {
                val upd = session.update
                if (upd is DesktopUpdateCheck.Result.Available && !session.updateDismissed) {
                    SentinelCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), tier = CardTier.TOP) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "Command Desktop ${upd.versionName} is available — you are on ${DesktopVersion.NAME}.",
                                    fontWeight = FontWeight.SemiBold,
                                )
                                upd.notes?.takeIf { it.isNotBlank() }?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, color = SentinelMuted)
                                }
                            }
                            Button(onClick = {
                                openUrl(upd.downloadUrl ?: DesktopUpdateCheck.PRODUCTS_PAGE_URL)
                            }) { Text("Get the update") }
                            TextButton(onClick = { session.updateDismissed = true }) { Text("Later") }
                        }
                    }
                }
                session.notice?.let {
                    SentinelCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), tier = CardTier.TOP) {
                        Text(it, Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
                    }
                }
                when (session.screen) {
                    Screen.Today -> TodayScreen(session)
                    Screen.Dashboard -> DashboardScreen(session)
                    Screen.Clients -> ClientsScreen(session)
                    Screen.ClientDetail -> ClientDetailScreen(session)
                    Screen.Tickets -> TicketsScreen(session)
                    Screen.TicketDetail -> TicketDetailScreen(session)
                    Screen.Money -> MoneyScreen(session)
                    Screen.Booking -> BookingScreen(session)
                    Screen.Osint -> OsintScreen(session)
                    Screen.Ctos -> CtosScreen(session)
                    Screen.LiveIntel -> LiveIntelScreen(session)
                    Screen.Analytics -> AnalyticsScreen(session)
                    Screen.Settings -> SettingsScreen(session, session.store)
                    Screen.About -> AboutScreen(session.store)
                }
            }
        }
    }
}

@Composable
fun PinUnlock(store: DesktopStore, onUnlock: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun submit() {
        if (store.checkPin(pin)) onUnlock() else error = "That PIN does not match."
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        SentinelCard(Modifier.widthIn(max = 430.dp).fillMaxWidth().padding(20.dp), tier = CardTier.BASE) {
            Column(
                Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    painterResource("images/sentinel_logo.jpg"),
                    contentDescription = "Sentinel Safeguard",
                    modifier = Modifier.size(64.dp).clip(MaterialTheme.shapes.medium),
                )
                Text("Unlock Command App", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Enter the PIN for this desktop install. (Desktop unlock is PIN only — no biometrics on desktop.)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SentinelMuted,
                )
                OutlinedTextField(
                    pin, { pin = it },
                    label = { Text("PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus)
                        .onKeyEvent { ev -> if (ev.key == Key.Enter) { submit(); true } else false },
                )
                error?.let { Text(it, color = SentinelDangerBright) }
                Button(onClick = { submit() }, modifier = Modifier.fillMaxWidth()) { Text("Unlock") }
            }
        }
    }
}

@Composable
fun SignIn(session: Session, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(session.store.displayName ?: "") }
    var pass by remember { mutableStateOf("") }
    var challenge by remember { mutableStateOf<String?>(null) }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val deviceName = remember { "Command App Desktop (" + System.getProperty("os.name") + ")" }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    fun finish(result: LoginResult) {
        busy = false
        when (result) {
            is LoginResult.Success -> {
                session.store.deviceToken = result.token
                session.store.displayName = result.displayName ?: name
                session.api.onSignedOut = { session.signOutLocal() }
                scope.launch {
                    runCatching { session.api.me() }
                        .onSuccess { m ->
                            session.me = m
                            m.device?.expiresAt?.takeIf { it > 0 }
                                ?.let { session.store.sessionExpiresAt = it }
                        }
                        .onFailure { error = errText(it) }
                }
                onDone()
            }
            is LoginResult.TotpRequired -> { challenge = result.challenge; error = null }
            is LoginResult.Failed -> error = result.message
        }
    }

    fun trySignIn() {
        if (busy || name.isBlank() || pass.isBlank()) return
        busy = true; error = null
        scope.launch {
            runCatching { session.api.login(name.trim(), pass, deviceName) }
                .onSuccess { finish(it) }
                .onFailure { busy = false; error = errText(it) }
        }
    }

    fun tryVerify() {
        if (busy || code.isBlank()) return
        busy = true; error = null
        val ch = challenge ?: return
        scope.launch {
            runCatching { session.api.completeTotp(ch, code.trim(), deviceName) }
                .onSuccess { finish(it) }
                .onFailure { busy = false; error = errText(it) }
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        SentinelCard(Modifier.widthIn(max = 460.dp).fillMaxWidth().padding(20.dp), tier = CardTier.BASE) {
            Column(
                Modifier.padding(26.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    painterResource("images/sentinel_logo.jpg"),
                    contentDescription = "Sentinel Safeguard",
                    modifier = Modifier.size(72.dp).clip(MaterialTheme.shapes.medium),
                )
                Text("COMMAND", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Sign in to Sentinel Command — the same account and device-token sign-in as the phone app.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SentinelMuted,
                )
                if (challenge == null) {
                    OutlinedTextField(
                        name, { name = it },
                        label = { Text("Display name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                    OutlinedTextField(
                        pass, { pass = it },
                        label = { Text("Passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                            .onKeyEvent { ev -> if (ev.key == Key.Enter) { trySignIn(); true } else false },
                    )
                    error?.let { Text(it, color = SentinelDangerBright) }
                    Button(
                        enabled = !busy && name.isNotBlank() && pass.isNotBlank(),
                        onClick = { trySignIn() },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (busy) "Signing in…" else "Sign in") }
                } else {
                    Text(
                        "Two-factor: enter the 6-digit code from your authenticator.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedTextField(
                        code, { code = it },
                        label = { Text("Code") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                            .onKeyEvent { ev -> if (ev.key == Key.Enter) { tryVerify(); true } else false },
                    )
                    error?.let { Text(it, color = SentinelDangerBright) }
                    Button(
                        enabled = !busy && code.isNotBlank(),
                        onClick = { tryVerify() },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(if (busy) "Verifying…" else "Verify code") }
                    TextButton(onClick = { challenge = null; code = "" }) { Text("Back") }
                }
            }
        }
    }
}

@Composable
fun LoadError(error: String?, retry: () -> Unit) {
    if (error != null) {
        SentinelCard(
            Modifier.fillMaxWidth().padding(bottom = 10.dp),
            tier = CardTier.BASE,
        ) {
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(error, color = SentinelDangerBright, modifier = Modifier.weight(1f))
                TextButton(onClick = retry) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Retry")
                }
            }
        }
    }
}

@Composable
fun TodayScreen(session: Session) {
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<net.sentinelsafeguard.app.data.api.TodayResponse?>(null) }
    var wys by remember { mutableStateOf<Wave161Logic.WysAudio?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    fun load() {
        loading = true
        scope.launch {
            runCatching { session.api.today() }.onSuccess { data = it; error = null }
                .onFailure { error = errText(it) }
            runCatching {
                // The WYS card rides the dashboard payload's
                // whileYouSlept field (owner-only server-side);
                // absence is the gate — no card, no Listen row.
                val dash = session.api.dashboard()
                wys = Wave161Logic.parseWys(dash.whileYouSlept)?.audio
            }
            loading = false
        }
    }
    LaunchedEffect(Unit) { load() }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Today", eyebrow = "Command")
        LoadError(error) { load() }
        if (loading) { CircularProgressIndicator(); return@Column }
        val t = data ?: return@Column
        val listState = rememberLazyListState()
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    StatBand(
                        listOf(
                            StatCell("Outstanding invoices", t.money.outstanding.count.toString()),
                            StatCell("Outstanding", formatUsd(t.money.outstanding.totalCents.toLong())),
                            StatCell("Overdue", t.money.overdue.count.toString()),
                            StatCell("Due this week", t.money.dueThisWeek.count.toString()),
                        ),
                    )
                }
                if (t.briefing.isNotBlank()) {
                    item {
                        SentinelCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                SectionLabel("Briefing")
                                Text(t.briefing, style = MaterialTheme.typography.bodyLarge)
                                wys?.let { WysListen(session, it) }
                            }
                        }
                    }
                } else {
                    item { WysStandalone(session) }
                }
                if (t.newTickets.items.isNotEmpty()) {
                    item { SectionLabel("New tickets") }
                    items(t.newTickets.items) { tk ->
                        SentinelCard(
                            Modifier.fillMaxWidth(),
                            onClick = { session.selectedTicketId = tk.id; session.go(Screen.TicketDetail) },
                        ) {
                            Row(
                                Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("#${tk.id} ${tk.title}", fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${tk.status} · ${tk.priority}${tk.clientName?.let { " · $it" } ?: ""}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SentinelMuted,
                                    )
                                }
                                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = SentinelMuted)
                            }
                        }
                    }
                }
                if (t.overdueCases.items.isNotEmpty()) {
                    item { SectionLabel("Overdue cases") }
                    items(t.overdueCases.items) { c ->
                        SentinelCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                Text(c.title, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${c.status} · due ${c.dueDate ?: "—"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SentinelMuted,
                                )
                            }
                        }
                    }
                }
                if (t.followUps.items.isNotEmpty()) {
                    item { SectionLabel("Follow-ups due") }
                    items(t.followUps.items) { c ->
                        SentinelCard(
                            Modifier.fillMaxWidth(),
                            onClick = { session.selectedClientId = c.id; session.go(Screen.ClientDetail) },
                        ) {
                            Row(
                                Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(c.legalName.ifBlank { c.dba }, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "Next follow-up: ${c.nextFollowUp ?: "—"} · ${c.stage}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SentinelMuted,
                                    )
                                }
                                TierChip(TierLogic.tierOf(c))
                            }
                        }
                    }
                }
                if (t.signinAlerts.items.isNotEmpty()) {
                    item { SectionLabel("Sign-in alerts") }
                    items(t.signinAlerts.items) { a ->
                        SentinelCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                Text("${a.actorName} — ${a.action}")
                                Text(
                                    a.detail ?: "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SentinelMuted,
                                )
                            }
                        }
                    }
                }
                if (t.newTickets.items.isEmpty() && t.overdueCases.items.isEmpty() && t.followUps.items.isEmpty()) {
                    item { Text("Nothing urgent in today's summary.", color = SentinelMuted) }
                }
            }
            LazyScrollbar(listState, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
    }
}

/** WYS Listen — owner-only briefing audio. Real MP3 playback via
 *  the desktop JLayer player; refusals render as the server states
 *  them (Denied = not the owner / not authorized). */
@Composable
fun WysStandalone(session: Session) {
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf("Listen to the latest While You Slept briefing (owner only).") }
    var playing by remember { mutableStateOf(false) }
    SentinelCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SectionLabel("While You Slept — Listen")
            Text(state, style = MaterialTheme.typography.bodyMedium, color = SentinelMuted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !playing, onClick = {
                    state = "Loading audio…"
                    scope.launch {
                        runCatching { session.api.wysAudio() }
                            .onSuccess { body ->
                                when (val r = Wave161Logic.parseWysAudio(body)) {
                                    is Wave161Logic.WysAudioResult.Ready -> {
                                        state = "Playing briefing audio…"
                                        playing = true
                                        Mp3Player.play(r.bytes) { success ->
                                            playing = false
                                            state = if (success) {
                                                "Finished."
                                            } else {
                                                "Playback failed. The briefing audio could not be played on this computer."
                                            }
                                        }
                                    }
                                    Wave161Logic.WysAudioResult.NotGenerated ->
                                        state = "No briefing audio has been generated yet."
                                    Wave161Logic.WysAudioResult.Denied ->
                                        state = "Listen is owner-only — the server refused this account."
                                }
                            }
                            .onFailure { state = errText(it) }
                    }
                }) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Listen")
                }
                if (playing) {
                    OutlinedButton(onClick = { Mp3Player.stop(); playing = false; state = "Stopped." }) {
                        Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Stop")
                    }
                }
            }
        }
    }
}

@Composable
fun WysListen(session: Session, audio: Wave161Logic.WysAudio) {
    if (!audio.available) {
        Text(
            "Briefing audio has not been generated yet.",
            style = MaterialTheme.typography.bodySmall,
            color = SentinelMuted,
        )
        return
    }
    WysStandalone(session)
}

object Mp3Player {
    private var thread: Thread? = null
    @Volatile private var player: javazoom.jl.player.Player? = null
    // Generation guard: stop() bumps this so a user-stopped play
    // does not report an end state over the "Stopped." message.
    @Volatile private var generation: Int = 0

    /** Plays [bytes]; [onEnd] receives true only when playback
     *  actually completed, false when it failed (F5, hunt
     *  2026-11-14 — failures used to be swallowed and reported
     *  as "Finished."). A user stop suppresses the callback. */
    fun play(bytes: ByteArray, onEnd: (Boolean) -> Unit) {
        stop()
        val gen = generation
        thread = Thread {
            var success = false
            try {
                require(bytes.isNotEmpty()) { "Empty audio payload." }
                val p = javazoom.jl.player.Player(java.io.ByteArrayInputStream(bytes))
                player = p
                p.play()
                success = true
            } catch (e: Exception) {
                success = false
            } finally {
                if (gen == generation) onEnd(success)
            }
        }.also { it.isDaemon = true; it.start() }
    }

    fun stop() {
        generation++
        runCatching { player?.close() }
        player = null
    }
}

@Composable
fun DashboardScreen(session: Session) {
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<net.sentinelsafeguard.app.data.api.DashboardResponse?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    fun load() {
        scope.launch {
            runCatching { session.api.dashboard() }.onSuccess { data = it; error = null }
                .onFailure { error = errText(it) }
        }
    }
    LaunchedEffect(Unit) { load() }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Dashboard", eyebrow = "Command")
        LoadError(error) { load() }
        val d = data ?: run { CircularProgressIndicator(); return@Column }
        val listState = rememberLazyListState()
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    StatBand(
                        listOfNotNull(
                            d.tickets?.let { StatCell("Open tickets", it.openTotal.toString()) },
                            d.clients?.let { StatCell("Clients", it.total.toString()) },
                            d.cases?.let { StatCell("Cases", it.total.toString()) },
                            d.invoices?.let { StatCell("Invoices", it.count.toString()) },
                        ),
                    )
                }
                d.tickets?.let { tk ->
                    item {
                        SentinelCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                SectionLabel("Tickets")
                                BreakdownRow("Open total", tk.openTotal.toString())
                                BreakdownRow("Unassigned", tk.unassigned.toString())
                                for (p in tk.byPriority) BreakdownRow(p.priority, p.count.toString())
                                for (st in tk.byStatus) BreakdownRow(st.status, st.count.toString())
                            }
                        }
                    }
                }
                d.clients?.let { cl ->
                    item {
                        SentinelCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                SectionLabel("Clients")
                                BreakdownRow("Total", cl.total.toString())
                                BreakdownRow("Pipeline value", formatUsd(cl.pipelineValueCents.toLong()))
                                for (st in cl.byStage) BreakdownRow(st.stage, st.count.toString())
                            }
                        }
                    }
                }
                d.cases?.let { cs ->
                    item {
                        SentinelCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                SectionLabel("Cases")
                                BreakdownRow("Total", cs.total.toString())
                                BreakdownRow("Overdue", cs.overdue.toString())
                                BreakdownRow("Unassigned", cs.unassigned.toString())
                            }
                        }
                    }
                }
                d.invoices?.let { inv ->
                    item {
                        SentinelCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                SectionLabel("Invoices")
                                BreakdownRow("Count", inv.count.toString())
                                BreakdownRow("Drafts", inv.draftCount.toString())
                                BreakdownRow("Outstanding", inv.outstanding.count.toString())
                                BreakdownRow("Overdue", inv.overdue.count.toString())
                            }
                        }
                    }
                }
                if (d.attention.isNotEmpty()) {
                    item { SectionLabel("Needs attention") }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (a in d.attention) {
                                StatusChip("${a.kind}: ${a.count}", ChipTone.WARN)
                            }
                        }
                    }
                }
            }
            LazyScrollbar(listState, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
    }
}

/** Label left, tabular value right — dashboard breakdown rows. */
@Composable
private fun BreakdownRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = SentinelMuted, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

/** Label/value row for detail screens. */
@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(
            label.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = SentinelMuted,
            modifier = Modifier.width(130.dp),
        )
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun ClientsScreen(session: Session) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<net.sentinelsafeguard.app.data.api.Client>>(emptyList()) }
    var total by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    fun load() {
        scope.launch {
            runCatching { session.api.clients(query.ifBlank { null }) }
                .onSuccess { rows = it.items; total = it.total; error = null }
                .onFailure { error = errText(it) }
        }
    }
    LaunchedEffect(Unit) { load() }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Clients ($total)", eyebrow = "Work")
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                query, { query = it },
                label = { Text("Search clients") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(onClick = { load() }) {
                Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("Search")
            }
        }
        Spacer(Modifier.height(10.dp))
        LoadError(error) { load() }
        val listState = rememberLazyListState()
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(rows) { c ->
                    SentinelCard(
                        Modifier.fillMaxWidth(),
                        onClick = { session.selectedClientId = c.id; session.go(Screen.ClientDetail) },
                    ) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    c.legalName.ifBlank { c.dba.ifBlank { "Client #${c.id}" } },
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    "${c.stage} · ${c.status}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SentinelMuted,
                                )
                                if (c.contactName.isNotBlank()) {
                                    Text(
                                        c.contactName + if (c.email.isNotBlank()) " · ${c.email}" else "",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SentinelMuted,
                                    )
                                }
                            }
                            TierChip(TierLogic.tierOf(c))
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = SentinelMuted)
                        }
                    }
                }
            }
            LazyScrollbar(listState, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
    }
}

@Composable
fun ClientDetailScreen(session: Session) {
    val scope = rememberCoroutineScope()
    val id = session.selectedClientId
    var client by remember { mutableStateOf<net.sentinelsafeguard.app.data.api.Client?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var tierMsg by remember { mutableStateOf<String?>(null) }
    fun load() {
        if (id == null) return
        scope.launch {
            runCatching { session.api.client(id) }.onSuccess { client = it; error = null }
                .onFailure { error = errText(it) }
        }
    }
    LaunchedEffect(id) { load() }
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(onClick = { session.back() }) { Text("← Back to clients") }
            LoadError(error) { load() }
            val c = client ?: run { CircularProgressIndicator(); return@Column }
            ScreenHeader(c.legalName.ifBlank { c.dba }, eyebrow = "Client")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusChip(c.stage, ChipTone.NEUTRAL)
                StatusChip(c.status, ChipTone.NEUTRAL)
                TierChip(TierLogic.tierOf(c))
            }
            SentinelCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    if (c.contactName.isNotBlank()) {
                        DetailRow("Contact", c.contactName + if (c.contactTitle.isNotBlank()) " (${c.contactTitle})" else "")
                    }
                    if (c.email.isNotBlank()) DetailRow("Email", c.email)
                    if (c.phone.isNotBlank()) DetailRow("Phone", c.phone)
                    val addr = listOf(c.street, c.city, c.state, c.zip).filter { it.isNotBlank() }.joinToString(", ")
                    if (addr.isNotBlank()) DetailRow("Address", addr)
                    if (c.type.isNotBlank()) DetailRow("Type", c.type)
                    if (c.industry.isNotBlank()) DetailRow("Industry", c.industry)
                    if (c.notes.isNotBlank()) DetailRow("Notes", c.notes)
                }
            }
            // Tier grant — OWNER only, same gate as the phone: the
            // control renders only for the OWNER role, writes via
            // POST /api/app/clients/{id}/tier, and the server's
            // refusal message renders verbatim.
            val role = session.me?.user?.role ?: ""
            if (role.equals("OWNER", ignoreCase = true)) {
                SentinelCard(Modifier.fillMaxWidth(), tier = CardTier.TOP) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionLabel("Tier (owner only)")
                        Text(
                            "Current tier: ${c.tierState.ifBlank { "standard" }} — ${TierLogic.chargeNote(TierLogic.tierOf(c))}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (tier in listOf("family", "friends", "standard")) {
                                val isCurrent = c.tierState.equals(tier, ignoreCase = true) ||
                                    (tier == "standard" && c.tierState.isBlank())
                                val onClick: () -> Unit = {
                                    scope.launch {
                                        runCatching { session.api.setClientTier(c.id, tier) }
                                            .onSuccess { client = it; tierMsg = "Tier set to $tier." }
                                            .onFailure { tierMsg = errText(it) }
                                    }
                                }
                                if (isCurrent) {
                                    Button(onClick = onClick) { Text(tier.replaceFirstChar { it.uppercase() }) }
                                } else {
                                    OutlinedButton(onClick = onClick) { Text(tier.replaceFirstChar { it.uppercase() }) }
                                }
                            }
                        }
                        tierMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = SentinelMuted) }
                    }
                }
            }
        }
        PlainScrollbar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

@Composable
fun TicketsScreen(session: Session) {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<net.sentinelsafeguard.app.data.api.Ticket>>(emptyList()) }
    var total by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    fun load() {
        scope.launch {
            runCatching { session.api.tickets() }.onSuccess { rows = it.items; total = it.total; error = null }
                .onFailure { error = errText(it) }
        }
    }
    LaunchedEffect(Unit) { load() }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Tickets ($total)", eyebrow = "Work")
        LoadError(error) { load() }
        val listState = rememberLazyListState()
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(rows) { t ->
                    SentinelCard(
                        Modifier.fillMaxWidth(),
                        onClick = { session.selectedTicketId = t.id; session.go(Screen.TicketDetail) },
                    ) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("#${t.id} ${t.title}", fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${t.status} · ${t.category}${t.clientName?.let { " · $it" } ?: ""}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SentinelMuted,
                                )
                            }
                            if (t.priority.isNotBlank()) {
                                StatusChip(t.priority, priorityTone(t.priority))
                            }
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = SentinelMuted)
                        }
                    }
                }
            }
            LazyScrollbar(listState, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
    }
}

/** Priority → chip tone: hot priorities read as danger, low as
 *  neutral; everything else neutral (no invented semantics). */
private fun priorityTone(priority: String): ChipTone = when {
    priority.contains("urgent", ignoreCase = true) ||
        priority.contains("critical", ignoreCase = true) ||
        priority.contains("high", ignoreCase = true) -> ChipTone.BAD
    else -> ChipTone.NEUTRAL
}

@Composable
fun TicketDetailScreen(session: Session) {
    val scope = rememberCoroutineScope()
    val id = session.selectedTicketId
    var ticket by remember { mutableStateOf<net.sentinelsafeguard.app.data.api.Ticket?>(null) }
    var note by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    fun load() {
        if (id == null) return
        scope.launch {
            runCatching { session.api.ticket(id) }.onSuccess { ticket = it; error = null }
                .onFailure { error = errText(it) }
        }
    }
    LaunchedEffect(id) { load() }
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(onClick = { session.back() }) { Text("← Back to tickets") }
            LoadError(error) { load() }
            val t = ticket ?: run { CircularProgressIndicator(); return@Column }
            ScreenHeader("#${t.id} ${t.title}", eyebrow = "Ticket")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusChip(t.status, ChipTone.NEUTRAL)
                if (t.priority.isNotBlank()) StatusChip(t.priority, priorityTone(t.priority))
                if (t.category.isNotBlank()) StatusChip(t.category, ChipTone.NEUTRAL)
            }
            SentinelCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    DetailRow("Opened", t.openedDate)
                    t.dueDate?.let { DetailRow("Due", it) }
                    t.clientName?.let { DetailRow("Client", it) }
                    if (t.notes.isNotBlank()) DetailRow("Notes", t.notes)
                }
            }
            SentinelCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionLabel("Add a note")
                    OutlinedTextField(
                        note, { note = it },
                        label = { Text("Note") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(enabled = note.isNotBlank(), onClick = {
                        scope.launch {
                            runCatching { session.api.addTicketNote(t.id, note) }
                                .onSuccess { ticket = it; note = ""; msg = "Note added." }
                                .onFailure { msg = errText(it) }
                        }
                    }) { Text("Add note") }
                    msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = SentinelMuted) }
                }
            }
        }
        PlainScrollbar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

@Composable
fun MoneyScreen(session: Session) {
    val scope = rememberCoroutineScope()
    var invoices by remember { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    fun load() {
        scope.launch {
            runCatching { session.api.invoices() }.onSuccess { invoices = it; error = null }
                .onFailure { error = errText(it) }
            // F4 (hunt 2026-11-14): the moneyDesk() call that used
            // to ride along here discarded its result — a dead
            // authenticated call on every visit. Removed.
        }
    }
    LaunchedEffect(Unit) { load() }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Money desk — invoices", eyebrow = "Work")
        LoadError(error) { load() }
        val d = invoices ?: run { CircularProgressIndicator(); return@Column }
        val rows = Phase3Logic.arr(d, "invoices")
        if (rows.isEmpty()) {
            SentinelCard(Modifier.fillMaxWidth()) {
                Text(
                    "No invoices in the current payload.",
                    Modifier.padding(14.dp),
                    color = SentinelMuted,
                )
            }
        } else {
            val listState = rememberLazyListState()
            Box(Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(rows) { inv ->
                        SentinelCard(Modifier.fillMaxWidth()) {
                            Row(
                                Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        Phase3Logic.str(inv, "number").ifBlank { "Invoice #${Phase3Logic.int(inv, "id")}" },
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        "${Phase3Logic.str(inv, "clientName")}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SentinelMuted,
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        // F4: keep the cents — the
                                        // shared formatUsd does the
                                        // dollars.cents formatting.
                                        formatUsd(Phase3Logic.long(inv, "totalCents") ?: 0),
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    val st = Phase3Logic.str(inv, "status")
                                    if (st.isNotBlank()) {
                                        StatusChip(st, if (st.contains("overdue", true)) ChipTone.BAD else ChipTone.NEUTRAL)
                                    }
                                }
                            }
                        }
                    }
                }
                LazyScrollbar(listState, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
            }
        }
    }
}

/** "Before the visit" prep lines for a service/booking payload —
 *  the phone's PrepBlock read through the shared Wave161Logic;
 *  absent prep renders nothing, no filler. */
@Composable
private fun PrepLines(holder: JsonObject) {
    val lines = Wave161Logic.prepLines(holder, "en") ?: return
    Column(Modifier.padding(top = 4.dp)) {
        Text("Before the visit", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        for (line in lines) {
            Text("• $line", style = MaterialTheme.typography.bodyMedium, color = SentinelMuted)
        }
    }
}

/**
 * Booking admin — REAL layout (1.1.0 replaces the generic JSON
 * dump): the same booking-admin payload the phone renders
 * (availability, services, bookings, staff warnings), structured
 * as sections and rows with the server's own values. Read-only
 * on desktop, as in 1.0.x — the manage actions stay on the phone
 * and web; nothing here invents data the payload does not carry.
 */
@Composable
fun BookingScreen(session: Session) {
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    fun load() {
        scope.launch {
            runCatching { session.api.bookingAdmin() }.onSuccess { data = it; error = null }
                .onFailure { error = errText(it) }
        }
    }
    LaunchedEffect(Unit) { load() }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Booking", eyebrow = "Work — schedule admin")
        LoadError(error) { load() }
        val d = data ?: run { CircularProgressIndicator(); return@Column }
        val scroll = rememberScrollState()
        Box(Modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxSize().verticalScroll(scroll).padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val warnings = Phase3Logic.arrRaw(d, "staffAvailabilityWarnings")
                    .mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
                for (w in warnings) {
                    SentinelCard(Modifier.fillMaxWidth(), tier = CardTier.HIGH) {
                        Text(
                            w,
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
                SectionLabel("Availability")
                val availability = Phase3Logic.arr(d, "availability")
                if (availability.isEmpty()) {
                    Text("No availability set.", color = SentinelMuted)
                } else {
                    for (slot in availability) {
                        SentinelCard(Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                Text(
                                    "${Phase3Logic.str(slot, "weekdayLabel")} · " +
                                        "${Phase3Logic.str(slot, "startTime")}–${Phase3Logic.str(slot, "endTime")}",
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    Phase3Logic.str(slot, "staffName"),
                                    color = SentinelMuted,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
                SectionLabel("Services")
                val services = Phase3Logic.arr(d, "services")
                if (services.isEmpty()) {
                    Text("No services.", color = SentinelMuted)
                } else {
                    for (service in services) {
                        SentinelCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        Phase3Logic.str(service, "name"),
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        "${Phase3Logic.str(service, "durationMinutes")} min",
                                        color = SentinelMuted,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    if (Phase3Logic.bool(service, "active") == false) {
                                        Spacer(Modifier.width(8.dp))
                                        StatusChip("inactive", ChipTone.WARN)
                                    }
                                }
                                PrepLines(service)
                            }
                        }
                    }
                }
                SectionLabel("Bookings")
                val bookings = Phase3Logic.arr(d, "bookings")
                if (bookings.isEmpty()) {
                    Text("No bookings.", color = SentinelMuted)
                } else {
                    for (booking in bookings) {
                        SentinelCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        Phase3Logic.str(booking, "name"),
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    val st = Phase3Logic.str(booking, "status")
                                    if (st.isNotBlank()) StatusChip(st, ChipTone.NEUTRAL)
                                }
                                Text(
                                    "${Phase3Logic.str(booking, "serviceName")} · " +
                                        "${Phase3Logic.str(booking, "date")} ${Phase3Logic.str(booking, "startTime")}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SentinelMuted,
                                )
                                PrepLines(booking)
                            }
                        }
                    }
                }
            }
            PlainScrollbar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
    }
}

@Composable
fun OsintScreen(session: Session) {
    val scope = rememberCoroutineScope()
    var workspace by remember { mutableStateOf<JsonObject?>(null) }
    var value by remember { mutableStateOf("") }
    var purpose by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<JsonObject?>(null) }
    var resultNote by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    // F3 (hunt 2026-11-14): the type the detect call reports for
    // the CURRENT value — "Run search" must send this, not a
    // hardcoded "domain".
    var detectedType by remember { mutableStateOf<String?>(null) }
    var detectedFor by remember { mutableStateOf<String?>(null) }
    fun extractDetectedType(det: JsonObject): String? {
        for (key in listOf("type", "detectedType", "detected_type")) {
            val t = Phase3Logic.str(det, key)
            if (t.isNotBlank()) return t
        }
        val candidates = Phase3Logic.arrRaw(det, "candidates")
            .mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
            .filter { it.isNotBlank() }
        return candidates.firstOrNull()
    }
    LaunchedEffect(Unit) {
        runCatching { session.api.osintWorkspace() }.onSuccess { workspace = it }
            .onFailure { error = errText(it) }
    }
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ScreenHeader("OSINT", eyebrow = "Intel")
            LoadError(error) {}
            val ws = workspace
            if (ws != null) {
                val keySources = Phase3Logic.obj(ws, "keySources")
                SentinelCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionLabel("Source API keys")
                        Text(
                            "Status only — values are set in web Command settings, never here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SentinelMuted,
                        )
                        if (keySources == null) {
                            Text("Status unavailable", color = SentinelMuted)
                        } else {
                            for ((k, v) in keySources.entries) {
                                val prim = v as? kotlinx.serialization.json.JsonPrimitive
                                val configured = prim?.content == "true"
                                val isBool = prim?.isString == false
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(k, modifier = Modifier.weight(1f))
                                    when {
                                        !isBool -> StatusChip("Status unavailable", ChipTone.NEUTRAL)
                                        configured -> StatusChip("Configured", ChipTone.GOOD)
                                        else -> StatusChip("Not configured", ChipTone.WARN)
                                    }
                                }
                            }
                        }
                    }
                }
                val types = Phase3Logic.arrRaw(ws, "types")
                Text(
                    "Tool types from the workspace: ${types.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = SentinelMuted,
                )
            }
            SentinelCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionLabel("New search")
                    OutlinedTextField(
                        value, { value = it; detectedType = null; detectedFor = null },
                        label = { Text("Identifier (email, domain, username, IP…)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        purpose, { purpose = it },
                        label = { Text("Purpose note (required by the server)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (detectedType != null && detectedFor == value.trim()) {
                        Text(
                            "Detected type: $detectedType",
                            style = MaterialTheme.typography.bodySmall,
                            color = SentinelMuted,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(enabled = value.isNotBlank(), onClick = {
                            scope.launch {
                                runCatching { session.api.osintDetect(value.trim()) }
                                    .onSuccess {
                                        detectedType = extractDetectedType(it)
                                        detectedFor = value.trim()
                                        result = it
                                        resultNote = null
                                    }
                                    .onFailure { resultNote = errText(it) }
                            }
                        }) { Text("Detect type") }
                        Button(enabled = value.isNotBlank() && purpose.isNotBlank(), onClick = {
                            scope.launch {
                                // Use the detected type for this exact value;
                                // detect first when it has not been run (or the
                                // value changed since it ran). "domain" remains
                                // only as the last-resort fallback when the
                                // server reports no type at all.
                                var typeToSend = detectedType?.takeIf { detectedFor == value.trim() }
                                if (typeToSend == null) {
                                    runCatching { session.api.osintDetect(value.trim()) }
                                        .onSuccess {
                                            typeToSend = extractDetectedType(it)
                                            detectedType = typeToSend
                                            detectedFor = value.trim()
                                        }
                                }
                                val body = buildJsonObject {
                                    put("type", typeToSend ?: "domain")
                                    put("value", value.trim())
                                    put("purpose", purpose.trim())
                                }
                                runCatching { session.api.osintCreateSearch(body) }
                                    .onSuccess { result = it; resultNote = "Search queued." }
                                    .onFailure { resultNote = errText(it) }
                            }
                        }) { Text("Run search") }
                    }
                    Text(
                        "Searches run through the server's authorization gate; refusals render in the server's own words. " +
                            "Hits are possible matches — identity is not verified.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SentinelMuted,
                    )
                }
            }
            resultNote?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = SentinelMuted)
            }
            result?.let { r ->
                WellCard(Modifier.fillMaxWidth()) {
                    Box(Modifier.padding(14.dp)) { JsonTree(r) }
                }
            }
        }
        PlainScrollbar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

@Composable
fun CtosScreen(session: Session) {
    val scope = rememberCoroutineScope()
    var workspace by remember { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var detail by remember { mutableStateOf<JsonObject?>(null) }
    var detailMsg by remember { mutableStateOf<String?>(null) }
    var newCaseTitle by remember { mutableStateOf("") }
    fun load() {
        scope.launch {
            runCatching { session.api.ctosWorkspace() }.onSuccess { workspace = it; error = null }
                .onFailure { error = errText(it) }
        }
    }
    LaunchedEffect(Unit) { load() }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("CToS tools + cases", eyebrow = "Intel")
        LoadError(error) { load() }
        val ws = workspace ?: run { CircularProgressIndicator(); return@Column }
        val casesTotal = Phase3Logic.int(ws, "casesTotal")
        val findingsTotal = Phase3Logic.int(ws, "findingsTotal")
        StatBand(
            listOf(
                StatCell("Cases", casesTotal?.toString() ?: "—"),
                StatCell("Findings", findingsTotal?.toString() ?: "—"),
            ),
        )
        Text(
            "Server totals, creator-scoped as the server sends them.",
            style = MaterialTheme.typography.bodySmall,
            color = SentinelMuted,
            modifier = Modifier.padding(top = 6.dp),
        )
        val toolMetas = net.sentinelsafeguard.app.ui.CtosLogic.parseTools(ws)
        if (toolMetas.isNotEmpty()) {
            SectionLabel("Tools in the server registry (${toolMetas.size})")
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                for (tool in toolMetas.take(10)) StatusChip(tool.name, ChipTone.NEUTRAL)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                newCaseTitle, { newCaseTitle = it },
                label = { Text("New case title") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(enabled = newCaseTitle.isNotBlank(), onClick = {
                scope.launch {
                    runCatching {
                        session.api.ctosCreateCase(buildJsonObject { put("title", newCaseTitle.trim()) })
                    }.onSuccess { newCaseTitle = ""; detailMsg = "Case created."; detail = null; load() }
                        .onFailure { detailMsg = errText(it) }
                }
            }) { Text("Create case") }
        }
        Spacer(Modifier.height(10.dp))
        val cases = Phase3Logic.arr(ws, "cases")
        val listState = rememberLazyListState()
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(cases) { c ->
                    val cid = Phase3Logic.int(c, "id") ?: 0
                    SentinelCard(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    Phase3Logic.str(c, "title").ifBlank { "Case #$cid" },
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    Phase3Logic.str(c, "status"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SentinelMuted,
                                )
                            }
                            TextButton(onClick = {
                                scope.launch {
                                    runCatching { session.api.ctosCase(cid) }
                                        .onSuccess { detail = it; detailMsg = null }
                                        .onFailure {
                                            // 1.7.4 case-scoping dialect: an unknown /
                                            // not-yours case answers 403 with the
                                            // server's sentence — render it as the
                                            // deleted-case end state, not an error dump.
                                            detail = null; detailMsg = errText(it); load()
                                        }
                                }
                            }) { Text("Open") }
                            TextButton(onClick = {
                                scope.launch {
                                    runCatching { session.api.ctosDeleteCase(cid) }
                                        .onSuccess { detailMsg = "Case deleted."; detail = null; load() }
                                        .onFailure { detailMsg = errText(it) }
                                }
                            }) { Text("Delete") }
                        }
                    }
                }
                detailMsg?.let { d ->
                    item { Text(d, style = MaterialTheme.typography.bodyMedium, color = SentinelMuted) }
                }
                detail?.let { d ->
                    item {
                        WellCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    SectionLabel("Case detail")
                                    Spacer(Modifier.weight(1f))
                                    TextButton(onClick = { detail = null }) { Text("Close") }
                                }
                                JsonTree(d)
                            }
                        }
                    }
                }
            }
            LazyScrollbar(listState, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
    }
}

@Composable
fun LiveIntelScreen(session: Session) {
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf("Threat") }
    var markers by remember { mutableStateOf<List<IntelMapLogic.MapMarkerModel>>(emptyList()) }
    var caption by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    fun load(which: String) {
        tab = which
        scope.launch {
            when (which) {
                "Threat" -> runCatching { session.api.liveThreatData() }
                    .onSuccess {
                        val m = IntelMapLogic.parseThreat(it)
                        markers = m.markers
                        caption = "Threat: ${m.attacksToday} attacks today from ${m.sourcesToday} sources" +
                            if (m.stale) " · STALE" else ""
                        error = null
                    }.onFailure { error = errText(it) }
                "Geo" -> runCatching { session.api.liveGeoData() }
                    .onSuccess {
                        val m = IntelMapLogic.parseGeo(it)
                        markers = m.spots
                        caption = "Geo hotspots placed by headline location (the payload carries no coordinates — labeled, as on the phone)."
                        error = null
                    }.onFailure { error = errText(it) }
                else -> runCatching { session.api.liveFlights() }
                    .onSuccess {
                        val m = IntelMapLogic.parseFlights(it)
                        markers = m.aircraft
                        caption = "Flights: aircraft from the live ambient feed."
                        error = null
                    }.onFailure { error = errText(it) }
            }
        }
    }
    LaunchedEffect(Unit) { load("Threat") }
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ScreenHeader("Live Intel", eyebrow = "Intel")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (t in listOf("Threat", "Geo", "Flights")) {
                    if (tab == t) Button(onClick = {}) { Text(t) }
                    else OutlinedButton(onClick = { load(t) }) { Text(t) }
                }
            }
            LoadError(error) { load(tab) }
            if (caption.isNotBlank()) {
                Text(caption, style = MaterialTheme.typography.bodyMedium, color = SentinelMuted)
            }
            TileMap(
                markers = markers,
                center = if (tab == "Flights") IntelMapLogic.KC_CENTER else IntelMapLogic.WORLD_CENTER,
                initialZoom = if (tab == "Flights") 8 else 2,
                cacheDir = DesktopStore.configDir(),
            )
            if (markers.isNotEmpty()) {
                SectionLabel("Markers")
                for (m in markers.take(12)) {
                    Text("• ${m.title}", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        PlainScrollbar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

@Composable
fun AnalyticsScreen(session: Session) {
    val scope = rememberCoroutineScope()
    var stats by remember { mutableStateOf<AnalyticsLogic.Stats?>(null) }
    var text by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    fun load() {
        scope.launch {
            runCatching { session.api.analytics() }
                .onSuccess { body ->
                    when (val state = AnalyticsLogic.parse(body)) {
                        is AnalyticsLogic.State.Available -> { stats = state.stats; text = null }
                        is AnalyticsLogic.State.Unavailable -> { stats = null; text = "Analytics unavailable: ${state.reason}" }
                        AnalyticsLogic.State.Unauthorized -> { stats = null; text = "Analytics is admin-only — the server refused this account." }
                        AnalyticsLogic.State.Malformed -> { stats = null; text = "Analytics payload could not be read." }
                    }
                    error = null
                }
                .onFailure {
                    text = if (it is ApiException && it.status == 403) {
                        "Analytics is admin-only — the server refused this account (403)."
                    } else null
                    error = if (text == null) errText(it) else null
                }
        }
    }
    LaunchedEffect(Unit) { load() }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ScreenHeader("Website analytics", eyebrow = "Intel")
        LoadError(error) { load() }
        val s = stats
        if (s != null) {
            StatBand(
                listOf(
                    StatCell("Visitors", s.visitors.toString()),
                    StatCell("Pageviews", s.pageviews.toString()),
                    StatCell("Visits", s.visits.toString()),
                    StatCell("Active now", s.activeVisitors.toString()),
                ),
            )
            Text(
                "Period: ${s.periodDays} day(s)",
                style = MaterialTheme.typography.bodySmall,
                color = SentinelMuted,
            )
            if (s.topPages.isNotEmpty()) {
                SectionLabel("Top pages")
                for (p in s.topPages) {
                    SentinelCard(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(p.label, modifier = Modifier.weight(1f))
                            Text(p.count.toString(), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        } else {
            Text(text ?: "Loading…", color = SentinelMuted)
        }
    }
}

@Composable
fun SettingsScreen(session: Session, store: DesktopStore) {
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ScreenHeader("Settings", eyebrow = "System")
            SentinelCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel("Account")
                    Text(
                        "${session.me?.user?.displayName ?: ""} · Role: ${session.me?.user?.role ?: ""}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "Signed in to ${AppConfig.api.baseUrl} with a device token (same model as the phone).",
                        style = MaterialTheme.typography.bodySmall,
                        color = SentinelMuted,
                    )
                }
            }
            SentinelCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel("Updates")
                    Text(
                        "This build: Command Desktop ${DesktopVersion.NAME}. The app checks the Sentinel versions feed and recommends an update when a newer desktop build is published; the update itself is handed off to the downloads page.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    when (val u = session.update) {
                        is DesktopUpdateCheck.Result.Available -> {
                            Text(
                                "Version ${u.versionName} is available.",
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                            u.notes?.takeIf { it.isNotBlank() }?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = SentinelMuted)
                            }
                            Button(onClick = {
                                openUrl(u.downloadUrl ?: DesktopUpdateCheck.PRODUCTS_PAGE_URL)
                            }) { Text("Get the update") }
                        }
                        DesktopUpdateCheck.Result.Current ->
                            Text("You are on the latest published desktop build.", color = SentinelMuted)
                        DesktopUpdateCheck.Result.NoSignal ->
                            Text(
                                "The feed does not carry a desktop row yet — desktop builds are published on the downloads page.",
                                color = SentinelMuted,
                            )
                        is DesktopUpdateCheck.Result.Failed ->
                            Text("The last check could not reach the feed. Try again below.", color = SentinelMuted)
                        null -> Text("Not checked yet this session.", color = SentinelMuted)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            enabled = !checking,
                            onClick = {
                                checking = true
                                scope.launch {
                                    val r = withContext(Dispatchers.IO) {
                                        DesktopUpdateCheck.fetch(DesktopVersion.NAME)
                                    }
                                    session.update = r
                                    session.updateDismissed = false
                                    checking = false
                                }
                            },
                        ) { Text(if (checking) "Checking…" else "Check for updates") }
                        TextButton(onClick = { openUrl(DesktopUpdateCheck.PRODUCTS_PAGE_URL) }) {
                            Text("Open the downloads page")
                        }
                    }
                }
            }
            SentinelCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel("Desktop PIN lock")
                    Text(
                        if (store.hasPin()) "A PIN is set for this desktop install. Unlock is PIN only — there is no biometric row on desktop."
                        else "No PIN set. Set one to lock this desktop install at launch (PIN only — no biometrics on desktop).",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedTextField(
                        pin, { pin = it },
                        label = { Text("New PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(enabled = pin.length >= 4, onClick = { store.setPin(pin); pin = ""; msg = "PIN set." }) { Text("Set PIN") }
                        if (store.hasPin()) {
                            OutlinedButton(onClick = { store.clearPin(); msg = "PIN removed." }) { Text("Remove PIN") }
                        }
                    }
                    msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = SentinelMuted) }
                }
            }
            SentinelCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel("Notifications")
                    Text(
                        "While this app is open it checks for Command updates about once a minute (self-hosted poll). Nothing is delivered while the app is closed.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
        PlainScrollbar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

@Composable
fun AboutScreen(store: DesktopStore) {
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ScreenHeader("About", eyebrow = "System")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painterResource("images/sentinel_logo.jpg"),
                    contentDescription = "Sentinel Safeguard",
                    modifier = Modifier.size(56.dp).clip(MaterialTheme.shapes.medium),
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        "Command App — Desktop edition ${DesktopVersion.NAME}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "Sentinel Safeguard LLC",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SentinelMuted,
                    )
                }
            }
            Text(
                "The desktop client of Sentinel Command, speaking to the same production host and the same /api/app/* device-token API as the phone app — and, since 1.1.0, wearing the same Emerald Depth design.",
                style = MaterialTheme.typography.bodyMedium,
            )
            SentinelCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel("Credential storage")
                    Text(
                        if (DesktopStore.osKeyStorageActive) {
                            "OS key storage is ACTIVE on this machine (Windows DPAPI / Linux Secret Service): your device token is protected by the operating system."
                        } else {
                            "OS key storage is NOT available on this machine: your device token is encrypted with AES-256-GCM under a key kept in a permissions-locked (0600) file in this user's config folder (${DesktopStore.configDir()})."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Text(
                "Maps: OpenStreetMap tiles, © OpenStreetMap contributors. Briefing audio playback: JLayer (pure-Java MP3).",
                style = MaterialTheme.typography.bodySmall,
                color = SentinelMuted,
            )
        }
        PlainScrollbar(scroll, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

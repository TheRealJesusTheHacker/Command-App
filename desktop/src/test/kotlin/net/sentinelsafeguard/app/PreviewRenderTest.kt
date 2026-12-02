package net.sentinelsafeguard.app

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import java.io.File
import net.sentinelsafeguard.app.data.DesktopStore
import net.sentinelsafeguard.app.data.api.HttpRequest
import net.sentinelsafeguard.app.data.api.HttpResponse
import net.sentinelsafeguard.app.data.api.HttpTransport
import net.sentinelsafeguard.app.data.api.MeResponse
import net.sentinelsafeguard.app.data.api.User
import net.sentinelsafeguard.app.desktop.CommandDesktopTheme
import net.sentinelsafeguard.app.desktop.CommandShell
import net.sentinelsafeguard.app.desktop.DesktopApp
import net.sentinelsafeguard.app.desktop.Screen
import net.sentinelsafeguard.app.desktop.Session
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Preview-render harness (Desktop 1.1.0 makeover): composes the
 * REAL release composables offscreen — the genuine sign-in card
 * and the genuine signed-in frame (CommandShell) around a
 * fake-transport session fed with canned SAMPLE payloads (no
 * production data, no production calls) — and writes PNGs the
 * owner reviews before any installer is packaged.
 *
 * Opt-in: runs only when PREVIEW_OUT names a writable directory
 * (the release lane sets it, with XDG_CONFIG_HOME pointed at
 * scratch so the preview's DesktopStore never touches a real
 * config). Everywhere else it skips, so the plain suite stays
 * green without a display.
 */
class PreviewRenderTest {

    private class FakeTransport : HttpTransport {
        override suspend fun execute(request: HttpRequest): HttpResponse {
            val path = request.path.substringBefore('?')
            val body = when {
                path == "/api/app/today" -> TODAY
                path == "/api/app/dashboard" -> DASHBOARD
                path == "/api/app/clients" -> CLIENTS
                path.startsWith("/api/app/clients/") -> CLIENT_DETAIL
                path == "/api/app/tickets" -> TICKETS
                path == "/api/app/invoices" -> INVOICES
                path.contains("push") -> """{"ok":true,"events":[]}"""
                else -> """{"ok":true}"""
            }
            return HttpResponse(200, body)
        }
    }

    private fun renderPng(name: String, outDir: File, content: @androidx.compose.runtime.Composable () -> Unit) {
        val scene = ImageComposeScene(
            width = 1280,
            height = 800,
            density = Density(1f),
        ) { content() }
        try {
            // Pump frames until the fake-transport loads settle
            // into the compositions (they answer in-memory, so a
            // second of frames is generous).
            repeat(24) {
                scene.render()
                Thread.sleep(50)
            }
            // CMP 1.7.3: ImageComposeScene.render() returns
            // the Skia Image directly.
            val data = scene.render()
                .encodeToData(EncodedImageFormat.PNG)
                ?: error("PNG encode failed for $name")
            File(outDir, "$name.png").writeBytes(data.bytes)
        } finally {
            scene.close()
        }
    }

    @Test
    fun renderPreviews() {
        val outPath = System.getenv("PREVIEW_OUT")
        assumeTrue("PREVIEW_OUT not set — preview renders are opt-in", !outPath.isNullOrBlank())
        val outDir = File(outPath!!).apply { mkdirs() }
        val store = DesktopStore()

        // Sign-in: the genuine DesktopApp against an empty store.
        renderPng("01-signin", outDir) {
            CommandDesktopTheme { DesktopApp(store) }
        }

        // Signed-in frame screens around the fake session.
        val session = Session(store, FakeTransport())
        session.me = MeResponse(
            user = User(id = 1, displayName = "Preview Owner", role = "OWNER"),
        )
        val screens = listOf(
            "02-today" to Screen.Today,
            "03-dashboard" to Screen.Dashboard,
            "04-clients" to Screen.Clients,
            "06-tickets" to Screen.Tickets,
            "07-money" to Screen.Money,
            "08-settings" to Screen.Settings,
        )
        for ((name, screen) in screens) {
            session.screen = screen
            renderPng(name, outDir) {
                CommandDesktopTheme { CommandShell(session) }
            }
        }
        session.selectedClientId = 273
        session.screen = Screen.ClientDetail
        renderPng("05-client-detail", outDir) {
            CommandDesktopTheme { CommandShell(session) }
        }
    }

    private companion object {
        const val TODAY = """{"ok":true,"today":"2026-12-02",
          "briefing":"Overnight: two new tickets, one invoice went overdue, and the weekly backup verified clean. Nothing needs a decision before coffee.",
          "money":{"outstanding":{"count":3,"totalCents":125050},"overdue":{"count":1,"totalCents":25000},"dueThisWeek":{"count":2,"totalCents":64000}},
          "newTickets":{"total":2,"items":[
            {"id":101,"title":"Camera 4 offline at the north gate","status":"Open","priority":"High","category":"Support","clientName":"Sample Retail Group"},
            {"id":102,"title":"Quarterly access review","status":"Open","priority":"Normal","category":"Admin","clientName":"Preview Dental Co"}]},
          "overdueCases":{"total":1,"items":[
            {"id":55,"title":"Firewall refresh — Sample Logistics","status":"In progress","dueDate":"2026-11-28"}]},
          "followUps":{"total":1,"items":[
            {"id":273,"legalName":"Sample Family Bakery","stage":"Active Client","status":"Active","nextFollowUp":"2026-12-03","tierState":"family","contactName":"R. Sample"}]},
          "signinAlerts":{"total":1,"items":[
            {"id":9,"actorName":"Preview Owner","action":"signed in","detail":"Desktop device · Kansas City"}]}}"""

        const val DASHBOARD = """{"ok":true,"today":"2026-12-02",
          "tickets":{"openTotal":7,"unassigned":2,"byPriority":[{"priority":"High","count":2},{"priority":"Normal","count":5}],"byStatus":[{"status":"Open","count":7}]},
          "clients":{"total":12,"pipelineValueCents":4520000,"byStage":[{"stage":"Lead","count":5},{"stage":"Active Client","count":7}]},
          "cases":{"total":4,"overdue":1,"unassigned":1},
          "invoices":{"count":9,"draftCount":2,"outstanding":{"count":3,"totalCents":125050},"overdue":{"count":1,"totalCents":25000}},
          "attention":[{"kind":"overdue invoices","count":1},{"kind":"unassigned tickets","count":2}]}"""

        const val CLIENTS = """{"ok":true,"total":3,"clients":[
          {"id":273,"legalName":"Sample Family Bakery","stage":"Active Client","status":"Active","tierState":"family","contactName":"R. Sample","email":"hello@example.com","phone":"555-0100"},
          {"id":274,"legalName":"Preview Dental Co","stage":"Active Client","status":"Active","tierState":"friends","contactName":"Dr. Example","email":"office@example.com"},
          {"id":275,"legalName":"Sample Logistics LLC","stage":"Lead","status":"Prospect","tierState":"standard","contactName":"J. Preview","email":"ops@example.com"}]}"""

        const val CLIENT_DETAIL = """{"ok":true,"client":
          {"id":273,"legalName":"Sample Family Bakery","dba":"The Sample Bakery","stage":"Active Client","status":"Active","type":"Business","industry":"Food service","tierState":"family","contactName":"R. Sample","contactTitle":"Owner","email":"hello@example.com","phone":"555-0100","street":"100 Preview Lane","city":"Kansas City","state":"MO","zip":"64101","notes":"Sample record for layout preview only."}}"""

        const val TICKETS = """{"ok":true,"total":2,"tickets":[
          {"id":101,"title":"Camera 4 offline at the north gate","status":"Open","priority":"High","category":"Support","clientName":"Sample Retail Group","openedDate":"2026-12-01"},
          {"id":102,"title":"Quarterly access review","status":"Open","priority":"Normal","category":"Admin","clientName":"Preview Dental Co","openedDate":"2026-11-30"}]}"""

        const val INVOICES = """{"ok":true,"invoices":[
          {"id":501,"number":"INV-1042","status":"sent","clientName":"Preview Dental Co","totalCents":75000},
          {"id":502,"number":"INV-1041","status":"overdue","clientName":"Sample Logistics LLC","totalCents":25000},
          {"id":503,"number":"INV-1040","status":"paid","clientName":"Sample Family Bakery","totalCents":25050}]}"""
    }
}

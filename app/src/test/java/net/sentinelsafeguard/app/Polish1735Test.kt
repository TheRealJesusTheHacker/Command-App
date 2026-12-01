package net.sentinelsafeguard.app

import java.io.File
import net.sentinelsafeguard.app.ui.MirrorNav
import net.sentinelsafeguard.app.ui.ParityB3Logic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * POLISH-1735 (1.7.35) — the polish pass pins. This release
 * changes no features and no behavior; these tests lock the
 * ORDERING and FINISH properties the pass established, so a
 * later append-order edit cannot silently undo them:
 *
 *  - the parity additions' nav seats are deliberate (Clients
 *    group order, the Admin Platform seat, My Jobs in Work);
 *  - the Today automations counts speak in the same draft-kind
 *    order as the draft sections they summarize;
 *  - the DEFCON band's computed-at line renders in the app's
 *    one date format, never as the feed's raw ISO stamp;
 *  - the strings the pass removed stay removed, and the back
 *    label carries no one-off arrow glyph.
 */
class Polish1735Test {

    // ---------- Nav order: the parity additions sit deliberately ----------

    @Test
    fun clientsGroupParityOrderIsDeliberate() {
        val clients = MirrorNav.GROUPS.first { it.label == "Clients" }
        assertEquals(
            listOf("clients", "partners", "onboarding", "svcplans", "cf2assurance"),
            clients.views.map { it.key },
        )
    }

    @Test
    fun workGroupMyJobsSeatIsDeliberate() {
        val work = MirrorNav.GROUPS.first { it.label == "Work" }
        assertEquals(
            listOf(
                "tickets", "cases", "schedule", "myschedule",
                "subjobs", "engagements", "b4fdesk",
            ),
            work.views.map { it.key },
        )
    }

    @Test
    fun adminPlatformGroupSeatsBetweenFinanceAndBackups() {
        assertEquals(
            listOf(
                "Overview", "People", "Security", "Law AI",
                "Finance", "Platform", "Backups & Data", "Danger Zone",
            ),
            MirrorNav.ADMIN_GROUPS.map { it.label },
        )
        val platform = MirrorNav.ADMIN_GROUPS.first { it.label == "Platform" }
        assertEquals(
            listOf("cfaccess", "platform"),
            platform.views.map { it.key },
        )
    }

    // ---------- Today: one draft-kind order everywhere ----------

    @Test
    fun automationDraftOrderIsOneOrder() {
        // The canonical sequence the draft sections render in;
        // the count lines above them now follow it too (source
        // pin below).
        assertEquals(
            listOf(
                "ticketDrafts", "reviewDrafts", "postmortems", "leadPackets",
                "ticketNotes", "ownerAlerts", "kbReview",
            ),
            ParityB3Logic.AUTOMATION_DRAFT_SECTIONS.map { it.first },
        )
        val today = File(
            "app/src/main/java/net/sentinelsafeguard/app/ui/TodayPanels.kt",
        ).readText()
        val ticket = today.indexOf("CountLine(\"Ticket drafts\"")
        val review = today.indexOf("CountLine(\"Review drafts\"")
        val postmortem = today.indexOf("CountLine(\"Postmortems\"")
        val lead = today.indexOf("CountLine(\"Lead packets\"")
        val kb = today.indexOf("CountLine(\"KB review\"")
        assertTrue(ticket in 0 until review)
        assertTrue(review in 0 until postmortem)
        assertTrue(postmortem in 0 until lead)
        assertTrue(lead in 0 until kb)
    }

    // ---------- DEFCON: the app's one date format ----------

    @Test
    fun defconComputedLabelFormatsTheIsoStamp() {
        val label = ParityB3Logic.defconComputedLabel("2026-11-30T00:00:00Z")
        assertTrue(
            "expected yyyy-MM-dd HH:mm, got: $label",
            Regex("""\d{4}-\d{2}-\d{2} \d{2}:\d{2}""").matches(label),
        )
        assertFalse(label.contains("T"))
        assertFalse(label.contains("Z"))
        // An offset stamp parses to the same shape.
        val offset = ParityB3Logic.defconComputedLabel("2026-11-30T06:30:00+02:00")
        assertTrue(Regex("""\d{4}-\d{2}-\d{2} \d{2}:\d{2}""").matches(offset))
    }

    @Test
    fun defconComputedLabelPassesUnparseableThrough() {
        // The feed's own text, never an invented one.
        assertEquals("pending", ParityB3Logic.defconComputedLabel("pending"))
        assertEquals("", ParityB3Logic.defconComputedLabel(""))
    }

    // ---------- Hygiene: the pass's string decisions stay ----------

    @Test
    fun polishedStringsStayPolished() {
        val strings = File("app/src/main/res/values/strings.xml").readText()
        // The dead B2 leftovers stay removed.
        assertFalse(strings.contains("name=\"networks_new\""))
        assertFalse(strings.contains("name=\"licenses_new\""))
        assertFalse(strings.contains("name=\"warranties_new\""))
        // The back label speaks the app's plain "Back" voice —
        // no one-off arrow glyph.
        assertTrue(strings.contains("<string name=\"partners_back\">Back</string>"))
        assertFalse(strings.contains("←"))
        // The wizard's human labels exist for every raw key.
        listOf(
            "b3_wizard_legal_name_label", "b3_wizard_dba_label",
            "b3_wizard_contact_name_label", "b3_wizard_contact_title_label",
            "b3_wizard_zip_label", "b3_wizard_identifier_label",
        ).forEach { name ->
            assertTrue("missing wizard label: $name", strings.contains("name=\"$name\""))
        }
    }
}

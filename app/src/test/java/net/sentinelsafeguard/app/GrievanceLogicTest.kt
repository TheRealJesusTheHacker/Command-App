package net.sentinelsafeguard.app

import net.sentinelsafeguard.app.ui.GrievanceLogic
import net.sentinelsafeguard.app.ui.MirrorNav
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * GRIEVANCE-2026-11-21 (Command App 1.7.27): the grievance
 * vocabulary, nav gating, and form rules. The category list
 * is the contract's closed select verbatim; the queue entry
 * keys off the session role (OWNER/Admin) through the same
 * visibleGroups the drawer renders; the portal shell carries
 * neither section; validation mirrors the server's limits.
 */
class GrievanceLogicTest {

    @Test
    fun categoriesAreTheContractSevenVerbatim() {
        assertEquals(
            listOf(
                "Scheduling", "Pay", "Coworker conduct", "Supervisor conduct",
                "Safety", "Equipment", "Other",
            ),
            GrievanceLogic.CATEGORIES,
        )
    }

    @Test
    fun statusLabelsAreTheWebWords() {
        assertEquals("Open", GrievanceLogic.statusLabel("open"))
        assertEquals("Under review", GrievanceLogic.statusLabel("under_review"))
        assertEquals("Resolved", GrievanceLogic.statusLabel("resolved"))
        // An unknown value renders as itself, never blank.
        assertEquals("archived", GrievanceLogic.statusLabel("archived"))
        assertEquals("under_review", GrievanceLogic.statusForLabel("Under review"))
        assertNull(GrievanceLogic.statusForLabel("Banana"))
    }

    @Test
    fun filterMappingRoundTripsAndAllIsNull() {
        assertEquals(
            listOf("All", "Open", "Under review", "Resolved"),
            GrievanceLogic.FILTER_LABELS,
        )
        assertNull(GrievanceLogic.filterValue("All"))
        assertEquals("open", GrievanceLogic.filterValue("Open"))
        assertEquals("under_review", GrievanceLogic.filterValue("Under review"))
        assertEquals("resolved", GrievanceLogic.filterValue("Resolved"))
        assertEquals("All", GrievanceLogic.filterLabel(null))
        assertEquals("Under review", GrievanceLogic.filterLabel("under_review"))
    }

    @Test
    fun queueVisibilityKeysOffTheSessionRole() {
        assertTrue(GrievanceLogic.queueVisible("OWNER"))
        assertTrue(GrievanceLogic.queueVisible("Admin"))
        assertFalse(GrievanceLogic.queueVisible("STAFF"))
        assertFalse(GrievanceLogic.queueVisible("Subcontractor"))
        assertFalse(GrievanceLogic.queueVisible("Client"))
        assertFalse(GrievanceLogic.queueVisible(null))
    }

    @Test
    fun navGatingAcrossShells() {
        fun keys(role: String) = MirrorNav.visibleGroups(role, emptyMap(), taxOnly = false)
            .flatMap { it.views }.map { it.key }
        // Employee-structure roles see Grievance.
        assertTrue("grievance" in keys("STAFF"))
        assertTrue("grievance" in keys("Subcontractor"))
        assertTrue("grievance" in keys("OWNER"))
        assertTrue("grievance" in keys("Admin"))
        // Only OWNER/Admin see Grievance Tickets.
        assertTrue("grievancequeue" in keys("OWNER"))
        assertTrue("grievancequeue" in keys("Admin"))
        assertFalse("grievancequeue" in keys("STAFF"))
        assertFalse("grievancequeue" in keys("Subcontractor"))
        // The labels are the web's section names, exactly.
        assertEquals("Grievance", MirrorNav.ALL_VIEWS["grievance"]?.label)
        assertEquals("Grievance Tickets", MirrorNav.ALL_VIEWS["grievancequeue"]?.label)
        // The portal shell carries neither section.
        val portalKeys = MirrorNav.PORTAL_VIEWS.map { it.key }
        assertFalse("grievance" in portalKeys)
        assertFalse("grievancequeue" in portalKeys)
        // A tax-only session sees neither.
        val taxKeys = MirrorNav.visibleGroups("OWNER", emptyMap(), taxOnly = true)
            .flatMap { it.views }.map { it.key }
        assertFalse("grievance" in taxKeys)
        assertFalse("grievancequeue" in taxKeys)
        // Deep links inherit the same gating.
        assertTrue(MirrorNav.deepLinkAllowed("grievance", "STAFF", emptyMap(), false))
        assertFalse(MirrorNav.deepLinkAllowed("grievancequeue", "STAFF", emptyMap(), false))
        assertTrue(MirrorNav.deepLinkAllowed("grievancequeue", "Admin", emptyMap(), false))
    }

    @Test
    fun formValidationMirrorsTheContract() {
        // A clean minimal filing passes.
        assertNull(GrievanceLogic.formError("Scheduling", "What happened.", "", ""))
        // Category must come from the closed select.
        assertTrue(GrievanceLogic.formError("Banana", "x", "", "") != null)
        // Details: required, non-blank, ≤5000.
        assertTrue(GrievanceLogic.formError("Pay", "", "", "") != null)
        assertTrue(GrievanceLogic.formError("Pay", "   ", "", "") != null)
        assertNull(GrievanceLogic.formError("Pay", "x".repeat(5000), "", ""))
        assertTrue(GrievanceLogic.formError("Pay", "x".repeat(5001), "", "") != null)
        // Desired outcome ≤2000.
        assertNull(GrievanceLogic.formError("Pay", "x", "", "y".repeat(2000)))
        assertTrue(GrievanceLogic.formError("Pay", "x", "", "y".repeat(2001)) != null)
        // Incident date: real YYYY-MM-DD or empty.
        assertNull(GrievanceLogic.formError("Pay", "x", "2026-11-18", ""))
        assertTrue(GrievanceLogic.formError("Pay", "x", "2026-02-30", "") != null)
        assertTrue(GrievanceLogic.formError("Pay", "x", "18/11/2026", "") != null)
    }

    @Test
    fun dateRuleKnowsRealCalendarDates() {
        assertTrue(GrievanceLogic.isRealDateOrEmpty(""))
        assertTrue(GrievanceLogic.isRealDateOrEmpty("2026-11-18"))
        assertTrue(GrievanceLogic.isRealDateOrEmpty("2024-02-29"))
        assertFalse(GrievanceLogic.isRealDateOrEmpty("2025-02-29"))
        assertFalse(GrievanceLogic.isRealDateOrEmpty("2026-02-30"))
        assertFalse(GrievanceLogic.isRealDateOrEmpty("2026-13-01"))
        assertFalse(GrievanceLogic.isRealDateOrEmpty("2026-1-8"))
        assertFalse(GrievanceLogic.isRealDateOrEmpty("18/11/2026"))
    }

    @Test
    fun handleValidationMirrorsTheContract() {
        assertNull(GrievanceLogic.handleError("open", ""))
        assertNull(GrievanceLogic.handleError("resolved", "x".repeat(4000)))
        assertTrue(GrievanceLogic.handleError("banana", "") != null)
        assertTrue(GrievanceLogic.handleError("open", "x".repeat(4001)) != null)
    }
}

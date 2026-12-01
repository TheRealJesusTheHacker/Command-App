package net.sentinelsafeguard.app

import java.io.File
import net.sentinelsafeguard.app.data.DraftStore
import net.sentinelsafeguard.app.data.OfflineQueue
import net.sentinelsafeguard.app.data.api.User
import net.sentinelsafeguard.app.ui.AdminGateLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.7.37 — estate audit E2 remaining-batch regression pins
 * (M-3, M-4 app half, M-5, L-3, L-5; L-2 and L-4 are
 * documented dispositions in the release record, no code).
 *
 * M-3: the shell defaulted a missing /me role to "OWNER" —
 * the most privileged shell on a failed fetch. M-4: the
 * admin console's routes rendered for any Command-shell
 * session that could produce the route; drawer hiding was
 * the only client barrier. M-5: recovery codes and the
 * TOTP seed copied through the plain clipboard. L-3:
 * DraftStore and OfflineQueue held client content in
 * plaintext preferences. L-5: the proguard comment claimed
 * no Log calls exist while Diagnostics ships in release.
 *
 * Android storage and Compose rendering cannot run in this
 * harness, so wiring is pinned by source scan in the
 * Audit171 guard style; everything pure is pinned by
 * behavior.
 */
class SecurityFix1737Test {

    private fun src(path: String): String =
        File("app/src/main/java/net/sentinelsafeguard/app/$path").readText()

    private fun user(
        role: String = "STAFF",
        ownerBadge: Boolean = false,
        adminBadge: Boolean = false,
        devBadge: Boolean = false,
    ): User = User(
        id = 7,
        displayName = "Fixture",
        role = role,
        ownerBadge = ownerBadge,
        adminBadge = adminBadge,
        devBadge = devBadge,
    )

    // ---- M-4: the admin gate's facts ----

    @Test
    fun adminGateAdmitsOwnerAndAdminFacts() {
        assertTrue(AdminGateLogic.adminVisible(user(role = "OWNER")))
        assertTrue(AdminGateLogic.adminVisible(user(role = "Admin")))
        assertTrue(AdminGateLogic.adminVisible(user(ownerBadge = true)))
        assertTrue(AdminGateLogic.adminVisible(user(adminBadge = true)))
    }

    @Test
    fun adminGateRefusesEveryoneElse() {
        assertFalse(AdminGateLogic.adminVisible(null))
        assertFalse(AdminGateLogic.adminVisible(user(role = "STAFF")))
        assertFalse(AdminGateLogic.adminVisible(user(role = "Client")))
        assertFalse(AdminGateLogic.adminVisible(user(role = "Subcontractor")))
        // A dev badge alone is not an admin fact.
        assertFalse(AdminGateLogic.adminVisible(user(devBadge = true)))
    }

    // ---- M-4: the gate is wired at every entry ----

    @Test
    fun adminGateIsWiredAtTheConsoleAndSectionRoutes() {
        val root = src("ui/AppRoot.kt")
        // Both admin routes check the gate before rendering.
        assertEquals(
            2,
            root.split("AdminGateLogic.adminVisible(viewModel.me?.user)").size - 1,
        )
        val consoleRoute = root
            .substringAfter("composable(\"admin\")")
            .substringBefore("composable(")
        assertTrue(consoleRoute.contains("AdminGateLogic.adminVisible"))
        assertTrue(consoleRoute.contains("AdminConsoleScreen"))
        assertTrue(consoleRoute.contains("AdminGateRefusal()"))
        val sectionRoute = root
            .substringAfter("\"adminsec/{key}\"")
            .substringBefore("MirrorNav.INJECTED.forEach")
        assertTrue(sectionRoute.contains("AdminGateLogic.adminVisible"))
        assertTrue(sectionRoute.contains("AdminSectionScreen"))
        assertTrue(sectionRoute.contains("AdminGateRefusal()"))
    }

    @Test
    fun devScreenGatesAtEntryOnTheBadgeFacts() {
        val dev = src("ui/ParityB3Screens.kt")
        val body = dev
            .substringAfter("fun DevProjectsScreen(")
            .substringBefore("fun SubcontractorJobsScreen(")
        assertTrue(body.contains("ParityB3Logic.devNavVisible"))
        assertTrue(body.contains("R.string.dev_gate_refusal"))
        // The refusal renders before any projects load.
        assertTrue(
            body.indexOf("devNavVisible") < body.indexOf("viewModel.api.devProjects()"),
        )
    }

    // ---- M-3: no privileged default; failure surfaces ----

    @Test
    fun shellRoleNeverDefaultsToOwner() {
        val root = src("ui/AppRoot.kt")
        assertTrue(root.contains("val role = user?.role ?: \"\""))
        assertFalse(root.contains("?: \"OWNER\""))
    }

    @Test
    fun failedMeSurfacesARetry() {
        val vm = src("ui/AppViewModel.kt")
        assertTrue(vm.contains("var meFailed"))
        assertTrue(vm.contains("meFailed = true"))
        assertTrue(vm.contains("meFailed = false"))
        val root = src("ui/AppRoot.kt")
        assertTrue(root.contains("viewModel.meFailed"))
        assertTrue(root.contains("R.string.me_load_failed"))
        assertTrue(root.contains("R.string.me_load_retry"))
        // The retry re-runs the fetch itself.
        val retryBlock = root
            .substringAfter("R.string.me_load_failed")
            .substringBefore("ParityB1Logic.forcedStep")
        assertTrue(retryBlock.contains("viewModel.refreshMe()"))
    }

    // ---- M-5: the sensitive clipboard path ----

    @Test
    fun recoveryCodesCopyThroughTheSensitivePath() {
        val card = src("ui/RecoveryCodesCard.kt")
        assertTrue(card.contains("copySensitive(context, code)"))
        assertFalse(card.contains("setText(AnnotatedString"))
        // Done clears the clipboard with the on-screen codes.
        assertTrue(card.contains("clearClipboard(context)"))
    }

    @Test
    fun totpSeedCopiesThroughTheSensitivePath() {
        val cards = src("ui/AccountSecurityCards.kt")
        assertTrue(cards.contains("copySensitive(context, pending.manualKey)"))
        assertTrue(cards.contains("copySensitive(context, pending.otpauthUri)"))
        assertFalse(cards.contains("setText(AnnotatedString"))
    }

    @Test
    fun clipboardHelpersCarryTheSensitiveFlag() {
        val jsonUi = src("ui/JsonUi.kt")
        assertTrue(jsonUi.contains("fun copySensitive"))
        assertTrue(jsonUi.contains("ClipDescription.EXTRA_IS_SENSITIVE"))
        assertTrue(jsonUi.contains("fun clearClipboard"))
        assertTrue(jsonUi.contains("clearPrimaryClip()"))
    }

    // ---- L-3: encrypted stores, legacy plaintext dropped ----

    @Test
    fun draftStoreIsEncryptedWithLegacyDrop() {
        assertEquals("sentinel_drafts", DraftStore.FILE_NAME)
        assertEquals("sentinel_drafts_enc", DraftStore.ENCRYPTED_FILE_NAME)
        val store = src("data/DraftStore.kt")
        assertTrue(store.contains("EncryptedSharedPreferences.create"))
        assertTrue(store.contains("MasterKey"))
        assertTrue(store.contains("ENCRYPTED_FILE_NAME"))
        assertTrue(store.contains("fun dropLegacyPlaintext"))
        assertTrue(store.contains("deleteSharedPreferences(FILE_NAME)"))
        // The only plain-prefs read left is the legacy drop.
        assertEquals(1, store.split("getSharedPreferences(").size - 1)
    }

    @Test
    fun offlineQueueIsEncryptedWithLegacyDrop() {
        assertEquals("sentinel_offline_queue", OfflineQueue.FILE_NAME)
        assertEquals(
            "sentinel_offline_queue_enc",
            OfflineQueue.ENCRYPTED_FILE_NAME,
        )
        val queue = src("data/OfflineQueue.kt")
        assertTrue(queue.contains("EncryptedSharedPreferences.create"))
        assertTrue(queue.contains("MasterKey"))
        assertTrue(queue.contains("ENCRYPTED_FILE_NAME"))
        assertTrue(queue.contains("fun dropLegacyPlaintext"))
        assertTrue(queue.contains("deleteSharedPreferences(FILE_NAME)"))
        // The only plain-prefs read left is the legacy drop.
        assertEquals(1, queue.split("getSharedPreferences(").size - 1)
    }

    // ---- L-5: the release-logging decision is on the record ----

    @Test
    fun releaseLoggingDecisionIsRecorded() {
        val rules = File("app/proguard-rules.pro").readText()
        assertTrue(rules.contains("E2 L-5"))
        assertTrue(rules.contains("SentinelDiag"))
        // The stale premise is gone.
        assertFalse(rules.contains("There are no Log calls in the app today"))
        // The strip still covers only d/v — e/i ship deliberately.
        assertTrue(rules.contains("public static int d(...);"))
        assertTrue(rules.contains("public static int v(...);"))
        assertFalse(rules.contains("public static int e(...);"))
        assertFalse(rules.contains("public static int i(...);"))
    }

    @Test
    fun diagnosticsRemainsTheOnlyLogSite() {
        val root = File("app/src/main/java")
        val offenders = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { file ->
                val text = file.readText()
                text.contains("Log.e(") || text.contains("Log.i(") ||
                    text.contains("Log.w(")
            }
            .map { it.name }
            .toList()
        assertEquals(listOf("Diagnostics.kt"), offenders)
    }
}

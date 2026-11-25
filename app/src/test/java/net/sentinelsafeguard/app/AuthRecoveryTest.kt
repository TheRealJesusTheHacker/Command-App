package net.sentinelsafeguard.app

import java.io.File
import kotlinx.coroutines.test.runTest
import net.sentinelsafeguard.app.config.ApiConfig
import net.sentinelsafeguard.app.data.api.ApiException
import net.sentinelsafeguard.app.data.api.HttpResponse
import net.sentinelsafeguard.app.data.api.LoginResult
import net.sentinelsafeguard.app.data.api.SentinelApi
import net.sentinelsafeguard.app.data.api.adminRecoveryCodes
import net.sentinelsafeguard.app.ui.InteractionLogic
import net.sentinelsafeguard.app.ui.MirrorNav
import net.sentinelsafeguard.app.ui.Phase8bLogic
import net.sentinelsafeguard.app.ui.SignInLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * SOC2-G07-2026-11-25 (Command App 1.7.28): self-serve
 * account recovery — the forgot-password twin and per-account
 * recovery-code regeneration, pinned against fixtures in the
 * production shapes (server.py 059b79b8…, migration 0184).
 *
 * HARD RAIL: no live calls. A live forgot-password call
 * emails a real sign-in link and pauses a real account's
 * sign-in; a live regeneration invalidates a real account's
 * codes. The suite + fixtures are the whole proof, by design
 * — the server lane's own live proof stands in its record.
 */
class AuthRecoveryTest {

    private val config = ApiConfig(
        baseUrl = "https://command.example.test",
        cfAccessClientId = "test-client-id",
        cfAccessClientSecret = "test-client-secret",
    )

    private fun api(transport: FakeTransport): SentinelApi =
        SentinelApi(config, transport).also { it.deviceToken = "tok-test" }

    /** The unified answer, byte-shaped like production's
     *  _FORGOT_UNIFIED (server.py): the same body whether or
     *  not the email matches an account. */
    private val forgotOkJson =
        """{"ok": true, "message": "If an account uses that email, a sign-in link is on its way."}"""

    // ---- forgot password: the wire shape ----

    @Test
    fun forgotPasswordPostsOnlyTheEmailAndIsPreAuth() = runTest {
        val transport = FakeTransport { HttpResponse(200, forgotOkJson) }
        // The token is SET on purpose: a pre-auth call must not
        // ride it even when the client happens to hold one.
        val message = api(transport).forgotPassword("owner@example.test")
        val sent = transport.requests.single()
        assertEquals("POST", sent.method)
        assertEquals("/api/app/auth/forgotpassword", sent.path)
        assertEquals("""{"email":"owner@example.test"}""", sent.body)
        assertEquals(null, sent.headers["Authorization"])
        // The Access gate headers ride, exactly like login.
        assertEquals("test-client-id", sent.headers["CF-Access-Client-Id"])
        assertEquals(
            "If an account uses that email, a sign-in link is on its way.",
            message,
        )
    }

    @Test
    fun forgotPasswordConfirmationIsTheServerMessageVerbatim() = runTest {
        // A message the app has never seen: the confirmation
        // renders the response's words, never a hardcoded text.
        val words = "UNIFIED-TEST-WORDS-7f3 — check your inbox."
        val transport = FakeTransport {
            HttpResponse(200, """{"ok": true, "message": "$words"}""")
        }
        assertEquals(words, api(transport).forgotPassword("whoever@example.test"))
    }

    @Test
    fun forgotPasswordThrottleSurfacesAsAPlainMessage() = runTest {
        // The dispatcher's per-IP 429 for sensitive actions.
        val words = "Too many attempts — please try again later."
        val transport = FakeTransport {
            HttpResponse(429, """{"ok": false, "message": "$words"}""")
        }
        try {
            api(transport).forgotPassword("owner@example.test")
            fail("the throttle must throw")
        } catch (e: ApiException) {
            assertEquals(429, e.status)
            assertEquals(words, e.message)
        }
    }

    // ---- forgot password: the screen's pure rules ----

    @Test
    fun forgotPrefillOnlyOffersEmailShapedNames() {
        assertEquals(
            "owner@example.test",
            SignInLogic.forgotPrefill("owner@example.test"),
        )
        assertEquals(
            "owner@example.test",
            SignInLogic.forgotPrefill("  owner@example.test "),
        )
        // A display name is not an email and is never offered.
        assertEquals("", SignInLogic.forgotPrefill("Reh Owner"))
        assertEquals("", SignInLogic.forgotPrefill("owner@localhost"))
        assertEquals("", SignInLogic.forgotPrefill("a@@b.test"))
        assertEquals("", SignInLogic.forgotPrefill(""))
    }

    @Test
    fun forgotSubmitGateIsNonBlankOnly() {
        assertTrue(SignInLogic.forgotCanSubmit("a@b.test"))
        assertFalse(SignInLogic.forgotCanSubmit(""))
        assertFalse(SignInLogic.forgotCanSubmit("   "))
    }

    // ---- the paused sign-in ----

    @Test
    fun pausedSignInRendersThroughThePlainErrorPath() = runTest {
        // The paused shape, byte-shaped like production: while
        // a recovery link is outstanding the account carries an
        // activation token and is not login-eligible, so
        // POST /api/app/auth/login answers the unified refusal
        // at 403 — RealBodies.LOGIN_DENIED is that very body
        // (the G-07 account lock answers identically).
        val transport = FakeTransport { HttpResponse(403, RealBodies.LOGIN_DENIED) }
        val result = SentinelApi(config, transport)
            .login("Paused User", "passphrase", "phone")
        assertTrue(result is LoginResult.Failed)
        val message = (result as LoginResult.Failed).message
        assertEquals("Invalid credentials.", message)
        // The screen's mapping renders those words verbatim —
        // not the mismatch sentence, not a crash, not a dead end.
        assertEquals(
            "Invalid credentials.",
            SignInLogic.failureMessage(message, needsTotp = false),
        )
    }

    @Test
    fun signInFailureMappingKeepsItsStandingWords() {
        assertEquals(
            SignInLogic.MISMATCH_MESSAGE,
            SignInLogic.failureMessage("Invalid passphrase.", needsTotp = false),
        )
        assertEquals(
            SignInLogic.MISMATCH_MESSAGE,
            SignInLogic.failureMessage("HTTP 401", needsTotp = false),
        )
        assertEquals(
            InteractionLogic.TOTP_RETRY_MESSAGE,
            SignInLogic.failureMessage("Invalid credentials.", needsTotp = true),
        )
        // Any other refusal is the server's own words, verbatim.
        assertEquals(
            "Sign-ins are temporarily restricted.",
            SignInLogic.failureMessage(
                "Sign-ins are temporarily restricted.", needsTotp = false,
            ),
        )
    }

    // ---- recovery-code regeneration ----

    private val tenCodes = listOf(
        "RC-ALPHA-01", "RC-BRAVO-02", "RC-CHARLIE-03", "RC-DELTA-04",
        "RC-ECHO-05", "RC-FOXTROT-06", "RC-GOLF-07", "RC-HOTEL-08",
        "RC-INDIA-09", "RC-JULIET-10",
    )

    private val regenOkJson = """{"ok": true,
        "message": "Recovery codes regenerated.",
        "recoveryCodes": [${tenCodes.joinToString(", ") { "\"$it\"" }}]}"""

    @Test
    fun regenerationPostsThePassphraseAndDecodesTenCodes() = runTest {
        val transport = FakeTransport { HttpResponse(200, regenOkJson) }
        val r = api(transport).adminRecoveryCodes("current-passphrase")
        val sent = transport.requests.single()
        assertEquals("POST", sent.method)
        assertEquals("/api/app/admin/recovery-codes", sent.path)
        assertEquals("Bearer tok-test", sent.headers["Authorization"])
        assertTrue(
            sent.body!!.contains(
                "\"currentPassphrase\":\"current-passphrase\"",
            ),
        )
        // The render-once lines are the codes themselves, in
        // the handler's order (Phase8bLogic's standing rule).
        assertEquals(tenCodes, Phase8bLogic.recoveryCodeLines(r))
    }

    @Test
    fun regenerationShapeOnlyFormStillRendersTheCountLine() = runTest {
        // Phase8bLogic's honesty rule, unchanged: a shape-only
        // payload renders as a count line, never invented codes.
        val transport = FakeTransport {
            HttpResponse(
                200,
                """{"ok": true, "recoveryCodes": {"count": 10, "lengths": [12]}}""",
            )
        }
        val r = api(transport).adminRecoveryCodes("pw")
        assertEquals(
            listOf("10 recovery codes regenerated."),
            Phase8bLogic.recoveryCodeLines(r),
        )
    }

    @Test
    fun regenerationRefusalSurfacesTheServerWords() = runTest {
        // The handler still verifies the current passphrase.
        val words = "Current passphrase does not match."
        val transport = FakeTransport {
            HttpResponse(403, """{"ok": false, "message": "$words"}""")
        }
        try {
            api(transport).adminRecoveryCodes("wrong-passphrase")
            fail("the refusal must throw")
        } catch (e: ApiException) {
            assertEquals(403, e.status)
            assertEquals(words, e.message)
        }
    }

    // ---- reachability ----

    @Test
    fun regenerationIsReachableFromBothShellsAccountSurfaces() {
        // Employee-structure accounts land in the Command shell
        // (STAFF included — its Settings drawer item is not
        // role-gated); client-structure accounts land in the
        // portal shell. The flow must sit on a surface each
        // shell always offers.
        assertEquals(
            MirrorNav.ShellKind.COMMAND,
            MirrorNav.shellKind("STAFF", false, "employee"),
        )
        assertEquals(
            MirrorNav.ShellKind.COMMAND,
            MirrorNav.shellKind("Subcontractor", false, "employee"),
        )
        assertEquals(
            MirrorNav.ShellKind.PORTAL,
            MirrorNav.shellKind("Client", true, "client"),
        )
        val mainRoot = listOf(
            File("app/src/main/java/net/sentinelsafeguard/app"),
            File("src/main/java/net/sentinelsafeguard/app"),
        ).firstOrNull { it.isDirectory }
            ?: throw AssertionError(
                "main source root not found from ${File(".").absolutePath}",
            )
        val settings = File(mainRoot, "ui/SettingsScreen.kt").readText()
        val portal = File(mainRoot, "ui/PortalScreens.kt").readText()
        val admin = File(mainRoot, "ui/AdminScreens.kt").readText()
        assertTrue(settings.contains("RecoveryCodesContent(viewModel)"))
        assertTrue(portal.contains("RecoveryCodesCard(viewModel)"))
        // The Admin console's own surface is untouched.
        assertTrue(admin.contains("adminRecoveryCodes(currentPass)"))
    }
}

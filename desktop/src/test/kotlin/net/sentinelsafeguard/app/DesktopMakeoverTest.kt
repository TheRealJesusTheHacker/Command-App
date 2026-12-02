package net.sentinelsafeguard.app

import androidx.compose.ui.graphics.Color
import java.io.File
import net.sentinelsafeguard.app.data.DesktopUpdateCheck
import net.sentinelsafeguard.app.desktop.DesktopVersion
import net.sentinelsafeguard.app.desktop.formatUsd
import net.sentinelsafeguard.app.ui.theme.SentinelAmber
import net.sentinelsafeguard.app.ui.theme.SentinelBlack
import net.sentinelsafeguard.app.ui.theme.SentinelDanger
import net.sentinelsafeguard.app.ui.theme.SentinelDangerBright
import net.sentinelsafeguard.app.ui.theme.SentinelGreen
import net.sentinelsafeguard.app.ui.theme.SentinelGreenDim
import net.sentinelsafeguard.app.ui.theme.SentinelMuted
import net.sentinelsafeguard.app.ui.theme.SentinelOutline
import net.sentinelsafeguard.app.ui.theme.SentinelSurface
import net.sentinelsafeguard.app.ui.theme.SentinelSurfaceHigh
import net.sentinelsafeguard.app.ui.theme.SentinelSurfaceLow
import net.sentinelsafeguard.app.ui.theme.SentinelSurfaceTop
import net.sentinelsafeguard.app.ui.theme.SentinelText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Desktop 1.1.0 makeover pins:
 *  - the ported theme tokens ARE the phone's Emerald Depth
 *    values, and every colour literal in the phone's Theme.kt
 *    is present in the desktop port (and none invented);
 *  - no desktop UI source outside the theme file carries a
 *    colour literal that is not a theme token (the ad-hoc
 *    styling that made 1.0.x look like a different product
 *    cannot come back silently);
 *  - the update check parses and judges the versions feed
 *    honestly (desktop slug, name comparison, NoSignal when
 *    the feed carries no desktop row);
 *  - packageVersion and DesktopVersion cannot drift;
 *  - the 1.0.2 ProGuard keeps (JNA + coroutines) stay in the
 *    rules file — the sign-in-killing regression guard.
 *
 * Source-scan pins resolve the repo root through BOTH the
 * repo-root-relative and module-relative roots: Gradle forks
 * test tasks from the module directory (the 2026-12-01 GitHub
 * CI incident), the estate harness runs from the repo root.
 */
class DesktopMakeoverTest {

    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        repeat(5) {
            val d = dir ?: return@repeat
            if (File(d, "desktop/build.gradle.kts").isFile &&
                File(d, "app/src/main/java").isDirectory
            ) return d
            dir = d.parentFile
        }
        return File(System.getProperty("user.dir")).absoluteFile
    }

    private fun readRepoFile(rel: String): String {
        val f = File(repoRoot(), rel)
        assertTrue("expected repo file at ${f.path}", f.isFile)
        return f.readText()
    }

    // ---------------------------------------------------------------
    // Theme tokens: the phone's exact values.
    // ---------------------------------------------------------------

    @Test
    fun themeTokensAreThePhonesValues() {
        assertEquals(Color(0xFF060806), SentinelBlack)
        assertEquals(Color(0xFF090C09), SentinelSurfaceLow)
        assertEquals(Color(0xFF0D120D), SentinelSurface)
        assertEquals(Color(0xFF162016), SentinelSurfaceHigh)
        assertEquals(Color(0xFF1C2B1C), SentinelSurfaceTop)
        assertEquals(Color(0xFF00E676), SentinelGreen)
        assertEquals(Color(0xFF00B248), SentinelGreenDim)
        assertEquals(Color(0xFFE8B13C), SentinelAmber)
        assertEquals(Color(0xFFE6EDE6), SentinelText)
        assertEquals(Color(0xFF9DB89D), SentinelMuted)
        assertEquals(Color(0xFFB03A2E), SentinelDanger)
        assertEquals(Color(0xFFFF8A7A), SentinelDangerBright)
        assertEquals(Color(0xFF2A3A2A), SentinelOutline)
    }

    @Test
    fun themePortCarriesEveryPhoneColorLiteralAndInventsNone() {
        val hex = Regex("0x[0-9A-Fa-f]{8}")
        val phone = hex.findAll(
            readRepoFile("app/src/main/java/net/sentinelsafeguard/app/ui/theme/Theme.kt"),
        ).map { it.value.uppercase() }.toSet()
        val desktop = hex.findAll(
            readRepoFile("desktop/src/main/kotlin/net/sentinelsafeguard/app/ui/theme/DesktopTheme.kt"),
        ).map { it.value.uppercase() }.toSet()
        assertEquals("colour literal sets must be identical", phone, desktop)
    }

    @Test
    fun themePortCarriesThePhoneShapesAndDisplayType() {
        val theme = readRepoFile(
            "desktop/src/main/kotlin/net/sentinelsafeguard/app/ui/theme/DesktopTheme.kt",
        )
        for (needle in listOf(
            "RoundedCornerShape(10.dp)", "RoundedCornerShape(16.dp)",
            "RoundedCornerShape(20.dp)", "32.sp", "FontWeight.ExtraBold",
            "\"tnum\"", "FontFamily.Monospace",
        )) {
            assertTrue("theme port must carry $needle", theme.contains(needle))
        }
    }

    @Test
    fun noAdHocColorLiteralsOutsideTheThemeFile() {
        val hex = Regex("0x[0-9A-Fa-f]{8}")
        val themeFile = "desktop/src/main/kotlin/net/sentinelsafeguard/app/ui/theme/DesktopTheme.kt"
        val allowed = hex.findAll(readRepoFile(themeFile))
            .map { it.value.uppercase() }.toSet()
        val srcRoot = File(repoRoot(), "desktop/src/main/kotlin")
        val offenders = mutableListOf<String>()
        srcRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { f ->
            val rel = f.relativeTo(repoRoot()).path.replace(File.separatorChar, '/')
            if (rel == themeFile) return@forEach
            hex.findAll(f.readText()).forEach { m ->
                if (m.value.uppercase() !in allowed) {
                    offenders.add("$rel: ${m.value}")
                }
            }
        }
        assertTrue(
            "colour literals outside the theme tokens: $offenders",
            offenders.isEmpty(),
        )
    }

    // ---------------------------------------------------------------
    // Update check: feed parsing + honest verdicts.
    // ---------------------------------------------------------------

    private fun feed(entry: String?): String {
        val apps = if (entry == null) {
            """"command":{"versionName":"1.7.38","versionCode":156}"""
        } else {
            """"command-desktop":$entry"""
        }
        return """{"schema":1,"productsPage":"https://sentinelsafeguard.net/products","apps":{$apps}}"""
    }

    @Test
    fun updateCheckFindsNewerDesktopBuild() {
        val entry = DesktopUpdateCheck.parseFeed(
            feed("""{"versionName":"1.2.0","notes":"n","date":"2026-12-03"}"""),
        )
        val r = DesktopUpdateCheck.evaluate(entry, "1.1.0")
        assertTrue(r is DesktopUpdateCheck.Result.Available)
        assertEquals("1.2.0", (r as DesktopUpdateCheck.Result.Available).versionName)
    }

    @Test
    fun updateCheckCurrentWhenFeedMatchesOrTrails() {
        val same = DesktopUpdateCheck.parseFeed(feed("""{"versionName":"1.1.0"}"""))
        assertEquals(
            DesktopUpdateCheck.Result.Current,
            DesktopUpdateCheck.evaluate(same, "1.1.0"),
        )
        val older = DesktopUpdateCheck.parseFeed(feed("""{"versionName":"1.0.2"}"""))
        assertEquals(
            DesktopUpdateCheck.Result.Current,
            DesktopUpdateCheck.evaluate(older, "1.1.0"),
        )
    }

    @Test
    fun updateCheckNoSignalWithoutDesktopRow() {
        // The live feed today: Android editions only. The
        // Android "command" row must NEVER be read as a signal
        // about the desktop build.
        val entry = DesktopUpdateCheck.parseFeed(feed(null))
        assertEquals(null, entry)
        assertEquals(
            DesktopUpdateCheck.Result.NoSignal,
            DesktopUpdateCheck.evaluate(entry, "1.1.0"),
        )
        assertEquals(
            DesktopUpdateCheck.Result.NoSignal,
            DesktopUpdateCheck.evaluate(null, "1.1.0"),
        )
        assertEquals(
            null,
            DesktopUpdateCheck.parseFeed("this is not json"),
        )
    }

    @Test
    fun updateCheckHandOffFallsBackToProductsPage() {
        val entry = DesktopUpdateCheck.parseFeed(
            feed("""{"versionName":"9.9.9"}"""),
        )
        val r = DesktopUpdateCheck.evaluate(entry, "1.1.0")
            as DesktopUpdateCheck.Result.Available
        assertEquals("https://sentinelsafeguard.net/products", r.downloadUrl)
    }

    // ---------------------------------------------------------------
    // Version tie + ProGuard keeps + money format.
    // ---------------------------------------------------------------

    @Test
    fun packageVersionMatchesDesktopVersion() {
        val build = readRepoFile("desktop/build.gradle.kts")
        assertTrue(
            "build.gradle.kts packageVersion must equal DesktopVersion.NAME",
            build.contains("packageVersion = \"${DesktopVersion.NAME}\""),
        )
        assertEquals("1.1.0", DesktopVersion.NAME)
    }

    @Test
    fun proguardKeepsFrom102Survive() {
        val rules = readRepoFile("desktop/proguard-rules.pro")
        for (needle in listOf(
            "-keep class com.sun.jna.** { *; }",
            "-keep interface net.sentinelsafeguard.app.data.WinDpapi\$Crypt32 { *; }",
            "-keep class kotlinx.coroutines.swing.SwingDispatcherFactory { *; }",
            "-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}",
        )) {
            assertTrue("proguard rules must keep: $needle", rules.contains(needle))
        }
    }

    @Test
    fun formatUsdKeepsTheCents() {
        assertEquals("0.00 USD", formatUsd(0))
        assertEquals("12.05 USD", formatUsd(1205))
        assertEquals("1234.99 USD", formatUsd(123499))
        assertEquals("-1.50 USD", formatUsd(-150))
    }
}

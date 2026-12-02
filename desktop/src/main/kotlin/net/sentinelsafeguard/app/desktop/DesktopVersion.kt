package net.sentinelsafeguard.app.desktop

/**
 * The desktop edition's own version line (1.0.0 → 1.0.1 → 1.0.2 →
 * 1.1.0), the single source the UI and the update check read.
 * desktop/build.gradle.kts packageVersion carries the same value
 * for the packagers; a unit pin (DesktopMakeoverTest) fails the
 * build if the two drift apart.
 */
object DesktopVersion {
    const val NAME: String = "1.1.0"

    /** Monotonic desktop-line code (1.0.0=1, 1.0.1=2, 1.0.2=3). */
    const val CODE: Int = 4
}

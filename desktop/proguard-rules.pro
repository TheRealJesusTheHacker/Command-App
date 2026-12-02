# ProGuard rules for the desktop RELEASE build (added 2026-11-14 for
# the Windows CI build). The Compose plugin's default release
# configuration aborts on unresolved references; the classes below
# are OPTIONAL integrations referenced by libraries in the graph
# (platform hooks that are absent on a desktop JVM by design — the
# same graph shipped in the Linux .deb). -dontwarn only silences
# the check for those absent optional classes.
#
# Desktop 1.0.2 adds the targeted JNA + kotlinx-coroutines keeps
# below. The 1.0.1 file had ZERO -keep rules, and the shipped
# Windows release output was gutted on both by-name runtime
# contracts (WITHOUT-ME class audit, 2026-11-15): JNA shrank
# 125 -> 88 classes with com.sun.jna.Native at 101 of 220 members
# (first sign-in token save died with UnsatisfiedLinkError), and
# kotlinx-coroutines-swing shrank to 0 classes while its
# MainDispatcherFactory services file still named the missing
# provider. The keeps mirror the audited-intact Mail 1.0.2 sets,
# adapted to Command's own JNA types. Name-preservation for
# by-name lookups only; no broad keeps, no behavior change.
-dontwarn android.net.http.**
-dontwarn android.net.ssl.**
-dontwarn android.os.**
-dontwarn android.security.**
-dontwarn android.util.**
-dontwarn org.bouncycastle.jsse.**
-dontwarn org.bouncycastle.jsse.provider.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.javax.net.ssl.**
-dontwarn org.openjsse.net.ssl.**

# ---------------------------------------------------------------------
# JNA — binds by name at runtime (Desktop 1.0.2 fix; WITHOUT-ME
# class-audit conviction, 2026-11-15).
# JNA's own classes, every Structure subclass (fields are read by
# reflection in field order), every Library / Callback
# implementation, and the app's own JNA types in desktop
# DesktopStore.kt, kept by name with their members:
# LibSecret (libsecret), WinDpapi.Crypt32 / WinDpapi.Kernel32
# (DPAPI), and the WinDpapi.DataBlob structure class.
# Mirrors Mail 1.0.2's audited-intact set (JNA output 125/125
# classes, com.sun.jna.Native 220/220 members, micro-test LOAD_OK).
# ---------------------------------------------------------------------
-keep class com.sun.jna.** { *; }
-keep class * extends com.sun.jna.Structure { *; }
-keep class * implements com.sun.jna.Library { *; }
-keep class * implements com.sun.jna.Callback { *; }
-keep interface net.sentinelsafeguard.app.data.LibSecret { *; }
-keep class net.sentinelsafeguard.app.data.WinDpapi { *; }
-keep interface net.sentinelsafeguard.app.data.WinDpapi$Crypt32 { *; }
-keep interface net.sentinelsafeguard.app.data.WinDpapi$Kernel32 { *; }
-keep class net.sentinelsafeguard.app.data.WinDpapi$DataBlob { *; }

# ---------------------------------------------------------------------
# kotlinx-coroutines — Main dispatcher ServiceLoader contract
# (Desktop 1.0.2 fix; WITHOUT-ME class-audit conviction, 2026-11-15).
#
# Dispatchers.Main on the desktop resolves through ServiceLoader:
# kotlinx-coroutines-swing's jar carries
#   META-INF/services/kotlinx.coroutines.internal.MainDispatcherFactory
#     -> kotlinx.coroutines.swing.SwingDispatcherFactory
# and MainDispatcherLoader instantiates the named provider by class
# name at first touch. The 1.0.1 rules had NO coroutines keeps, so
# ProGuard stripped the provider class (output swing jar: 0 classes)
# while the services file still named it: the first present/future
# path that resolves Dispatchers.Main throws the Main-dispatcher
# initialization error.
#
# The keeps below are the targeted set kotlinx-coroutines itself
# ships as consumer rules — the factory interface name, every
# MainDispatcherFactory implementation, and the Swing provider
# itself, all under their original names. No broad keeps.
# Mirrors Mail 1.0.2's audited-intact set.
# ---------------------------------------------------------------------
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keep class * implements kotlinx.coroutines.internal.MainDispatcherFactory {
    <init>();
}
-keep class kotlinx.coroutines.swing.SwingDispatcherFactory { *; }
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keep class * implements kotlinx.coroutines.CoroutineExceptionHandler {
    <init>();
}

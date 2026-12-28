package com.fingerprintiq

import android.os.Build
import android.os.Debug
import java.io.File

/** A check that fails counts as "no". */
internal object DeviceIntegrity {
    val isEmulator: Boolean
        get() = check {
            isEmulator(Build.HARDWARE, Build.PRODUCT, Build.MANUFACTURER, Build.FINGERPRINT, Build.SUPPORTED_ABIS.first()) ||
                emulatorFiles.any(::exists)
        }

    val isRooted: Boolean
        get() = check { isRooted(Build.TAGS, System.getenv("PATH").orEmpty().split(":"), ::exists) }

    val isHooked: Boolean
        get() = check { File("/proc/self/maps").useLines { it.any(::isHookingLibrary) } } ||
            check { ClassLoader.getSystemClassLoader().loadClass("de.robv.android.xposed.XposedBridge") != null }

    val isDebugged: Boolean
        get() = check { Debug.isDebuggerConnected() } ||
            check { File("/proc/self/status").useLines { it.any(::namesTracer) } }

    /**
     * An x86 processor alone says nothing: Chromebooks have one. Nor does a generic fingerprint, which some real
     * phones get when their owner installs another build of Android.
     */
    fun isEmulator(hardware: String, product: String, manufacturer: String, fingerprint: String, cpu: String): Boolean =
        hardware in emulatorHardware || hardware.startsWith("cutf_") ||
            product in emulatorProducts || product.startsWith("sdk_") ||
            manufacturer == "Genymotion" ||
            (fingerprint.startsWith("generic") && cpu.startsWith("x86"))

    /**
     * People who build Android for their own phone sign it with test keys, and that is not root. It counts together
     * with BusyBox, which hardly any phone comes with.
     */
    fun isRooted(tags: String?, path: List<String>, exists: (String) -> Boolean): Boolean {
        fun isInstalled(program: String) = (path + programFolders).any { exists("$it/$program") }
        return isInstalled("su") || isInstalled("magisk") || rootFiles.any(exists) ||
            (tags.orEmpty().contains("test-keys") && isInstalled("busybox"))
    }

    /** Compares the whole file name. The folders in front of it hold names that the app chose. */
    fun isHookingLibrary(lineOfMaps: String): Boolean {
        val name = lineOfMaps.substringAfterLast('/').removePrefix("memfd:").removeSuffix(" (deleted)")
        return name in hookingLibraries || fridaLibrary.matches(name)
    }

    fun namesTracer(lineOfStatus: String): Boolean =
        lineOfStatus.startsWith("TracerPid:") && lineOfStatus.substringAfter(':').trim() != "0"

    private inline fun check(test: () -> Boolean): Boolean = runCatching(test).getOrDefault(false)

    private fun exists(path: String) = File(path).exists()

    private val emulatorHardware = setOf("goldfish", "ranchu", "vbox86", "nox", "ttVM_x86")
    private val emulatorProducts = setOf("sdk", "google_sdk", "vbox86p", "nox", "ttVM_Hdragon", "BlueStacks", "droid4x", "andy")

    /** BlueStacks, Nox, LDPlayer and MEmu can copy the names of a real phone. */
    private val emulatorFiles = listOf(
        "/system/bin/bstfolder", "/system/bin/bstsyncfs", "/system/bin/bstshutdown", "/mnt/windows/BstSharedFolder",
        "/system/bin/nox-prop", "/system/bin/noxd", "/system/bin/nox-vbox-sf",
        "/system/bin/ldinit", "/system/bin/ldmountsf",
        "/system/lib/memuguest.ko", "/dev/memufp",
    )

    private val programFolders = listOf(
        "/system/bin", "/system/xbin", "/system/sbin", "/system/bin/.ext", "/sbin", "/vendor/bin", "/su/bin",
        "/data/local", "/data/local/bin", "/data/local/xbin", "/debug_ramdisk",
    )

    private val rootFiles = listOf("/system/app/Superuser.apk", "/system/xbin/daemonsu", "/sbin/.magisk", "/debug_ramdisk/.magisk", "/data/adb/magisk")

    private val fridaLibrary = Regex("""(lib)?frida-(agent|gadget)(-[\w.-]+)?\.so""")
    private val hookingLibraries = setOf(
        "XposedBridge.jar", "libxposed_art.so", "libxposed_dalvik.so",
        "liblspd.so", "lspd.dex", "libriru_lspd.so", "libriru_edxp.so", "edxp.jar", "liblspatch.so",
        "libsubstrate.so", "libsubstrate-dvm.so",
    )
}

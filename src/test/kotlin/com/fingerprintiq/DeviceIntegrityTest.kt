package com.fingerprintiq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceIntegrityTest {
    private class Device(val hardware: String, val product: String, val manufacturer: String, val fingerprint: String, val cpu: String)

    private fun isEmulator(device: Device) =
        with(device) { DeviceIntegrity.isEmulator(hardware, product, manufacturer, fingerprint, cpu) }

    @Test
    fun `knows emulators`() {
        val emulators = listOf(
            Device("ranchu", "sdk_gphone64_arm64", "Google", "google/sdk_gphone64_arm64/emu64a:16/BE2A.250530.026/13818094:user/release-keys", "arm64-v8a"),
            Device("ranchu", "sdk_gphone64_x86_64", "Google", "google/sdk_gphone64_x86_64/emu64xa:14/UE1A.230829.036/11228894:userdebug/dev-keys", "x86_64"),
            Device("goldfish", "sdk_google_phone_x86", "unknown", "generic_x86/sdk_google_phone_x86/generic_x86:6.0/MASTER/4729342:userdebug/test-keys", "x86"),
            Device("vbox86", "vbox86p", "Genymotion", "Android/vbox86p/vbox86p:11/RQ1A.210105.003/857:userdebug/test-keys", "x86_64"),
            Device("cutf_cvm", "aosp_cf_x86_64_phone", "Google", "Android/aosp_cf_x86_64_phone/vsoc_x86_64:14/UQ1A/1:userdebug/test-keys", "x86_64"),
        )
        for (device in emulators) assertTrue(device.product, isEmulator(device))
    }

    @Test
    fun `takes no real device for an emulator`() {
        val devices = listOf(
            Device("komodo", "komodo", "Google", "google/komodo/komodo:16/BP2A.250605.031.A2/13578606:user/release-keys", "arm64-v8a"),
            Device("qcom", "pa3qxxx", "samsung", "samsung/pa3qxxx/pa3q:15/AP3A.240905.015.A2/S938BXXU1AYA1:user/release-keys", "arm64-v8a"),
            Device("mt6789", "fleur_global", "Xiaomi", "Redmi/fleur_global/fleur:13/TP1A.220624.014/V14:user/release-keys", "arm64-v8a"),
            // A Chromebook, a phone with an Intel processor, and a phone with a generic build of Android on it.
            Device("bertha", "brya", "Google", "google/brya/brya_cheets:13/R130-16033.58.0/12599290:user/release-keys", "x86_64"),
            Device("mofd_v1", "WW_Z00A", "asus", "asus/WW_Z00A/Z00A_1:6.0.1/MMB29P/4.21.40.352:user/release-keys", "x86"),
            Device("qcom", "gsi_gms_arm64", "OnePlus", "generic/gsi_gms_arm64/generic_arm64:15/AP3A.240905.015/1:user/test-keys", "arm64-v8a"),
        )
        for (device in devices) assertFalse(device.product, isEmulator(device))
    }

    @Test
    fun `knows root`() {
        val path = listOf("/product/bin", "/system/bin")
        fun isRooted(tags: String?, vararg files: String) = DeviceIntegrity.isRooted(tags, path) { it in files }

        assertTrue(isRooted("release-keys", "/product/bin/su"))
        assertTrue(isRooted("release-keys", "/system/xbin/su"))
        assertTrue(isRooted("release-keys", "/system/bin/magisk"))
        assertTrue(isRooted("release-keys", "/debug_ramdisk/.magisk"))
        assertTrue(isRooted("test-keys", "/system/xbin/busybox"))
        assertFalse(isRooted("release-keys"))
        assertFalse(isRooted("test-keys"))
        assertFalse(isRooted("release-keys", "/system/xbin/busybox"))
        assertFalse(isRooted(null))
    }

    @Test
    fun `knows hooking libraries`() {
        fun maps(path: String) = "7b1c000000-7b1c021000 r-xp 00000000 fd:05 1234                       $path"

        for (path in listOf(
            "/data/local/tmp/re.frida.server/frida-agent-64.so",
            "/memfd:frida-agent-64.so (deleted)",
            "/data/app/~~x==/com.example.shop-y==/lib/arm64/libfrida-gadget.so",
            "/system/framework/XposedBridge.jar",
            "/data/adb/modules/zygisk_lsposed/lib64/liblspd.so",
            "/data/data/com.saurik.substrate/lib/libsubstrate.so",
        )) assertTrue(path, DeviceIntegrity.isHookingLibrary(maps(path)))

        for (path in listOf(
            "",
            "[anon:libc_malloc]",
            "/apex/com.android.art/lib64/libart.so",
            "/data/app/~~x==/com.frida.cafe-y==/base.apk",
            "/data/app/~~x==/com.xposed.travel-y==/lib/arm64/libapp.so",
            "/data/app/~~x==/com.example.shop-y==/lib/arm64/libsubstrate_node.so",
            "/data/app/~~x==/com.example.shop-y==/lib/arm64/libfridaynight.so",
            "/memfd:jit-cache (deleted)",
        )) assertFalse(path, DeviceIntegrity.isHookingLibrary(maps(path)))
    }

    @Test
    fun `knows a tracer`() {
        assertTrue(DeviceIntegrity.namesTracer("TracerPid:\t4711"))
        assertFalse(DeviceIntegrity.namesTracer("TracerPid:\t0"))
        assertFalse(DeviceIntegrity.namesTracer("Pid:\t4711"))
    }

    @Test
    fun `names the manufacturer once`() {
        assertEquals("Google Pixel 11", modelName("Google", "Pixel 11"))
        assertEquals("samsung SM-S938B", modelName("samsung", "SM-S938B"))
        assertEquals("HTC One", modelName("HTC", "HTC One"))
        assertEquals("ONEPLUS A6003", modelName("OnePlus", "ONEPLUS A6003"))
    }
}

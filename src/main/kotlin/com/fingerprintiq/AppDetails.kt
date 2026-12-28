package com.fingerprintiq

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.provider.Settings
import org.json.JSONObject

/** All that we send about the app and the device. */
internal class AppDetails(
    val id: String,
    val version: String?,
    val build: String,
    val model: String,
    val osVersion: String,
    val tablet: Boolean,
    val deviceId: String?,
    val emulator: Boolean,
    val rooted: Boolean,
    val hooked: Boolean,
    val debugger: Boolean,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("platform", "android")
        .put("id", id)
        .put("version", version)
        .put("build", build)
        .put("sdk", BuildConfig.SDK_VERSION)
        .put("model", model)
        .put("osVersion", osVersion)
        .put("tablet", tablet)
        .put("deviceId", deviceId)
        .put("emulator", emulator)
        .put("rooted", rooted)
        .put("hooked", hooked)
        .put("debugger", debugger)
}

@SuppressLint("HardwareIds")
internal fun readAppDetails(context: Context): AppDetails {
    val app = context.packageManager.getPackageInfo(context.packageName, 0)
    @Suppress("DEPRECATION")
    val versionCode = if (Build.VERSION.SDK_INT >= 28) app.longVersionCode else app.versionCode.toLong()
    val isEmulator = DeviceIntegrity.isEmulator
    return AppDetails(
        id = context.packageName,
        version = app.versionName,
        build = versionCode.toString(),
        model = modelName(Build.MANUFACTURER, Build.MODEL),
        osVersion = Build.VERSION.RELEASE,
        tablet = context.resources.configuration.smallestScreenWidthDp >= 600,
        deviceId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID),
        emulator = isEmulator,
        // Google's own emulators come with root.
        rooted = !isEmulator && DeviceIntegrity.isRooted,
        hooked = DeviceIntegrity.isHooked,
        debugger = DeviceIntegrity.isDebugged,
    )
}

/** "Google Pixel 11", but "HTC One" and not "HTC HTC One". */
internal fun modelName(manufacturer: String, model: String): String =
    if (model.startsWith(manufacturer, ignoreCase = true)) model else "$manufacturer $model"

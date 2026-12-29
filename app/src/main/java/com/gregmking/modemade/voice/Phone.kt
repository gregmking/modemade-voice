package com.gregmking.modemade.voice

import android.Manifest
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.provider.Settings as SystemSettings

/** What the app asks of the phone and its settings. */
internal fun Context.micAllowed() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

internal fun Context.buttonOn(): Boolean {
    val name = ComponentName(this, DictationService::class.java)
    return services().any { it == name }
}

/** Sooner Said and the other builds of this app put their button in the same place. */
internal fun Context.otherButtonOn() = services().any {
    it.packageName != packageName && (it.packageName.startsWith("com.gregmking.soonersaid") || it.packageName.startsWith("com.gregmking.modemade.voice"))
}

private fun Context.services() = SystemSettings.Secure.getString(contentResolver, SystemSettings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
    .orEmpty().split(':').mapNotNull(ComponentName::unflattenFromString)

internal fun Context.openAppInfo() =
    startActivity(Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))

/** Android has no public way to open the page of one service. Its own settings scroll to the one named here, and others ignore it. */
internal fun Context.openAccessibility() {
    val name = ComponentName(this, DictationService::class.java).flattenToString()
    startActivity(Intent(SystemSettings.ACTION_ACCESSIBILITY_SETTINGS).putExtra(HIGHLIGHT, name)
        .putExtra(":settings:show_fragment_args", Bundle().apply { putString(HIGHLIGHT, name) }))
}

private const val HIGHLIGHT = ":settings:fragment_args_key"

/** Opens a page on the web, or does nothing when no app can (a work profile without a browser). */
internal fun Context.openWeb(address: String) = try {
    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)))
} catch (_: android.content.ActivityNotFoundException) {
}

/** Where this phone's settings list the service, as far as that is known. */
internal fun deviceHint(manufacturer: String = Build.MANUFACTURER) = when (manufacturer.lowercase()) {
    "samsung" -> R.string.access_samsung
    "nothing" -> R.string.access_nothing
    "google" -> R.string.access_pixel
    "motorola", "sony" -> R.string.access_downloaded
    "xiaomi", "redmi", "poco" -> R.string.access_xiaomi
    "oneplus", "oppo", "realme" -> R.string.access_oneplus
    else -> null
}

/** False when Android won't take it, as with a text that is too long. */
internal fun Context.copy(text: String) = try {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(getString(R.string.clip_label), text).apply {
        description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    })
    true
} catch (_: RuntimeException) {
    false
}

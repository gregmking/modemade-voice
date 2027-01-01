package com.gregmking.modemade.voice

import com.gregmking.modemade.design.api.GroupRow
import com.gregmking.modemade.design.api.AppContentRow
import com.gregmking.modemade.design.api.AppRowGroup
import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.gregmking.modemade.design.api.AppText
import com.gregmking.modemade.design.api.TextRole
import com.gregmking.modemade.design.api.TextTone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Setup check. It makes no request of its own. */
@Composable
internal fun Diagnostics(
    settings: Settings, enabled: Boolean, connected: Boolean, microphone: Boolean, go: (Screen) -> Unit, back: (() -> Unit)?,
) = Page(stringResource(R.string.diagnostics), back) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val manager = context.getSystemService(NotificationManager::class.java)
    var internet by remember { mutableStateOf(false) }
    /** Null until the saved key has been read. */
    var readable by remember { mutableStateOf<Boolean?>(null) }
    var notifications by remember { mutableStateOf(false) }
    var other by remember { mutableStateOf(false) }
    var asked by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notifications = it
        asked = true
    }
    LifecycleResumeEffect(Unit) {
        val refresh = scope.launch {
            readable = withContext(Dispatchers.IO) { settings.geminiKey.isNotEmpty() }
            val network = context.getSystemService(ConnectivityManager::class.java)
            internet = network.getNetworkCapabilities(network.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
            notifications = manager.areNotificationsEnabled() &&
                manager.getNotificationChannel(MicService.CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
            other = context.otherButtonOn()
        }
        onPauseOrDispose { refresh.cancel() }
    }

    AppRowGroup(
        check(R.string.check_service, enabled && connected, {
            if (enabled && !connected) {
                Detail(R.string.service_disconnected_info)
                Detail(R.string.keeps_stopping)
            }
            if (other) AppText(stringResource(R.string.other_button), role = TextRole.Supporting, tone = TextTone.Error)
            if (!enabled || !connected) deviceHint()?.let { Detail(it) }
        }) {
            Do(R.string.open_settings, context::openAccessibility)
            if (enabled && !connected) Do(R.string.app_info, context::openAppInfo)
        },
        check(R.string.check_audio, microphone) { Do(R.string.app_info, context::openAppInfo) },
        check(R.string.check_network, internet),
        check(R.string.check_key, readable, {
            Detail(when {
                !settings.hasKey -> R.string.no_key_info
                readable == false -> R.string.unreadable_key
                else -> R.string.check_key_help
            })
        }) { Do(R.string.api_key) { go(Screen.Gemini) } },
    )
    AppRowGroup(check(R.string.check_stop, notifications.takeIf { it }, { Detail(R.string.stop_help) }) {
        if (!notifications && !asked && !manager.areNotificationsEnabled()) Do(R.string.allow_notifications) { ask.launch(Manifest.permission.POST_NOTIFICATIONS) }
        Do(R.string.manage_notifications) {
            context.startActivity(Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName))
        }
    })
}

/** [ready] is null for what works without, too. */
private fun check(name: Int, ready: Boolean?, details: @Composable () -> Unit = {}, actions: (@Composable () -> Unit)? = null): GroupRow = { position ->
    AppContentRow(position) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                AppText(stringResource(name), Modifier.weight(1f))
                if (ready != null) AppText(
                    stringResource(if (ready) R.string.check_ready else R.string.check_needed), role = TextRole.Label, tone = if (ready) TextTone.Secondary else TextTone.Error,
                )
            }
            details()
            if (actions != null) Buttons(content = actions)
        }
    }
}

@Composable
private fun Detail(text: Int) = AppText(stringResource(text), role = TextRole.Supporting, tone = TextTone.Secondary)

@Composable
private fun Do(name: Int, action: () -> Unit) = QuietButton(name, inRow = true, onClick = action)

package com.camidefteri.app.ui.settings

import android.app.Activity
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.camidefteri.app.R
import com.camidefteri.app.domain.PrayerTimesHelper
import com.camidefteri.app.social.CloudState
import com.camidefteri.app.social.SocialException
import com.camidefteri.app.ui.MainViewModel
import com.camidefteri.app.ui.common.currentLocale
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Settings card: switch the cloud backup on or off, see when it last ran, sync by hand. */
@Composable
internal fun CloudBackupCard(vm: MainViewModel) {
    if (!vm.social.available) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by vm.cloud.state.collectAsStateWithLifecycle()
    val locale = currentLocale()
    var message by remember { mutableStateOf<String?>(null) }
    val res = context.resources

    fun formatTime(ms: Long?): String = if (ms == null) res.getString(R.string.cloud_never) else
        res.getString(
            R.string.cloud_last,
            DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                .withLocale(locale).withZone(PrayerTimesHelper.ZONE).format(Instant.ofEpochMilli(ms)),
        )

    fun report(restored: Int) {
        val s = vm.cloud.state.value
        message = when {
            s is CloudState.Failed -> null
            restored > 0 -> res.getString(R.string.cloud_restored, restored)
            else -> res.getString(R.string.cloud_synced)
        }
    }

    val on = state !is CloudState.Off
    SettingsCard(stringResource(R.string.cloud_title)) {
        Text(stringResource(R.string.cloud_body), style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.cloud_switch), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(
                checked = on,
                enabled = state !is CloudState.Working,
                onCheckedChange = { checked ->
                    message = null
                    if (checked) {
                        val activity = context as? Activity ?: return@Switch
                        scope.launch {
                            try {
                                report(vm.cloud.enable(activity))
                                vm.publishNow()
                            } catch (e: SocialException) {
                                if (e.reason != SocialException.Reason.CANCELLED) {
                                    message = res.getString(
                                        if (e.reason == SocialException.Reason.NETWORK) R.string.cloud_err_network else R.string.cloud_err_other,
                                    )
                                }
                            }
                        }
                    } else {
                        vm.cloud.disable()
                        message = res.getString(R.string.cloud_off_note)
                    }
                },
            )
        }
        when (val s = state) {
            CloudState.Off -> {}
            CloudState.Working -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.cloud_working), style = MaterialTheme.typography.bodySmall)
            }
            is CloudState.On -> Text(formatTime(s.lastBackupAt), style = MaterialTheme.typography.bodySmall)
            is CloudState.Failed -> {
                Text(formatTime(s.lastBackupAt), style = MaterialTheme.typography.bodySmall)
                Text(
                    stringResource(if (s.reason == SocialException.Reason.NETWORK) R.string.cloud_err_network else R.string.cloud_err_other),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                )
            }
        }
        if (on) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { message = null; scope.launch { report(vm.cloud.sync()) } },
                enabled = state !is CloudState.Working,
            ) { Text(stringResource(R.string.cloud_sync_now)) }
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
    }
}

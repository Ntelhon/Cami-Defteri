package com.camidefteri.app.ui.friends

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.camidefteri.app.R
import com.camidefteri.app.domain.PrayerTimesHelper
import com.camidefteri.app.domain.SharedGoalType
import com.camidefteri.app.social.FriendEntry
import com.camidefteri.app.social.FriendWatchWorker
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Switch for friend notifications; asks for the notification permission on Android 13+. */
@Composable
fun NotificationToggle(on: Boolean, onChange: (Boolean) -> Unit) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> onChange(granted) }
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.lb_notifications), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.lb_notifications_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(8.dp))
            Switch(checked = on, onCheckedChange = { checked ->
                if (checked && Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else onChange(checked)
            })
        }
    }
}

@Composable
fun SharedGoalsHeader(canCreate: Boolean, onNew: () -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.sg_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = onNew, enabled = canCreate) { Text(stringResource(R.string.sg_new)) }
        }
        Text(
            stringResource(if (canCreate) R.string.sg_body else R.string.sg_need_friends),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun SharedGoalCard(view: GoalView, onLeave: () -> Unit) {
    val context = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    val goal = view.goal
    val today = LocalDate.now(PrayerTimesHelper.ZONE)
    val endDay = Instant.ofEpochMilli(goal.end).atZone(PrayerTimesHelper.ZONE).toLocalDate()
    val daysLeft = ChronoUnit.DAYS.between(today, endDay).toInt()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(FriendWatchWorker.goalTitle(context, goal), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(
                    when {
                        view.done -> stringResource(R.string.sg_done)
                        !goal.active() -> stringResource(R.string.sg_ended)
                        daysLeft <= 1 -> stringResource(R.string.sg_last_day)
                        else -> stringResource(R.string.sg_days_left, daysLeft)
                    },
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                LinearProgressIndicator(
                    progress = { if (view.target == 0) 0f else (view.reached.toFloat() / view.target).coerceIn(0f, 1f) },
                    modifier = Modifier.weight(1f).height(8.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text("${view.reached} / ${view.target}", style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                view.members.joinToString(" · ") { m -> (if (m.isMe) "${m.name} (${context.getString(R.string.lb_you)})" else m.name) + " ${m.count}" },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            TextButton(onClick = { confirm = true }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                Text(stringResource(if (view.mine) R.string.sg_delete else R.string.sg_leave), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            text = { Text(stringResource(if (view.mine) R.string.sg_delete_confirm else R.string.sg_leave_confirm)) },
            confirmButton = { TextButton(onClick = { confirm = false; onLeave() }) { Text(stringResource(if (view.mine) R.string.sg_delete else R.string.sg_leave)) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.lb_cancel)) } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewGoalDialog(
    friends: List<FriendEntry>,
    districts: List<String>,
    onCreate: (SharedGoalType, String?, Int, GoalPeriod, List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var type by remember { mutableStateOf(SharedGoalType.DISTRICT) }
    var district by remember { mutableStateOf(districts.firstOrNull() ?: "") }
    var countText by remember { mutableStateOf("20") }
    var period by remember { mutableStateOf(GoalPeriod.MONTH_END) }
    var chosen by remember { mutableStateOf(friends.map { it.uid }.take(9).toSet()) }
    var menu by remember { mutableStateOf(false) }
    val count = countText.toIntOrNull()?.coerceIn(1, 3000) ?: 0
    val valid = chosen.isNotEmpty() && when (type) {
        SharedGoalType.DISTRICT -> district.isNotBlank()
        SharedGoalType.COUNT -> count > 0
        SharedGoalType.FAMOUS50 -> true
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sg_new)) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                Label(R.string.sg_type_label)
                listOf(
                    SharedGoalType.DISTRICT to R.string.sg_type_district,
                    SharedGoalType.FAMOUS50 to R.string.sg_type_famous,
                    SharedGoalType.COUNT to R.string.sg_type_count,
                ).forEach { (t, label) -> RadioRow(stringResource(label), type == t) { type = t } }
                when (type) {
                    SharedGoalType.DISTRICT -> ExposedDropdownMenuBox(expanded = menu, onExpandedChange = { menu = it }) {
                        OutlinedTextField(
                            value = district, onValueChange = {}, readOnly = true,
                            label = { Text(stringResource(R.string.sg_district_label)) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(menu) },
                            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                        )
                        ExposedDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            districts.forEach { d -> DropdownMenuItem(text = { Text(d) }, onClick = { district = d; menu = false }) }
                        }
                    }
                    SharedGoalType.COUNT -> OutlinedTextField(
                        value = countText, onValueChange = { countText = it.filter(Char::isDigit).take(4) },
                        label = { Text(stringResource(R.string.sg_count_label)) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    SharedGoalType.FAMOUS50 -> {}
                }
                Spacer(Modifier.height(8.dp))
                Label(R.string.sg_period_label)
                GoalPeriod.entries.forEach { p -> RadioRow(stringResource(p.label), period == p) { period = p } }
                Spacer(Modifier.height(8.dp))
                Label(R.string.sg_friends_label)
                friends.forEach { f ->
                    val checked = f.uid in chosen
                    Row(
                        Modifier.fillMaxWidth().toggleable(
                            value = checked, role = Role.Checkbox,
                            // The creator plus at most 9 friends.
                            enabled = checked || chosen.size < 9,
                            onValueChange = { chosen = if (it) chosen + f.uid else chosen - f.uid },
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = checked, onCheckedChange = null)
                        Spacer(Modifier.width(8.dp))
                        Text(f.name)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.sg_privacy), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    onCreate(type, if (type == SharedGoalType.DISTRICT) district else null, if (type == SharedGoalType.COUNT) count else 0, period, chosen.toList())
                },
            ) { Text(stringResource(R.string.sg_create)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.lb_cancel)) } },
    )
}

@Composable
private fun Label(res: Int) {
    Text(stringResource(res), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(vertical = 4.dp))
}

@Composable
private fun RadioRow(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected = selected, onClick = onClick, role = Role.RadioButton).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(8.dp))
        Text(text)
    }
}

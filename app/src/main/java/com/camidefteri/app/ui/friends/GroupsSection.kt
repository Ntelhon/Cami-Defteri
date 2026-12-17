package com.camidefteri.app.ui.friends

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.camidefteri.app.R
import com.camidefteri.app.social.GroupInfo
import com.camidefteri.app.social.GroupsRepository

/** "Friends" plus one chip per group: picks whose leaderboard is shown. */
@Composable
fun ScopeChips(groups: List<GroupInfo>, scope: String?, onSelect: (String?) -> Unit) {
    if (groups.isEmpty()) return
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = scope == null, onClick = { onSelect(null) },
            label = { Text(stringResource(R.string.grp_scope_friends)) },
            leadingIcon = { Icon(Icons.Filled.Person, null, Modifier.size(18.dp)) },
        )
        groups.forEach { g ->
            FilterChip(
                selected = scope == g.id, onClick = { onSelect(g.id) },
                label = { Text(g.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Filled.Groups, null, Modifier.size(18.dp)) },
            )
        }
    }
}

/** The user's groups, with each code to share, and a button to start a new one. */
@Composable
fun GroupsCard(groups: List<GroupInfo>, myUid: String, enabled: Boolean, onCreate: (String) -> Unit, onLeave: (GroupInfo) -> Unit) {
    var creating by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.grp_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { creating = true }, enabled = enabled) {
                    Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(stringResource(R.string.grp_create))
                }
            }
            Text(stringResource(R.string.grp_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            groups.forEach { g ->
                Spacer(Modifier.height(10.dp))
                HorizontalDivider()
                Spacer(Modifier.height(6.dp))
                GroupRow(g, isCreator = g.createdBy == myUid, enabled = enabled, onLeave = { onLeave(g) })
            }
        }
    }
    if (creating) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { creating = false },
            title = { Text(stringResource(R.string.grp_create)) },
            text = {
                OutlinedTextField(name, { name = it.take(GroupsRepository.MAX_NAME) }, label = { Text(stringResource(R.string.grp_name)) }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = { creating = false; onCreate(name) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.grp_create_ok)) }
            },
            dismissButton = { TextButton(onClick = { creating = false }) { Text(stringResource(R.string.lb_cancel)) } },
        )
    }
}

@Composable
private fun GroupRow(group: GroupInfo, isCreator: Boolean, enabled: Boolean, onLeave: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var confirm by remember { mutableStateOf(false) }
    Text(group.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(
        stringResource(R.string.grp_members, group.members.size, GroupsRepository.MAX_MEMBERS),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            group.code, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f),
        )
        IconButton(onClick = {
            clipboard.setText(AnnotatedString(group.code))
            Toast.makeText(context, R.string.lb_copied, Toast.LENGTH_SHORT).show()
        }) { Icon(Icons.Filled.ContentCopy, null) }
        OutlinedButton(onClick = {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, context.getString(R.string.grp_invite_text, group.name, group.code))
            }
            context.startActivity(Intent.createChooser(send, null))
        }) { Text(stringResource(R.string.lb_invite)) }
    }
    TextButton(onClick = { confirm = true }, enabled = enabled, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
        Text(stringResource(if (isCreator) R.string.grp_delete else R.string.grp_leave), color = MaterialTheme.colorScheme.error)
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            text = { Text(stringResource(if (isCreator) R.string.grp_delete_confirm else R.string.grp_leave_confirm, group.name)) },
            confirmButton = {
                TextButton(onClick = { confirm = false; onLeave() }) {
                    Text(stringResource(if (isCreator) R.string.grp_delete else R.string.grp_leave), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.lb_cancel)) } },
        )
    }
}

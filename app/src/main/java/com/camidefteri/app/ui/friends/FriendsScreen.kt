package com.camidefteri.app.ui.friends

import android.app.Activity
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.camidefteri.app.R
import com.camidefteri.app.social.FriendEntry
import com.camidefteri.app.social.GroupsRepository
import com.camidefteri.app.social.SocialRepository
import com.camidefteri.app.ui.MainViewModel
import com.camidefteri.app.ui.share.ShareCard
import com.camidefteri.app.ui.share.ShareCardLabels

@Composable
fun FriendsScreen(main: MainViewModel, vm: FriendsViewModel = viewModel()) {
    val context = LocalContext.current
    val stats by main.stats.collectAsState()
    val profile by vm.profile.collectAsState()
    val entries by vm.entries.collectAsState()
    val loading by vm.loading.collectAsState()
    val sort by vm.sort.collectAsState()
    val message by vm.message.collectAsState()
    val goalViews by vm.goalViews.collectAsState()
    val notifications by vm.notifications.collectAsState()
    val mosques by main.mosques.collectAsState()
    val groups by vm.groups.collectAsState()
    val scope by vm.scope.collectAsState()
    var newGoal by remember { mutableStateOf(false) }

    LaunchedEffect(message) {
        message?.let {
            Toast.makeText(context, context.getString(it.text, it.arg), Toast.LENGTH_SHORT).show()
            vm.messageShown()
        }
    }
    LaunchedEffect(profile?.uid) { if (profile != null) vm.refresh() }

    val sorted = remember(entries, sort) { sort.sort(entries) }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text(stringResource(R.string.friends_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        }
        item { ShareCardSection(main, profile?.name) }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.lb_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else if (profile != null) IconButton(onClick = vm::refresh) { Icon(Icons.Filled.Refresh, stringResource(R.string.lb_refresh)) }
                    }
                    when {
                        !vm.available -> Text(stringResource(R.string.lb_not_configured), style = MaterialTheme.typography.bodyMedium)
                        profile == null -> {
                            Text(stringResource(R.string.lb_signin_body), style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = { (context as? Activity)?.let { vm.signIn(it, stats) } },
                                enabled = !loading,
                            ) { Text(stringResource(R.string.lb_signin)) }
                        }
                        else -> {
                            MyCode(profile!!.code)
                            Spacer(Modifier.height(12.dp))
                            AddFriend(onAdd = vm::addCode, enabled = !loading)
                            Spacer(Modifier.height(8.dp))
                            Text(stringResource(R.string.lb_rule), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        if (profile != null) {
            item {
                GroupsCard(groups, profile!!.uid, enabled = !loading, onCreate = vm::createGroup, onLeave = vm::leaveGroup)
            }
            item { ScopeChips(groups, scope, vm::selectScope) }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LeaderboardSort.entries.forEach { s ->
                        FilterChip(selected = s == sort, onClick = { vm.setSort(s) }, label = { Text(stringResource(s.label)) })
                    }
                }
            }
            if (sorted.size <= 1 && !loading) {
                item { Text(stringResource(if (scope == null) R.string.lb_empty else R.string.grp_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(sorted, key = { it.uid }) { e ->
                LeaderboardRow(
                    rank = sorted.indexOf(e) + 1, entry = e, value = sort.value(e),
                    // In a group, people leave by themselves: only friends can be removed.
                    onRemove = if (scope == null) ({ vm.removeFriend(e.uid) }) else null,
                )
            }
            item { NotificationToggle(notifications, vm::setNotifications) }
            val friends = entries.filter { !it.isMe }
            item { SharedGoalsHeader(canCreate = friends.isNotEmpty() && !loading, onNew = { newGoal = true }) }
            if (goalViews.isEmpty()) {
                item { Text(stringResource(R.string.sg_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(goalViews, key = { "goal-" + it.goal.id }) { g -> SharedGoalCard(g, onLeave = { vm.leaveGoal(g.goal) }) }
            item { AccountActions(vm, profile!!.name) }
        }
    }
    if (newGoal) {
        val districts = remember(mosques) { mosques.mapNotNull { it.mosque.district }.toSortedSet().toList() }
        NewGoalDialog(
            friends = entries.filter { !it.isMe },
            districts = districts,
            onCreate = { type, district, target, period, friends ->
                newGoal = false
                vm.createGoal(type, district, target, period, friends)
            },
            onDismiss = { newGoal = false },
        )
    }
}

@Composable
private fun ShareCardSection(main: MainViewModel, name: String?) {
    val context = LocalContext.current
    val stats by main.stats.collectAsState()
    val bitmap = remember(stats, name) { ShareCard.render(stats, ShareCardLabels.from(context, stats), name) }
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(
                bitmap.asImageBitmap(), null,
                Modifier.width(120.dp).aspectRatio(ShareCard.WIDTH / ShareCard.HEIGHT.toFloat()).background(MaterialTheme.colorScheme.surface, RoundedCornerShape(8.dp)),
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.share_card_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.share_card_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                Button(onClick = {
                    ShareCard.share(context, bitmap, context.getString(R.string.share_text, stats.collection, stats.famous50))
                }) {
                    Icon(Icons.Filled.Share, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.share_card_button))
                }
            }
        }
    }
}

@Composable
private fun MyCode(code: String) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    Text(stringResource(R.string.lb_my_code), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            code.chunked(3).joinToString(" "),
            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 28.sp, letterSpacing = 2.sp,
            color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f),
        )
        IconButton(onClick = {
            clipboard.setText(AnnotatedString(code))
            Toast.makeText(context, R.string.lb_copied, Toast.LENGTH_SHORT).show()
        }) { Icon(Icons.Filled.ContentCopy, null) }
        OutlinedButton(onClick = {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, context.getString(R.string.lb_invite_text, code))
            }
            context.startActivity(Intent.createChooser(send, null))
        }) { Text(stringResource(R.string.lb_invite)) }
    }
}

@Composable
private fun AddFriend(onAdd: (String) -> Unit, enabled: Boolean) {
    var code by rememberSaveable { mutableStateOf("") }
    val clean = SocialRepository.normalizeCode(code)
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = code,
            onValueChange = { code = it.take(14) },
            label = { Text(stringResource(R.string.lb_add_hint)) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Button(
            onClick = { onAdd(clean); code = "" },
            enabled = enabled && (clean.length == SocialRepository.CODE_LENGTH || GroupsRepository.isGroupCode(clean)),
        ) { Text(stringResource(R.string.lb_add)) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LeaderboardRow(rank: Int, entry: FriendEntry, value: Int, onRemove: (() -> Unit)?) {
    var confirm by remember { mutableStateOf(false) }
    val medal = when (rank) { 1 -> "🥇"; 2 -> "🥈"; 3 -> "🥉"; else -> null }
    val bg = if (entry.isMe) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
    Row(
        Modifier.fillMaxWidth()
            .background(bg, RoundedCornerShape(12.dp))
            .combinedClickable(onClick = {}, onLongClick = { if (!entry.isMe && onRemove != null) confirm = true })
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(medal ?: "$rank", Modifier.widthIn(min = 32.dp), style = MaterialTheme.typography.titleMedium)
        Column(Modifier.weight(1f)) {
            Text(
                if (entry.isMe) "${entry.name} (${stringResource(R.string.lb_you)})" else entry.name,
                style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${stringResource(R.string.goal_famous50)} ${entry.famous50}/50 · ${stringResource(R.string.lb_sort_districts)} ${entry.districtsComplete} · 🏅 ${entry.achievements}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Text("$value", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            text = { Text(stringResource(R.string.lb_remove_friend, entry.name)) },
            confirmButton = { TextButton(onClick = { confirm = false; onRemove?.invoke() }) { Text(stringResource(R.string.lb_remove)) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.lb_cancel)) } },
        )
    }
}

@Composable
private fun AccountActions(vm: FriendsViewModel, name: String) {
    val context = LocalContext.current
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    HorizontalDivider()
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = { renaming = true }) {
            Icon(Icons.Filled.Edit, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.lb_rename))
        }
        TextButton(onClick = vm::signOut) { Text(stringResource(R.string.lb_sign_out)) }
    }
    TextButton(onClick = { deleting = true }) {
        Text(stringResource(R.string.lb_delete_account), color = MaterialTheme.colorScheme.error)
    }
    if (renaming) {
        var text by remember { mutableStateOf(name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(stringResource(R.string.lb_rename)) },
            text = {
                OutlinedTextField(text, { text = it.take(SocialRepository.MAX_NAME) }, label = { Text(stringResource(R.string.lb_nickname)) }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = { renaming = false; vm.rename(text) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.lb_save)) }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text(stringResource(R.string.lb_cancel)) } },
        )
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.lb_delete_account)) },
            text = { Text(stringResource(R.string.lb_delete_confirm)) },
            confirmButton = {
                TextButton(onClick = { deleting = false; (context as? Activity)?.let(vm::deleteAccount) }) {
                    Text(stringResource(R.string.lb_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.lb_cancel)) } },
        )
    }
}

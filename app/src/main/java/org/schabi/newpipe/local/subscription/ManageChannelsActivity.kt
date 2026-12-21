package org.schabi.newpipe.local.subscription

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.ImageView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.ViewModelProvider
import org.schabi.newpipe.R
import org.schabi.newpipe.database.feed.model.FeedGroupEntity
import org.schabi.newpipe.database.subscription.ChannelSettings
import org.schabi.newpipe.local.feed.notifications.NotificationHelper
import org.schabi.newpipe.settings.SettingsActivity
import org.schabi.newpipe.util.Localization
import org.schabi.newpipe.util.PicassoHelper
import org.schabi.newpipe.util.ThemeHelper

class ManageChannelsActivity : AppCompatActivity() {
    private lateinit var model: ChannelSettingsViewModel
    private var alertsAvailable by mutableStateOf(false)
    private var confirmDiscard by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeHelper.setTheme(this)
        Localization.assureCorrectAppLanguage(this)
        super.onCreate(savedInstanceState)
        model = ViewModelProvider(this)[ChannelSettingsViewModel::class.java]
        model.start(
            intent.getLongExtra(GROUP, FeedGroupEntity.GROUP_ALL_ID),
            intent.getBooleanExtra(NOTIFICATIONS, false),
            intent.getStringExtra(SEARCH).orEmpty()
        )
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = cancel()
        })
        val light = ThemeHelper.isLightThemeSelected(this)
        val palette = if (light) {
            lightColorScheme(primary = Color(0xFF006961), background = Color.White)
        } else {
            darkColorScheme(
                primary = Color(0xFF79E1D4),
                background = if (ThemeHelper.isBlackThemeSelected(this)) Color.Black else Color(0xFF151515)
            )
        }
        val toolbar = Color(ThemeHelper.resolveColorFromAttr(this, R.attr.colorPrimary))
        setContentView(ComposeView(this).apply {
            setContent {
                MaterialTheme(colorScheme = palette) {
                    Surface(color = palette.background, modifier = Modifier.fillMaxSize()) {
                        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
                            Header(toolbar, light)
                            if (model.saving) LinearProgressIndicator(Modifier.fillMaxWidth())
                            else ChannelList()
                        }
                        if (confirmDiscard) {
                            AlertDialog(
                                onDismissRequest = { confirmDiscard = false },
                                title = { Text(stringResource(R.string.channel_discard_changes)) },
                                confirmButton = {
                                    TextButton(onClick = { finish() }) { Text(stringResource(R.string.channel_discard)) }
                                },
                                dismissButton = {
                                    TextButton(onClick = { confirmDiscard = false }) {
                                        Text(stringResource(R.string.channel_keep_editing))
                                    }
                                }
                            )
                        }
                    }
                    LaunchedEffect(model.saved) { if (model.saved) finish() }
                }
            }
        })
    }

    override fun onResume() {
        super.onResume()
        alertsAvailable = NotificationHelper.areNewStreamsNotificationsEnabled(this)
    }

    private fun cancel() {
        if (model.saving) return
        if (model.draft.changed) confirmDiscard = true else finish()
    }

    private fun openSettings() {
        if (NotificationHelper.areNotificationsEnabledOnDevice(this)) {
            startActivity(Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_FEED, true))
        } else {
            NotificationHelper.openNewPipeSystemNotificationSettings(this)
        }
    }

    @Composable
    private fun Header(toolbar: Color, light: Boolean) {
        Row(
            Modifier.fillMaxWidth().background(toolbar).heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = ::cancel) {
                Icon(Icons.Default.Close, stringResource(R.string.cancel), tint = Color.White)
            }
            Text(stringResource(R.string.manage_channels), Modifier.weight(1f), color = Color.White,
                fontSize = 19.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TextButton(onClick = model::save, enabled = !model.saving) {
                Text(stringResource(R.string.channel_save), color = Color.White)
            }
        }
        // The segmented control stays visually separate from the service-coloured toolbar.
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(10.dp)).background(if (light) Color(0xFFE8ECEF) else Color(0xFF303336))
            .padding(4.dp).selectableGroup()) {
            for (alerts in listOf(false, true)) {
                val selected = model.notifications == alerts
                val ink = when {
                    !selected -> if (light) Color(0xFF303336) else Color.White
                    light -> Color.White
                    else -> Color(0xFF002B27)
                }
                Row(
                    Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(7.dp))
                        .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .selectable(selected, role = Role.Tab) { model.notifications = alerts },
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(if (alerts) Icons.Default.Notifications else Icons.Default.Refresh, null,
                        Modifier.size(19.dp), tint = ink)
                    Text(stringResource(if (alerts) R.string.notifications else R.string.channel_refresh_tab),
                        Modifier.padding(start = 5.dp), color = ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }

    @Composable
    private fun ChannelList() {
        val rows = model.channels
        val query = model.search
        val matches = remember(rows, query) {
            rows.orEmpty().filter { it.channel.name.orEmpty().contains(query, ignoreCase = true) }
        }
        val notifications = model.notifications
        val draft = model.draft
        val grid = model.grid
        val scroll = rememberLazyGridState()
        LaunchedEffect(model.groupId, query) { scroll.scrollToItem(0) }

        if (model.saveFailed || model.loadFailed) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(if (model.saveFailed) R.string.channel_save_failed else R.string.channel_load_failed),
                    Modifier.weight(1f))
                TextButton(onClick = { if (model.saveFailed) model.save() else model.reload() }) {
                    Text(stringResource(R.string.retry))
                }
            }
        }

        LazyVerticalGrid(
            columns = if (grid) GridCells.Adaptive(145.dp) else GridCells.Fixed(1),
            state = scroll, modifier = Modifier.fillMaxSize()
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    if (notifications && !alertsAvailable) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.channel_alerts_disabled), Modifier.weight(1f), fontSize = 14.sp)
                            TextButton(onClick = ::openSettings) { Text(stringResource(R.string.settings)) }
                        }
                    }
                    SearchAndLayout()
                    GroupAndActions(matches, notifications)
                    HorizontalDivider()
                    if (rows == null && !model.loadFailed) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (rows != null && matches.isEmpty()) {
                        Text(stringResource(R.string.channel_empty), Modifier.padding(24.dp))
                    }
                }
            }
            items(matches, key = { it.channel.uid }) { row ->
                ChannelRow(row, grid, notifications, draft)
            }
        }
    }

    @Composable
    private fun SearchAndLayout() {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = model.search, onValueChange = { model.search = it }, modifier = Modifier.weight(1f),
                singleLine = true, placeholder = { Text(stringResource(R.string.channel_search_hint)) },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                trailingIcon = if (model.search.isEmpty()) null else ({
                    IconButton(onClick = { model.search = "" }) {
                        Icon(Icons.Default.Close, stringResource(R.string.clear))
                    }
                })
            )
            IconButton(onClick = { model.grid = !model.grid }) {
                Icon(if (model.grid) Icons.Default.List else Icons.Default.GridView,
                    stringResource(if (model.grid) R.string.list else R.string.grid))
            }
        }
    }

    @Composable
    private fun GroupAndActions(matches: List<ChannelSettings>, alerts: Boolean) {
        val draft = model.draft
        val eligible = if (alerts) matches.filter(draft::refreshing) else matches
        val enabled = eligible.count { draft.checked(it, alerts) }
        var expanded by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                TextButton(onClick = { expanded = true }) {
                    Text(model.groups.firstOrNull { it.uid == model.groupId }?.name
                        ?: stringResource(R.string.channel_scope_all), Modifier.weight(1f, fill = false),
                        overflow = TextOverflow.Ellipsis, maxLines = 1)
                    Icon(Icons.Default.ArrowDropDown, null)
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.channel_scope_all)) }, onClick = {
                        expanded = false
                        model.selectGroup(FeedGroupEntity.GROUP_ALL_ID)
                    })
                    model.groups.forEach { group ->
                        DropdownMenuItem(text = { Text(group.name) }, onClick = {
                            expanded = false
                            model.selectGroup(group.uid)
                        })
                    }
                }
            }
            Text(stringResource(if (alerts) R.string.channel_notification_count else R.string.channel_refresh_count,
                enabled, eligible.size), Modifier.padding(end = 8.dp), fontSize = 13.sp)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { draft.set(eligible, alerts, true) }, enabled = enabled < eligible.size) {
                Text(if (alerts) stringResource(R.string.channel_alerts_on)
                    else stringResource(R.string.channel_enable_all, eligible.size))
            }
            if (matches.size != eligible.size) {
                Text(stringResource(R.string.channel_paused_count, matches.size - eligible.size), fontSize = 12.sp)
            }
            TextButton(onClick = { draft.set(eligible, alerts, false) }, enabled = enabled > 0) {
                Text(if (alerts) stringResource(R.string.channel_alerts_off)
                    else stringResource(R.string.channel_pause_all, eligible.size))
            }
        }
    }

    companion object {
        private const val GROUP = "group"
        private const val NOTIFICATIONS = "notifications"

        private const val SEARCH = "search"

        fun open(
            context: Context,
            groupId: Long = FeedGroupEntity.GROUP_ALL_ID,
            notifications: Boolean = false,
            search: String = ""
        ) {
            context.startActivity(Intent(context, ManageChannelsActivity::class.java)
                .putExtra(GROUP, groupId).putExtra(NOTIFICATIONS, notifications).putExtra(SEARCH, search))
        }
    }
}

@Composable
private fun ChannelRow(row: ChannelSettings, grid: Boolean, alerts: Boolean, draft: ChannelDraft) {
    val enabled = !alerts || draft.refreshing(row)
    val checked = draft.checked(row, alerts)
    val channel = row.channel
    val modifier = Modifier.fillMaxWidth().alpha(if (enabled) 1f else .55f)
        .toggleable(checked, enabled, role = Role.Checkbox) { draft.set(listOf(row), alerts, it) }
    val control = @Composable {
        if (alerts) {
            Icon(if (checked) Icons.Default.Notifications else Icons.Outlined.Notifications, null,
                Modifier.size(48.dp).padding(12.dp),
                tint = if (checked) MaterialTheme.colorScheme.primary else LocalContentColor.current)
        } else {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                Checkbox(checked = checked, onCheckedChange = null)
            }
        }
    }
    val avatar = @Composable {
        AndroidView(
            factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
            modifier = Modifier.size(42.dp).clip(CircleShape),
            update = { PicassoHelper.loadScaledDownThumbnail(it.context, channel.avatarUrl).into(it) }
        )
    }
    val label = @Composable {
        Text(channel.name.orEmpty(), fontWeight = FontWeight.Medium, fontSize = 15.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        val subscribers = channel.subscriberCount ?: -1L
        val detail = when {
            !enabled -> stringResource(R.string.channel_refresh_paused)
            subscribers < 0 -> stringResource(R.string.subscribers_count_not_available)
            else -> Localization.shortSubscriberCount(androidx.compose.ui.platform.LocalContext.current, subscribers)
        }
        Text(detail, color = LocalContentColor.current.copy(alpha = .74f), fontSize = 12.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (grid) {
        Column(modifier.padding(vertical = 10.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(52.dp)) {
                control()
                Box(Modifier.align(Alignment.Center)) { avatar() }
            }
            label()
        }
    } else {
        Row(modifier.heightIn(min = 66.dp).padding(start = 4.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            control()
            avatar()
            Column(Modifier.padding(start = 14.dp)) { label() }
        }
    }
}

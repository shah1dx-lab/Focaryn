package dev.focaryn.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import dev.focaryn.data.Cat
import dev.focaryn.data.Event
import dev.focaryn.data.EventLog
import dev.focaryn.data.Item
import dev.focaryn.data.ItemKind
import dev.focaryn.data.ItemStatus
import dev.focaryn.data.Items
import dev.focaryn.engine.AppLogos
import dev.focaryn.engine.IconCache
import dev.focaryn.lock.ItemData
import dev.focaryn.lock.LockType
import dev.focaryn.lock.TimeLine
import dev.focaryn.net.TrustedClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class Tab(val label: String) {
    APPS("Apps"),
    SITES("Sites"),
    WELLBEING("Wellbeing"),
    LOG("Log"),
}

private val rowCache = java.util.concurrent.ConcurrentHashMap<ItemKind, List<Item>>()
private val logoCache = java.util.concurrent.ConcurrentHashMap<String, android.graphics.Bitmap>()

private fun Tab.icon() = when (this) {
    Tab.APPS -> FIcons.Apps
    Tab.SITES -> FIcons.Sites
    Tab.LOG -> FIcons.Log
    Tab.WELLBEING -> FIcons.Moon
}

private fun Tab.color(c: FocaryColors): Color = when (this) {
    Tab.APPS -> c.tabApps
    Tab.SITES -> c.tabSites
    Tab.LOG -> c.tabLog
    Tab.WELLBEING -> c.schedule
}

/** The main screen: top bar with a gear, three tabs at the bottom. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(state: AppState, onSettings: () -> Unit) {
    val c = Focary.colors
    val pager = rememberPagerState(pageCount = { Tab.values().size })
    val scope = rememberCoroutineScope()
    val tab = Tab.values()[pager.currentPage]
    var addApp by remember { mutableStateOf(false) }
    var addSite by remember { mutableStateOf(false) }
    var coverage by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = Focary.screen,
        topBar = {
            TopAppBar(
                title = { Text("Focaryn", fontWeight = FontWeight.SemiBold) },
                actions = {
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = c.muted)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Focary.screen,
                    scrolledContainerColor = Focary.screen,
                    titleContentColor = c.text,
                ),
            )
        },
        bottomBar = {
            Column {
                HorizontalDivider(color = c.outline)
                NavigationBar(containerColor = Focary.screen, tonalElevation = 0.dp) {
                    for (t in Tab.values()) {
                        val tint = t.color(c)
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { scope.launch { pager.animateScrollToPage(t.ordinal) } },
                            icon = { Icon(t.icon(), contentDescription = t.label) },
                            label = { Text(t.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = tint,
                                selectedTextColor = tint,
                                indicatorColor = chipBackground(tint),
                                unselectedIconColor = c.muted,
                                unselectedTextColor = c.muted,
                            ),
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (tab == Tab.APPS || tab == Tab.SITES) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HelpDot(if (tab == Tab.APPS) "apps.add" else "sites.add")
                    ExtendedFloatingActionButton(
                        onClick = { if (tab == Tab.APPS) addApp = true else addSite = true },
                        containerColor = c.accent,
                        contentColor = c.onAccent,
                        elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Add")
                    }
                }
            }
        },
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
                when (Tab.values()[page]) {
                    Tab.APPS -> ItemsTab(ItemKind.APP, state, onCoverage = {})
                    Tab.SITES -> ItemsTab(ItemKind.SITE, state, onCoverage = { coverage = true })
                    Tab.WELLBEING -> WellbeingTab(state)
                    Tab.LOG -> LogTab(state)
                }
            }
        }
    }

    if (addApp) {
        AddAppSheet(
            onDismiss = { addApp = false },
            onAdded = {
                addApp = false
                state.refresh()
            },
        )
    }

    if (addSite) {
        AddSiteSheet(
            onDismiss = { addSite = false },
            onAdded = {
                addSite = false
                state.refresh()
            },
        )
    }

    if (coverage) CoverageSheet(state = state, onDismiss = { coverage = false })
}

@Composable
private fun ItemsTab(kind: ItemKind, state: AppState, onCoverage: () -> Unit) {
    val ctx = LocalContext.current
    val loaded by produceState(rowCache[kind], state.tick, kind, AppLogos.revision) {
        value = withContext(Dispatchers.IO) { Items.list(ctx, kind) }.also { rowCache[kind] = it }
    }
    val rows = loaded ?: emptyList()
    var phoneNow by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            phoneNow = System.currentTimeMillis()
        }
    }
    val trusted = remember(phoneNow, state.tick) { TrustedClock.nowMs(ctx, allowBackup = true) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            if (kind == ItemKind.APP) {
                StatusStrip(state)
            } else {
                WatchCard(state, onCoverage)
            }
        }
        if (loaded != null && rows.isEmpty()) {
            item { EmptyState(if (kind == ItemKind.APP) "Nothing here yet. Add an app, then lock it." else "Nothing here yet. Add a site, then lock it.") }
        } else {
            items(rows, key = { it.id }) { row -> ItemRow(row, trusted, phoneNow) { selectedId = row.id } }
        }
    }
    val selected = rows.firstOrNull { it.id == selectedId }
    if (selected != null) {
        ItemDetailSheet(
            item = selected,
            state = state,
            onDismiss = { selectedId = null },
            onChanged = {
                selectedId = null
                state.refresh()
            },
        )
    }
}

@Composable
private fun StatusStrip(state: AppState) {
    FCard(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth()) {
            StatusCell("Protection", if (state.anyLocked) "On" else "Off", state.anyLocked, Modifier.weight(1f))
            StatusCell("Device owner", if (state.deviceOwner) "Yes" else "Not yet", state.deviceOwner, Modifier.weight(1f))
            StatusCell("Clock", if (state.clockVerified) "Verified" else "Not verified", state.clockVerified, Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatusCell(label: String, value: String, ok: Boolean, modifier: Modifier) {
    val c = Focary.colors
    Column(modifier = modifier) {
        Text(label, color = c.muted, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (ok) c.ok else c.muted),
            )
            Spacer(Modifier.width(6.dp))
            Text(value, color = c.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
    }
}

@Composable
private fun EmptyState(text: String) {
    val c = Focary.colors
    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
        Text(text, color = c.muted, textAlign = TextAlign.Center)
    }
}

@Composable
private fun ItemRow(item: Item, trustedNow: Long?, phoneNow: Long, onClick: () -> Unit) {
    val c = Focary.colors
    val ctx = LocalContext.current
    val data = remember(item.json) { ItemData.fromJson(item.json) }
    val lock = data.lock
    val key = data.logo + "|" + data.iconPkg
    val logo by produceState(logoCache[key], key) {
        if (value == null) value = withContext(Dispatchers.IO) { loadLogo(ctx, data) }?.also { logoCache[key] = it }
    }
    FCard(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onClick() }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(c.outline),
                contentAlignment = Alignment.Center,
            ) {
                val shown = logo
                if (shown != null) {
                    Image(bitmap = shown.asImageBitmap(), contentDescription = null, modifier = Modifier.size(40.dp))
                } else {
                    Text(item.title.take(1).uppercase(), color = c.text, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(item.title, color = c.text, fontWeight = FontWeight.SemiBold)
                Text(TimeLine.text(lock, item.status, trustedNow, phoneNow), color = c.muted, fontSize = 12.sp)
            }
            val label: String
            val color: Color
            val help: String
            when (item.status) {
                ItemStatus.DRAFT -> {
                    label = "Draft"
                    color = c.muted
                    help = "item.lock"
                }
                ItemStatus.RELEASED -> {
                    label = "Released"
                    color = c.ok
                    help = "lock.again"
                }
                ItemStatus.LOCKED -> {
                    val t = lock?.type ?: LockType.PERMANENT
                    label = t.label
                    color = when (t) {
                        LockType.PERMANENT -> c.permanent
                        LockType.DATE -> c.date
                        LockType.DRAND -> c.drand
                        LockType.SCHEDULE -> c.schedule
                    }
                    help = when (t) {
                        LockType.PERMANENT -> "lock.permanent"
                        LockType.DATE -> "lock.date"
                        LockType.DRAND -> "lock.drand"
                        LockType.SCHEDULE -> "lock.schedule"
                    }
                }
            }
            TagChip(label, color)
            HelpDot(help)
        }
    }
}

/** The saved icon file first; otherwise the icon of the installed app; otherwise null (a letter is shown). */
private fun loadLogo(ctx: android.content.Context, data: ItemData): android.graphics.Bitmap? {
    val saved = IconCache.load(ctx, data.logo)
    if (saved != null) return saved
    if (data.iconPkg.isNotEmpty()) {
        try {
            return ctx.packageManager.getApplicationIcon(data.iconPkg).toBitmap(96, 96)
        } catch (_: Throwable) {
        }
    }
    return null
}

private fun catColor(cat: Cat, c: FocaryColors): Color = when (cat) {
    Cat.APPS -> c.tabApps
    Cat.SITES -> c.tabSites
    Cat.LOCKS -> c.drand
    Cat.DEBUG -> c.date
    Cat.SYSTEM -> c.tabLog
}

@Composable
private fun LogChip(label: String, selected: Boolean, color: Color, onClick: () -> Unit) {
    val c = Focary.colors
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        shape = RoundedCornerShape(50),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.Transparent,
            labelColor = c.muted,
            selectedContainerColor = chipBackground(color),
            selectedLabelColor = color,
        ),
        border = BorderStroke(1.dp, if (selected) color.copy(alpha = 0.5f) else c.outline),
    )
}

@Composable
private fun LogTab(state: AppState) {
    val c = Focary.colors
    val ctx = LocalContext.current
    var filter by remember { mutableStateOf<Cat?>(null) }
    var events by remember { mutableStateOf<List<Event>>(emptyList()) }
    var reload by remember { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }

    LaunchedEffect(filter, reload, state.tick) {
        events = withContext(Dispatchers.IO) { EventLog.list(ctx, filter, 500) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LogChip("All", filter == null, c.accent) { filter = null }
            for (cat in Cat.values()) {
                Spacer(Modifier.width(8.dp))
                LogChip(cat.label, filter == cat, catColor(cat, c)) { filter = cat }
            }
            HelpDot("log.filter")
        }
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WithHelp("log.export") {
                SecondaryButton("Export", onClick = {
                    try {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Focaryn log")
                            putExtra(Intent.EXTRA_TEXT, EventLog.exportText(ctx))
                        }
                        ctx.startActivity(Intent.createChooser(send, "Share the log"))
                    } catch (_: Exception) {
                    }
                })
            }
            Spacer(Modifier.width(12.dp))
            WithHelp("log.clear") { SecondaryButton("Clear", onClick = { confirmClear = true }) }
        }
        HorizontalDivider(color = c.outline, modifier = Modifier.padding(top = 8.dp))
        if (events.isEmpty()) {
            EmptyState("No log lines yet.")
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(events, key = { it.id }) { e -> EventRow(e) }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = c.surface,
            title = { Text("Clear the log?", color = c.text) },
            text = { Text("The log lines are deleted. Your locks stay.", color = c.text) },
            confirmButton = {
                TextButton(onClick = {
                    EventLog.clear(ctx)
                    confirmClear = false
                    reload += 1
                }) { Text("Clear", color = c.permanent) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel", color = c.muted) } },
        )
    }
}

@Composable
private fun EventRow(e: Event) {
    val c = Focary.colors
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(8.dp)
                .clip(CircleShape)
                .background(catColor(e.cat, c)),
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                EventLog.timeFormat().format(java.util.Date(e.shownTime)) + "  " + e.cat.label,
                color = c.muted,
                fontSize = 11.sp,
            )
            Text(e.text, color = c.text, fontSize = 14.sp)
        }
    }
}

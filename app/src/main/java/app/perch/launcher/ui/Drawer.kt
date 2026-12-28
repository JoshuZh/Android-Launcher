package app.perch.launcher.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.perch.launcher.apps.AppEntry
import app.perch.launcher.data.Category
import app.perch.launcher.data.Usage
import app.perch.launcher.search.Calculator
import app.perch.launcher.search.Search
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import app.perch.launcher.data.AppKey
import app.perch.launcher.data.CustomTab
import app.perch.launcher.data.Settings
import kotlinx.coroutines.launch

private sealed interface DrawerTab {
    val label: String
    val apps: List<AppEntry>

    data class All(override val apps: List<AppEntry>, val suggested: List<AppEntry>) : DrawerTab { override val label = "All" }
    data class Group(val category: Category, override val apps: List<AppEntry>) : DrawerTab { override val label = category.label }
    data class Work(override val apps: List<AppEntry>) : DrawerTab { override val label = "Work" }
    data class Private(override val apps: List<AppEntry>) : DrawerTab { override val label = "Private" }
    data class Custom(val index: Int, override val label: String, override val apps: List<AppEntry>) : DrawerTab
}

/** Every app, sorted into categories, with search on top. Slides over the home screen. */
@Composable
fun Drawer(home: HomeScope, apps: List<AppEntry>, locked: List<AppEntry>, usage: Usage, height: Float, modifier: Modifier = Modifier) {
    val state = home.state
    val settings = home.settings
    val scheme = MaterialTheme.colorScheme
    val ink = Ink(scheme.onSurface, null)
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val isOpen = state.drawer.targetValue > 0.5f
    val opacity by animateFloatAsState(if (state.query.isEmpty()) settings.drawerOpacity else maxOf(settings.drawerOpacity, 0.97f), label = "opacity")

    LaunchedEffect(isOpen, state.focusSearch) {
        if (isOpen && state.focusSearch) {
            focus.requestFocus()
        } else if (!isOpen) {
            focusManager.clearFocus()
            keyboard?.hide()
        }
    }

    // Pulling down on a list that is already at the top drags the whole drawer shut.
    val pullToClose = remember(height) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource) =
                if (source == NestedScrollSource.UserInput && available.y < 0 && (state.pulledTo ?: 1f) < 1f && height > 0) {
                    state.moveDrawer(-available.y / height)
                    available.copy(x = 0f)
                } else {
                    Offset.Zero
                }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ) = if (source == NestedScrollSource.UserInput && available.y > 0 && height > 0) {
                state.moveDrawer(-available.y / height)
                available.copy(x = 0f)
            } else {
                Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val pulled = (state.pulledTo ?: return Velocity.Zero) < 1f
                state.settleDrawer(if (pulled) available.y else 0f)
                return if (pulled) available else Velocity.Zero
            }
        }
    }

    Column(
        modifier.fillMaxSize()
            .graphicsLayer {
                translationY = (1f - state.drawer.value) * size.height
                alpha = (state.drawer.value * 4f).coerceAtMost(1f)
            }
            .background(scheme.surface.copy(alpha = opacity))
            // Closed means off screen, where the search box must not be given the focus back.
            .focusProperties { onEnter = { if (!isOpen) cancelFocusChange() } }
            .focusGroup()
            .nestedScroll(pullToClose)
            .statusBarsPadding(),
    ) {
        val results = remember(state.query, apps) {
            val now = System.currentTimeMillis()
            Search.rank(state.query, apps, { it.label }, { usage.score(it.key, now) })
        }
        SearchField(state, focus) {
            val best = results.firstOrNull()
            when {
                best != null -> home.open(best.key, Rect.Zero)
                state.query.isNotBlank() -> state.launcher.system.searchWeb(state.query.trim())
            }
        }
        if (state.query.isNotBlank()) {
            SearchResults(home, results, ink, Modifier.weight(1f).imePadding())
        } else {
            AppPages(home, apps, locked, usage, ink, isOpen, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SearchField(state: HomeState, focus: FocusRequester, onGo: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .background(scheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(24.dp)).height(46.dp).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, null, tint = scheme.onSurfaceVariant)
        BasicTextField(
            state.query,
            { state.query = it },
            Modifier.weight(1f).padding(horizontal = 12.dp).focusRequester(focus),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = scheme.onSurface),
            cursorBrush = SolidColor(scheme.primary),
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { onGo() }),
            decorationBox = { field ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (state.query.isEmpty()) Text("Search apps, web or type a sum", color = scheme.onSurfaceVariant, maxLines = 1)
                    field()
                }
            },
        )
        if (state.query.isNotEmpty()) {
            IconButton({ state.query = "" }) { Icon(Icons.Outlined.Close, "Clear search", tint = scheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun SearchResults(home: HomeScope, results: List<AppEntry>, ink: Ink, modifier: Modifier) {
    val query = home.state.query.trim()
    val system = home.state.launcher.system
    val answer = remember(query) { Calculator.evaluate(query) }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    LazyColumn(modifier.fillMaxWidth()) {
        if (answer != null) {
            item {
                ResultAction(Icons.Outlined.Calculate, "$query = $answer", "Tap to copy") {
                    scope.launch {
                        clipboard.setClipEntry(ClipEntry(android.content.ClipData.newPlainText("Answer", answer)))
                        // Android 13 and later show their own confirmation.
                        if (android.os.Build.VERSION.SDK_INT < 33) system.say("Copied")
                    }
                }
            }
        }
        items(results.take(12), key = { it.key.raw }) { app ->
            val icon = rememberIcon(app)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 60.dp)
                    .holdable(app.label, onClick = { home.open(app.key, it) }, onHold = { home.state.hold(Held.FromDrawer(app.key), it) })
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconImage(icon, 42.dp, dot = home.hasDot(app.key))
                Text(app.label, Modifier.padding(start = 16.dp), color = ink.color, fontSize = 17.sp)
            }
        }
        item {
            if (results.isNotEmpty()) HorizontalDivider(Modifier.padding(horizontal = 24.dp, vertical = 6.dp))
            ResultAction(Icons.Outlined.Search, "Search the web for “$query”", null) { system.searchWeb(query) }
            ResultAction(Icons.Outlined.Shop, "Find “$query” in the app store", null) { system.searchStore(query) }
        }
    }
}

@Composable
private fun ResultAction(icon: ImageVector, text: String, detail: String?, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp), Alignment.Center) { Icon(icon, null, tint = scheme.primary) }
        Column(Modifier.padding(start = 16.dp)) {
            Text(text, color = scheme.onSurface, fontSize = 16.sp)
            if (detail != null) Text(detail, color = scheme.onSurfaceVariant, fontSize = 13.sp)
        }
    }
}

@Composable
private fun AppPages(home: HomeScope, apps: List<AppEntry>, locked: List<AppEntry>, usage: Usage, ink: Ink, isOpen: Boolean, modifier: Modifier) {
    val settings = home.settings
    val tabs = remember(apps, locked, settings.drawerCategories, settings.drawerSuggestions, settings.drawerCols, settings.customTabs, settings.workTab, settings.privateTab, isOpen) {
        val now = System.currentTimeMillis()
        val suggested = if (settings.drawerSuggestions) {
            apps.filter { usage.score(it.key, now) > 0 }.sortedByDescending { usage.score(it.key, now) }.take(settings.drawerCols)
        } else {
            emptyList()
        }
        buildList {
            add(DrawerTab.All(apps, suggested))
            if (settings.workTab) apps.filter { it.isWork }.takeIf { it.isNotEmpty() }?.let { add(DrawerTab.Work(it)) }
            if (settings.privateTab) add(DrawerTab.Private(locked))
            settings.customTabs.forEachIndexed { i, tab -> add(DrawerTab.Custom(i, tab.name, apps.filter { it.key in tab.apps })) }
            if (settings.drawerCategories) {
                val groups = apps.groupBy { it.category }
                Category.entries.forEach { category -> groups[category]?.let { add(DrawerTab.Group(category, it)) } }
            }
        }
    }
    val pager = rememberPagerState { tabs.size }
    val scope = rememberCoroutineScope()
    LaunchedEffect(isOpen) { if (!isOpen) pager.scrollToPage(0) }

    var editing by remember { mutableStateOf<DrawerTab?>(null) }
    var naming by remember { mutableStateOf<Int?>(null) } // -1 is a new tab
    // Holding a tab arranges them: + appears for a new one, and each removable tab gets a ×.
    var arranging by remember { mutableStateOf(false) }
    BackHandler(arranging) { arranging = false }
    val launcher = home.state.launcher
    var choosing by remember { mutableStateOf<Int?>(null) }

    Column(modifier) {
        TabPills(
            tabs, pager.currentPage, arranging,
            onPick = { i -> if (arranging) editing = tabs[i] else scope.launch { pager.animateScrollToPage(i) } },
            onHold = { arranging = true },
            onAdd = { naming = -1 },
            onRemove = { tab -> launcher.settings.update(removeTab(tab)) },
            onDone = { arranging = false },
        )
        HorizontalPager(pager, Modifier.weight(1f), key = { i -> tabs.getOrNull(i)?.let { if (it is DrawerTab.Custom) "custom ${it.index}" else it.label } ?: i }) { page ->
            when (val tab = tabs.getOrNull(page)) {
                null -> Unit
                is DrawerTab.Private -> if (!home.state.privateOpen) PrivateLocked(home, ink) else if (tab.apps.isEmpty()) PrivateEmpty(ink) else AppPage(home, tab, ink)
                else -> AppPage(home, tab, ink)
            }
        }
    }

    editing?.let { tab -> TabMenu(tab, onDismiss = { editing = null }, onRename = { naming = it }, onChoose = { choosing = it }) { change -> launcher.settings.update(change) } }
    naming?.let { i ->
        val current = settings.customTabs.getOrNull(i)?.name.orEmpty()
        TabNameDialog(if (i < 0) "New tab" else "Rename tab", current, onDismiss = { naming = null }) { name ->
            launcher.settings.update { s ->
                if (i < 0) s.copy(customTabs = s.customTabs + CustomTab(name))
                else s.copy(customTabs = s.customTabs.mapIndexed { j, t -> if (j == i) t.copy(name = name) else t })
            }
            naming = null
            if (i < 0) choosing = settings.customTabs.size
        }
    }
    choosing?.let { i ->
        ChooseApps(settings.customTabs.getOrNull(i)?.name ?: "New tab", apps, settings.customTabs.getOrNull(i)?.apps.orEmpty().toSet(), onDismiss = { choosing = null }) { picked ->
            launcher.settings.update { s -> s.copy(customTabs = s.customTabs.mapIndexed { j, t -> if (j == i) t.copy(apps = picked) else t }) }
            choosing = null
        }
    }
}

/** Tabs as pills that scroll sideways. Hold one to change it, or tap + to make your own. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun TabPills(
    tabs: List<DrawerTab>,
    current: Int,
    arranging: Boolean,
    onPick: (Int) -> Unit,
    onHold: () -> Unit,
    onAdd: () -> Unit,
    onRemove: (DrawerTab) -> Unit,
    onDone: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val wobble = rememberInfiniteTransition(label = "tabs").animateFloat(-1.2f, 1.2f, infiniteRepeatable(tween(260), RepeatMode.Reverse), label = "wobble")
    // Centred when the tabs fit, scrolling from the left when they don't.
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { i, tab ->
            val selected = i == current
            val fill by animateColorAsState(if (selected) scheme.onSurface.copy(alpha = 0.14f) else Color.Transparent, label = "tab")
            val removable = tab !is DrawerTab.All
            Row(
                Modifier.graphicsLayer { if (arranging && removable) rotationZ = wobble.value * if (i % 2 == 0) 1 else -1 }
                    .clip(RoundedCornerShape(18.dp)).background(if (arranging) scheme.onSurface.copy(alpha = 0.1f) else fill)
                    .combinedClickable(
                        onClickLabel = if (arranging) "Change ${tab.label}" else "Show ${tab.label}",
                        onLongClickLabel = "Arrange tabs",
                        onClick = { onPick(i) }, onLongClick = onHold,
                    )
                    .padding(start = 14.dp, end = if (arranging && removable) 6.dp else 14.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(tab.label, color = if (selected) scheme.onSurface else scheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                if (arranging && removable) {
                    Box(
                        Modifier.padding(start = 6.dp).size(20.dp).clip(CircleShape).background(scheme.onSurface.copy(alpha = 0.18f))
                            .clickable(onClickLabel = if (tab is DrawerTab.Custom) "Delete ${tab.label}" else "Hide ${tab.label}") { onRemove(tab) },
                        Alignment.Center,
                    ) { Icon(Icons.Outlined.Close, null, Modifier.size(14.dp), tint = scheme.onSurface) }
                }
            }
        }
        // + only shows while arranging, so it never takes space the rest of the time.
        AnimatedVisibility(arranging, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(scheme.onSurface.copy(alpha = 0.1f)).clickable(onClickLabel = "Add a tab", onClick = onAdd), Alignment.Center) {
                    Icon(Icons.Outlined.Add, "Add a tab", tint = scheme.onSurface)
                }
                Text(
                    "Done",
                    Modifier.clip(RoundedCornerShape(18.dp)).background(scheme.primary).clickable(onClick = onDone).padding(horizontal = 14.dp, vertical = 8.dp),
                    color = scheme.onPrimary, style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    } }
}

/** Deleting a custom tab, or hiding Work, Private or the category tabs. */
private fun removeTab(tab: DrawerTab): (Settings) -> Settings = { s ->
    when (tab) {
        is DrawerTab.Custom -> s.copy(customTabs = s.customTabs.filterIndexed { j, _ -> j != tab.index })
        is DrawerTab.Work -> s.copy(workTab = false)
        is DrawerTab.Private -> s.copy(privateTab = false)
        is DrawerTab.Group -> s.copy(drawerCategories = false)
        is DrawerTab.All -> s
    }
}

@Composable
private fun TabMenu(tab: DrawerTab, onDismiss: () -> Unit, onRename: (Int) -> Unit, onChoose: (Int) -> Unit, change: ((Settings) -> Settings) -> Unit) {
    val rows = buildList<Pair<String, () -> Unit>> {
        when (tab) {
            is DrawerTab.Custom -> {
                val i = tab.index
                add("Rename" to { onRename(i) })
                add("Choose apps" to { onChoose(i) })
                add("Move left" to { change { s -> s.copy(customTabs = s.customTabs.toMutableList().apply { if (i > 0) add(i - 1, removeAt(i)) }) } })
                add("Move right" to { change { s -> s.copy(customTabs = s.customTabs.toMutableList().apply { if (i < lastIndex) add(i + 1, removeAt(i)) }) } })
                add("Delete tab" to { change { s -> s.copy(customTabs = s.customTabs.filterIndexed { j, _ -> j != i }) } })
            }
            is DrawerTab.Work -> add("Hide the Work tab" to { change { it.copy(workTab = false) } })
            is DrawerTab.Private -> add("Hide the Private tab" to { change { it.copy(privateTab = false) } })
            is DrawerTab.Group -> add("Hide category tabs" to { change { it.copy(drawerCategories = false) } })
            is DrawerTab.All -> Unit
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tab.label) },
        text = {
            Column {
                if (rows.isEmpty()) Text("All always comes first. Hold any tab to arrange them, then tap + to add one.")
                rows.forEach { (label, act) ->
                    Text(
                        label,
                        Modifier.fillMaxWidth().clickable { act(); onDismiss() }.padding(vertical = 14.dp),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Close") } },
    )
}

@Composable
private fun TabNameDialog(title: String, initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it.take(24) }, singleLine = true, label = { Text("Name") }) },
        confirmButton = { TextButton({ if (name.isNotBlank()) onSave(name.trim()) }, enabled = name.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun ChooseApps(title: String, apps: List<AppEntry>, chosen: Set<AppKey>, onDismiss: () -> Unit, onSave: (List<AppKey>) -> Unit) {
    var picked by remember { mutableStateOf(chosen) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Apps in $title") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(apps, key = { it.key.raw }) { app ->
                    Row(
                        Modifier.fillMaxWidth().clickable { picked = if (app.key in picked) picked - app.key else picked + app.key }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(app.key in picked, null)
                        IconImage(rememberIcon(app), 32.dp)
                        Text(app.label, Modifier.padding(start = 12.dp), maxLines = 1)
                    }
                }
            }
        },
        confirmButton = { TextButton({ onSave(apps.map { it.key }.filter { it in picked }) }) { Text("Save") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun AppPage(home: HomeScope, tab: DrawerTab, ink: Ink) {
    val grid = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val suggested = (tab as? DrawerTab.All)?.suggested.orEmpty()
    val headers = if (suggested.isEmpty()) 0 else suggested.size + 1
    val firstOf = remember(tab.apps) {
        tab.apps.withIndex().groupBy({ letterOf(it.value.label) }, { it.index }).mapValues { it.value.first() }.toSortedMap()
    }
    val showRail = tab.apps.size > 30
    Row(Modifier.fillMaxSize().navigationBarsPadding()) {
        LazyVerticalGrid(
            GridCells.Fixed(home.settings.drawerCols),
            Modifier.weight(1f).fillMaxHeight(),
            grid,
            contentPadding = PaddingValues(start = 12.dp, end = if (showRail) 0.dp else 12.dp, top = 8.dp, bottom = 24.dp),
        ) {
            items(suggested, key = { "suggested ${it.key.raw}" }, contentType = { 0 }) { DrawerIcon(home, it, ink) }
            if (suggested.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), color = ink.color.copy(alpha = 0.12f))
                }
            }
            itemsIndexed(tab.apps, key = { _, app -> app.key.raw }, contentType = { _, _ -> 0 }) { i, app -> DrawerIcon(home, app, ink, i / home.settings.drawerCols) }
        }
        if (showRail) {
            AlphabetRail(
                firstOf.keys.toList(), ink,
                onLetter = { letter -> firstOf[letter]?.let { scope.launch { grid.scrollToItem(it + headers) } } },
                Modifier.fillMaxHeight().padding(vertical = 16.dp),
            )
        }
    }
}

@Composable
private fun DrawerIcon(home: HomeScope, app: AppEntry, ink: Ink, row: Int = 0) {
    val icon = rememberIcon(app)
    val drawer = home.state.drawer
    IconCell(
        app.label, ink,
        onClick = { home.open(app.key, it) },
        onHold = { home.state.hold(Held.FromDrawer(app.key), it) },
        Modifier.fillMaxWidth().height(92.dp * home.settings.iconScale.coerceAtLeast(1f))
            // Rows rise into place one after another as the drawer opens, the lower ones a touch later.
            .graphicsLayer {
                val left = 1f - drawer.value.coerceIn(0f, 1f)
                translationY = left * (24.dp.toPx() + row.coerceAtMost(8) * 10.dp.toPx())
                alpha = 1f - left * 0.6f
            },
    ) { IconImage(icon, 54.dp * home.settings.iconScale, it, home.hasDot(app.key)) }
}

/** The Private tab before it is unlocked with the phone's own screen lock. */
@Composable
private fun PrivateLocked(home: HomeScope, ink: Ink) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Outlined.Lock, null, Modifier.size(40.dp), tint = ink.color.copy(alpha = 0.8f))
        Text("Private apps", color = ink.color, style = MaterialTheme.typography.titleLarge)
        Text(
            "Unlock with your screen lock to see them. They lock again when you close the drawer.",
            color = ink.color.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Button({ home.state.onUnlockPrivate() }) { Text("Unlock") }
    }
}

@Composable
private fun PrivateEmpty(ink: Ink) {
    Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) {
        Text(
            "No private apps yet. Hold an app in the drawer and choose Move to Private.",
            color = ink.color.copy(alpha = 0.75f), style = MaterialTheme.typography.bodyLarge,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

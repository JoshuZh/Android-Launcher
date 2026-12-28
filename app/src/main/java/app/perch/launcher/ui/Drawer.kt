package app.perch.launcher.ui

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
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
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
import kotlinx.coroutines.launch

private sealed interface DrawerTab {
    val label: String
    val apps: List<AppEntry>

    data class All(override val apps: List<AppEntry>, val suggested: List<AppEntry>) : DrawerTab { override val label = "All" }
    data class Group(val category: Category, override val apps: List<AppEntry>) : DrawerTab { override val label = category.label }
    data class Work(override val apps: List<AppEntry>) : DrawerTab { override val label = "Work" }
    data class Private(override val apps: List<AppEntry>) : DrawerTab { override val label = "Private" }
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
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
            .background(scheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(26.dp)).height(52.dp).padding(start = 16.dp, end = 4.dp),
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
    val tabs = remember(apps, locked, settings.drawerCategories, settings.drawerSuggestions, settings.drawerCols, isOpen) {
        val now = System.currentTimeMillis()
        val suggested = if (settings.drawerSuggestions) {
            apps.filter { usage.score(it.key, now) > 0 }.sortedByDescending { usage.score(it.key, now) }.take(settings.drawerCols)
        } else {
            emptyList()
        }
        buildList {
            add(DrawerTab.All(apps, suggested))
            apps.filter { it.isWork }.takeIf { it.isNotEmpty() }?.let { add(DrawerTab.Work(it)) }
            add(DrawerTab.Private(locked))
            if (settings.drawerCategories) {
                val groups = apps.groupBy { it.category }
                Category.entries.forEach { category -> groups[category]?.let { add(DrawerTab.Group(category, it)) } }
            }
        }
    }
    val pager = rememberPagerState { tabs.size }
    val scope = rememberCoroutineScope()
    LaunchedEffect(isOpen) { if (!isOpen) pager.scrollToPage(0) }

    Column(modifier) {
        if (tabs.size > 1) {
            PrimaryScrollableTabRow(
                pager.currentPage.coerceAtMost(tabs.lastIndex),
                containerColor = Color.Transparent,
                edgePadding = 12.dp,
                minTabWidth = 0.dp,
                divider = {},
            ) {
                tabs.forEachIndexed { i, tab ->
                    Tab(
                        selected = i == pager.currentPage,
                        onClick = { scope.launch { pager.animateScrollToPage(i) } },
                        text = { Text(tab.label, maxLines = 1) },
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        HorizontalPager(pager, Modifier.weight(1f), key = { tabs.getOrNull(it)?.label ?: it }) { page ->
            when (val tab = tabs.getOrNull(page)) {
                null -> Unit
                is DrawerTab.Private -> if (!home.state.privateOpen) PrivateLocked(home, ink) else if (tab.apps.isEmpty()) PrivateEmpty(ink) else AppPage(home, tab, ink)
                else -> AppPage(home, tab, ink)
            }
        }
    }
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

package app.perch.launcher.ui

import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import android.appwidget.AppWidgetProviderInfo
import android.content.pm.ShortcutInfo
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import app.perch.launcher.LocalLauncher
import app.perch.launcher.data.AppItem
import app.perch.launcher.data.AppKey
import app.perch.launcher.data.Category
import app.perch.launcher.data.ClockItem
import app.perch.launcher.data.StackItem
import app.perch.launcher.data.GadgetKind
import app.perch.launcher.data.GadgetItem
import app.perch.launcher.data.FolderItem
import app.perch.launcher.data.HomeStyle
import app.perch.launcher.data.ShortcutItem
import app.perch.launcher.data.WidgetItem
import app.perch.launcher.widgets.WidgetGroup
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Dims what is behind it and closes when tapped. */
@Composable
private fun Scrim(alpha: Float, onDismiss: () -> Unit) {
    val dismiss by rememberUpdatedState(onDismiss)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = alpha)).pointerInput(Unit) { detectTapGestures { dismiss() } })
}

@Composable
private fun MenuRow(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, Modifier.padding(start = 14.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The menu for a held item. Moving the finger instead turns the hold into a drag. */
@Composable
fun ItemMenuOverlay(home: HomeScope, menu: ItemMenu, openShortcut: (ShortcutInfo, Rect) -> Unit) {
    val state = home.state
    val launcher = state.launcher
    val gap = with(LocalDensity.current) { 8.dp.roundToPx() }
    val act = { action: () -> Unit ->
        state.menu = null
        action()
    }
    Scrim(0.12f) { state.menu = null }
    Layout({
        Surface(Modifier.width(248.dp), RoundedCornerShape(20.dp), shadowElevation = 10.dp, tonalElevation = 3.dp) {
            Column(Modifier.padding(vertical = 6.dp)) {
                val item = (menu.held as? Held.Placed)?.item
                val app = menu.held.app
                if (app != null) AppMenu(home, menu, app, act, openShortcut)
                when (item) {
                    is WidgetItem, is ClockItem -> MenuRow(Icons.Outlined.AspectRatio, "Resize") { act { state.resizing = item.id } }
                    is GadgetItem, is StackItem -> {
                        MenuRow(Icons.Outlined.AspectRatio, "Resize") { act { state.resizing = item.id } }
                        MenuRow(Icons.Outlined.Edit, "Edit widget") { act { state.editing = item.id } }
                    }
                    is FolderItem -> MenuRow(Icons.Outlined.Edit, "Open and rename") { act { state.openFolder = item.id } }
                    else -> Unit
                }
                when (menu.held) {
                    is Held.Placed -> MenuRow(Icons.Outlined.Close, "Remove from home") { act { state.remove(menu.held) } }
                    is Held.FromFolder -> MenuRow(Icons.Outlined.Close, "Remove from folder") { act { state.remove(menu.held) } }
                    else -> Unit
                }
                if (app != null && home.apps[app]?.isSystem == false) {
                    MenuRow(Icons.Outlined.Delete, "Uninstall") { act { launcher.system.uninstall(app) } }
                }
            }
        }
    }, Modifier.fillMaxSize()) { measurables, constraints ->
        val placeable = measurables.single().measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val x = (menu.anchor.center.x - placeable.width / 2).roundToInt()
                .coerceIn(gap, (constraints.maxWidth - placeable.width - gap).coerceAtLeast(gap))
            val above = menu.anchor.top.roundToInt() - placeable.height - gap
            val y = if (above > gap * 5) above else menu.anchor.bottom.roundToInt() + gap
            placeable.place(x, y.coerceIn(gap, (constraints.maxHeight - placeable.height - gap * 4).coerceAtLeast(gap)))
        }
    }
}

@Composable
private fun AppMenu(
    home: HomeScope,
    menu: ItemMenu,
    app: AppKey,
    act: (() -> Unit) -> Unit,
    openShortcut: (ShortcutInfo, Rect) -> Unit,
) {
    val state = home.state
    val launcher = state.launcher
    val style = LocalIconStyle.current
    val actions by produceState(emptyList<Pair<ShortcutInfo, ImageBitmap?>>(), app) {
        value = withContext(Dispatchers.IO) { launcher.quickActions(app) }.map { it to launcher.icons.load(it, style) }
    }
    actions.forEach { (shortcut, icon) ->
        Row(
            Modifier.fillMaxWidth().clickable { act { openShortcut(shortcut, menu.anchor) } }.heightIn(min = 48.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconImage(icon, 28.dp)
            Text(
                (shortcut.shortLabel ?: shortcut.longLabel ?: "").toString(),
                Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
    if (actions.isNotEmpty()) HorizontalDivider(Modifier.padding(vertical = 4.dp))

    if (menu.held is Held.FromDrawer || menu.held is Held.FromList) {
        val favorite = app in home.layout.favorites
        if (home.settings.homeStyle == HomeStyle.GRID) {
            MenuRow(Icons.Outlined.Home, "Add to home") {
                act { launcher.layout.update { it.add(state.page, it.span, it.span) { id -> AppItem(id, app) } } }
            }
        } else {
            MenuRow(if (favorite) Icons.Outlined.Star else Icons.Outlined.StarBorder, if (favorite) "Remove favourite" else "Add to favourites") {
                act { launcher.layout.update { it.toggleFavorite(app) } }
            }
            if (favorite && menu.held is Held.FromList) {
                MenuRow(Icons.Outlined.ArrowUpward, "Move up") { act { launcher.layout.update { it.moveFavorite(app, -1) } } }
                MenuRow(Icons.Outlined.ArrowDownward, "Move down") { act { launcher.layout.update { it.moveFavorite(app, 1) } } }
            }
        }
        MenuRow(Icons.Outlined.Category, "Change category") { act { state.recategorising = app } }
        home.settings.customTabs.forEachIndexed { i, tab ->
            val inTab = app in tab.apps
            MenuRow(Icons.Outlined.BookmarkBorder, if (inTab) "Remove from ${tab.name}" else "Add to ${tab.name}") {
                act {
                    launcher.settings.update { s ->
                        s.copy(customTabs = s.customTabs.mapIndexed { j, t -> if (j != i) t else t.copy(apps = if (inTab) t.apps - app else t.apps + app) })
                    }
                }
            }
        }
        val isPrivate = app in home.settings.privateApps
        MenuRow(Icons.Outlined.Lock, if (isPrivate) "Remove from Private" else "Move to Private") {
            act {
                if (isPrivate) {
                    launcher.settings.update { it.copy(privateApps = it.privateApps - app) }
                } else {
                    launcher.settings.update { it.copy(privateApps = it.privateApps + app) }
                    launcher.layout.update { l -> l.prune { _, _, key -> key == app } }
                    launcher.system.say("Moved to the Private tab in the app drawer")
                }
            }
        }
        MenuRow(Icons.Outlined.VisibilityOff, "Hide app") {
            act {
                launcher.settings.update { it.copy(hidden = it.hidden + app) }
                launcher.system.say("Hidden. Bring it back in Perch settings.")
            }
        }
    }
    MenuRow(Icons.Outlined.Edit, "Rename") { act { state.renaming = app } }
    MenuRow(Icons.Outlined.Image, "Change icon") { act { home.pickIcon(app) } }
    if (launcher.icons.ownIcons.hasCustom(app)) {
        MenuRow(Icons.Outlined.Restore, "Use the usual icon") {
            act {
                launcher.icons.ownIcons.clearCustom(app)
                launcher.icons.clear()
                launcher.settings.update { it.copy(ownIconsVersion = it.ownIconsVersion + 1) }
            }
        }
    }
    MenuRow(Icons.Outlined.Info, "App info") { act { launcher.system.appInfo(app) } }
}

@Composable
fun FolderOverlay(home: HomeScope, folder: FolderItem) {
    val state = home.state
    val layout = state.launcher.layout
    val focus = LocalFocusManager.current
    var name by remember(folder.id) { mutableStateOf(folder.name) }
    val scheme = MaterialTheme.colorScheme
    // Grows out of the folder's icon on a spring, the way a folder opens on a phone people know well.
    val grow = remember(folder.id) { Animatable(0f) }
    LaunchedEffect(folder.id) { grow.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 420f)) }
    val from = state.folderFrom
    var panel by remember { mutableStateOf(Rect.Zero) }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = grow.value.coerceIn(0f, 1f) }) { Scrim(0.3f) { state.openFolder = null } }
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        Surface(
            Modifier.widthIn(max = 340.dp).padding(16.dp)
                .onGloballyPositioned { panel = it.boundsInRoot() }
                .graphicsLayer {
                    val p = grow.value
                    val start = if (from.isEmpty || panel.isEmpty) 0.6f else (from.width / panel.width).coerceIn(0.1f, 1f)
                    scaleX = start + (1f - start) * p
                    scaleY = scaleX
                    alpha = (p * 2.5f).coerceIn(0f, 1f)
                    if (!from.isEmpty && !panel.isEmpty) {
                        translationX = (from.center.x - panel.center.x) * (1f - p)
                        translationY = (from.center.y - panel.center.y) * (1f - p)
                    }
                }
                .pointerInput(Unit) { detectTapGestures { } },
            RoundedCornerShape(28.dp),
            tonalElevation = 2.dp,
        ) {
            Column(Modifier.padding(16.dp)) {
                BasicTextField(
                    name,
                    {
                        name = it
                        layout.update { l -> l.renameFolder(folder.id, it) }
                    },
                    Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleLarge.copy(color = scheme.onSurface, textAlign = TextAlign.Center),
                    cursorBrush = SolidColor(scheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                    decorationBox = { field ->
                        Box(contentAlignment = Alignment.Center) {
                            if (name.isEmpty()) Text("Name this folder", color = scheme.onSurfaceVariant, style = MaterialTheme.typography.titleLarge)
                            field()
                        }
                    },
                )
                TextButton({ state.fillingFolder = folder.id }, Modifier.align(Alignment.CenterHorizontally)) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                    Text("Add or remove apps", Modifier.padding(start = 6.dp))
                }
                LazyVerticalGrid(GridCells.Fixed(3), Modifier.heightIn(max = 380.dp)) {
                    items(folder.apps, key = { it.raw }) { key ->
                        val app = home.apps[key]
                        val icon = rememberIcon(app)
                        IconCell(
                            app?.label.orEmpty(), Ink(scheme.onSurface, null),
                            onClick = { home.open(key, it) },
                            onHold = { state.hold(Held.FromFolder(folder.id, key), it) },
                            Modifier.height(96.dp),
                        ) { IconImage(icon, 54.dp, it, home.hasDot(key)) }
                    }
                }
            }
        }
    }
}

/** The item under the finger, and the places at the top of the screen where it can be thrown away. */
@Composable
fun DragLayer(home: HomeScope, drag: Drag) {
    val state = home.state
    val density = LocalDensity.current
    val target = state.dropTarget()
    Row(
        Modifier.fillMaxWidth().onSizeChanged { state.dropBarBottom = it.height.toFloat() }.statusBarsPadding().padding(8.dp).height(56.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val fromDrawer = drag.held is Held.FromDrawer
        DropZone(Icons.Outlined.Close, if (fromDrawer) "Cancel" else "Remove", target == DropTarget.Remove, Modifier.weight(1f))
        if (state.canUninstall) DropZone(Icons.Outlined.Delete, "Uninstall", target == DropTarget.Uninstall, Modifier.weight(1f))
    }

    val single = drag.w == 1 && drag.h == 1
    if (single) {
        val size = 64.dp * home.settings.iconScale
        val half = with(density) { size.toPx() / 2 }
        Box(
            Modifier.graphicsLayer {
                translationX = drag.at.x - half
                translationY = drag.at.y - half * 1.5f
            },
        ) {
            val item = (drag.held as? Held.Placed)?.item
            when {
                drag.held.app != null -> IconImage(rememberIcon(home.apps[drag.held.app!!]), size)
                item is ShortcutItem -> IconImage(rememberShortcutIcon(item), size)
                else -> Box(Modifier.size(size).background(Color.White.copy(alpha = 0.35f), CircleShape))
            }
        }
    } else {
        Box(
            Modifier.graphicsLayer {
                translationX = drag.at.x - drag.grab.x
                translationY = drag.at.y - drag.grab.y
            }.size(with(density) { drag.size.width.toDp() }, with(density) { drag.size.height.toDp() })
                .background(Color.White.copy(alpha = 0.22f), RoundedCornerShape(20.dp)),
        )
    }
}

@Composable
private fun DropZone(icon: ImageVector, text: String, active: Boolean, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxSize().background(if (active) scheme.errorContainer else scheme.surface.copy(alpha = 0.85f), RoundedCornerShape(18.dp)),
        Arrangement.Center,
        Alignment.CenterVertically,
    ) {
        val color = if (active) scheme.onErrorContainer else scheme.onSurface
        Icon(icon, null, tint = color)
        Text(text, Modifier.padding(start = 8.dp), color = color, fontWeight = FontWeight.Medium)
    }
}

/** Handles on each side of a widget. The size snaps to whole cells. */
@Composable
fun ResizeOverlay(home: HomeScope, id: Long) {
    val state = home.state
    val placed = home.layout.find(id)?.takeIf { it.page == state.page } ?: return
    val density = LocalDensity.current
    val bounds = state.gridBounds
    val cellW = bounds.width / home.layout.cols
    val cellH = bounds.height / home.layout.rows
    Scrim(0.35f) { state.resizing = null }
    with(density) {
        val left = (bounds.left + placed.x * cellW).toDp()
        val top = (bounds.top + placed.y * cellH).toDp()
        val width = (placed.w * cellW).toDp()
        val height = (placed.h * cellH).toDp()
        Box(Modifier.offset(left, top).size(width, height).border(2.dp, Color.White, RoundedCornerShape(20.dp)))
        val handles = listOf(
            Triple(left, top + height / 2, "left"),
            Triple(left + width, top + height / 2, "right"),
            Triple(left + width / 2, top, "top"),
            Triple(left + width / 2, top + height, "bottom"),
            // The corner changes both at once, the quickest way to make a widget bigger or smaller.
            Triple(left + width, top + height, "corner"),
        )
        // The size in whole spots, so it's clear what each drag does.
        val span = home.layout.span
        fun spots(n: Int) = if (n % span == 0) "${n / span}" else "%.1f".format(n.toFloat() / span)
        Text(
            "${spots(placed.w)} × ${spots(placed.h)}",
            Modifier.offset(left, (top - 40.dp).coerceAtLeast(8.dp)).background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
            color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        )
        handles.forEach { (x, y, side) ->
            Box(
                Modifier.offset(x - 24.dp, y - 24.dp).size(48.dp).pointerInput(id, side, cellW, cellH) {
                    var moved = Offset.Zero
                    detectDragGestures(onDragStart = { moved = Offset.Zero }) { change, by ->
                        change.consume()
                        moved += by
                        val dx = (moved.x / cellW).roundToInt()
                        val dy = (moved.y / cellH).roundToInt()
                        val before = state.launcher.layout.value
                        val now = before.find(id) ?: return@detectDragGestures
                        val after = state.launcher.layout.update {
                            when (side) {
                                "left" -> it.resize(id, now.x + dx, now.y, now.w - dx, now.h)
                                "right" -> it.resize(id, now.x, now.y, now.w + dx, now.h)
                                "top" -> it.resize(id, now.x, now.y + dy, now.w, now.h - dy)
                                // Both ways if there's room, otherwise whichever way still fits.
                                "corner" -> it.resize(id, now.x, now.y, now.w + dx, now.h + dy).takeIf { l -> l != it }
                                    ?: it.resize(id, now.x, now.y, now.w + dx, now.h).takeIf { l -> l != it }
                                    ?: it.resize(id, now.x, now.y, now.w, now.h + dy)
                                else -> it.resize(id, now.x, now.y, now.w, now.h + dy)
                            }
                        }
                        // Count further movement from the new edge, once it has actually moved.
                        if (after != before) {
                            val was = before.find(id)!!
                            val got = after.find(id)!!
                            moved -= Offset(if (got.w != was.w) dx * cellW else 0f, if (got.h != was.h) dy * cellH else 0f)
                        }
                    }
                },
                Alignment.Center,
            ) {
                if (side == "corner") Box(Modifier.size(26.dp).background(MaterialTheme.colorScheme.primary, CircleShape).border(3.dp, Color.White, CircleShape))
                else Box(Modifier.size(18.dp).background(Color.White, CircleShape).border(3.dp, MaterialTheme.colorScheme.primary, CircleShape))
            }
        }
    }
}

@Composable
internal fun BottomPanel(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Scrim(0.4f, onDismiss)
    Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
        Surface(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().pointerInput(Unit) { detectTapGestures { } },
            RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) { Box(Modifier.navigationBarsPadding()) { content() } }
    }
}

@Composable
fun HomeMenuSheet(home: HomeScope, toSettings: () -> Unit) {
    val state = home.state
    BottomPanel({ state.sheet = null }) {
        Row(Modifier.fillMaxWidth().padding(16.dp), Arrangement.SpaceEvenly) {
            SheetButton(Icons.Outlined.Wallpaper, "Wallpaper") {
                state.sheet = null
                state.launcher.system.pickWallpaper()
            }
            if (home.settings.homeStyle == HomeStyle.GRID) SheetButton(Icons.Outlined.Widgets, "Widgets") { state.sheet = Sheet.WIDGETS }
            if (home.settings.homeStyle == HomeStyle.GRID) SheetButton(Icons.Outlined.CreateNewFolder, "New folder") {
                state.sheet = null
                state.fillingFolder = NEW_FOLDER
            }
            SheetButton(Icons.Outlined.Settings, "Settings") {
                state.sheet = null
                toSettings()
            }
        }
        if (home.settings.homeStyle == HomeStyle.GRID) {
            // Right here, so the dock can be nudged while looking at it.
            Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 16.dp)) {
                Text("Dock position", style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Lower", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    androidx.compose.material3.Slider(
                        home.settings.dockLift.toFloat(),
                        { v -> state.launcher.settings.update { it.copy(dockLift = v.roundToInt()) } },
                        Modifier.weight(1f).padding(horizontal = 12.dp),
                        valueRange = -24f..40f,
                    )
                    Text("Higher", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun SheetButton(icon: ImageVector, text: String, onClick: () -> Unit) {
    Column(
        Modifier.width(96.dp).clickable(onClick = onClick).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun WidgetSheet(home: HomeScope, addClock: () -> Unit, addGadget: (GadgetKind?) -> Unit, add: (AppWidgetProviderInfo) -> Unit) {
    val state = home.state
    val launcher = LocalLauncher.current
    val groups by produceState<List<WidgetGroup>?>(null) { value = withContext(Dispatchers.IO) { launcher.widgets.available() } }
    var open by remember { mutableStateOf<String?>(null) }
    BottomPanel({ state.sheet = null }) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
            item {
                Text("Widgets", Modifier.padding(24.dp, 20.dp, 24.dp, 8.dp), style = MaterialTheme.typography.titleLarge)
                Text("Perch widgets", Modifier.padding(24.dp, 8.dp, 24.dp, 0.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                WidgetRow("Smart stack", "4 × 2 · several widgets in one spot that turn by themselves", null) { addGadget(null) }
                GadgetKind.entries.forEach { kind -> WidgetRow(kind.label, "${kind.w} × ${kind.h} · ${kind.detail}", null) { addGadget(kind) } }
                WidgetRow("Large clock", "4 × 2", null, addClock)
                HorizontalDivider(Modifier.padding(horizontal = 24.dp))
                Text("From your apps", Modifier.padding(24.dp, 12.dp, 24.dp, 0.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                if (groups == null) Text("Loading…", Modifier.padding(24.dp))
                if (groups?.isEmpty() == true) Text("No installed app offers a widget.", Modifier.padding(24.dp))
            }
            groups.orEmpty().forEach { group ->
                item(key = group.pkg) {
                    Row(
                        Modifier.fillMaxWidth().clickable { open = if (open == group.pkg) null else group.pkg }.heightIn(min = 56.dp).padding(horizontal = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconImage(rememberIcon(home.apps.values.firstOrNull { it.key.pkg == group.pkg }), 36.dp)
                        Text(group.label, Modifier.weight(1f).padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyLarge)
                        Text("${group.widgets.size}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Icon(
                            Icons.Outlined.ExpandMore, if (open == group.pkg) "Hide widgets" else "Show widgets",
                            Modifier.graphicsLayer { rotationZ = if (open == group.pkg) 180f else 0f },
                        )
                    }
                }
                if (open == group.pkg) {
                    items(group.widgets, key = { it.provider.flattenToString() + it.profile.hashCode() }) { info ->
                        val context = LocalContext.current
                        val (w, h) = home.spanOf(info)
                        val preview by produceState<ImageBitmap?>(null, info) {
                            value = withContext(Dispatchers.IO) { loadPreview(context, info) }
                        }
                        WidgetRow(info.loadLabel(context.packageManager), "$w × $h", preview) { add(info) }
                    }
                }
            }
        }
    }
}

private fun loadPreview(context: android.content.Context, info: AppWidgetProviderInfo): ImageBitmap? = try {
    val image = info.loadPreviewImage(context, 0) ?: info.loadIcon(context, context.resources.displayMetrics.densityDpi)
    image?.let {
        val width = it.intrinsicWidth.coerceIn(1, 480)
        val height = (it.intrinsicHeight * width / it.intrinsicWidth.coerceAtLeast(1)).coerceIn(1, 480)
        it.toBitmap(width, height).asImageBitmap()
    }
} catch (_: RuntimeException) { // a preview is optional, and it comes from another app
    null
}

@Composable
private fun WidgetRow(label: String, size: String, preview: ImageBitmap?, onAdd: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Add widget", onClick = onAdd).padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Mid grey, because previews may be white or black and assume a wallpaper behind them.
        Box(Modifier.size(84.dp, 60.dp).background(Color(0xFF6B7885), RoundedCornerShape(12.dp)).padding(6.dp), Alignment.Center) {
            if (preview != null) Image(preview, null, Modifier.fillMaxSize()) else Icon(Icons.Outlined.Widgets, null, tint = Color.White)
        }
        Column(Modifier.padding(start = 16.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(size, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** How many cells a widget asks for on the current grid. */
fun HomeScope.spanOf(info: AppWidgetProviderInfo): Pair<Int, Int> {
    val cellW = state.gridBounds.width / layout.cols
    val cellH = state.gridBounds.height / layout.rows
    val w = app.perch.launcher.widgets.Widgets.span(info.minWidth, cellW, layout.cols)
    val h = app.perch.launcher.widgets.Widgets.span(info.minHeight, cellH, layout.rows)
    return w to h
}

@Composable
fun RenameDialog(home: HomeScope, app: AppKey) {
    val state = home.state
    val launcher = state.launcher
    var name by remember(app) { mutableStateOf(home.apps[app]?.label.orEmpty()) }
    val original = launcher.originalLabel(app).orEmpty()
    val save = { label: String ->
        val clean = label.trim()
        launcher.settings.update { it.copy(labels = if (clean.isEmpty() || clean == original) it.labels - app else it.labels + (app to clean)) }
        state.renaming = null
    }
    AlertDialog(
        onDismissRequest = { state.renaming = null },
        title = { Text("Rename app") },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }, supportingText = { Text("Original name: $original") }) },
        confirmButton = { TextButton({ save(name) }) { Text("Rename") } },
        dismissButton = { TextButton({ save("") }) { Text("Use original") } },
    )
}

@Composable
fun CategoryDialog(home: HomeScope, app: AppKey) {
    val state = home.state
    val current = home.apps[app]?.category
    AlertDialog(
        onDismissRequest = { state.recategorising = null },
        title = { Text("Category for ${home.apps[app]?.label.orEmpty()}") },
        text = {
            LazyColumn {
                items(Category.entries) { category ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            state.launcher.settings.update { it.copy(categories = it.categories + (app to category)) }
                            state.recategorising = null
                        }.heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(category == current, null)
                        Text(category.label, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton({ state.recategorising = null }) { Text("Cancel") } },
    )
}

/** Shown once. The two styles are the one choice worth making before anything else. */
@Composable
fun Welcome(onDone: (HomeStyle) -> Unit) {
    var style by remember { mutableStateOf(HomeStyle.GRID) }
    val scheme = MaterialTheme.colorScheme
    Scrim(0.55f) {}
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        Surface(Modifier.widthIn(max = 420.dp).padding(20.dp), RoundedCornerShape(28.dp)) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Choose your home screen", style = MaterialTheme.typography.headlineSmall)
                HomeStyle.entries.forEach { option ->
                    val chosen = option == style
                    Row(
                        Modifier.fillMaxWidth().border(if (chosen) 2.dp else 1.dp, if (chosen) scheme.primary else scheme.outlineVariant, RoundedCornerShape(18.dp))
                            .clickable { style = option }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(chosen, null)
                        Column(Modifier.padding(start = 14.dp)) {
                            Text(option.label, style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (option == HomeStyle.GRID) "Pages of icons, folders and widgets, with a dock" else "A few favourites, and an alphabet to slide through",
                                style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Text("You can switch at any time in settings.", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                Button({ onDone(style) }, Modifier.fillMaxWidth()) { Text("Continue") }
            }
        }
    }
}

/** Stays until Perch is the home app, because the Home button goes elsewhere until then. */
@Composable
fun DefaultHomeBanner(onSet: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier.padding(12.dp), RoundedCornerShape(20.dp), shadowElevation = 6.dp) {
        Row(Modifier.padding(start = 18.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Make Perch your home app", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            TextButton(onSet) { Text("Set") }
            IconButton(onDismiss) { Icon(Icons.Outlined.Close, "Not now") }
        }
    }
}

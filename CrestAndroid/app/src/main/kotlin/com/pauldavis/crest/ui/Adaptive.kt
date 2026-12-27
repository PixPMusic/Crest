// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.ui

import androidx.compose.material.icons.automirrored.outlined.ViewSidebar
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import kotlin.math.roundToInt
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.pauldavis.crest.Overlay
import com.pauldavis.crest.model.*
import com.pauldavis.crest.model.Layout
import com.pauldavis.crest.model.Tab

data class PaneActions(val visible: Boolean, val fixed: Boolean, val spread: Boolean, val preset: WindowPreset,
                       val sideControls: Boolean, val toggle: () -> Unit)
val LocalPanes = compositionLocalOf<PaneActions?> { null }
val LocalWindowPlan = compositionLocalOf { WindowPlan(Layout.Compact) }
private val LocalSidebarDrag = compositionLocalOf<MutableState<Float?>?> { null }
val LocalLibraryTop = compositionLocalOf<MutableFloatState?> { null }

/** Leave the Space background visible under the translucent Material sheet, without overlapping text. */
@Composable
fun Modifier.aboveLibrary(): Modifier {
    val top = LocalLibraryTop.current ?: return this
    val plan = LocalWindowPlan.current
    val hide = browser.overlay is Overlay.Library && (plan.separated || (!plan.wide && !browser.visiblePage))
    if (!hide) return this
    var origin by remember { mutableFloatStateOf(0f) }
    return onGloballyPositioned { origin = it.positionInWindow().y }.drawWithContent {
        clipRect(bottom = (top.floatValue - origin).coerceIn(0f, size.height)) { this@drawWithContent.drawContent() }
    }
}

@Composable
fun Modifier.foldPane(onSidebar: Boolean): Modifier {
    val plan = LocalWindowPlan.current
    if (!plan.separated) return this
    val window = LocalWindowInfo.current
    val density = LocalDensity.current
    if (plan.layout == Layout.Tabletop) {
        val top = with(density) { window.containerSize.height.toDp() } - plan.sidebar.dp
        return if (onSidebar) padding(top = top.coerceAtLeast(0.dp)) else padding(bottom = (plan.sidebar + plan.gap).dp)
    }
    val width = with(density) { window.containerSize.width.toDp() }
    val margin = width - plan.widthForModal(width.value, onSidebar).dp
    return if (onSidebar == plan.right) absolutePadding(left = margin.coerceAtLeast(0.dp))
        else absolutePadding(right = margin.coerceAtLeast(0.dp))
}

@Composable
fun ObserveWindow(content: @Composable () -> Unit) {
    val activity = checkNotNull(LocalActivity.current)
    val info by remember(activity) {
        WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity)
    }.collectAsState(initial = null)
    val folds = info?.displayFeatures?.filterIsInstance<FoldingFeature>().orEmpty()
    val fold = folds.firstOrNull { it.isSeparating || it.occlusionType == FoldingFeature.OcclusionType.FULL }
        ?: folds.firstOrNull()
    val density = LocalDensity.current.density
    val hinge = fold?.let {
        val rect = it.bounds
        val separates = it.isSeparating || it.occlusionType == FoldingFeature.OcclusionType.FULL
        if (it.orientation == FoldingFeature.Orientation.VERTICAL) Hinge(true, rect.left / density, rect.right / density, separates)
        else Hinge(false, rect.top / density, rect.bottom / density, separates)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val drag = remember(maxWidth, maxHeight, hinge, browser.prefs.sidebarRight) { mutableStateOf<Float?>(null) }
        val base = WindowPlan.measure(maxWidth.value, maxHeight.value, browser.prefs.sidebarRight, hinge,
            drag.value ?: browser.prefs.sidebarWidth, drag.value ?: browser.prefs.bookSidebarWidth)
        val tab = browser.tab
        // Page actions, search and find follow the focused physical panel while the two
        // sides are displaying pages. The stored sidebar preference is left untouched.
        val plan = if (base.layout == Layout.Book && tab?.splitId != null && browser.visiblePage) {
            val cards = browser.space.cards(tab.id)
            val focusLeft = cards.indexOfFirst { it.id == tab.id } < (cards.size + 1) / 2
            if (focusLeft == base.right) base else base.copy(right = focusLeft, sidebar = maxWidth.value - base.gap - base.sidebar)
        } else base
        // Give larger cover displays the same comfortable touch targets as the compact
        // 402-point design. Never shrink system text or scale the WebView itself.
        val system = LocalDensity.current
        val scale = plan.contentScale(maxWidth.value, maxHeight.value)
        val adjusted = remember(system, scale) { if (scale == 1f) system else Density(system.density * scale, system.fontScale) }
        CompositionLocalProvider(LocalWindowPlan provides plan, LocalDensity provides adjusted,
            LocalSidebarDrag provides drag,
            LocalLibraryTop provides remember { mutableFloatStateOf(Float.MAX_VALUE) }, content = content)
    }
}

internal fun Modifier.detail(plan: WindowPlan, inset: Boolean): Modifier = with(plan) {
    if (!inset) return this@detail
    val margin = (sidebar + gap).dp
    return when {
        layout == Layout.Tabletop -> this@detail.padding(bottom = margin)
        right -> this@detail.absolutePadding(right = margin)
        else -> this@detail.absolutePadding(left = margin)
    }
}

/** Keep one detail subtree, even when the screen changes from the cover to the inner display.
 * Its WebView, find editor, navigation stack and scroll position therefore stay attached. */
@Composable
fun AdaptiveWorkspace(speed: Int) {
    val model = browser
    val plan = LocalWindowPlan.current
    val palette = model.overlay as? Overlay.Palette
    val wide = plan.wide
    // A separating fold always keeps a full tab list on its own panel.
    val requested = model.prefs.windowPreset
    val preset = when {
        plan.layout == Layout.Tabletop -> WindowPreset.Sidebar
        plan.layout == Layout.Book && (requested == WindowPreset.Icons || requested == WindowPreset.TabStrip) -> WindowPreset.Sidebar
        else -> requested
    }
    // An open, flat fold mirrors Duo's pair of toolbar groups. A separating
    // fold needs the full page panel, and tablets keep their controls in the sidebar.
    val sideControls = plan.layout == Layout.Expanded && plan.crease != null && preset.addressInSidebar
    val rail = wide && preset == WindowPreset.Icons
    val condensed = rail || (wide && preset == WindowPreset.TabStrip)
    val floating = plan.layout == Layout.Expanded && (model.prefs.floatingSidebar || condensed)
    var hidden by rememberSaveable(preset, floating) { mutableStateOf(condensed) }
    val group = model.tab?.splitId
    val spread = plan.layout == Layout.Book && group != null && model.visiblePage
    val showSide = when {
        spread -> false
        !wide -> !model.visiblePage && palette == null
        plan.separated || model.selection != null -> true
        condensed -> !hidden
        else -> !hidden || !model.visiblePage
    }
    val showPage = wide || model.visiblePage
    val shape = if (wide) RoundedCornerShape(17.dp) else RectangleShape
    val detail = when {
        rail && plan.right -> Modifier.absolutePadding(right = 62.dp)
        rail -> Modifier.absolutePadding(left = 62.dp)
        else -> Modifier.detail(plan, wide && showSide && !floating).then(when {
            !sideControls -> Modifier
            plan.right -> Modifier.absolutePadding(left = controlRailWidth)
            else -> Modifier.absolutePadding(right = controlRailWidth)
        })
    }
    val side = when {
        !wide -> Modifier.fillMaxSize()
        plan.layout == Layout.Tabletop -> Modifier.fillMaxWidth().height(plan.sidebar.dp)
        else -> Modifier.fillMaxHeight().width(plan.tabListWidth.dp)
    }
    val align = when {
        plan.layout == Layout.Tabletop -> Alignment.BottomCenter
        plan.right -> AbsoluteAlignment.CenterRight
        else -> AbsoluteAlignment.CenterLeft
    }
    val panes = if (wide) PaneActions(showSide, plan.separated, spread, preset, sideControls) {
        if (spread) model.showTabs()
        else if (plan.layout == Layout.Book && group != null) model.tab?.let { model.select(it.id) }
        else if (plan.separated) model.overlay = Overlay.SpaceSwitcher
        else {
            if (showSide && !model.visiblePage) model.tab?.let { model.select(it.id) }
            hidden = showSide
        }
    } else null
    LaunchedEffect(model.tab?.id, model.tab?.lastUsed, floating, model.visiblePage) {
        if (floating && model.visiblePage) hidden = true
    }
    // Only an overlay should take Back ahead of the current page's history.
    BackHandler(floating && showSide && !model.setup && model.overlay == null && !model.finding &&
        (model.visiblePage || condensed)) { hidden = true }
    CompositionLocalProvider(LocalPanes provides panes) {
        Box(Modifier.fillMaxSize().then(if (wide) Modifier.wear(model.space.look) else Modifier)) {
            if (showSide && !floating) Box(side.align(align).clipToBounds()) { Sidebar() }
            if (rail) WindowTabs(Modifier.align(align).fillMaxHeight().width(62.dp), rail = true)
            if (panes?.sideControls == true) {
                val edge = if (plan.right) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight
                WindowControlRail(panes, Modifier.align(edge).safeDrawingPadding())
            }
            val bar = panes?.takeIf { !spread && !preset.addressInSidebar }
            Column(Modifier.fillMaxSize().then(detail)
                .then(if (wide) Modifier.safeDrawingPadding().padding(start = 6.dp, end = 6.dp, bottom = 6.dp) else Modifier)) {
                if (bar != null && preset != WindowPreset.BottomBar) WindowToolbar(bar)
                Box(Modifier.fillMaxWidth().weight(1f).clip(shape)) {
                    androidx.compose.animation.AnimatedVisibility(showPage, enter = fadeIn(tween(speed)) + scaleIn(tween(speed), initialScale = .91f),
                        exit = fadeOut(tween(speed)) + scaleOut(tween(speed), targetScale = .91f)) {
                        val tab = model.visibleTab
                        when {
                            tab?.kind == Kind.Settings -> if (wide) key(tab.id) {
                                SettingsContent(model.settingsFor(tab.id), tab.id)
                            }
                            wide && (tab == null || tab.kind == Kind.Start || tab.asleep) -> ExpandedStart(tab)
                            tab != null -> BrowserPage(tab)
                        }
                    }
                    if (panes != null && !sideControls && !showSide && !spread && bar == null &&
                        palette == null && model.visibleTab?.kind != Kind.Settings) {
                        ActionSurface(Modifier.align(if (plan.right) AbsoluteAlignment.BottomRight else AbsoluteAlignment.BottomLeft)
                            .padding(10.dp)) {
                            Glyph(Icons.AutoMirrored.Outlined.ViewSidebar, "Show sidebar", click = panes.toggle)
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(palette != null, enter = fadeIn(tween(speed)) +
                        scaleIn(tween(speed), initialScale = .96f), exit = fadeOut(tween(speed / 2))) {
                        Box(Modifier.fillMaxSize().detail(plan, spread)) { CommandPalette(palette) }
                    }
                }
                if (bar != null && preset == WindowPreset.BottomBar) WindowToolbar(bar)
            }
            if (showSide && floating && palette == null) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(.22f)).clickable {
                    if (!model.visiblePage) model.tab?.let { model.select(it.id) }
                    hidden = true
                })
                Box(side.align(align).safeDrawingPadding().padding(8.dp).shadow(18.dp, RoundedCornerShape(23.dp))
                    .clip(RoundedCornerShape(23.dp))) { Sidebar() }
            }
            if (showSide && (plan.layout == Layout.Expanded || plan.layout == Layout.Book) &&
                (!floating || palette == null)) {
                SidebarHandle(plan, floating, Modifier.align(align))
            }
        }
    }
}

@Composable
private fun ExpandedStart(tab: Tab?) {
    val model = browser
    val look = model.space.look
    Tone(look.isDark) {
        Box(Modifier.fillMaxSize().wear(look).background(if (look.isDark) Color.Black.copy(.24f) else Color.White.copy(.12f)),
            contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 560.dp).padding(24.dp).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Mark(60.dp)
                Heading(if (model.privateMode) "Private Browsing" else "Start Page", 32)
                ActionSurface(Modifier.fillMaxWidth(), fill = if (dark) Color.Black.copy(.33f) else Color.White.copy(.57f)) {
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { model.overlay = Overlay.Palette() }
                        .padding(18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.Search, null)
                        Text("Search or Enter URL…", fontSize = 18.sp, color = secondary)
                    }
                }
                if (tab?.asleep == true) Pill("Resume ${tab.label}") { model.select(tab.id) }
            }
        }
    }
}

@Composable
private fun SidebarHandle(plan: WindowPlan, floating: Boolean, modifier: Modifier) {
    val model = browser
    val density = LocalDensity.current
    val width = with(density) { LocalWindowInfo.current.containerSize.width.toDp().value }
    val range = plan.resizeRange(width)
    if (range.start >= range.endInclusive) return
    val book = plan.layout == Layout.Book
    val drag = checkNotNull(LocalSidebarDrag.current)
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val foreground = model.space.look.foreground
    val handle = when {
        floating -> plan.tabListWidth - 8f
        book -> plan.tabListWidth - 3f
        else -> plan.tabListWidth + 2f
    }
    val sign = if (plan.right) -1 else 1
    val size = plan.tabListWidth.roundToInt()
    fun commit(target: Float?) {
        val next = target?.takeIf { it.isFinite() }?.coerceIn(range)
        model.preferences { if (book) it.copy(bookSidebarWidth = next) else it.copy(sidebarWidth = next) }
    }
    DisposableEffect(drag) { onDispose { drag.value = null } }
    val resize = rememberDraggableState { distance ->
        drag.value = plan.resizeBy(width, drag.value ?: plan.tabListWidth, distance / density.density)
    }
    val cursor = remember { PointerIcon(android.view.PointerIcon.getSystemIcon(
        model.getApplication(), android.view.PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW)) }
    // A drag may start anywhere on the divider. Only the handle itself needs to be prominent.
    Box(modifier.absoluteOffset(x = ((handle - 14f) * sign).dp)
        .width(28.dp).fillMaxHeight().safeDrawingPadding()
        .pointerHoverIcon(cursor)
        .semantics {
            contentDescription = "Sidebar width"
            stateDescription = "$size dp"
            progressBarRangeInfo = ProgressBarRangeInfo(plan.tabListWidth, range)
            setProgress { commit(it); true }
            onClick("Reset width") { commit(null); true }
            customActions = listOf(
                CustomAccessibilityAction("Wider") { commit(plan.tabListWidth + 24f); true },
                CustomAccessibilityAction("Narrower") { commit(plan.tabListWidth - 24f); true })
        }
        .pointerInput(drag, book) { detectTapGestures(onDoubleTap = { commit(null) }) }
        .draggable(resize, Orientation.Horizontal, interactionSource = interaction,
            onDragStarted = { drag.value = plan.tabListWidth; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
            onDragStopped = {
                drag.value?.let { commit(it) }
                drag.value = null
            }),
        contentAlignment = Alignment.Center) {
        if (drag.value != null) {
            Box(Modifier.fillMaxHeight().width(2.dp).background(foreground.copy(.42f), CircleShape))
            Surface(Modifier.wrapContentWidth(unbounded = true).absoluteOffset(x = (-55 * sign).dp, y = (-48).dp),
                shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface, shadowElevation = 3.dp) {
                Text("$size dp", Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
        VerticalDragHandle(interactionSource = interaction,
            sizes = DragHandleSizes(DpSize(5.dp, 42.dp), DpSize(8.dp, 52.dp), DpSize(8.dp, 60.dp)),
            colors = VerticalDragHandleDefaults.colors(color = foreground.copy(.74f),
                pressedColor = foreground, draggedColor = foreground))
    }
}

// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.pauldavis.crest.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.pauldavis.crest.Overlay
import com.pauldavis.crest.model.Kind
import com.pauldavis.crest.model.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.interaction.MutableInteractionSource

/** Keep Material's click indication and button semantics, adding a secondary hold gesture where needed. */
@Composable
fun Modifier.onHold(action: (() -> Unit)?): Modifier {
    if (action == null) return this
    val latest by rememberUpdatedState(action)
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    return semantics { onLongClick { latest(); true } }.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == held.id } ?: break
                change.consume()
                if (!change.pressed) { latest(); break }
            }
        }
    }
}

@Composable
fun Glyph(icon: ImageVector, label: String, modifier: Modifier = Modifier, glyph: Dp = 22.dp,
          size: Dp = 48.dp, tint: Color = ink, enabled: Boolean = true, longPress: (() -> Unit)? = null,
          click: () -> Unit) {
    IconButton(onClick = click, enabled = enabled, modifier = modifier.size(size).onHold(if (enabled) longPress else null),
        colors = IconButtonDefaults.iconButtonColors(contentColor = tint, disabledContentColor = tint.copy(alpha = .38f))) {
        Icon(icon, label, Modifier.size(glyph))
    }
}

/** Android outline elevation assumes an opaque background. A single soft shadow avoids a
 * visible outline across translucent Material containers. */
fun Modifier.toolbarContainer(shape: Shape) = dropShadow(shape, androidx.compose.ui.graphics.shadow.Shadow(
    radius = 7.dp, color = Color.Black.copy(.16f), offset = DpOffset(0.dp, 2.dp))).clip(shape)

@Composable
fun ActionSurface(modifier: Modifier = Modifier, fill: Color = MaterialTheme.colorScheme.surfaceContainer,
                  shape: Shape = MaterialTheme.shapes.extraLarge, content: @Composable RowScope.() -> Unit) {
    Surface(modifier.toolbarContainer(shape), shape = shape, color = fill, contentColor = ink) {
        Row(verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

@Composable
fun Pill(text: String, modifier: Modifier = Modifier, primary: Boolean = true, icon: ImageVector? = null,
         large: Boolean = false, enabled: Boolean = true, click: () -> Unit) {
    val sizing = modifier.heightIn(min = if (large) 54.dp else 48.dp)
    val padding = PaddingValues(horizontal = if (large) 26.dp else 18.dp, vertical = 10.dp)
    val label: @Composable RowScope.() -> Unit = {
        if (icon != null) {
            Icon(icon, null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        }
        Text(text, style = if (large) display(20) else display(17, 700), textAlign = TextAlign.Center)
    }
    if (primary) Button(click, sizing, enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Color.White),
        contentPadding = padding, content = label)
    else FilledTonalButton(click, sizing, enabled = enabled, contentPadding = padding, content = label)
}

@Composable
fun Heading(text: String, size: Int, modifier: Modifier = Modifier) {
    Text(text, modifier.semantics { heading() }, style = display(size))
}

@Composable
fun Caps(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), modifier, style = display(12), letterSpacing = .8.sp,
        color = if (dark) Butter else Color(0xff8a6a22))
}

@Composable
fun Foot(text: String, modifier: Modifier = Modifier, size: Int = 13, align: TextAlign = TextAlign.Start) {
    Text(text, modifier, fontSize = size.sp, lineHeight = (size + 4).sp, color = secondary, textAlign = align)
}

@Composable
fun Group(title: String? = null, footer: String? = null,
          fill: Color = formColor, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val destination = LocalWideSettingsTitle.current
        title?.takeUnless { it == destination }?.let {
            Text(it, Modifier.padding(horizontal = 20.dp).semantics { heading() }, style = display(17), color = secondary)
        }
        Surface(Modifier.fillMaxWidth(), color = fill, contentColor = ink, shape = MaterialTheme.shapes.large) {
            Column(content = content)
        }
        footer?.let { Foot(it, Modifier.padding(horizontal = 14.dp)) }
    }
}

@Composable
fun Line(inset: Dp = 16.dp) {
    HorizontalDivider(Modifier.padding(start = inset), color = ink.copy(.12f), thickness = Dp.Hairline)
}

@Composable
fun Option(label: String, icon: ImageVector? = null, detail: String? = null, value: String? = null,
           color: Color = ink, iconColor: Color = color, chevron: Boolean = false, enabled: Boolean = true,
           leading: (@Composable () -> Unit)? = null, trailing: (@Composable () -> Unit)? = null,
           longPress: (() -> Unit)? = null, click: (() -> Unit)? = null) {
    val action = if (click == null) Modifier else Modifier.combinedClickable(enabled = enabled, role = Role.Button,
        onClick = click, onLongClick = longPress)
    val start: (@Composable () -> Unit)? = when {
        leading != null -> leading
        icon != null -> { { Icon(icon, null, Modifier.size(22.dp), tint = iconColor) } }
        else -> null
    }
    val end: (@Composable () -> Unit)? = if (value == null && trailing == null && !chevron) null else { {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            value?.let { Text(it, fontSize = 15.sp, color = secondary, modifier = Modifier.widthIn(max = 144.dp),
                maxLines = 2, overflow = TextOverflow.Ellipsis) }
            trailing?.invoke()
            if (chevron) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(20.dp), tint = secondary)
        }
    } }
    if (LocalMenuFill.current != null && click != null) {
        DropdownMenuItem(text = { Text(label, color = color.copy(alpha = if (enabled) 1f else .4f),
            style = MaterialTheme.typography.bodyLarge) }, onClick = click, enabled = enabled,
            leadingIcon = start, trailingIcon = end, modifier = Modifier.fillMaxWidth())
    } else {
        ListItem(headlineContent = { Text(label, color = color) },
            modifier = Modifier.fillMaxWidth().alpha(if (enabled) 1f else .5f).then(action), leadingContent = start,
            supportingContent = if (detail == null) null else { { Text(detail, color = secondary) } },
            trailingContent = end, colors = ListItemDefaults.colors(containerColor = Color.Transparent,
                headlineColor = ink, leadingIconColor = ink, trailingIconColor = secondary))
    }
}

@Composable
fun Toggle(label: String, checked: Boolean, detail: String? = null, enabled: Boolean = true, set: (Boolean) -> Unit) {
    ListItem(headlineContent = { Text(label, color = ink.copy(if (enabled) 1f else .5f)) },
        modifier = Modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = set),
        supportingContent = if (detail == null) null else { { Text(detail, color = secondary) } },
        trailingContent = { Switch(checked, onCheckedChange = null, enabled = enabled) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent, headlineColor = ink))
}

@Composable
fun Choice(label: String, value: String, options: List<String>, enabled: Boolean = true,
           detail: String? = null, select: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Option(label, detail = detail, value = value, enabled = enabled,
            trailing = { Icon(Icons.Rounded.UnfoldMore, null, Modifier.size(19.dp), tint = secondary) }) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = RoundedCornerShape(18.dp)) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(option) }, trailingIcon = {
                    if (value == option) Icon(Icons.Rounded.Check, null, tint = activeColor)
                }, onClick = { select(option); open = false })
            }
        }
    }
}

@Composable
fun <T> Segments(items: List<T>, selected: T, label: (T) -> String, modifier: Modifier = Modifier,
                 select: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        items.forEachIndexed { i, item ->
            SegmentedButton(selected == item, { select(item) }, shape = SegmentedButtonDefaults.itemShape(i, items.size),
                icon = {}, contentPadding = PaddingValues(horizontal = 3.dp, vertical = 6.dp)) {
                Text(label(item), fontSize = 13.sp, lineHeight = 16.sp, maxLines = 2,
                    textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun plainFieldColors(fill: Color = Color.Transparent): TextFieldColors = TextFieldDefaults.colors(
    focusedContainerColor = fill, unfocusedContainerColor = fill, focusedTextColor = ink, unfocusedTextColor = ink,
    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
    focusedPlaceholderColor = secondary, unfocusedPlaceholderColor = secondary,
    focusedLeadingIconColor = secondary, unfocusedLeadingIconColor = secondary,
    focusedTrailingIconColor = secondary, unfocusedTrailingIconColor = secondary)

@Composable
fun InlineField(value: String, placeholder: String, modifier: Modifier = Modifier,
                keyboard: KeyboardType = KeyboardType.Text, action: ImeAction = ImeAction.Done,
                done: (() -> Unit)? = null, change: (String) -> Unit) {
    TextField(value, change, modifier.fillMaxWidth().semantics { contentDescription = placeholder },
        singleLine = true, colors = plainFieldColors(), textStyle = MaterialTheme.typography.bodyLarge,
        placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = action),
        keyboardActions = KeyboardActions(onAny = { if (done == null) defaultKeyboardAction(action) else done() }))
}

@Composable
fun SearchField(value: String, placeholder: String, modifier: Modifier = Modifier,
                fill: Color = MaterialTheme.colorScheme.surfaceContainerHigh, change: (String) -> Unit) {
    val focus = LocalFocusManager.current
    TextField(value, change, modifier.fillMaxWidth().semantics { contentDescription = placeholder },
        singleLine = true, colors = plainFieldColors(fill), shape = SearchBarDefaults.inputFieldShape,
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = if (value.isBlank()) null else { { Glyph(Icons.Rounded.Close, "Clear") { change("") } } },
        placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }))
}

@Composable
fun Header(title: String, close: () -> Unit, back: (() -> Unit)? = null, end: (@Composable () -> Unit)? = null,
           start: (@Composable () -> Unit)? = null, height: Dp = 56.dp) {
    CenterAlignedTopAppBar(title = {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }, navigationIcon = {
        if (start != null) start() else if (back != null) Glyph(Icons.AutoMirrored.Rounded.ArrowBack, "Back", click = back)
    }, actions = {
        if (end != null) end() else TextButton(close) { Text("Done") }
    }, windowInsets = WindowInsets(0), expandedHeight = height,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent))
}

@Composable
fun Sheet(close: () -> Unit, partial: Boolean = false, fill: Color = canvasColor,
          content: @Composable ColumnScope.() -> Unit) {
    MaterialSheet(close, fill, rememberModalBottomSheetState(skipPartiallyExpanded = !partial), content)
}

/** A fling that reaches the end of a list must not launch its expanded sheet past
 * the top anchor. Keep the handle draggable and let a half sheet expand normally. */
@Composable
internal fun Modifier.sheetContentScroll(state: SheetState): Modifier = nestedScroll(remember(state) {
    object : NestedScrollConnection {
        private val expanded get() = state.currentValue == SheetValue.Expanded && state.targetValue == SheetValue.Expanded

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
            if (expanded) Offset(0f, available.y) else Offset.Zero

        override suspend fun onPostFling(consumed: Velocity, available: Velocity) =
            if (expanded) Velocity(0f, available.y) else Velocity.Zero
    }
})

@Composable
fun MaterialSheet(close: () -> Unit, fill: Color, state: SheetState,
                  content: @Composable ColumnScope.() -> Unit) {
    val model = browser
    val behindDark = when {
        model.overlay is Overlay.SpaceEditor || model.overlay is Overlay.Reader -> dark
        LocalWindowPlan.current.wide -> model.space.look.isDark
        model.visiblePage -> dark
        else -> model.space.look.isDark
    }
    val plan = LocalWindowPlan.current
    val onSidebar = when (model.overlay) {
        Overlay.PageActions, Overlay.Translate, Overlay.Reader, Overlay.Site, Overlay.BackHistory,
        Overlay.ForwardHistory, is Overlay.Link, is Overlay.Peek -> false
        else -> true
    }
    val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp().value }
    val placement = when (plan.layout) {
        Layout.Book -> Modifier.absoluteOffset(x = plan.offsetForModal(width, onSidebar).dp)
        else -> Modifier
    }
    ModalBottomSheet(onDismissRequest = close, modifier = placement,
        sheetMaxWidth = if (plan.layout == Layout.Book) minOf(BottomSheetDefaults.SheetMaxWidth,
            plan.widthForModal(width, onSidebar).dp.coerceAtLeast(1.dp)) else BottomSheetDefaults.SheetMaxWidth,
        properties = ModalBottomSheetProperties(
            isAppearanceLightStatusBars = !behindDark, isAppearanceLightNavigationBars = fill.luminance() > .42f),
        scrimColor = Color.Black.copy(.29f), sheetState = state,
        containerColor = fill, contentColor = ink, dragHandle = {
            BottomSheetDefaults.DragHandle(modifier = Modifier.height(24.dp).wrapContentSize(unbounded = true))
        }) {
        val body = Modifier.fillMaxWidth().sheetContentScroll(state)
        Column(if (plan.layout == Layout.Tabletop) body.heightIn(max = (plan.sidebar - 64f).coerceAtLeast(160f).dp)
            else body, content = content)
    }
}

@Composable
fun MenuSheet(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Sheet(close) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).padding(start = 8.dp), style = display(19),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Glyph(Icons.Rounded.Close, "Close", click = close)
            }
            content()
        }
    }
}

/**
 * Keep a native Material alert on the panel where it was invoked. A full-window dialog is
 * needed so Android does not center the window over the hinge before Compose positions it.
 * Tabletop prompts use the top display, leaving the bottom half to the keyboard.
 */
@Composable
internal fun PaneAlert(cancel: () -> Unit, title: @Composable () -> Unit, text: @Composable () -> Unit,
                      confirmButton: @Composable () -> Unit, dismissButton: @Composable () -> Unit,
                      forPage: Boolean = false) {
    val plan = LocalWindowPlan.current
    val crease = plan.crease
    val display = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val overlay = browser.overlay
    val onSidebar = !forPage && !(overlay == null && browser.visibleTab?.kind == Kind.Settings) &&
        overlay !is Overlay.Settings && overlay !is Overlay.Peek &&
        overlay !is Overlay.DownloadRequest && overlay != Overlay.Site
    val target = if (crease == null) Modifier else {
        val width = display.width / density.density
        val height = display.height / density.density
        val padding = when {
            !crease.vertical -> Modifier.padding(bottom = (height - crease.start + 8f).coerceAtLeast(0f).dp)
            plan.right == onSidebar -> Modifier.absolutePadding(left = (crease.end + 8f).dp)
            else -> Modifier.absolutePadding(right = (width - crease.start + 8f).coerceAtLeast(0f).dp)
        }
        Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClick = cancel)
            .then(padding).safeDrawingPadding().padding(16.dp).wrapContentSize().widthIn(max = 400.dp)
    }
    AlertDialog(onDismissRequest = cancel, modifier = target,
        properties = DialogProperties(usePlatformDefaultWidth = crease == null, decorFitsSystemWindows = crease == null),
        title = title, text = text, confirmButton = confirmButton, dismissButton = dismissButton)
}

@Composable
fun Prompt(title: String, initial: String, placeholder: String, cancel: () -> Unit, confirm: String = "Done",
           accept: (String) -> Unit) {
    var input by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    val requester = remember { FocusRequester() }
    fun submit() { if (input.text.isNotBlank()) accept(input.text.trim()) }
    PaneAlert(cancel, title = { Heading(title, 21) }, text = {
        OutlinedTextField(input, { if (it.text.length <= 256) input = it }, label = { Text(placeholder) },
            singleLine = true, modifier = Modifier.focusRequester(requester),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }))
        LaunchedEffect(Unit) { requester.requestFocus() }
    }, confirmButton = { TextButton({ submit() }, enabled = input.text.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(cancel) { Text("Cancel") } })
}

@Composable
fun Confirm(title: String, body: String, confirm: String, cancel: () -> Unit, accept: () -> Unit) {
    PaneAlert(cancel, title = { Heading(title, 21) }, text = { Text(body) },
        confirmButton = { TextButton(accept) { Text(confirm, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(cancel) { Text("Cancel") } })
}

@Composable
fun <T> TileGrid(items: List<T>, count: Int, modifier: Modifier = Modifier, gap: Dp = 8.dp, tile: @Composable (T) -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        items.chunked(count).forEach { line ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                line.forEach { item -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { tile(item) } }
                repeat(count - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

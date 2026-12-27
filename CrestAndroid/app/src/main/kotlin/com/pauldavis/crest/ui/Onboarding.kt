// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.pauldavis.crest.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.pauldavis.crest.model.*
import com.pauldavis.crest.rememberImport

private val steps = listOf("Bring Tabs", "Your Space", "Spaces", "Make It Home")
private val stepColors = listOf(Sky, Coral, Sage, Butter)
private val angles = listOf(-2f, 1.5f, -1f, 2f)

@Composable
fun Onboarding() {
    val model = browser
    var step by rememberSaveable { mutableIntStateOf(0) }
    var edited by rememberSaveable { mutableStateOf<String?>(null) }
    var preview by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val spaces = model.session.orderedSpaces
    val first = spaces.first()
    val draft = spaces.find { it.id == edited } ?: first
    val duration = if (model.prefs.reduceMotion) 0 else 260
    fun show(index: Int) {
        focus.clearFocus()
        step = index
    }
    fun back() {
        when (step) {
            0 -> if (model.session.onboarded) model.setup = false
            5 -> show(3)
            else -> show(step - 1)
        }
    }
    BackHandler(enabled = step != 0 || model.session.onboarded) { back() }
    Box(Modifier.fillMaxSize().paper()) {
        AnimatedContent(step, transitionSpec = {
            val forward = targetState != 0 && (targetState > initialState || (initialState == 3 && targetState == 5))
            val offset = if (forward) 1 else -1
            if (targetState == 0 || initialState == 0) fadeIn(tween(duration)) togetherWith fadeOut(tween(duration))
            else (slideInHorizontally(tween(duration)) { offset * it / 2 } + fadeIn(tween(duration))) togetherWith
                (slideOutHorizontally(tween(duration)) { -offset * it / 2 } + fadeOut(tween(duration)))
        }, label = "Setup pages") { page ->
            val space = when (page) { 2 -> first; 5 -> draft; else -> null }
            val walk = if (page == 5) 3 else page
            val plan = LocalWindowPlan.current
            var previewId by rememberSaveable(page, space?.id) { mutableStateOf(space?.id ?: model.space.id) }
            val shown = spaces.find { it.id == previewId } ?: space ?: first
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val frame = plan.setupFrame(maxWidth.value, maxHeight.value)
                    ?.takeIf { page != 0 || plan.crease != null }
                val panel = when {
                    frame == null -> Modifier.fillMaxSize()
                    frame.stacked -> Modifier.fillMaxWidth().height(frame.steps.dp)
                    else -> Modifier.fillMaxHeight().width(frame.steps.dp)
                }
                if (frame != null) {
                    val inset = (frame.steps + frame.gutter).dp
                    val stage = if (frame.stacked) Modifier.padding(top = inset) else Modifier.padding(start = inset)
                    Box(Modifier.fillMaxSize().then(stage).wear(shown.look)
                        .background(Color.Black.copy(.28f))
                        .windowInsetsPadding(if (frame.stacked) WindowInsets.safeDrawing.only(
                            WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal) else WindowInsets.safeDrawing)
                        .padding(if (frame.stacked) 14.dp else 24.dp), contentAlignment = Alignment.Center) {
                        SetupWindow(shown) { target ->
                            previewId = target.id
                            if (space != null && space.id != target.id) {
                                edited = target.id
                                show(if (target.id == first.id) 2 else 5)
                            }
                        }
                    }
                }
                val paper = frame != null || space == null
                Tone(if (paper) true else space!!.look.isDark, paper = paper) {
                    Box(panel.then(if (paper) Modifier.paper() else Modifier.wear(space!!.look)
                        .background(Color.Black.copy(if (space.look.isDark) .23f else .04f)))
                        .windowInsetsPadding(if (frame?.stacked == true) WindowInsets.safeDrawing.only(
                            WindowInsetsSides.Top + WindowInsetsSides.Horizontal) else WindowInsets.safeDrawing),
                        contentAlignment = Alignment.Center) {
                        BoxWithConstraints(Modifier.widthIn(max = 660.dp).fillMaxSize()) {
                            val short = maxHeight < 500.dp && maxWidth >= 560.dp
                            if (page == 0) Welcome(::show)
                            else Column(Modifier.fillMaxSize()) {
                                @Composable fun nav() {
                                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = if (short) 6.dp else 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Pill("Back", primary = false, icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft, click = ::back)
                                        if (short) StepChips(walk, Modifier.padding(horizontal = 10.dp), ::show)
                                        Pill(when (page) { 4 -> "Start Browsing"; 5 -> "Done"; else -> "Continue" }) {
                                            when (page) { 4 -> model.finishSetup(); 5 -> show(3); else -> show(page + 1) }
                                        }
                                    }
                                }
                                if (short) nav() else StepChips(walk, Modifier.padding(horizontal = 20.dp, vertical = 16.dp), ::show)
                                Box(Modifier.weight(1f)) {
                                    when (page) {
                                        1 -> BringTabs()
                                        2, 5 -> SetupScroll {
                                            SpaceEditor(space!!, if (page == 2) "Your Space" else null,
                                                preview = if (frame == null) ({ preview = true }) else null)
                                        }
                                        3 -> SetupScroll { SetupSpaces { id -> edited = id; show(5) } }
                                        4 -> SetupScroll {
                                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                Heading("Make It Home", 22, modifier = Modifier.padding(start = 18.dp))
                                                DefaultBrowserGroup()
                                            }
                                            Group("Search") { EngineChoice() }
                                            BlockingGroup()
                                        }
                                    }
                                }
                                if (!short) nav()
                            }
                        }
                    }
                }
            }
        }
    }
    if (preview) SpacePreview(if (step == 2) first else draft) { preview = false }
}

@Composable
private fun SetupScroll(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
        .padding(vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(24.dp), content = content)
}

@Composable
private fun Welcome(open: (Int) -> Unit) {
    val model = browser
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight
        val width = maxWidth
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = height),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(1f).heightIn(min = 28.dp))
            Column(Modifier.padding(horizontal = 28.dp).widthIn(max = 510.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp)) {
                Mark(72.dp, Modifier.shadow(6.dp, RoundedCornerShape(18.dp))
                    .border(1.dp, Color.White.copy(.08f), RoundedCornerShape(18.dp)))
                StepChips(0, Modifier.fillMaxWidth(), open)
                Text("Welcome\nto Crest", Modifier.semantics { heading() },
                    style = display(if (width < 350.dp) 38 else 44), textAlign = TextAlign.Center)
                Text("Bring your tabs over, then set up\nyour Spaces.", fontSize = 20.sp, lineHeight = 25.sp,
                    fontWeight = FontWeight.Medium, color = secondary, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.weight(1f).heightIn(min = 28.dp))
            Column(Modifier.widthIn(max = 490.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Continue", Modifier.fillMaxWidth(), large = true) { open(1) }
                if (model.session.onboarded) Pill("Cancel", Modifier.fillMaxWidth(), primary = false) { model.setup = false }
            }
        }
    }
}

@Composable
private fun StepChips(current: Int, modifier: Modifier, open: (Int) -> Unit) {
    val welcome = current == 0
    val radius = if (welcome) 16.dp else 10.dp
    val gap = if (welcome) 10.dp else 6.dp
    FlowRow(modifier,
        horizontalArrangement = Arrangement.spacedBy(gap, if (welcome) Alignment.CenterHorizontally else Alignment.Start),
        verticalArrangement = Arrangement.spacedBy(gap), maxItemsInEachRow = if (welcome) 2 else 4) {
        steps.forEachIndexed { i, name ->
            val reached = welcome || current >= i + 1
            val active = current == i + 1
            val foreground = if (reached) Ink else secondary
            val shape = RoundedCornerShape(radius)
            Row(Modifier.rotate(angles[i]).scale(if (active) 1.06f else 1f)
                .shadow(if (active) 6.dp else 2.dp, shape).background(if (reached) stepColors[i] else formColor, shape)
                .border(.7.dp, Color.White.copy(.14f), shape)
                .semantics(mergeDescendants = true) { selected = active; contentDescription = name }
                .clickable(role = Role.Button) { open(i + 1) }
                .heightIn(min = if (welcome) 46.dp else 30.dp)
                .padding(horizontal = if (welcome) 18.dp else 11.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("0${i + 1}", color = foreground.copy(alpha = foreground.alpha * .70f), style = display(if (welcome) 12 else 11))
                if (welcome || active) Text(name, style = display(if (welcome) 16 else 13), color = foreground)
            }
        }
    }
}

@Composable
private fun BringTabs() {
    val import = rememberImport()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = height).padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Slate).clickable(
                role = Role.Button, onClickLabel = "Import a Spaces file", onClick = import).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.LaptopMac, null, Modifier.size(44.dp))
                    Icon(Icons.Rounded.CloudDownload, null, Modifier.size(40.dp), tint = Color(0xff4f8ee0))
                    Icon(Icons.Rounded.PhoneAndroid, null, Modifier.size(36.dp))
                }
                Text("Bring tabs in from\nanother device", fontSize = 20.sp, lineHeight = 25.sp,
                    fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                Text("Tap to open a Crest Browser Data or Crest Spaces file. Review your tabs and folders before adding them to this device.",
                    color = secondary, fontSize = 16.sp, lineHeight = 21.sp, textAlign = TextAlign.Center)
            }
            Foot("You can still make and name Spaces on this device.", align = TextAlign.Center)
        }
    }
}

@Composable
private fun SetupSpaces(edit: (String) -> Unit) {
    val model = browser
    fun add(parent: String?) {
        val previous = model.space.id
        model.update { it.addSpace(parent) }
        if (model.space.id != previous) edit(model.space.id)
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Heading("Spaces", 22, modifier = Modifier.padding(start = 18.dp))
        Group {
            val top = model.session.orderedSpaces.filter { it.parentId == null }
            top.forEach { main ->
                val children = model.session.spaces.filter { it.parentId == main.id }
                (listOf(main) + children).forEach { space ->
                    var menu by remember(space.id) { mutableStateOf(false) }
                    Box(Modifier.padding(start = if (space.parentId != null) 28.dp else 0.dp)) {
                        Option(space.label, leading = { SpaceMark(space.look, 26.dp) }, chevron = true,
                            longPress = { menu = true }) { edit(space.id) }
                        DropdownMenu(menu, onDismissRequest = { menu = false }) {
                            val peers = if (space.parentId == null) top else children
                            val position = peers.indexOf(space)
                            DropdownMenuItem({ Text("Move Up") }, {
                                model.update { it.moveSpace(space.id, -1) }; menu = false
                            }, enabled = position > 0)
                            DropdownMenuItem({ Text("Move Down") }, {
                                model.update { it.moveSpace(space.id, 1) }; menu = false
                            }, enabled = position < peers.lastIndex)
                            if (space.parentId != null || top.size > 1) DropdownMenuItem({ Text("Remove Space") }, {
                                model.update { it.deleteSpace(space.id) }; menu = false
                            })
                        }
                    }
                    Line(56.dp)
                }
                Box(Modifier.padding(start = 38.dp, top = 9.dp, bottom = 9.dp)) {
                    Option("Add Sub-Space", Icons.Rounded.Add, color = actionColor) { add(main.id) }
                }
            }
        }
        Foot("A Sub-Space shares its Space’s sign-ins and history, with tabs and a look of its own.",
            Modifier.padding(horizontal = 18.dp), size = 16)
    }
    Group { Box(Modifier.padding(vertical = 10.dp)) { Option("New Space", Icons.Rounded.Add, color = actionColor) { add(null) } } }
}

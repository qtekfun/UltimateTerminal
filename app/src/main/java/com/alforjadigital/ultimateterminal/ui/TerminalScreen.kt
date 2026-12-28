// SPDX-FileCopyrightText: 2026 UltimateTerminal contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package com.alforjadigital.ultimateterminal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.alforjadigital.ultimateterminal.R
import com.alforjadigital.ultimateterminal.domain.appearance.TerminalAppearance
import com.alforjadigital.ultimateterminal.domain.launch.ExitHint
import com.alforjadigital.ultimateterminal.domain.session.SidebarEvent
import com.alforjadigital.ultimateterminal.domain.session.SidebarMode
import com.alforjadigital.ultimateterminal.domain.session.TabBarPlacement
import com.alforjadigital.ultimateterminal.domain.session.TabsController
import com.alforjadigital.ultimateterminal.domain.session.reserveForTabBar
import com.alforjadigital.ultimateterminal.domain.session.slideOffsetPx
import com.alforjadigital.ultimateterminal.domain.session.tabBarPlacement
import com.alforjadigital.ultimateterminal.domain.terminal.CellPosition
import com.alforjadigital.ultimateterminal.domain.terminal.EdgeInsets
import com.alforjadigital.ultimateterminal.domain.terminal.ExtraKeysConfig
import com.alforjadigital.ultimateterminal.domain.terminal.KeyboardType
import com.alforjadigital.ultimateterminal.domain.terminal.extraKeysHeightPx
import com.alforjadigital.ultimateterminal.domain.terminal.reserveBottom
import com.alforjadigital.ultimateterminal.domain.terminal.terminalLayoutFor
import com.alforjadigital.ultimateterminal.domain.terminal.visibleIn
import com.alforjadigital.ultimateterminal.domain.terminal.withTextMargin
import com.alforjadigital.ultimateterminal.domain.theme.TerminalColorScheme
import com.alforjadigital.ultimateterminal.domain.theme.ThemeDecision
import com.alforjadigital.ultimateterminal.terminal.PainterStyle
import com.alforjadigital.ultimateterminal.terminal.TerminalInputView
import com.alforjadigital.ultimateterminal.terminal.TerminalPainter
import com.alforjadigital.ultimateterminal.terminal.TerminalRequest
import com.alforjadigital.ultimateterminal.terminal.TerminalTypefaces
import com.alforjadigital.ultimateterminal.terminal.TerminalViewModel
import com.alforjadigital.ultimateterminal.ui.ios.IosButton
import com.alforjadigital.ultimateterminal.ui.ios.IosTheme
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop

/**
 * The terminal: a Compose canvas that draws the emulator, plus an invisible view that takes the
 * keyboard. The window is drawn edge to edge; the terminal takes all of it except what the system
 * bars, the display cutout and the keyboard cover, and the pty is resized to that area (T04).
 *
 * Prototype (T03, T04). Drawing, gestures, keyboard input and resizing have not been validated on
 * a device yet (see DECISIONS.md).
 */
@Composable
fun TerminalScreen(
    look: TerminalLook,
    initialFontSizeSp: Float,
    onFontSizeChanged: (Float) -> Unit,
    screens: ScreenLinks,
    modifier: Modifier = Modifier,
    sidebarMode: SidebarMode = SidebarMode.DEFAULT,
    keyboardType: KeyboardType = KeyboardType.DEFAULT,
    viewModel: TerminalViewModel = viewModel()
) {
    val (scheme, appearance, typefaces) = look
    val density = LocalDensity.current
    // Before the layout effect below, so a shell that starts on the first layout has the colors.
    SchemeAndFontEffects(viewModel, scheme, initialFontSizeSp, onFontSizeChanged)
    val fontSizeSp by viewModel.fontSize.sizeSp.collectAsStateWithLifecycle()
    val painter = rememberTerminalPainter(fontSizeSp, scheme, appearance, typefaces)
    val inputView = remember { arrayOfNulls<TerminalInputView>(1) }

    var windowSize by remember { mutableStateOf(IntSize.Zero) }
    val insets = coveredEdges()
    val placement = tabBarPlacementOf(windowSize, density)
    val sidebar = rememberSidebar(sidebarMode)
    LayoutEffect(
        viewModel,
        painter,
        windowSize,
        insets,
        GridReserve(appearance.marginDp, sidebar.open)
    )

    // The scheme's background fills the whole window, bars included; the content is padded by the
    // same insets the layout was computed with, so what is drawn is exactly what the pty is told.
    val chrome = rememberChromePalette(scheme, appearance)
    // The iOS-style bars, sheets and alerts follow the terminal's scheme, not the system theme: the
    // screen is drawn in the scheme's colors and its chrome has to sit well with them.
    val decision = remember(scheme) {
        ThemeDecision(dark = scheme.isDark, oled = scheme.background == TerminalColorScheme.BLACK)
    }
    IosTheme(decision, scheme) {
        CompositionLocalProvider(
            LocalChromePalette provides chrome,
            LocalKeyboardType provides keyboardType
        ) {
            TerminalContent(
                modifier,
                TerminalParts(viewModel, painter, inputView, look, screens),
                ContentLayout(placement, insets, density, sidebar)
            ) { windowSize = it }
        }
    }
}

/** What the terminal screen draws and talks to. */
private data class TerminalParts(
    val viewModel: TerminalViewModel,
    val painter: TerminalPainter,
    val inputView: Array<TerminalInputView?>,
    val look: TerminalLook,
    val screens: ScreenLinks
)

/** How the window is split between the tab bar, the terminal and what the system covers. */
private data class ContentLayout(
    val placement: TabBarPlacement,
    val insets: EdgeInsets,
    val density: Density,
    val sidebar: SidebarHandle
)

@Composable
private fun TerminalContent(
    modifier: Modifier,
    parts: TerminalParts,
    layout: ContentLayout,
    onWindowSize: (IntSize) -> Unit
) {
    val viewModel = parts.viewModel
    val painter = parts.painter
    val inputView = parts.inputView
    val screens = parts.screens
    val look = parts.look
    val (placement, insets, density) = layout
    val sidebar = layout.sidebar
    val (scheme, appearance) = look
    // Opening or closing the sidebar must leave the keyboard with the terminal (D-T26-7): if the
    // focus went elsewhere in the change, it is given back now and again when the bar has settled.
    LaunchedEffect(sidebar.open) {
        inputView[0]?.restoreKeyboard()
        delay(SIDEBAR_SETTLE_MILLIS)
        inputView[0]?.restoreKeyboard()
    }
    // A shortcut asks for a screen the activity owns (Ctrl+Shift+S, Ctrl+Shift+L).
    LaunchedEffect(viewModel) {
        viewModel.requests.collect { request ->
            when (request) {
                TerminalRequest.SAVE_LAYOUT -> screens.profiles.saveLayout()
                TerminalRequest.OPEN_LAYOUTS -> screens.profiles.openLayouts()
            }
        }
    }
    Box(
        modifier.fillMaxSize().background(Color(scheme.background)).onSizeChanged {
            onWindowSize(it)
        }
    ) {
        val padded = Modifier.fillMaxSize().padding(insets.toPadding(density))
        val links = TabBarLinks(
            screens = screens,
            splitRight = viewModel.panes::splitVertical,
            splitDown = viewModel.panes::splitHorizontal
        )
        val pane = @Composable { paneModifier: Modifier ->
            TerminalPane(parts, paneModifier) {
                if (placement == TabBarPlacement.Side) sidebar.send(SidebarEvent.TERMINAL_USED)
            }
        }
        if (placement == TabBarPlacement.Top) {
            Column(padded) {
                TabBar(
                    viewModel.tabs,
                    placement,
                    links,
                    Modifier.fillMaxWidth().height(TabBarHeight)
                )
                pane(Modifier.weight(1f).fillMaxWidth())
            }
        } else {
            SideLayout(padded, sidebar, viewModel.tabs, links, pane)
        }
    }
}

/**
 * The side tab bar and the terminal. The terminal is laid out once, at the size it will have when
 * the bar stops moving, so the ptys are resized once per change and not on every frame of the
 * animation (the resize makes the shell redraw); while the bar moves, only the drawing of the
 * terminal slides with it (D-T26-3). The bar is drawn over the terminal and takes no keyboard
 * focus (D-T26-7): the pane that has the keyboard keeps it.
 */
@Composable
private fun SideLayout(
    modifier: Modifier,
    sidebar: SidebarHandle,
    tabs: TabsController,
    links: TabBarLinks,
    pane: @Composable (Modifier) -> Unit
) {
    val width = animatedSidebarWidth(sidebar.open)
    val settled = sidebarWidth(sidebar.open)
    // The rail layout while the bar is closer to the rail than to the open bar.
    val railLook = width < (sidebarWidth(true) + sidebarWidth(false)) / 2
    val control = SidebarControl(
        collapsed = railLook,
        onExpand = { sidebar.send(SidebarEvent.EXPAND) },
        onCollapse = if (sidebar.collapsible) {
            { sidebar.send(SidebarEvent.COLLAPSE) }
        } else {
            null
        }
    )
    Box(modifier) {
        pane(
            Modifier
                .fillMaxSize()
                .padding(start = settled)
                .graphicsLayer {
                    translationX = slideOffsetPx(width.toPx(), settled.roundToPx())
                }
        )
        TabBar(
            tabs,
            TabBarPlacement.Side,
            links,
            Modifier.fillMaxHeight().width(width).clipToBounds(),
            control
        )
    }
}

/** What the terminal looks like: its colors, its design and the fonts it draws with. */
data class TerminalLook(
    val scheme: TerminalColorScheme,
    val appearance: TerminalAppearance,
    val typefaces: TerminalTypefaces
)

/**
 * True while another screen (Settings, Appearance, Distros, SSH) is drawn over the terminal. The
 * terminal stays composed underneath, so without this its input view would keep the keyboard open
 * over those screens. Provided by `MainActivity`.
 */
val LocalTerminalCovered = compositionLocalOf { false }

/** The keyboard type the terminal's input view asks the soft keyboard for (SPEC RF-08). */
val LocalKeyboardType = compositionLocalOf { KeyboardType.DEFAULT }

/** The other screens the terminal opens from its menus. */
class ScreenLinks(
    val openDistros: () -> Unit,
    val openSsh: () -> Unit,
    val openAppearance: () -> Unit,
    val openSettings: () -> Unit,
    val requestExit: () -> Unit,
    val profiles: ProfileLinks
)

/** The screens of profiles and saved layouts (SPEC RF-12), which the menus and shortcuts open. */
class ProfileLinks(
    val openProfiles: () -> Unit,
    val openLayouts: () -> Unit,
    val saveLayout: () -> Unit
)

/** The terminal, the extra-keys row under it and, over the first rows, what the tab could not start. */
@Composable
private fun TerminalPane(parts: TerminalParts, modifier: Modifier, onTerminalUsed: () -> Unit) {
    val viewModel = parts.viewModel
    val screens = parts.screens
    val margin = parts.look.appearance.marginDp.dp
    val extraKeys = rememberShownExtraKeys(viewModel)
    val sticky by viewModel.stickyModifiers.collectAsStateWithLifecycle()
    val launchMessage by viewModel.launchMessage.collectAsStateWithLifecycle()
    Box(modifier) {
        Column(Modifier.fillMaxSize()) {
            // The margin is applied before the panes measure their area, so the grid they give each
            // pty is the padded one, and `withTextMargin` makes the first layout agree with it.
            TerminalPanes(
                viewModel,
                parts.painter,
                parts.inputView,
                screens,
                Modifier.weight(1f).fillMaxWidth().padding(margin),
                onTerminalUsed
            )
            if (extraKeys.visible) {
                ExtraKeysRow(extraKeys, sticky, viewModel.keyboard::onExtraKey)
            }
        }
        // Over the first rows, so the pty's size does not change when it appears.
        LaunchMessageBanner(launchMessage, screens.openDistros, Modifier.align(Alignment.TopCenter))
    }
}

/** The painter for the current font size, scheme, font and spacing. */
@Composable
private fun rememberTerminalPainter(
    fontSizeSp: Float,
    scheme: TerminalColorScheme,
    appearance: TerminalAppearance,
    typefaces: TerminalTypefaces
): TerminalPainter {
    val density = LocalDensity.current
    val style = remember(appearance) { PainterStyle.of(appearance) }
    return remember(density, fontSizeSp, typefaces, scheme.selection, style) {
        TerminalPainter(typefaces, with(density) { fontSizeSp.sp.toPx() }, scheme.selection, style)
    }
}

/** Applies the stored colors and font size, and saves the font size when the user changes it. */
@OptIn(FlowPreview::class)
@Composable
private fun SchemeAndFontEffects(
    viewModel: TerminalViewModel,
    scheme: TerminalColorScheme,
    initialFontSizeSp: Float,
    onFontSizeChanged: (Float) -> Unit
) {
    LaunchedEffect(scheme) { viewModel.applyScheme(scheme) }
    // A size chosen in the appearance screen arrives as a new stored value; the pinch and the
    // shortcuts save theirs, which then matches the current size and changes nothing.
    LaunchedEffect(initialFontSizeSp) {
        if (viewModel.fontSize.sizeSp.value != initialFontSizeSp) {
            viewModel.fontSize.restore(initialFontSizeSp)
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.fontSize.restore(initialFontSizeSp)
        // The first value is the one just restored (or the default): only user changes are saved.
        viewModel.fontSize.sizeSp.drop(1).debounce(FONT_SIZE_SAVE_DELAY_MILLIS)
            .collect(onFontSizeChanged)
    }
}

@Composable
internal fun TerminalOverlays(viewModel: TerminalViewModel, inputView: Array<TerminalInputView?>) {
    val exitStatus by viewModel.exitStatus.collectAsStateWithLifecycle()
    val keyboardType = LocalKeyboardType.current
    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { context -> TerminalInputView(context).also { inputView[0] = it } },
            update = {
                it.sink = viewModel.keyboard
                it.keyboardType = keyboardType
            },
            modifier = Modifier.size(1.dp)
        )
        // Opens once when the terminal first shows (not when it starts already covered); after a
        // screen covers it the keyboard is hidden and only a tap on the terminal brings it back.
        val covered = LocalTerminalCovered.current
        LaunchedEffect(Unit) { if (!covered) inputView[0]?.showKeyboard() }
        LaunchedEffect(covered) { if (covered) inputView[0]?.hideKeyboard() }

        exitStatus?.let { status ->
            IosButton(
                text = stringResource(
                    when (ExitHint.of(status)) {
                        ExitHint.COMMAND_NOT_FOUND -> R.string.terminal_session_ended_not_found
                        ExitHint.NOT_EXECUTABLE -> R.string.terminal_session_ended_not_executable
                        null -> R.string.terminal_session_ended
                    },
                    status
                ),
                onClick = viewModel::restart,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 16.dp)
            )
        }
    }
}

/** Draws the screen and turns touches into scrolling, selection and a request for the keyboard. */
@Composable
internal fun TerminalCanvas(
    viewModel: TerminalViewModel,
    painter: TerminalPainter,
    onTap: () -> Unit
) {
    val frame by viewModel.frame.collectAsStateWithLifecycle()
    val topRow by viewModel.topRow.collectAsStateWithLifecycle()
    val selection by viewModel.selection.selection.collectAsStateWithLifecycle()
    // A blinking cursor redraws the canvas on a timer, and shows solid while output arrives.
    var blinkTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(painter) {
        painter.cursorBlinkOn = true
        while (painter.cursorBlinks) {
            delay(CURSOR_BLINK_MILLIS)
            painter.cursorBlinkOn = !painter.cursorBlinkOn
            blinkTick++
        }
    }

    // The live value, not the composed one: an edge scroll moves it between two frames.
    fun cellAt(offset: Offset) = CellPosition(
        column = (offset.x / painter.cellWidth).toInt().coerceAtLeast(0),
        row = (offset.y / painter.cellHeight).toInt().coerceAtLeast(0) + viewModel.topRow.value
    )

    // The screen is drawn, so a screen reader gets a name and a way to raise the keyboard, not the
    // text: reading every redraw aloud would be noise, and the content must not leak into any log.
    val description = stringResource(R.string.terminal_description)
    val showKeyboard = stringResource(R.string.terminal_show_keyboard)
    val handleColor = IosTheme.colors.tint
    val haptics = LocalHapticFeedback.current
    val currentSelection by rememberUpdatedState(selection)
    var touchInProgress by remember { mutableStateOf(false) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize()) {
        Canvas(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { origin = it.positionInRoot() }
                .terminalGestures(
                    TerminalGestureInput(
                        viewModel = viewModel,
                        painter = painter,
                        description = description,
                        showKeyboard = showKeyboard,
                        haptics = haptics,
                        onTap = onTap,
                        onTouchInProgress = { touchInProgress = it },
                        cellAt = ::cellAt,
                        selection = { currentSelection },
                        topRow = { viewModel.topRow.value }
                    )
                )
        ) {
            // Reading the frame here makes only the drawing, not the composition, depend on it.
            val emulator = viewModel.emulator
            if (frame >= 0 && blinkTick >= 0 && emulator != null) {
                drawIntoCanvas { painter.draw(it.nativeCanvas, emulator, topRow, selection) }
                selection?.let { drawSelectionHandles(it, topRow, painter, handleColor) }
            }
        }
        SelectionMenu(viewModel, painter, { origin }, hidden = touchInProgress)
    }
}

/** The system's floating menu over the part of the selection that is on screen. */
@Composable
private fun SelectionMenu(
    viewModel: TerminalViewModel,
    painter: TerminalPainter,
    origin: () -> Offset,
    hidden: Boolean
) {
    val topRow by viewModel.topRow.collectAsStateWithLifecycle()
    val selection by viewModel.selection.selection.collectAsStateWithLifecycle()
    val emulator = viewModel.emulator
    NativeSelectionToolbar(
        visible = emulator?.let { selection?.visibleIn(topRow, it.mRows, it.mColumns) },
        painter = painter,
        origin = origin,
        hidden = hidden,
        actions = SelectionActions(
            copy = viewModel.selection::copy,
            paste = viewModel::paste,
            selectAll = viewModel.selection::selectAll,
            selectLine = { selection?.let { viewModel.selection.selectLine(it.start.row) } },
            dismiss = viewModel.selection::clear
        )
    )
}

/** A little more than the 200 ms of the sidebar's animation. */
private const val SIDEBAR_SETTLE_MILLIS = 300L

/** Half a period of the blinking cursor. */
private const val CURSOR_BLINK_MILLIS = 530L

/** How long the font size must stay put before it is saved: a pinch changes it many times. */
private const val FONT_SIZE_SAVE_DELAY_MILLIS = 500L

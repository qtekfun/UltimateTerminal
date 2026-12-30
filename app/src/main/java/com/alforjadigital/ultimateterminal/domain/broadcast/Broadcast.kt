// SPDX-FileCopyrightText: 2026 UltimateTerminal contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package com.alforjadigital.ultimateterminal.domain.broadcast

import android.view.KeyEvent
import com.alforjadigital.ultimateterminal.domain.Outcome
import com.alforjadigital.ultimateterminal.domain.map
import com.alforjadigital.ultimateterminal.domain.model.Validation
import com.alforjadigital.ultimateterminal.domain.session.SessionId
import com.alforjadigital.ultimateterminal.domain.terminal.KeyInput

/** To which panes of a tab what is typed in one of them is also sent (Terminator's "broadcast"). */
sealed interface BroadcastMode {
    /** Only the pane that has the keyboard. */
    data object Off : BroadcastMode

    /** Every pane of the tab. */
    data object AllPanes : BroadcastMode

    /** The panes assigned to the group called [name]. */
    data class Group(val name: String) : BroadcastMode
}

/** What is being sent: characters, or a key that means something to the program. */
enum class InputKind {
    /** Typed or pasted characters. */
    TEXT,

    /** Ctrl and Alt chords, Escape, arrows and the like: they interrupt and drive programs. */
    CONTROL
}

/**
 * The broadcast state of one tab. Immutable, and held in memory only: a broadcast that survived a
 * restart would type into servers by surprise. The guard rails are the point of this class:
 *
 * - with a single pane there is nothing to broadcast to;
 * - with [textOnly] (the default) control keys go to the active pane alone, so a Ctrl+C or an
 *   arrow key meant for one server does not reach the others;
 * - a pane outside the group never leaks into it, and a pane that is not in the tab gets nothing.
 */
data class BroadcastState(
    val mode: BroadcastMode = BroadcastMode.Off,
    val textOnly: Boolean = true,
    private val groupOf: Map<SessionId, String> = emptyMap()
) {
    /** The panes that receive [kind] typed in [active], in the order of [panes]; never empty. */
    fun targets(active: SessionId, panes: List<SessionId>, kind: InputKind): List<SessionId> {
        val alone = listOf(active)
        return when {
            panes.size <= 1 || active !in panes -> alone

            kind == InputKind.CONTROL && textOnly -> alone

            else -> when (mode) {
                BroadcastMode.Off -> alone
                BroadcastMode.AllPanes -> panes
                is BroadcastMode.Group -> inGroup(mode.name, active, panes) ?: alone
            }
        }
    }

    /** True if typing in one pane of [panes] would reach another: the UI shows this clearly. */
    fun isEmitting(panes: List<SessionId>): Boolean = when {
        panes.size <= 1 -> false
        mode == BroadcastMode.Off -> false
        mode is BroadcastMode.Group -> panes.count { groupOf[it] == mode.name } > 1
        else -> true
    }

    fun withMode(mode: BroadcastMode) = copy(mode = mode)

    fun withTextOnly(textOnly: Boolean) = copy(textOnly = textOnly)

    /** The shortcut: off becomes "all panes", anything else becomes off. */
    fun toggled(): BroadcastState =
        copy(mode = if (mode == BroadcastMode.Off) BroadcastMode.AllPanes else BroadcastMode.Off)

    /** Puts [pane] in the group [group] (a name like any other), or out of every group if null. */
    fun assign(pane: SessionId, group: String?): Outcome<BroadcastState> = if (group == null) {
        Outcome.Success(copy(groupOf = groupOf - pane))
    } else {
        Validation.name(group).map { name -> copy(groupOf = groupOf + (pane to name)) }
    }

    /** The group [pane] belongs to, if any. */
    fun groupOf(pane: SessionId): String? = groupOf[pane]

    /** The names of the groups that have at least one pane. */
    fun groups(): Set<String> = groupOf.values.toSet()

    /** Forgets the panes that are gone, so a closed pane's number can never match a new one. */
    fun pruned(live: Collection<SessionId>): BroadcastState {
        val kept = groupOf.filterKeys { it in live }
        // A group left without panes cannot be the mode: broadcasting to nobody is "off".
        val groupGone = mode is BroadcastMode.Group && kept.values.none { it == mode.name }
        return copy(
            mode = if (groupGone) BroadcastMode.Off else mode,
            groupOf = kept
        )
    }

    private fun inGroup(name: String, active: SessionId, panes: List<SessionId>): List<SessionId>? =
        if (groupOf[active] == name) panes.filter { groupOf[it] == name } else null
}

/**
 * What a key press is for broadcasting. Characters, Enter, Tab and Backspace are typing and go to
 * the panes of the broadcast; Ctrl and Alt chords, Escape, the arrows, Home, End, Page keys, Insert,
 * Delete and the function keys drive whatever runs in the pane that has the keyboard (they interrupt,
 * move in an editor, page a viewer), so they stay there (D-T12b-5).
 */
fun KeyInput.inputKind(): InputKind = when {
    ctrl || alt -> InputKind.CONTROL

    keyCode in CONTROL_KEYS || keyCode in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 ->
        InputKind.CONTROL

    else -> InputKind.TEXT
}

private val CONTROL_KEYS = setOf(
    KeyEvent.KEYCODE_ESCAPE,
    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
    KeyEvent.KEYCODE_MOVE_HOME, KeyEvent.KEYCODE_MOVE_END,
    KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN,
    KeyEvent.KEYCODE_INSERT, KeyEvent.KEYCODE_FORWARD_DEL
)

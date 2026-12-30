// SPDX-FileCopyrightText: 2026 UltimateTerminal contributors
// SPDX-License-Identifier: GPL-3.0-or-later

package com.alforjadigital.ultimateterminal.terminal

import android.content.Context
import android.os.Build
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import com.alforjadigital.ultimateterminal.domain.session.KeyboardIntent
import com.alforjadigital.ultimateterminal.domain.terminal.ComposingText
import com.alforjadigital.ultimateterminal.domain.terminal.CompositionEdit
import com.alforjadigital.ultimateterminal.domain.terminal.KeyInput
import com.alforjadigital.ultimateterminal.domain.terminal.KeyboardFlags
import com.alforjadigital.ultimateterminal.domain.terminal.KeyboardType

/**
 * An invisible view that receives the keyboard for the terminal: hardware keys, and the soft
 * keyboard through an [InputConnection]. The screen itself is drawn in Compose; this view only
 * exists because Android delivers text input to a `View`.
 *
 * The soft keyboard is asked for plain, non-suggesting input (see [KeyboardType]), but Gboard still composes words and
 * only commits them when the keyboard is hidden (found on a Pixel 8: what was typed did not reach
 * the shell until then). So composing text is sent as it changes, see [ComposingText].
 */
class TerminalInputView(context: Context) : View(context) {
    var sink: TerminalInputSink? = null

    private val composing = ComposingText()

    /** What the user last asked for; losing the focus to a layout change does not change it. */
    private var keyboardWanted = false

    /**
     * What the soft keyboard is told this view is. It is read when the keyboard connects, so a
     * change restarts the input to make the keyboard read it again.
     */
    var keyboardType: KeyboardType = KeyboardType.DEFAULT
        set(value) {
            if (field == value) return
            field = value
            context.getSystemService(InputMethodManager::class.java)?.restartInput(this)
        }

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        // The system adds affordances to a focused editor, anchored at its origin (the top-left
        // corner of the terminal): the autofill suggestions and, from Android 14, the stylus
        // handwriting icon. A terminal wants neither: a dark round "⋮" showed over the first
        // characters on a Pixel 8, and nothing in this app draws it. Not confirmed on a device.
        importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            setAutoHandwritingEnabled(false)
        }
    }

    /** Gives this view the keyboard focus and opens the soft keyboard. */
    fun showKeyboard() {
        keyboardWanted = KeyboardIntent.wantedAfter(KeyboardIntent.Request.SHOW)
        requestFocus()
        context.getSystemService(InputMethodManager::class.java)?.showSoftInput(this, 0)
    }

    /** Drops the keyboard focus and hides the soft keyboard, for when another screen covers the terminal. */
    fun hideKeyboard() {
        keyboardWanted = KeyboardIntent.wantedAfter(KeyboardIntent.Request.HIDE)
        clearFocus()
        context.getSystemService(InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(windowToken, 0)
    }

    /**
     * Gives the focus back, and the keyboard, if the user wanted it and something took the focus
     * (D-T26-7). Never hides anything.
     */
    fun restoreKeyboard() {
        if (KeyboardIntent.shouldRestore(keyboardWanted, hasFocus(), hasWindowFocus())) {
            showKeyboard()
        }
    }

    override fun onCheckIsTextEditor(): Boolean = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        val flags = KeyboardFlags.of(keyboardType)
        outAttrs.inputType = flags.inputType
        outAttrs.imeOptions = flags.imeOptions
        composing.finish()
        return TerminalInputConnection()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (SystemKeys.isSystemKey(keyCode)) return super.onKeyDown(keyCode, event)
        return sink?.onKey(keyInputOf(event)) ?: super.onKeyDown(keyCode, event)
    }

    private inner class TerminalInputConnection : BaseInputConnection(this, false) {
        override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
            send(composing.update(text?.toString().orEmpty()))
            composing.finish()
            return true
        }

        override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
            send(composing.update(text?.toString().orEmpty()))
            return true
        }

        // What was composed has already reached the shell: only the next word starts over.
        override fun finishComposingText(): Boolean {
            composing.finish()
            return true
        }

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            if (beforeLength > 0) {
                sink?.onDeleteBefore(composing.deleteBefore(beforeLength))
            }
            return true
        }

        override fun sendKeyEvent(event: KeyEvent): Boolean = when {
            SystemKeys.isSystemKey(event.keyCode) -> false
            event.action != KeyEvent.ACTION_DOWN -> true
            else -> sink?.onKey(keyInputOf(event)) ?: false
        }
    }

    private fun send(edit: CompositionEdit) {
        if (edit.deleteCount > 0) sink?.onDeleteBefore(edit.deleteCount)
        if (edit.insert.isNotEmpty()) sink?.onText(edit.insert)
    }

    private fun keyInputOf(event: KeyEvent): KeyInput {
        val withoutControlKeys = event.metaState and
            (KeyEvent.META_CTRL_MASK or KeyEvent.META_ALT_MASK or KeyEvent.META_META_MASK).inv()
        val unicode = event.getUnicodeChar(withoutControlKeys)
        return KeyInput(
            keyCode = event.keyCode,
            // A dead key (accent waiting for its letter) types nothing by itself.
            unicode = if (unicode and KeyCharacterMap.COMBINING_ACCENT != 0) 0 else unicode,
            ctrl = event.isCtrlPressed,
            alt = event.isAltPressed,
            shift = event.isShiftPressed,
            numLock = event.isNumLockOn
        )
    }
}

package com.surnameservers.ssh.ui

import org.connectbot.terminal.VTermKey
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TerminalQuickKeyboardTest {
    @Test
    fun togglingModifierArmsItAndTappingAgainCancelsIt() {
        val modifiers = TerminalQuickKeyModifiers()

        modifiers.toggleCtrl()
        assertTrue(modifiers.isCtrlActive())

        modifiers.toggleCtrl()
        assertFalse(modifiers.isCtrlActive())
    }

    @Test
    fun modifierMaskCombinesShiftAltAndCtrlBits() {
        val modifiers = TerminalQuickKeyModifiers()
        modifiers.toggleCtrl()
        modifiers.toggleAlt()
        modifiers.toggleShift()

        assertEquals(7, modifiers.modifierMask())
    }

    @Test
    fun clearTransientsDisarmsEveryModifier() {
        val modifiers = TerminalQuickKeyModifiers()
        modifiers.toggleCtrl()
        modifiers.toggleAlt()
        modifiers.toggleShift()

        modifiers.clearTransients()

        assertFalse(modifiers.isCtrlActive())
        assertFalse(modifiers.isAltActive())
        assertFalse(modifiers.isShiftActive())
        assertEquals(0, modifiers.modifierMask())
    }

    @Test
    fun firstRowContainsTheApprovedNavigationAndModifierKeys() {
        assertEquals(
            listOf("Esc", "Tab", "Ctrl", "Alt", "Shift", "↑", "Home", "End"),
            TerminalQuickKey.firstRow.map(TerminalQuickKey::label),
        )
    }

    @Test
    fun secondRowContainsTheApprovedShortcutsAndNavigationKeys() {
        assertEquals(
            listOf("Ctrl+C", "Ctrl+D", "Ctrl+Z", "←", "↓", "→", "PgUp", "PgDn", "Del"),
            TerminalQuickKey.secondRow.map(TerminalQuickKey::label),
        )
    }

    @Test
    fun specialKeysUseTermlibsNativeKeyCodes() {
        assertEquals(VTermKey.ESCAPE, TerminalQuickKey.Escape.vTermKey)
        assertEquals(VTermKey.TAB, TerminalQuickKey.Tab.vTermKey)
        assertEquals(VTermKey.UP, TerminalQuickKey.Up.vTermKey)
        assertEquals(VTermKey.HOME, TerminalQuickKey.Home.vTermKey)
        assertEquals(VTermKey.END, TerminalQuickKey.End.vTermKey)
        assertEquals(VTermKey.LEFT, TerminalQuickKey.Left.vTermKey)
        assertEquals(VTermKey.DOWN, TerminalQuickKey.Down.vTermKey)
        assertEquals(VTermKey.RIGHT, TerminalQuickKey.Right.vTermKey)
        assertEquals(VTermKey.PAGEUP, TerminalQuickKey.PageUp.vTermKey)
        assertEquals(VTermKey.PAGEDOWN, TerminalQuickKey.PageDown.vTermKey)
        assertEquals(VTermKey.DEL, TerminalQuickKey.Delete.vTermKey)
    }

    @Test
    fun controlShortcutsCarryTheirCharacterAndCtrlModifier() {
        assertEquals('c'.code, TerminalQuickKey.CtrlC.character)
        assertEquals('d'.code, TerminalQuickKey.CtrlD.character)
        assertEquals('z'.code, TerminalQuickKey.CtrlZ.character)
        assertTrue(TerminalQuickKey.CtrlC.requiresCtrl)
        assertTrue(TerminalQuickKey.CtrlD.requiresCtrl)
        assertTrue(TerminalQuickKey.CtrlZ.requiresCtrl)
    }
}

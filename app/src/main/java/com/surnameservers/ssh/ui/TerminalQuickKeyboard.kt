package com.surnameservers.ssh.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.connectbot.terminal.ModifierManager
import org.connectbot.terminal.TerminalEmulator
import org.connectbot.terminal.VTermKey

private const val SHIFT_MASK = 1
private const val ALT_MASK = 2
private const val CTRL_MASK = 4

@Stable
internal class TerminalQuickKeyModifiers : ModifierManager {
    private var ctrlActive by mutableStateOf(false)
    private var altActive by mutableStateOf(false)
    private var shiftActive by mutableStateOf(false)

    fun toggleCtrl() {
        ctrlActive = !ctrlActive
    }

    fun toggleAlt() {
        altActive = !altActive
    }

    fun toggleShift() {
        shiftActive = !shiftActive
    }

    override fun isCtrlActive(): Boolean = ctrlActive

    override fun isAltActive(): Boolean = altActive

    override fun isShiftActive(): Boolean = shiftActive

    override fun clearTransients() {
        ctrlActive = false
        altActive = false
        shiftActive = false
    }

    fun modifierMask(): Int =
        (if (shiftActive) SHIFT_MASK else 0) or
            (if (altActive) ALT_MASK else 0) or
            (if (ctrlActive) CTRL_MASK else 0)
}

private enum class TerminalQuickModifier {
    CTRL,
    ALT,
    SHIFT,
}

internal enum class TerminalQuickKey(
    val label: String,
    val vTermKey: Int? = null,
    val character: Int? = null,
    val requiresCtrl: Boolean = false,
    private val modifier: TerminalQuickModifier? = null,
) {
    Escape("Esc", vTermKey = VTermKey.ESCAPE),
    Tab("Tab", vTermKey = VTermKey.TAB),
    Ctrl("Ctrl", modifier = TerminalQuickModifier.CTRL),
    Alt("Alt", modifier = TerminalQuickModifier.ALT),
    Shift("Shift", modifier = TerminalQuickModifier.SHIFT),
    Up("↑", vTermKey = VTermKey.UP),
    Home("Home", vTermKey = VTermKey.HOME),
    End("End", vTermKey = VTermKey.END),
    CtrlC("Ctrl+C", character = 'c'.code, requiresCtrl = true),
    CtrlD("Ctrl+D", character = 'd'.code, requiresCtrl = true),
    CtrlZ("Ctrl+Z", character = 'z'.code, requiresCtrl = true),
    Left("←", vTermKey = VTermKey.LEFT),
    Down("↓", vTermKey = VTermKey.DOWN),
    Right("→", vTermKey = VTermKey.RIGHT),
    PageUp("PgUp", vTermKey = VTermKey.PAGEUP),
    PageDown("PgDn", vTermKey = VTermKey.PAGEDOWN),
    Delete("Del", vTermKey = VTermKey.DEL);

    fun isModifierActive(modifiers: TerminalQuickKeyModifiers): Boolean = when (modifier) {
        TerminalQuickModifier.CTRL -> modifiers.isCtrlActive()
        TerminalQuickModifier.ALT -> modifiers.isAltActive()
        TerminalQuickModifier.SHIFT -> modifiers.isShiftActive()
        null -> false
    }

    fun dispatch(emulator: TerminalEmulator, modifiers: TerminalQuickKeyModifiers) {
        when (modifier) {
            TerminalQuickModifier.CTRL -> modifiers.toggleCtrl()
            TerminalQuickModifier.ALT -> modifiers.toggleAlt()
            TerminalQuickModifier.SHIFT -> modifiers.toggleShift()
            null -> {
                val mask = modifiers.modifierMask() or if (requiresCtrl) CTRL_MASK else 0
                try {
                    if (vTermKey != null) {
                        emulator.dispatchKey(mask, vTermKey)
                    } else {
                        val codepoint = requireNotNull(character)
                        emulator.dispatchCharacter(mask, codepoint)
                    }
                } finally {
                    modifiers.clearTransients()
                }
            }
        }
    }

    companion object {
        val firstRow = listOf(Escape, Tab, Ctrl, Alt, Shift, Up, Home, End)
        val secondRow = listOf(CtrlC, CtrlD, CtrlZ, Left, Down, Right, PageUp, PageDown, Delete)
    }
}

@androidx.compose.runtime.Composable
internal fun TerminalQuickKeyStrip(
    emulator: TerminalEmulator,
    modifiers: TerminalQuickKeyModifiers,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            QuickKeyRow(TerminalQuickKey.firstRow, emulator, modifiers)
            QuickKeyRow(TerminalQuickKey.secondRow, emulator, modifiers)
        }
    }
}

@androidx.compose.runtime.Composable
private fun QuickKeyRow(
    keys: List<TerminalQuickKey>,
    emulator: TerminalEmulator,
    modifiers: TerminalQuickKeyModifiers,
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        keys.forEach { key ->
            FilterChip(
                selected = key.isModifierActive(modifiers),
                onClick = { key.dispatch(emulator, modifiers) },
                label = { Text(key.label) },
            )
        }
    }
}

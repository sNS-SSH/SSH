# Functional Terminal Quick Keyboard Design

**Status:** Approved by the user in the project conversation on 2027-01-01.

## Intent

Provide reliable, thumb-accessible terminal controls on Android devices whose primary software keyboard omits Escape, Tab, Ctrl, Alt, Shift, and navigation keys. The same controls must work with every SSH engine because terminal input is dispatched through the shared ConnectBot termlib emulator.

## Goals

- Show a compact two-row quick-key strip whenever an SSH session is connected and the user has enabled it.
- Row one: Esc, Tab, Ctrl, Alt, Shift, Up, Home, End.
- Row two: Ctrl+C, Ctrl+D, Ctrl+Z, Left, Down, Right, PgUp, PgDn, Del.
- Allow horizontal scrolling on narrow screens; do not wrap or clip key actions.
- Modifier buttons arm one-shot sticky modifiers. The next terminal input consumes and clears them; tapping an active modifier again cancels it.
- Use termlib's `ModifierManager`, `TerminalEmulator.dispatchKey`, and `dispatchCharacter`; do not handcraft ANSI escape sequences.
- Place the strip below the weighted terminal view and above the Android IME. The terminal therefore loses only the space occupied by the strip/IME, and its existing size callback continues to resize the remote PTY.
- Hoist the enabled setting to app-level saveable state, default enabled, and wire the Settings toggle to the live terminal.
- Remove the ConnectBot/libvterm explanatory caption from the active terminal screen for all engines.

## Non-goals

- No new keyboard dependency, custom IME, Android overlay, accessibility service, or extra permission.
- No automatic command execution or shell-specific behavior.
- No changes to SSH engine selection, authentication, host trust, or transport.
- No persistent custom key layouts or configurable preset editor in this change.

## Approaches

1. **Raw ANSI escape strings:** rejected because escape-sequence semantics vary with terminal modes and would duplicate libvterm behavior.
2. **Termlib native dispatch + sticky modifier manager:** selected. It uses the existing emulator API and the exact input path shared by cbssh, SSHJ, and JSch; it preserves native key semantics and modifier integration with IME/hardware input.
3. **A separate Android keyboard/IME component:** rejected because it adds lifecycle and permission/UX complexity and would not naturally participate in the terminal's existing PTY resize lifecycle.

## UI and behavior

The connected terminal shows its normal weighted terminal surface followed by a dark, compact, rounded quick-key panel. Each row is horizontally scrollable. Modifier chips visibly indicate an armed state. Special keys dispatch through libvterm; Ctrl+C/D/Z dispatch the corresponding character with the Ctrl modifier. Every dispatched non-modifier key clears one-shot modifiers. If the setting is off, the panel is absent and the terminal receives the reclaimed height.

The setting is available from Settings → Quick keyboard. It is shared with the active terminal and survives normal activity recreation through `rememberSaveable`.

## Constraints and implementation calls

- Keep the feature in the existing Kotlin/Compose app module and existing `TerminalPage`.
- Use termlib 0.5.2 public APIs: `ModifierManager`, `VTermKey`, `TerminalEmulator.dispatchKey`, and `dispatchCharacter`.
- Modifier bit values are the libvterm values already used by termlib's KeyboardHandler: Shift=1, Alt=2, Ctrl=4.
- Keep the quick-key strip in the same `imePadding`-aware column as the terminal. The terminal card remains weighted.
- Do not show the renderer-information caption in the connected or disconnected terminal view.
- No dependency, manifest, permission, CI-trigger, or CircleCI changes.
- Verification must use the repository Gradle wrapper. Android CI remains manual-only and CircleCI remains main-only.

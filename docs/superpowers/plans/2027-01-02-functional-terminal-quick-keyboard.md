# Functional Terminal Quick Keyboard Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Implement a functional, compact terminal quick-key strip with one-shot modifiers and automatic terminal/PTY resizing.

**Architecture:** Add a small testable modifier/key-dispatch model in the UI package, then connect it to the existing termlib emulator and shared terminal page. Hoist the setting to app-level saveable state so Settings and the active terminal share it.

**Tech Stack:** Kotlin, Jetpack Compose Material 3, ConnectBot termlib 0.5.2, JUnit 5.

**Spec:** `docs/superpowers/specs/2027-01-02-functional-terminal-quick-keyboard-design.md`

## Global Constraints

- Preserve the current JDK 17, Gradle Wrapper 9.9.4, AGP 9.5.3, Kotlin Compose plugin 2.4.20, compile SDK 37.2, target SDK 36, and minimum SDK 29.
- No new dependency, permission, service, overlay, accessibility service, telemetry, or network destination.
- Keep SSH engine selection, authentication, host trust, and transport unchanged.
- Use termlib's public key dispatch and modifier APIs; do not construct ANSI sequences.
- Keep terminal sizing driven by the existing Compose size callback and SSH PTY resize contract.
- Do not push to main, merge a PR, or trigger CircleCI.
- Android GitHub Actions CI is manual-dispatch-only and requires explicit user authorization.

## Review Focus

- Tapping an armed modifier followed by an IME character must apply the modifier once and then clear it.
- Tapping an already armed modifier again must cancel it without sending terminal input.
- A Ctrl shortcut must dispatch a control character and clear any transient modifiers.
- Disabling the quick keyboard while connected must immediately reclaim terminal height.
- The key panel and Android IME appearing together must not overlap the terminal or prevent PTY resize.

---

### Task 1: Implement and integrate the functional quick keyboard

**Files:**
- Create: `app/src/main/java/com/surnameservers/ssh/ui/TerminalQuickKeyboard.kt`
- Create: `app/src/test/java/com/surnameservers/ssh/ui/TerminalQuickKeyboardTest.kt`
- Modify: `app/src/main/java/com/surnameservers/ssh/ui/SshApp.kt`
- Modify: `docs/implementation-status.md`

**Interfaces:**
- Produces `TerminalQuickKeyModifiers : ModifierManager`, with observable Ctrl/Alt/Shift state, toggle methods, `modifierMask()`, and `clearTransients()`.
- Produces `TerminalQuickKey` definitions for the approved key rows and a dispatch method taking `TerminalEmulator` and `TerminalQuickKeyModifiers`.
- Consumes the existing `TerminalEmulator`, `Terminal`, and shared `TerminalPage` APIs.

- [x] **Step 1: Write tests first** for modifier toggling/cancellation, combined bit masks, transient clearing, and the special/control-character key mappings.
- [ ] **Step 2: Run the focused test** with `./gradlew :app:testDebugUnitTest --tests 'com.surnameservers.ssh.ui.TerminalQuickKeyboardTest'`; confirm the expected missing-symbol failures.
- [x] **Step 3: Implement** the modifier manager and key definitions/dispatch in `TerminalQuickKeyboard.kt`, using termlib's verified public APIs.
- [x] **Step 4: Integrate** app-level `rememberSaveable` setting state, wire the Settings switch, pass the manager to `Terminal`, and render the two horizontally scrollable rows below the weighted terminal while connected. Keep the terminal in the existing `imePadding` column so layout changes propagate through its existing resize callback.
- [x] **Step 5: Remove** the ConnectBot/libvterm informational caption from `TerminalPage`.
- [x] **Step 6: Update implementation status** to describe the feature as source-implemented but verification-pending until the Android checks and device acceptance complete.
- [ ] **Step 7: Run focused tests, then** `./gradlew spotlessCheck` (if configured), `./gradlew detekt` (if configured), `./gradlew :app:lintDebug`, `./gradlew :app:testDebugUnitTest`, and `./gradlew :app:assembleDebug`. Record unavailable tasks as NOT RUN; do not claim unexecuted checks.
- [x] **Step 8: Review the complete diff** for accidental changes and confirm all three engines still use the shared terminal page.



**Execution evidence:** The test source was authored before the production implementation, but the focused red test could not be run because this environment has no local checkout or Gradle shell. Production source and tests are committed to the feature branch. The GitHub compare review shows six intended files changed (UI, tests, status, plan, and spec), with no unrelated paths. All Gradle verification and device acceptance remain pending; do not treat source review as a passing test result.

## Final acceptance

- Verify all three SSH engines render the same quick-key panel and use the same terminal dispatch path.
- Verify Ctrl+C/D/Z, Escape, Tab, arrows, Home/End, PgUp/PgDn, and Delete against a real SSH shell.
- Verify one-shot modifiers with both software and physical keyboard input.
- Verify terminal grid dimensions and remote PTY resize with quick keys enabled/disabled and with the Android IME shown/hidden.
- Verify the terminal information caption is absent.
- Do not merge. Open a PR only after verification is authorized and complete.

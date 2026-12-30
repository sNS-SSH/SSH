# Privacy and Permission Model

## Status

**Decided baseline.** These are product and implementation requirements. They do not claim that any permission behavior is already implemented.

## 1. Privacy commitments

- Local-first operation; no mandatory account, cloud sync, analytics, advertising, tracking, or remote configuration.
- No collection of device identifiers, installed-app inventories, contacts, location, or usage data for ordinary SSH functionality.
- No third-party analytics, advertising, attribution, crash-reporting, or session-replay SDKs.
- No telemetry by default. If diagnostics are proposed later, they require a separate decision, explicit opt-in, a data inventory, retention policy, and a way to inspect exactly what leaves the device.
- No network request except one required by a user-visible feature or essential application operation. Network destinations and purposes must be documented.
- No secrets in logs, crash data, notifications, clipboard by default, QR payloads, or analytics (which are not present). Explicit user-initiated diagnostic-log export is allowed only after redaction; it does not permit credential or backup export through third-party sharing.
- No silent background reconnection, command replay, privilege escalation, or credential fallback.
- Privacy controls must be understandable and effective, not merely marketing statements.

## 2. Permission principles

1. **Manifest minimalism:** declare only permissions required by implemented features.
2. **Just-in-time requests:** request runtime permissions when the user invokes the feature that needs them, with a short explanation.
3. **Graceful denial:** ordinary SSH and saved-host workflows must remain usable when optional permissions are denied.
4. **Narrow platform APIs:** prefer Android's user-mediated APIs over broad device access.
5. **No permission bundling:** do not request several unrelated permissions at startup.
6. **No privilege creep:** a new permission requires a feature justification, threat analysis, and review in the pull request.
7. **No misleading claims:** a normal manifest permission is not the same as a runtime consent prompt; explain the distinction accurately.

## 3. Permission and capability policy

| Capability | Policy |
| --- | --- |
| Internet | Required for SSH connections. No unrelated network traffic. Document network endpoints for any future optional service. |
| Local file import/export | Use Storage Access Framework document pickers and user-selected URIs. Do not request broad storage access. |
| Camera | Request only when the user chooses QR scanning. Do not request at launch. |
| Notifications | Request notification permission only when the user enables a notification-dependent feature on Android versions that require it. Never put secrets in notification content. |
| Biometrics | Use Android BiometricPrompt. It does not require a general-purpose biometric runtime permission. |
| USB security key | Use user-initiated USB device attachment and Android's device permission flow; do not enumerate unrelated USB devices. |
| NFC security key | Add NFC capability only if a supported FIDO implementation and user-facing NFC feature are selected. No NFC polling in the background. |
| Wake lock | Optional, user-controlled, and held only for the active operation the user requested. Release on completion and failure. |
| Foreground service | Only for a user-visible, ongoing operation that meets current Android foreground-service requirements. Declare the narrowest valid service type and provide an accurate notification. |
| Clipboard | No automatic copy or clipboard reads. Copying a secret is a deliberate, clearly labelled user action with a warning and bounded exposure. |
| Location, contacts, calendar, phone, SMS | Not required for SSH; do not declare. |
| Package visibility | Do not query installed apps or request broad package visibility. |
| Accessibility, overlay, device admin, usage access | Not required; do not request. |
| All-files access / manage external storage | Not required; do not request. |
| Ignore battery optimizations / exact alarms | Not required for ordinary SSH; do not request. |

The table is a policy, not a substitute for checking the exact Android API and target SDK requirements when implementing each feature.

## 4. Data handling

Classify data before implementation:

- **Public configuration:** non-secret host labels, hostnames, ports, and grouping metadata.
- **Sensitive metadata:** usernames, host fingerprints, connection history, identity labels, and security preferences.
- **Secrets:** passwords, private-key material, vault unlock material, session authentication tokens, and QR transfer keys.

Rules:

- Keep secrets out of UI state unless absolutely required for a narrowly scoped interaction.
- Never persist secrets in plaintext.
- Do not place secrets in immutable strings when a mutable byte/character representation is practical; minimize copies and lifetime.
- Clear mutable secret buffers when practical, without claiming reliable zeroization of immutable/runtime-managed memory.
- Redact hostnames, usernames, fingerprints, and command contents from diagnostic output unless a user explicitly exports a sanitized diagnostic.
- Do not log terminal input or output.
- Exclude credential-bearing data from automatic OS backup unless a future reviewed design proves it safe. Explicit app backups must be encrypted with a user-chosen passphrase. Backup/credential transfer must not use Android Sharesheet; the Sharesheet exception is limited to sanitized diagnostic logs.
- Imported host fingerprints must remain distinguishable from host trust established on the receiving device.

## 5. Network and third-party code

- SSH network traffic is initiated by the user's explicit connection action.
- No ad, analytics, attribution, crash-reporting, or remote-config SDKs.
- Dependencies must be reviewed for network behavior, transitive dependencies, permissions, license, maintenance, and known vulnerabilities.
- Avoid libraries that silently add telemetry or initialize network clients without a feature requirement.
- Prefer vendored or reproducible dependency metadata and integrity verification where supported by the chosen build toolchain.
- Any future network endpoint beyond the SSH destination must be documented with its purpose, data sent, trigger, and opt-out behavior.

## 6. Privacy verification

Every release candidate must include a permission/privacy review:

- Inspect the merged manifest, including permissions contributed by transitive libraries.
- Compare declared permissions against the policy table and implemented features.
- Inspect app network behavior for unexpected destinations and background traffic.
- Verify denial paths for optional runtime permissions.
- Verify no secrets appear in logs, crash output, notifications, clipboard, backups, or exported QR content.
- Review Android backup/data-extraction rules.
- Record any exception and its user-visible justification.

A clean manifest alone is not proof of privacy. Review runtime behavior and dependency behavior as well.

## 7. Sources and design references

- Android Developers, [Request app permissions](https://developer.android.com/training/permissions/requesting).
- Android Developers, [Storage Access Framework](https://developer.android.com/guide/topics/providers/document-provider).
- Organic Maps, [source repository and stated privacy principles](https://github.com/organicmaps/organicmaps).
- Fossify, [project repositories](https://github.com/FossifyOrg).
- Aegis Authenticator, [source repository](https://github.com/beemdevelopment/Aegis).
- Signal Android, [source repository](https://github.com/signalapp/Signal-Android).

These projects are examples to inspect, not guarantees that every release, dependency, or distribution build has identical privacy properties.

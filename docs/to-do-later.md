# To do later

Items intentionally deferred from the first implementation path. These are not current release claims.

## Hardware authenticator ecosystem

- Evaluate additional authenticator vendors and generic standards-based devices beyond YubiKey (for example FIDO2/WebAuthn CTAP2-compatible USB/NFC security keys) only where Android transport APIs, SSH signing integration, maintained documentation, and real-device tests are available.
- Build a compatibility matrix by authenticator, transport (USB/NFC), CTAP/FIDO capabilities, PIN/user-verification behavior, resident/discoverable credential support, and SSH algorithm support.
- Add vendor-specific SDK integrations only after documenting maintenance, license, security review, and test hardware requirements.
- Revisit YubiKey PIV after FIDO2 USB/NFC is independently working and tested. PIV must remain a separate signer/capability path.

## User-provided / external tasks

- Provide at least one GrapheneOS Pixel 9-family test device and supported YubiKey hardware (USB-C; NFC-capable key if NFC is in scope) for real-device validation when available.
- Decide eventual distribution channels beyond GitHub after the first reproducible release build.

## Deferred architecture

- Reassess whether profile switching needs additional user-facing safeguards (profile-specific app lock, profile labels, profile export boundaries) after the single-profile persistence and vault foundations are stable. Multiple profiles remain a desired product capability, not an abandoned idea.

# YubiKey FIDO2 for OpenSSH

## Scope

The Android app now has an app-owned FIDO2 path for OpenSSH security keys:

- USB uses YubiKit's FIDO HID connection.
- NFC uses YubiKit's ISO 7816 / APDU smart-card connection.
- Both paths issue CTAP2 commands directly. The relying-party/application identifier is exactly `ssh:`, matching OpenSSH security-key semantics; this is not a browser WebAuthn origin.
- Enrollment creates a non-discoverable credential (`rk=false`) so the credential handle can be kept in the profile's encrypted vault.
- The app exports the corresponding `sk-ecdsa-sha2-nistp256@openssh.com` or, only when advertised by the authenticator, `sk-ssh-ed25519@openssh.com` public key.
- The signer returns the OpenSSH security-key signature, user-presence/user-verification flags, and authenticator counter. Private-key material never leaves the YubiKey.

## Dependency

Use YubiKit Android 3.3.0:

- `com.yubico.yubikit:android`
- `com.yubico.yubikit:fido`

YubiKit is Apache-2.0 licensed. The app uses the low-level CTAP2 APIs because the high-level WebAuthn UI is designed around web origins and is not an appropriate abstraction for OpenSSH's `ssh:` application identifier.

## PIN and user verification

The app never sets, changes, or stores the YubiKey PIN. For a PIN-required credential, the live SSH authentication callback prompts for the PIN at each signature operation and clears the supplied character array after the CTAP2 call. The Compose PIN entry still creates immutable String copies while typing; see the transient-memory limitation below.

For a PIN-protected key:

1. Configure a FIDO2 PIN using a YubiKey manager first.
2. Enable “Require PIN for each signature” during enrollment.
3. The app requests CTAP2 user verification and the `credProtect=3` (`userVerificationRequired`) policy.
4. The PIN is entered for each signing operation and is not persisted. The current Compose text field necessarily represents the entered PIN as immutable `String` values while the user types; clearing the field only drops the UI's references and cannot reliably zero those prior strings (including transient Compose snapshot/per-keystroke copies) from the managed heap. The app converts the current value to a `CharArray` for the CTAP operation and zeroes that derived array after use, but this does not erase the original UI strings. A rooted device or process-memory/forensic capture may therefore expose a transient PIN copy until garbage collection reclaims it. Eliminating this residual requires a custom input component that edits a mutable `CharArray` without creating intermediate `String` values.

If the key has no PIN, requires a PIN change, does not support the PIN/UV protocol, or does not support the required credential-protection extension, the operation fails closed.

## Vault representation

The encrypted vault stores a versioned reference containing:

- FIDO2 credential ID (handle)
- OpenSSH public-key blob and algorithm
- OpenSSH application identifier
- whether user verification is required

The vault does not store a private key or PIN. The credential is non-discoverable, so losing the app's encrypted vault reference means the app can no longer use that authenticator credential. Remove an orphaned credential with a YubiKey manager before enrolling again.

## Lifecycle and privacy

- USB discovery starts only after the user explicitly starts an enrollment/signing operation and stops when the operation ends or the app backgrounds.
- NFC discovery starts only after the user explicitly selects NFC for an operation and stops when the operation ends.
- Android USB permission is requested by YubiKit when needed.
- No device serial number, attestation certificate, or hardware identifier is persisted.
- PIV is not implemented by this FIDO2 path. It remains a separate integration-pending capability with its own independent acceptance gate.

## Engine integration and remaining release gates

The FIDO2 signer is wired into the ConnectBot cbssh adapter through its `AuthHandler` and the SSHJ 0.50.0 adapter through its `SecurityKeySigner` SPI. Both callbacks supply the original SSH user-authentication data to the app-owned CTAP2 signer. The SSHJ bridge passes `SecurityKeySigningRequest.getData()`, not the pre-hashed `getChallenge()`, because the controller computes SHA-256 itself. USB/NFC transport is selected explicitly during connection setup; PIN-required credentials prompt for the PIN for each signature. Cancelling SSHJ authentication disconnects the transport and cancels the active CTAP2 operation.

mwiede/JSch does not provide this app's FIDO2 signing path and fails closed. The capability remains integration-pending until all of the following are complete:

- Verify OpenSSH public-key interoperability and the full security-key signature envelope against a real SSH server.
- Test USB and NFC on real YubiKey models and supported Android devices.
- Test touch, PIN, UV, incorrect PIN, forced PIN change, timeout, cancellation, detach/tag removal, and unsupported-algorithm behavior.
- Verify that app backgrounding cancels discovery/CTAP operations; a credential already created must be atomically saved to the vault or surfaced as an orphan requiring explicit cleanup, never left in a partial or ambiguous state.
- Verify that cbssh and SSHJ never fall back to password/software keys when FIDO2 signing fails, and that JSch refuses FIDO2 identities without attempting another credential.
- Verify that the Vault credential handle is cleared from app memory immediately after SSH authentication completes.

## Hardware acceptance matrix

| Test | USB | NFC |
|---|---:|---:|
| Discover supported YubiKey and grant access | Required | Required |
| Enroll ES256 OpenSSH security key | Required | Required |
| Copy public key and verify server acceptance | Required | Required |
| Touch required and counter returned | Required | Required |
| PIN-required key and UV flag | Required | Required |
| Incorrect PIN fails without fallback | Required | Required |
| Cancel or detach during user-presence wait | Required | Required |
| Unsupported algorithm/extension fails closed | Required | Required |
| App backgrounding cancels operation | Required | Required |

Until these gates pass, the UI and capability policy must describe the feature as experimental cbssh/SSHJ integration, not verified end-to-end SSH support.

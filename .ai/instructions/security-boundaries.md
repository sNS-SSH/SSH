
# SSH Security and Privacy Boundaries

## Scope
Apply to application source, Android manifest, and security-sensitive build or dependency changes.

## SSH host trust
- Unknown host keys require explicit manual user approval.
- Changed known host keys must fail closed until explicitly resolved.
- Never silently accept, replace, or downgrade host trust.
- Imported trust must remain visibly distinct from trust verified locally on the device.
- A model or policy class does not prove that an SSH engine enforces it.

## Identity and authentication
- Each identity has exactly one explicit credential reference.
- Never try a sequence of credentials or silently fall back to another identity.
- Never silently switch to weaker authentication or algorithms after failure.
- Authentication cancellation must propagate and stop the attempt.
- Do not silently reconnect after network loss or app restart.
- Reconnection occurs only after the user explicitly selects Reconnect.

## Cryptographic and key custody rules
- Keep private-key material inside the narrowest appropriate security boundary.
- Avoid unnecessary secret copies and minimize secret lifetime.
- Clear mutable secret buffers where practical, without promising impossible zeroization of immutable or runtime-managed data.
- Never log private keys, reusable passwords, tokens, decrypted backup contents, or sensitive signing payloads.
- Never place reusable plaintext credentials in QR content, notifications, crash reports, or backups.
- Do not invent custom cryptographic formats or protocols where a reviewed standard is appropriate.
- Review algorithm negotiation against the actual engine, key type, peer, and authenticator capabilities.

The current Ed25519 implementation generates software SSH keypairs and encrypts private-key records using an AES-GCM key in Android Keystore. Hardware-backing status applies to the wrapping key only. Do not describe the SSH keypair itself as hardware-backed or non-exportable.

## SSH engine and authenticator status
- The application-owned SSH engine interface is not a production SSH transport.
- Do not claim a working SSH connection, terminal, or remote operation until the adapter is implemented and verified.
- FIDO2 and PIV are separate protocols and separate capability paths.
- Do not claim YubiKey USB, NFC, PIV, biometric, touch/PIN, or hardware signing behavior without real integration and device tests.
- Hybrid post-quantum key exchange and hybrid signatures are separate capabilities. Do not conflate them or claim runtime support from a policy model.

## Android permissions and privacy
- Review the merged manifest, including permissions contributed by dependencies.
- Add only permissions needed by implemented features.
- Prefer Android user-mediated APIs and narrow access.
- Do not add root, all-files access, overlays, accessibility privileges, device administration, usage access, or unrelated permissions.
- Do not add analytics, advertising, telemetry, cloud services, or unnecessary network destinations.
- Do not use Android Sharesheet or third-party app sharing for backup or credential transfer. The documented exception is explicit user-initiated export of sanitized diagnostic logs.

## Backup, import, and recovery
- Credential-containing backups require authenticated encryption with a user-chosen passphrase.
- QR/device transfer must use reviewed authenticated ephemeral encryption.
- Import must preview contents and require an explicit conflict strategy.
- Keystore-bound and FIDO credentials are references, not exportable private-key bytes.
- Imported host trust must not silently become locally verified.
- Do not present preview-only backup or transfer UI as a working cryptographic implementation.

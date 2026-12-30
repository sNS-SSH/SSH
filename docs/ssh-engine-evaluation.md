# SSH Engine Strategy

## Decision

The product now exposes three explicit SSH engines on each saved connection. The user confirmed that all three recommendations should be available and that the user, not an automatic selector, chooses which engine to use.

**Default: ConnectBot `cbssh`.** It is Kotlin-first and Android-oriented, provides an interactive shell, supports OpenSSH security-key wire authentication, and documents ML-KEM hybrid key exchange. The app's YubiKey FIDO2 USB/NFC signer is now bridged through cbssh's `AuthHandler`. This is the recommended default, but remains experimental until Android build, server interoperability, and real YubiKey acceptance pass.

**Alternative: SSHJ.** This is the modern Java compatibility engine. It has a password/software-key shell adapter, strict host-key callback, and an app FIDO2 `SecurityKeySigner` bridge that passes the original SSH authentication data to the CTAP2 signer. SSHJ 0.50.0 documents modern default algorithms and ML-KEM when the runtime provider supports it. The FIDO2 path remains experimental pending real YubiKey and OpenSSH server acceptance.

**Alternative: mwiede/JSch.** This is the compatibility engine for servers that behave differently with the other implementations. It now has a password/software-key shell adapter and strict host-key callback. It does not provide the app's FIDO2 signer or hybrid post-quantum KEX. Selecting it is an explicit user decision, not a silent fallback. The saved connection requires the explicit classical-KEX opt-in before JSch can be used. The adapter still excludes SHA-1 KEX, DSA, and CBC ciphers; build and server tests remain.

**Deferred native candidate: libssh2.** Revisit only if JVM engines fail a material requirement. JNI/NDK packaging, ABI coverage, native-memory risk, crypto-backend maintenance, and GrapheneOS hardening costs make it unjustified for the first release.

**Not selected: Apache MINA SSHD.** Broad implementation, but Android compatibility is not an upstream goal and has not been thoroughly validated. It is used only as a JVM test fixture (`org.apache.sshd:sshd-core:2.21.0`, test scope) to host an embedded SSH server for client-engine interoperability tests; it is not an app transport, production runtime dependency, or alternative selectable engine.

All three current adapters implement password and Vault software-key authentication, strict host-key approval/rejection, and interactive shell byte streams. The selected engine is stored on the host record. New hosts and migrated records default to cbssh. No engine changes automatically, and there is no credential roulette or cross-engine retry. The app exposes the live shell through ConnectBot termlib/libvterm; native packaging and device acceptance remain.

## Not every protocol is an SSH engine

- **Mosh** is a separate roaming remote-shell protocol, not an SSH engine. It may be considered later as an optional connection transport/session mode; it has its own server prerequisite and lifecycle/security model. It must not be represented as an SSH engine or silently substituted for SSH.
- **Terminal rendering** is independent of SSH transport. Evaluate ConnectBot's `termlib`/libvterm as a terminal-renderer candidate separately. Changing the renderer must not change the SSH engine, authentication, host trust, or cryptographic policy.
- **SFTP** is a subsystem capability, not a separate SSH engine. It remains deferred by current product scope even if an engine supports it.

## Engine-selection product behavior

- Engine choice is per saved connection. The default for new and migrated connections is ConnectBot `cbssh`.
- The user can explicitly select SSHJ or mwiede/JSch in the connection editor. The selected engine is immutable for an active session; disconnect before changing it.
- The app never switches engines automatically and never retries credentials on a different engine. Unsupported identity/engine combinations fail with a direct explanation.
- Hybrid ML-KEM KEX is required by default for each connection. cbssh and SSHJ offer only ML-KEM while this policy is enabled; JSch refuses to connect. The user may explicitly enable a per-host classical-KEX compatibility option, which is stored in SQLite and must never be inferred from engine selection alone.
- Current integration status is experimental, not device-verified. The picker must not imply release readiness.
- FIDO2 USB/NFC signing is wired through cbssh's AuthHandler and SSHJ's SecurityKeySigner bridge. JSch does not support this app signer and rejects FIDO2 identities. Real-device and server acceptance remains outstanding.
- The terminal renderer is independent of the SSH engine. ConnectBot termlib/libvterm is now integrated above the raw-byte session contract; native ABI, real-device key mapping, resize, and full-screen TUI acceptance remain.
- Security invariants live above every engine adapter: strict host-key trust, one explicitly selected credential, no credential roulette, no silent engine switch, and no host-key downgrade.

## Legacy interoperability policy

Compatibility is useful, but “legacy support” must not become a global weak-crypto switch.

- Modern algorithms remain the default.
- Legacy algorithms are disabled by default and, if implemented at all, are scoped to an individual connection with a conspicuous compatibility profile.
- Never enable SHA-1, DSA, CBC, 3DES, or other deprecated algorithms automatically. Prefer a server-side upgrade.
- A compatibility profile must not override host-key change rejection or explicit credential selection. Classical KEX is permitted only by the separate per-host explicit opt-in; otherwise hybrid KEX remains required.
- Hybrid KEX is required by default. An engine/server/runtime pair without ML-KEM fails closed unless the user explicitly opts that host into classical KEX. There is no automatic fallback.
- Record negotiated algorithms in session diagnostics so the user can see what was actually negotiated.

## Candidate comparison

The candidate ranking below records the current user-approved selectable engines and their implementation status.

| Candidate | Intended role | Strengths | Main gates / drawbacks | Decision |
|---|---|---|---|---|
| cbssh | Default | Kotlin-first; Android-oriented; Ed25519; interactive shell; app FIDO2 AuthHandler bridge; ML-KEM upstream support | Experimental; real YubiKey and OpenSSH interoperability/build tests pending | Default engine |
| SSHJ | User-selectable alternative | Mature Java API; modern defaults; broad SSH features; app FIDO2 SecurityKeySigner bridge; ML-KEM when provider supports it | Experimental; verify FIDO2 hardware/server behavior, Android providers, and server interoperability | Selectable |
| mwiede/JSch | User-selectable compatibility alternative | Pure Java; maintained fork; RSA-SHA2 and compatibility lineage | Experimental; no app FIDO2 signer or hybrid KEX; persisted classical-KEX opt-in enforced | Selectable |
| libssh2 | Native specialist | Mature native SSH implementation; potential escape hatch for JVM gaps | JNI/NDK, ABI, native memory, crypto backend and hardening burden | Deferred |
| Apache MINA SSHD | Not planned | Broad protocol implementation | Android compatibility not an upstream objective; no demonstrated product advantage | Not selected |

## Verification gates before an engine can be enabled

For every engine independently:

1. Build and run on supported GrapheneOS Pixel devices and supported Android API levels.
2. Verify Ed25519 host keys and user authentication, including Android key/provider behavior.
3. Prove strict unknown/changed host-key handling through the app-owned trust layer.
4. Prove explicit identity selection and absence of silent credential fallback.
5. Verify the exact negotiated KEX/cipher/MAC; hybrid-required mode must fail closed when unavailable.
6. Test OpenSSH FIDO security-key signing with YubiKey USB and NFC; wire-format support alone is insufficient.
7. Test cancellation, detach, timeout, touch/PIN/UV errors, and authenticator retry behavior.
8. Review dependencies, licenses, crypto providers, native code (if any), and merged manifest permissions.
9. Run interoperability tests against current OpenSSH and a compatibility fixture set for any legacy mode.

An engine remains disabled in the product until the gates relevant to its role pass. An upstream capability claim is evidence for evaluation, not proof of app support.

## Sources

- [cbssh](https://github.com/connectbot/cbssh) and its [algorithm documentation](https://github.com/connectbot/cbssh/blob/main/docs/ALGORITHMS.md)
- [ConnectBot Android application architecture](https://github.com/connectbot/connectbot)
- [SSHJ](https://github.com/hierynomus/sshj), [Android provider discussion](https://github.com/hierynomus/sshj/issues/905), and [Android Ed25519/provider issue](https://github.com/hierynomus/sshj/issues/1032)
- [mwiede/JSch](https://github.com/mwiede/jsch)
- [libssh2](https://github.com/libssh2/libssh2)
- [Apache MINA SSHD](https://github.com/apache/mina-sshd)
- [ConnectBot terminal library](https://github.com/connectbot/termlib)

## Status

Three experimental SSH engine adapters and the Connect-to-terminal path are now present. This is not release verification: Android build/lint/tests, server interoperability, negotiated-algorithm checks, VT terminal rendering, and hardware acceptance remain outstanding.

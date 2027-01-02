# Multi-engine SSH and live terminal integration

## User-facing behavior

Each saved connection stores an SSH engine identifier. New connections and existing records migrated to schema version 2 default to ConnectBot `cbssh`. The connection editor offers:

- ConnectBot `cbssh` (default)
- SSHJ
- mwiede/JSch

The selection is per host and does not change automatically. The Connect action on connection details opens the terminal route and starts the selected engine. No connection is started on app launch or when opening host details.

## Runtime adapters

Dependencies currently pinned in `app/build.gradle.kts`:

| Engine | Artifact | Role |
|---|---|---|
| cbssh | `org.connectbot.sshlib:sshlib:0.6.16` | Default Android/Kotlin engine |
| terminal | `org.connectbot:termlib:0.4.0` | Compose VT/ANSI terminal emulator backed by libvterm |
| SSHJ | `com.hierynomus:sshj:0.50.0` | Modern Java alternative |
| mwiede/JSch | `com.github.mwiede:jsch:2.28.9` | Compatibility alternative |

The adapters share the app-owned `SshEngine`, `SshConnectionRequest`, `SshCredential`, `HostKeyApproval`, and `SshInteractiveSession` contracts. All three currently support Vault-backed password and software-key authentication, strict host-key callbacks, and an interactive shell byte stream. SSHJ/JSch blocking connection, authentication, channel-open, shell-start, write, and resize calls run on IO and trigger transport disconnect when the owning coroutine is cancelled. The cbssh handshake timeout is disabled while its host-key verifier waits for explicit user approval. SSHJ uses a separate TCP connect timeout with socket read timeouts disabled during interactive verification. JSch uses a custom socket factory to bound TCP connect independently, leaving the SSH handshake read timeout disabled while the host-key repository waits for user approval; normal channel setup remains bounded.

Hybrid ML-KEM key exchange is required by default. cbssh and SSHJ are configured to offer only ML-KEM when the opt-in is off; they fail closed if the runtime or server cannot negotiate it. The JSch adapter refuses to connect unless the per-host classical-KEX compatibility option is explicitly enabled. When enabled for cbssh/SSHJ, the engines use their modern defaults, preferring hybrid KEX when available but permitting classical fallback. JSch uses its maintained modern classical defaults; it does not gain post-quantum support from the compatibility switch.

The selected identity is loaded from the encrypted Vault immediately before connection. The temporary password array, private-key bytes, and FIDO2 credential handle are cleared after authentication completes or fails. The SSH libraries may retain internal copies while a session is active; the app cannot guarantee library heap zeroization. There is also an unavoidable API-boundary residual: cbssh accepts the password as an immutable Kotlin String, and cbssh/SSHJ accept PEM private keys as immutable Strings. Those String objects cannot be overwritten and may remain in managed heap until garbage collection. The adapter minimizes this to one PEM String per use and clears the source byte/character arrays; JSch receives a temporary PEM byte array that is zeroed after import. This does not eliminate process-memory exposure on a rooted or forensic device.

## YubiKey FIDO2

The cbssh adapter calls its `AuthHandler` using the OpenSSH security-key public key and the exact SSH user-authentication data supplied by the engine. SSHJ 0.50.0 uses its `SecurityKeySigner` SPI with the same app-owned CTAP2 controller. The SSHJ bridge passes `SecurityKeySigningRequest.getData()`, not the pre-hashed `getChallenge()`, because the controller computes SHA-256 itself. USB/NFC transport is selected explicitly during connection setup; PIN-required credentials request the PIN for each signature. SSHJ cancellation disconnects the transport and cancels the active CTAP2 operation. The app never stores the PIN and never falls back to another identity.

mwiede/JSch does not expose this app's FIDO2 signer path and rejects FIDO2 identities explicitly. PIV remains a separate integration-pending capability with its own acceptance gate.

## Host-key trust

Every adapter calls the same app-owned host-key trust gate:

- A locally verified matching fingerprint is accepted.
- An unknown or imported-but-unverified matching fingerprint is shown to the user.
- Approval requires an explicit acknowledgement that the fingerprint was compared through an independent channel.
- A changed verified key is rejected. The connection screen directs the user to the separate Host key trust replacement flow.
- An imported fingerprint mismatch is not silently replaced or approved.
- The app does not use permissive/promiscuous host-key verification.

The SSH host key fingerprint is SHA256 over the SSH public-key blob, formatted as OpenSSH `SHA256:` Base64 without padding. Host identities are normalized centrally before trust-store lookup: hostnames are case-folded, port 22 is represented by the bare host, non-default ports use `[host]:port`, and IPv6 literals with explicit ports must be bracketed. The same canonicalizer is used by import and live engine callbacks.

## Terminal behavior and limitations

The terminal route uses ConnectBot termlib 0.4.0, a Jetpack Compose terminal component backed by libvterm. SSH engines expose raw byte streams; incoming bytes feed the emulator, keyboard/IME bytes are sent to the remote PTY, and terminal grid changes are forwarded as PTY resize requests. The component provides VT/ANSI rendering, colors, scrollback, touch text selection, zoom, and keyboard handling. The emulator remains owned by the app session layer while the terminal page is attached or detached.

The native libvterm ABI/package must still be verified on the app's supported Android ABIs and real devices. Clipboard/paste behavior, shell full-screen programs, hardware keyboards, resize behavior, alternate-screen handling, and long-running TUI applications require acceptance testing. The emulator's optional inline-image protocols remain disabled by default.

There is no automatic reconnect, session restoration, or cross-engine fallback. The active engine remains fixed for the lifetime of the session.

## Engine-specific capability limits

- **cbssh:** password, Vault software key, and app YubiKey FIDO2 USB/NFC AuthHandler path.
- **SSHJ:** password, Vault software key, and app YubiKey FIDO2 USB/NFC through its `SecurityKeySigner` bridge. When hybrid KEX is required, the adapter restricts the KEX proposal to ML-KEM and fails if the runtime cannot provide it. The app disables SSHJ's automatic global BouncyCastle registration to preserve the project's provider policy; ML-KEM is available only when a supported platform provider already supplies the required JCA services.
- **mwiede/JSch:** password and Vault software key. No app FIDO2 signer or hybrid post-quantum KEX. It refuses to connect unless the user explicitly enables classical KEX for that saved host. Even then, the adapter restricts negotiation to modern Curve25519/ECDH/DH-SHA2, Ed25519/ECDSA/RSA-SHA2 host keys, AEAD/CTR ciphers, and SHA-2 MACs; it does not enable SHA-1 KEX, DSA, or CBC ciphers.

The presence of an upstream algorithm or protocol capability is not evidence that this app negotiated or verified it. No engine may silently downgrade a security requirement.

## Verification status

This branch has not had an Android Gradle build, lint, unit test execution, emulator test, or real SSH server/YubiKey test. Regression-test source now covers host identity normalization, but those tests have not been executed. CircleCI remains configured for main-only Android builds and APK production; the Android GitHub Actions workflow remains manual-dispatch only. The separate CodeQL workflow is the limited automatic GitHub Actions exception: it runs on pushes to `main`, pull requests targeting `main`, and weekly, for security analysis rather than APK production. These adapters are experimental until build, CI, and device acceptance evidence is recorded.

Required release checks:

1. Run Android lint, unit tests, and debug APK build on the exact PR head.
2. Verify password and each supported software-key type independently on all three engines.
3. Verify unknown, imported-unverified, changed, and explicitly replaced host keys on all three engines.
4. Verify authentication failure never tries another identity or engine.
5. Verify cancellation, timeout, remote close, disconnect, app background, and network loss.
6. Verify cbssh and SSHJ FIDO2 USB and NFC with real YubiKeys, including touch, PIN, UV, incorrect PIN, cancellation, tag/device removal, and OpenSSH server acceptance.
7. Confirm SSHJ's negotiated KEX and FIDO signer behavior; do not claim either from upstream documentation alone.
8. Verify the persisted per-host classical-KEX opt-in and prove that JSch cannot connect with the secure default.
9. Verify termlib native ABI packaging and terminal behavior on supported Android devices, including interactive full-screen programs and resize.

## Upstream sources

- [cbssh](https://github.com/connectbot/cbssh)
- [SSHJ](https://github.com/hierynomus/sshj)
- [mwiede/JSch](https://github.com/mwiede/jsch)

## Port-forwarding integration

Port forwarding is exposed through the same authenticated `SshInteractiveSession` that owns the terminal. Local and dynamic rules create loopback listeners on Android and open direct-tcpip channels through the selected engine. Remote rules request server-side forwarding and bridge accepted channels to a phone-side destination.

The adapters implement these operations for cbssh, SSHJ, and mwiede/JSch. Each session tracks its forwarding handles and closes them before disconnecting. Failed/cancelled stream directions close the peer transport to unblock blocking reads; normal EOF retains half-close behavior.

The dynamic listener implements SOCKS5 no-auth CONNECT for IPv4, IPv6, and DNS-name destinations. It does not advertise or implement BIND, UDP ASSOCIATE, or username/password negotiation. Local listeners must bind to loopback. Remote listeners bind to localhost by default; public server-side binding requires explicit acknowledgement.

**Automated forwarding integration test:** run `gradle :app:testDebugUnitTest --tests "com.surnameservers.ssh.ssh.PortForwardingEngineIntegrationTest"`. It starts an embedded Apache MINA SSHD server and a loopback echo service, then exercises real traffic through local TCP, remote TCP, and SOCKS5 CONNECT for cbssh, SSHJ, and mwiede/JSch. It also covers concurrent local clients, SOCKS5 domain-form CONNECT, explicit host-key rejection, server-side denial of direct-tcpip and remote-listen requests while checking terminal traffic still works, TCP half-close, and individual Stop closing accepted local, dynamic, and remote client sockets. Explicit session close and unexpected SSH-server disconnect tests currently assert that each handle becomes inactive; they do not independently prove listener-port release after a dead transport. Apache MINA SSHD is a test-only dependency and is not packaged in the Android application. The tests have been added but have not been executed in this environment.

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:fd605717d841480d45501b6f64169a82e56b14256263caf888f716c0c5505433 -->

**ChaCha20-Poly1305 forwarding smoke test:** Use a disposable OpenSSH server listening only on `127.0.0.1`, with `Ciphers chacha20-poly1305@openssh.com` as its only cipher, `AllowTcpForwarding local`, and password authentication enabled for the test account `integration` (password `integration-test-password`). Set `SSH_TEST_CHACHA20_PORT` to its port and `SSH_TEST_CHACHA20_HOST_KEY` to the SHA256 fingerprint of its host public key (from `ssh-keygen -lf`). Run `gradle :app:testDebugUnitTest --tests 'com.surnameservers.ssh.ssh.PortForwardingEngineIntegrationTest.carriesLocalForwardOverChaCha20WithOpenSsh*'`. The test checks a local forwarding round trip for cbssh and JSch, with no AES fallback when the peer is configured as above. SSHJ can omit ChaCha20-Poly1305 on a clean JVM because the app disables its automatic Bouncy Castle registration. Without the port, these cases are skipped and the embedded AES-GCM suite still runs.

**Required interoperability acceptance:** test each engine against a real OpenSSH server for local, remote, and SOCKS5 forwarding; concurrent clients; half-close; refused direct-tcpip channels; server-side forwarding-policy denial; server/session disconnect; listener stop during accept; and malformed SOCKS5 requests. Also verify that all listeners and accepted sockets close on terminal disconnect. Android Gradle build, tests, lint, and device acceptance have not yet been verified for this branch.

<!-- /coderabbit-ai-generated:v1 -->

### Port-forwarding review follow-up (2026-12-29)

The embedded forwarding-denial test now keeps a single terminal-output collector alive across both denial checks, uses a reachable loopback echo destination so a closed destination port cannot masquerade as a server policy denial, and verifies a terminal round-trip on the same SSH session after each refusal. The individual-Stop test now requires accepted local, SOCKS5, and remote client sockets to be at EOF when Stop returns. JSch's cleanup latch is signalled only after the underlying destination socket is closed. The forwarding UI also serializes conflicting rule actions and prevents stale refreshes or refresh failures from making a deleted rule startable again.

These are source-level corrections only. The Android Gradle test task, lint, APK build, live OpenSSH matrix, and device acceptance have not been run for the current PR head.

package com.surnameservers.ssh.security

import android.app.Activity
import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.yubico.yubikit.android.YubiKitManager
import com.yubico.yubikit.android.transport.nfc.NfcConfiguration
import com.yubico.yubikit.android.transport.nfc.NfcNotAvailable
import com.yubico.yubikit.android.transport.nfc.NfcYubiKeyDevice
import com.yubico.yubikit.android.transport.usb.UsbConfiguration
import com.yubico.yubikit.android.transport.usb.UsbYubiKeyDevice
import com.yubico.yubikit.core.YubiKeyDevice
import com.yubico.yubikit.core.application.CommandState
import com.yubico.yubikit.core.fido.FidoConnection
import com.yubico.yubikit.core.smartcard.SmartCardConnection
import com.yubico.yubikit.core.util.Callback
import com.yubico.yubikit.fido.ctap.ClientPin
import com.yubico.yubikit.fido.ctap.Ctap2Session
import com.yubico.yubikit.fido.ctap.PinUvAuthProtocol
import com.yubico.yubikit.fido.ctap.PinUvAuthProtocolV1
import com.yubico.yubikit.fido.ctap.PinUvAuthProtocolV2
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class YubiKeyTransport(val displayName: String) {
    USB("USB"),
    NFC("NFC"),
}

/**
 * Foreground-only YubiKey discovery and CTAP2 operations.
 *
 * USB and NFC discovery start only after an explicit user action and stop when the operation
 * ends or the app backgrounds.
 */
class YubiKeyFido2Controller(context: Context) {
    private val manager = YubiKitManager(context.applicationContext)
    private val usbDevice = MutableStateFlow<UsbYubiKeyDevice?>(null)
    private val operationMutex = Mutex()
    private val executor = Executors.newSingleThreadExecutor()
    @Volatile private var usbDiscoveryStarted = false
    @Volatile private var activeCommandState: CommandState? = null
    @Volatile private var activeJob: Job? = null

    @Synchronized
    private fun startUsbDiscovery() {
        if (usbDiscoveryStarted) return
        usbDevice.value = null
        usbDiscoveryStarted = true
        try {
            manager.startUsbDiscovery(UsbConfiguration().handlePermissions(true), Callback { device ->
                if (usbDiscoveryStarted) {
                    device.setOnClosed {
                        usbDevice.compareAndSet(device, null)
                    }
                    usbDevice.value = device
                }
            })
        } catch (failure: Throwable) {
            usbDiscoveryStarted = false
            runCatching { manager.stopUsbDiscovery() }
            throw failure
        }
    }

    @Synchronized
    fun stopUsbDiscovery() {
        cancelActiveOperation()
        stopUsbDiscoveryInternal()
    }

    @Synchronized
    private fun stopUsbDiscoveryInternal() {
        if (usbDiscoveryStarted) {
            runCatching { manager.stopUsbDiscovery() }
            usbDiscoveryStarted = false
        }
        usbDevice.value = null
    }

    fun cancelActiveOperation() {
        activeCommandState?.cancel()
        activeJob?.cancel(CancellationException("YubiKey operation cancelled because the app left the foreground."))
    }

    fun close() {
        stopUsbDiscovery()
        executor.shutdownNow()
    }

    /**
     * Enrolls an OpenSSH FIDO2 credential. [onCredentialCreated] runs synchronously on the CTAP
     * worker thread and must persist the live credential reference before returning. The handle
     * is zeroed after that callback; the returned value is suitable for public-key display only.
     */
    suspend fun enroll(
        activity: Activity,
        transport: YubiKeyTransport,
        label: String,
        requireUserVerification: Boolean,
        pin: CharArray?,
        onCredentialCreated: (Fido2CredentialReference) -> Unit,
    ): Fido2CredentialReference {
        val safeLabel = label.filterNot { Character.isISOControl(it) }.trim().take(64)
        require(safeLabel.isNotBlank()) { "Enter a valid YubiKey credential label." }
        return withSession(activity, transport) { session, state ->
        val info = session.getInfo()
        val algorithmId = selectAlgorithm(info)
        val challenge = ByteArray(32).also(SecureRandom()::nextBytes)
        val clientDataHash = sha256(challenge)
        val userId = ByteArray(32).also(SecureRandom()::nextBytes)
        val pinCopy = pin?.clone()
        var pinAuth: PinAuth? = null
        try {
            if (requireUserVerification && "credProtect" !in info.getExtensions()) {
                throw IllegalStateException(
                    "This YubiKey does not support the credProtect policy needed for PIN-required SSH keys.",
                )
            }
            if (requireUserVerification) {
                pinAuth = createPinAuth(session, info, pinCopy, ClientPin.PIN_PERMISSION_MC, clientDataHash)
            }
            val options = buildMap<String, Any> {
                put("rk", false)
                if (requireUserVerification) put("uv", true)
            }
            val extensions = if (requireUserVerification) {
                mapOf("credProtect" to 3, "enforceCredentialProtectionPolicy" to true)
            } else {
                null
            }
            val credential = session.makeCredential(
                clientDataHash,
                mapOf("id" to Fido2CredentialReference.OPENSSH_APPLICATION, "name" to "SSH"),
                mapOf("id" to userId, "name" to "ssh", "displayName" to safeLabel),
                listOf(mapOf("type" to "public-key", "alg" to algorithmId)),
                null,
                extensions,
                options,
                pinAuth?.parameter,
                pinAuth?.protocolVersion,
                null,
                state,
            )
            val authenticatorData = credential.getAuthenticatorData()
            val parsed = try {
                OpenSshSecurityKeyCodec.parseAttestedCredentialData(
                    authenticatorData,
                    requireUserVerification,
                ).also { created ->
                    require(created.algorithmId == algorithmId) {
                        "YubiKey created a credential using an unexpected algorithm."
                    }
                }
            } catch (failure: Exception) {
                throw YubiKeyCredentialCreatedException(
                    "A FIDO2 credential was created on the YubiKey, but the app could not validate it. " +
                        "Remove the orphaned credential with a YubiKey manager before retrying.",
                    failure,
                )
            } finally {
                authenticatorData.fill(0)
            }
            val storedReference = parsed.copy(requiresUserVerification = requireUserVerification)
            try {
                onCredentialCreated(storedReference)
            } catch (failure: Exception) {
                storedReference.clearCredentialHandle()
                throw YubiKeyCredentialCreatedException(
                    "A FIDO2 credential was created on the YubiKey, but its encrypted vault reference could not be saved. " +
                        "Remove the orphaned credential with a YubiKey manager before retrying.",
                    failure,
                )
            }
            storedReference.clearCredentialHandle()
            storedReference
        } finally {
            challenge.fill(0)
            clientDataHash.fill(0)
            userId.fill(0)
            pinCopy?.fill('\u0000')
            pinAuth?.clear()
        }
        }
    }

    suspend fun sign(
        activity: Activity,
        transport: YubiKeyTransport,
        request: OpenSshSecurityKeyRequest,
    ): OpenSshSecurityKeySignature {
        require(request.credential.application == Fido2CredentialReference.OPENSSH_APPLICATION) {
            "Only OpenSSH FIDO2 credentials can be used for SSH signing."
        }
        require(request.credential.credentialId.size in 1..512) {
            "The selected FIDO2 credential handle is malformed."
        }
        OpenSshSecurityKeyCodec.validatePublicKeyBlob(
            request.credential.publicKeyBlob,
            request.credential.algorithmId,
        )
        val requireUv = request.requireUserVerification || request.credential.requiresUserVerification
        return withSession(activity, transport) { session, state ->
            val clientDataHash = sha256(request.dataToSign)
            val pinCopy = request.pin?.clone()
            val pinAuth = try {
                if (requireUv) {
                    createPinAuth(
                        session,
                        session.getInfo(),
                        pinCopy,
                        ClientPin.PIN_PERMISSION_GA,
                        clientDataHash,
                    )
                } else {
                    null
                }
            } catch (failure: Throwable) {
                pinCopy?.fill('\u0000')
                clientDataHash.fill(0)
                throw failure
            }

            try {
                val allowList = listOf(
                    mapOf("type" to "public-key", "id" to request.credential.credentialId),
                )
                val options = if (requireUv) {
                    mapOf("up" to true, "uv" to true)
                } else {
                    mapOf("up" to true)
                }
                val assertions = session.getAssertions(
                    request.credential.application,
                    clientDataHash,
                    allowList,
                    null,
                    options,
                    pinAuth?.parameter,
                    pinAuth?.protocolVersion,
                    state,
                )
                require(assertions.size == 1) { "YubiKey returned an unexpected number of SSH assertions." }
                val assertion = assertions.single()
                val returnedCredentialId = assertion.getCredential()?.get("id") as? ByteArray
                if (returnedCredentialId != null) {
                    require(returnedCredentialId.contentEquals(request.credential.credentialId)) {
                        "YubiKey returned a different credential than the selected identity."
                    }
                }
                OpenSshSecurityKeyCodec.signature(
                    request.credential.algorithmId,
                    assertion.getAuthenticatorData(),
                    assertion.getSignature(),
                    request.credential.application,
                    requireUv,
                )
            } finally {
                clientDataHash.fill(0)
                pinCopy?.fill('\u0000')
                pinAuth?.clear()
            }
        }
    }

    private suspend fun <T> withSession(
        activity: Activity,
        transport: YubiKeyTransport,
        operation: (Ctap2Session, CommandState) -> T,
    ): T = operationMutex.withLock {
        val isForeground = withContext(Dispatchers.Main.immediate) {
            (activity as? LifecycleOwner)?.lifecycle?.currentState == Lifecycle.State.RESUMED &&
                !activity.isFinishing && !activity.isDestroyed
        }
        require(isForeground) { "The app must be in the foreground to use a YubiKey." }
        val callerJob = currentCoroutineContext()[Job]
        activeJob = callerJob
        var nfcDiscoveryStarted = false
        var usbDiscoveryStartedForOperation = false
        try {
            val device: YubiKeyDevice = try {
                when (transport) {
                    YubiKeyTransport.USB -> {
                        withContext(Dispatchers.Main.immediate) { startUsbDiscovery() }
                        usbDiscoveryStartedForOperation = true
                        withTimeout(45_000) {
                            usbDevice.filterNotNull().first()
                        }
                    }
                    YubiKeyTransport.NFC -> {
                        nfcDiscoveryStarted = true
                        withContext(Dispatchers.Main.immediate) {
                            awaitNfcDevice(activity)
                        }
                    }
                }
            } catch (failure: NfcNotAvailable) {
                throw IllegalStateException("NFC is unavailable or disabled on this phone.", failure)
            } catch (timeout: TimeoutCancellationException) {
                throw IllegalStateException(
                    "No YubiKey was detected over $transport. Connect or tap the key and retry.",
                    timeout,
                )
            }
            try {
                withTimeout(120_000) {
                    runOnCtapThread { state ->
                        activeCommandState = state
                        val session = when {
                            device.supportsConnection(FidoConnection::class.java) ->
                                Ctap2Session(device.openConnection(FidoConnection::class.java))
                            device.supportsConnection(SmartCardConnection::class.java) ->
                                Ctap2Session(device.openConnection(SmartCardConnection::class.java))
                            else -> throw IllegalStateException(
                                "The connected YubiKey does not expose a FIDO2 CTAP connection over $transport.",
                            )
                        }
                        try {
                            operation(session, state)
                        } finally {
                            runCatching { session.close() }
                            if (activeCommandState === state) activeCommandState = null
                        }
                    }
                }
            } catch (timeout: TimeoutCancellationException) {
                throw IllegalStateException(
                    "YubiKey operation timed out. Touch the key and retry.",
                    timeout,
                )
            }
        } finally {
            withContext(NonCancellable + Dispatchers.Main.immediate) {
                if (nfcDiscoveryStarted) {
                    runCatching { manager.stopNfcDiscovery(activity) }
                }
                if (usbDiscoveryStartedForOperation) {
                    runCatching { stopUsbDiscoveryInternal() }
                }
            }
            activeJob = null
        }
    }

    private suspend fun awaitNfcDevice(activity: Activity): NfcYubiKeyDevice =
        withTimeout(45_000) {
            suspendCancellableCoroutine { continuation ->
                try {
                    manager.startNfcDiscovery(
                        NfcConfiguration(),
                        activity,
                        Callback { device ->
                            if (continuation.isActive) continuation.resume(device)
                        },
                    )
                } catch (failure: NfcNotAvailable) {
                    if (continuation.isActive) continuation.resumeWithException(failure)
                } catch (failure: Throwable) {
                    if (continuation.isActive) continuation.resumeWithException(failure)
                }
            }
        }

    private suspend fun <T> runOnCtapThread(operation: (CommandState) -> T): T =
        suspendCancellableCoroutine { continuation ->
            val state = CommandState()
            activeCommandState = state
            continuation.invokeOnCancellation { state.cancel() }
            try {
                executor.execute {
                    try {
                        if (continuation.isActive) {
                            val result = operation(state)
                            if (continuation.isActive) continuation.resume(result)
                        }
                    } catch (failure: Throwable) {
                        if (continuation.isActive) continuation.resumeWithException(failure)
                    } finally {
                        if (activeCommandState === state) activeCommandState = null
                    }
                }
            } catch (failure: Throwable) {
                activeCommandState = null
                continuation.resumeWithException(failure)
            }
        }

    private fun selectAlgorithm(info: Ctap2Session.InfoData): Int {
        val advertised = info.getAlgorithms()
            .filter { it.getType() == "public-key" }
            .map { it.getAlg() }
            .toSet()
        val candidates = if (advertised.isEmpty()) setOf(-7) else advertised
        return when {
            -7 in candidates -> -7
            -8 in candidates -> -8
            else -> throw IllegalStateException("This YubiKey does not advertise an OpenSSH-compatible FIDO2 algorithm.")
        }
    }

    private fun createPinAuth(
        session: Ctap2Session,
        info: Ctap2Session.InfoData,
        pin: CharArray?,
        permission: Int,
        clientDataHash: ByteArray,
    ): PinAuth {
        requireNotNull(pin) { "Enter the YubiKey's FIDO2 PIN to use this PIN-protected SSH key." }
        require(ClientPin.isSupported(info)) { "This YubiKey does not support FIDO2 PIN verification." }
        require(!info.getForcePinChange()) {
            "This YubiKey requires its existing FIDO2 PIN to be changed in a YubiKey manager before it can be used."
        }

        val protocolVersion = info.getPinUvAuthProtocols().firstOrNull { it == 2 || it == 1 }
            ?: throw IllegalStateException("This YubiKey does not expose a supported PIN/UV protocol.")
        val protocol: PinUvAuthProtocol = if (protocolVersion == 2) {
            PinUvAuthProtocolV2()
        } else {
            PinUvAuthProtocolV1()
        }
        val clientPin = ClientPin(session, protocol)
        val clientPinEnabled = info.getOptions()["clientPin"] == true
        require(clientPinEnabled) {
            "No FIDO2 PIN is configured on this YubiKey. Set one in a YubiKey manager before enrolling a PIN-protected SSH key."
        }
        val token = clientPin.getPinToken(pin, permission, Fido2CredentialReference.OPENSSH_APPLICATION)
        return try {
            val fullParameter = protocol.authenticate(token, clientDataHash)
            try {
                require(fullParameter.size >= 16) { "YubiKey returned an invalid PIN authentication parameter." }
                PinAuth(fullParameter.copyOf(16), protocol.getVersion())
            } finally {
                fullParameter.fill(0)
            }
        } finally {
            token.fill(0)
        }
    }

    private fun sha256(value: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(value)

    private data class PinAuth(val parameter: ByteArray, val protocolVersion: Int) {
        fun clear() = parameter.fill(0)
    }
}


class YubiKeyCredentialCreatedException(message: String, cause: Throwable) :
    IllegalStateException(message, cause)

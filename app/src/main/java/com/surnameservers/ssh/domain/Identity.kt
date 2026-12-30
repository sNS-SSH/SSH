package com.surnameservers.ssh.domain

/**
 * References only: secret/private-key bytes never belong in UI-facing identity models.
 * A single credential property makes sequential fallback impossible by construction.
 */
sealed interface CredentialReference {
    val credentialId: String
}

data class SoftwareKeyReference(override val credentialId: String) : CredentialReference
data class AndroidKeystoreKeyReference(override val credentialId: String) : CredentialReference
data class Fido2SecurityKeyReference(override val credentialId: String) : CredentialReference
data class YubiKeyPivReference(override val credentialId: String) : CredentialReference
data class PasswordCredentialReference(override val credentialId: String) : CredentialReference

data class SshIdentity(
    val id: String,
    val displayName: String,
    val credential: CredentialReference,
)

data class ConnectionAuthentication(
    val identityId: String,
)

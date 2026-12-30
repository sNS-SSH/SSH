package com.surnameservers.ssh.domain

data class SavedHost(
    val id: String,
    val profileId: String,
    val name: String,
    val address: String,
    val username: String,
    val port: Int,
    val environment: HostEnvironment,
    val identityId: String?,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    val engineId: String = "CBSSH",
    val allowClassicalKex: Boolean = false,
)

enum class HostEnvironment { PERSONAL, PRODUCTION, DEVELOPMENT, TESTING, STAGING }

data class HostGroup(
    val id: String,
    val profileId: String,
    val name: String,
    val parentGroupId: String?,
)

data class HostGroupMembership(
    val profileId: String,
    val groupId: String,
    val hostId: String,
)

sealed interface HostValidationResult {
    data object Valid : HostValidationResult
    data class Invalid(val field: Field, val reason: String) : HostValidationResult
    enum class Field { NAME, ADDRESS, USERNAME, PORT }
}

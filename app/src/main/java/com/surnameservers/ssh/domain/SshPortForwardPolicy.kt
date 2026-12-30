package com.surnameservers.ssh.domain

import com.surnameservers.ssh.ssh.SshPortForwardSpec
import com.surnameservers.ssh.ssh.SshPortForwardType

object SshPortForwardPolicy {
    private val localBindAddresses = setOf("127.0.0.1", "localhost", "::1")
    private val remoteBindAddresses = localBindAddresses + "0.0.0.0"

    fun validate(rule: SshPortForwardSpec) {
        require(rule.hostId.isNotBlank()) { "Choose a saved SSH host." }
        require(rule.name.trim().isNotEmpty() && rule.name.trim().length <= 60 && rule.name.none(Char::isISOControl)) {
            "Forward name must contain 1–60 printable characters."
        }
        require(rule.bindHost.isNotBlank() && rule.bindHost.length <= 253 && rule.bindHost.none(Char::isISOControl)) {
            "Enter a valid listening address."
        }
        require(rule.bindPort in 1..65535) { "Listening port must be between 1 and 65535." }
        when (rule.type) {
            SshPortForwardType.LOCAL -> {
                require(rule.bindHost in localBindAddresses) {
                    "Local forwards are restricted to this device's loopback interface."
                }
                validateTarget(rule)
                require(!rule.remoteExposureAcknowledged) { "Remote exposure acknowledgement applies only to remote forwards." }
            }
            SshPortForwardType.DYNAMIC -> {
                require(rule.bindHost in localBindAddresses) {
                    "SOCKS5 listeners are restricted to this device's loopback interface."
                }
                require(rule.targetHost == null && rule.targetPort == null) {
                    "Dynamic SOCKS5 forwards choose a destination per connection."
                }
                require(!rule.remoteExposureAcknowledged) { "Remote exposure acknowledgement applies only to remote forwards." }
            }
            SshPortForwardType.REMOTE -> {
                require(rule.bindHost in remoteBindAddresses) {
                    "Remote bind address must be localhost, 127.0.0.1, ::1, or 0.0.0.0."
                }
                if (rule.bindHost == "0.0.0.0") {
                    require(rule.remoteExposureAcknowledged) {
                        "Confirm that exposing this remote listener to other network devices is intentional."
                    }
                } else {
                    require(!rule.remoteExposureAcknowledged) {
                        "Remote exposure acknowledgement is only valid for a 0.0.0.0 listener."
                    }
                }
                validateTarget(rule)
            }
        }
    }

    private fun validateTarget(rule: SshPortForwardSpec) {
        val targetHost = rule.targetHost
        require(!targetHost.isNullOrBlank() && ConnectionValidator.isValidAddress(targetHost)) {
            "Enter a valid DNS hostname, IPv4 address, or IPv6 literal."
        }
        val targetPort = rule.targetPort
        require(targetPort != null && targetPort in 1..65535) {
            "Destination port must be between 1 and 65535."
        }
    }
}

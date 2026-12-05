package com.luminus.dsuloader.install

import java.net.Inet6Address
import java.net.InetAddress

object WirelessAdbPairing {
    enum class ValidationError {
        INVALID_IP_ADDRESS,
        INVALID_PORT,
        INVALID_PAIRING_CODE,
    }

    fun validate(address: String, port: String, pairingCode: String): ValidationError? {
        if (!isIpAddress(address.trim())) return ValidationError.INVALID_IP_ADDRESS
        val portNumber = port.toIntOrNull()
        if (portNumber == null || portNumber !in 1..65535) return ValidationError.INVALID_PORT
        if (!pairingCode.matches(Regex("[0-9]{6}"))) {
            return ValidationError.INVALID_PAIRING_CODE
        }
        return null
    }

    fun buildCommand(address: String, port: String, pairingCode: String): String {
        require(validate(address, port, pairingCode) == null)
        val host = address.trim()
        val endpoint = if (host.contains(':')) "[$host]:$port" else "$host:$port"
        return "adb pair ${shellQuote(endpoint)} ${shellQuote(pairingCode)}"
    }

    private fun isIpAddress(address: String): Boolean {
        if (address.isEmpty()) return false
        if (address.contains(':')) {
            if (!address.matches(Regex("[0-9A-Fa-f:]+"))) return false
            return runCatching { InetAddress.getByName(address) is Inet6Address }.getOrDefault(false)
        }
        val octets = address.split('.')
        return octets.size == 4 && octets.all { octet ->
            octet.isNotEmpty() &&
                octet.all(Char::isDigit) &&
                octet.toIntOrNull()?.let { it in 0..255 } == true
        }
    }

    private fun shellQuote(value: String): String =
        "'" + value.replace("'", "'\\''") + "'"
}

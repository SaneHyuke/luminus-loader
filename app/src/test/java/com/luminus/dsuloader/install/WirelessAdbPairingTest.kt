package com.luminus.dsuloader.install

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WirelessAdbPairingTest {
    @Test
    fun buildsPairCommandForIpv4AndIpv6Endpoints() {
        assertEquals(
            "adb pair '192.168.1.25:37123' '012345'",
            WirelessAdbPairing.buildCommand("192.168.1.25", "37123", "012345"),
        )
        assertEquals(
            "adb pair '[2001:db8::1]:37123' '123456'",
            WirelessAdbPairing.buildCommand("2001:db8::1", "37123", "123456"),
        )
    }

    @Test
    fun validatesAddressPortAndSixDigitCode() {
        assertNull(WirelessAdbPairing.validate("192.168.1.25", "1", "012345"))
        assertEquals(
            WirelessAdbPairing.ValidationError.INVALID_IP_ADDRESS,
            WirelessAdbPairing.validate("adb.example", "37123", "123456"),
        )
        assertEquals(
            WirelessAdbPairing.ValidationError.INVALID_PORT,
            WirelessAdbPairing.validate("192.168.1.25", "65536", "123456"),
        )
        assertEquals(
            WirelessAdbPairing.ValidationError.INVALID_PAIRING_CODE,
            WirelessAdbPairing.validate("192.168.1.25", "37123", "12345x"),
        )
    }

    @Test
    fun rejectsShellSyntaxInAddress() {
        assertTrue(
            WirelessAdbPairing.validate("192.168.1.25;id", "37123", "123456") != null,
        )
    }
}

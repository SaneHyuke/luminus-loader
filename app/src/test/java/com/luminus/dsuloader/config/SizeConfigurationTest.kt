package com.luminus.dsuloader.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SizeConfigurationTest {
    @Test
    fun convertsGigabytesToBytesAndBack() {
        assertEquals(SizeConfiguration.BYTES_PER_GB, SizeConfiguration.bytesFromGb("1"))
        assertEquals(SizeConfiguration.BYTES_PER_GB, SizeConfiguration.bytesFromGb("1,0"))
        assertEquals("1", SizeConfiguration.gbFromBytes(SizeConfiguration.BYTES_PER_GB))
    }

    @Test
    fun roundsFractionalBytesUpAndRejectsInvalidSizes() {
        assertEquals(1L, SizeConfiguration.bytesFromGb("0.0000000001"))
        assertEquals(null, SizeConfiguration.bytesFromGb("0"))
        assertEquals(null, SizeConfiguration.bytesFromGb("1.2.3"))
    }

    @Test
    fun recommendsTwelvePercentAboveTheImageMinimum() {
        assertEquals(100L, SizeConfiguration.minimumSystemSize(100L))
        assertEquals(112L, SizeConfiguration.recommendedSystemSize(100L))
    }

    @Test
    fun calculatesUserdataPresetsInBytes() {
        assertEquals(2L * SizeConfiguration.BYTES_PER_GB, SizeConfiguration.bytesFromGb("2"))
        assertEquals(4L * SizeConfiguration.BYTES_PER_GB, SizeConfiguration.bytesFromGb("4"))
        assertEquals(8L * SizeConfiguration.BYTES_PER_GB, SizeConfiguration.bytesFromGb("8"))
        assertEquals(16L * SizeConfiguration.BYTES_PER_GB, SizeConfiguration.bytesFromGb("16"))
    }

    @Test
    fun validatesImageMinimumAndAvailableSpace() {
        val tooSmall = SizeConfiguration.validate(99L, 10L, 100L, 1_000L)
        assertEquals(
            SizeConfiguration.Problem.SYSTEM_TOO_SMALL,
            (tooSmall as SizeConfiguration.Validation.Invalid).problem,
        )

        val noSpace = SizeConfiguration.validate(100L, 10L, 100L, 109L)
        assertEquals(
            SizeConfiguration.Problem.NOT_ENOUGH_SPACE,
            (noSpace as SizeConfiguration.Validation.Invalid).problem,
        )

        val valid = SizeConfiguration.validate(100L, 10L, 100L, 110L)
        assertTrue(valid is SizeConfiguration.Validation.Valid)
        assertEquals(110L, (valid as SizeConfiguration.Validation.Valid).requiredBytes)
    }
}

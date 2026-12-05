package com.luminus.dsuloader.config

import java.math.BigDecimal
import java.math.RoundingMode

object SizeConfiguration {
    const val BYTES_PER_GB = 1_073_741_824L
    const val RECOMMENDED_MARGIN_PERCENT = 12

    fun bytesFromGb(value: String): Long? {
        val normalized = value.trim().replace(',', '.')
        if (normalized.count { it == '.' } > 1) return null
        val gb = runCatching { normalized.toBigDecimal() }.getOrNull() ?: return null
        if (gb <= BigDecimal.ZERO) return null
        return runCatching {
            gb.multiply(BigDecimal(BYTES_PER_GB))
                .setScale(0, RoundingMode.CEILING)
                .longValueExact()
        }.getOrNull()
    }

    fun gbFromBytes(bytes: Long): String {
        if (bytes <= 0L) return "0"
        return BigDecimal(bytes)
            .divide(BigDecimal(BYTES_PER_GB), 2, RoundingMode.CEILING)
            .stripTrailingZeros()
            .toPlainString()
    }

    fun minimumSystemSize(imageSizeBytes: Long): Long? =
        imageSizeBytes.takeIf { it > 0L }

    fun recommendedSystemSize(imageSizeBytes: Long): Long? {
        if (imageSizeBytes <= 0L) return null
        return runCatching {
            BigDecimal(imageSizeBytes)
                .multiply(BigDecimal(100 + RECOMMENDED_MARGIN_PERCENT))
                .divide(BigDecimal(100), 0, RoundingMode.CEILING)
                .longValueExact()
        }.getOrNull()
    }

    fun validate(
        systemSizeBytes: Long?,
        userdataSizeBytes: Long?,
        minimumSystemSizeBytes: Long?,
        availableBytes: Long,
    ): Validation {
        if (systemSizeBytes == null || userdataSizeBytes == null) {
            return Validation.Invalid(Problem.INVALID_SIZE)
        }
        if (minimumSystemSizeBytes == null || minimumSystemSizeBytes <= 0L) {
            return Validation.Invalid(Problem.IMAGE_SIZE_UNKNOWN)
        }
        if (systemSizeBytes < minimumSystemSizeBytes) {
            return Validation.Invalid(Problem.SYSTEM_TOO_SMALL)
        }
        if (userdataSizeBytes <= 0L) {
            return Validation.Invalid(Problem.INVALID_SIZE)
        }
        val requiredBytes = runCatching { Math.addExact(systemSizeBytes, userdataSizeBytes) }.getOrNull()
            ?: return Validation.Invalid(Problem.INVALID_SIZE)
        if (requiredBytes > availableBytes) {
            return Validation.Invalid(Problem.NOT_ENOUGH_SPACE)
        }
        return Validation.Valid(requiredBytes)
    }

    sealed interface Validation {
        data class Valid(val requiredBytes: Long) : Validation
        data class Invalid(val problem: Problem) : Validation
    }

    enum class Problem {
        INVALID_SIZE,
        IMAGE_SIZE_UNKNOWN,
        SYSTEM_TOO_SMALL,
        NOT_ENOUGH_SPACE,
    }
}

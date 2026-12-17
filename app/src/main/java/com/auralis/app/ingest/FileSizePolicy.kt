package com.auralis.app.ingest

import com.auralis.app.model.formatByteSize

/**
 * Enforces generous document upload limits (default 500 MB, configurable up to 1 GB)
 * while safeguarding device storage and memory.
 */
object FileSizePolicy {
    const val MIN_CONFIGURABLE_LIMIT_MB = 100
    const val DEFAULT_MAX_FILE_SIZE_MB = 500
    const val MAX_CONFIGURABLE_LIMIT_MB = 1024 // 1 GB
    const val LARGE_FILE_STREAMING_THRESHOLD_BYTES = 50L * 1024L * 1024L // 50 MB
    private const val MINIMUM_STORAGE_HEADROOM_BYTES = 64L * 1024L * 1024L // 64 MB free buffer

    sealed interface ValidationResult {
        data class Accepted(
            val fileSizeBytes: Long,
            val useLowMemoryStreaming: Boolean
        ) : ValidationResult

        data class Rejected(val reason: String) : ValidationResult
    }

    fun validate(
        fileSizeBytes: Long,
        configuredMaxMb: Int = DEFAULT_MAX_FILE_SIZE_MB,
        availableStorageBytes: Long? = null
    ): ValidationResult {
        if (fileSizeBytes <= 0L) {
            return ValidationResult.Rejected("This file appears to be empty or unreadable.")
        }

        val clampedLimitMb = configuredMaxMb.coerceIn(
            MIN_CONFIGURABLE_LIMIT_MB,
            MAX_CONFIGURABLE_LIMIT_MB
        )
        val maxAllowedBytes = clampedLimitMb.toLong() * 1024L * 1024L

        if (fileSizeBytes > maxAllowedBytes) {
            return ValidationResult.Rejected(
                "File is ${formatByteSize(fileSizeBytes)}, which exceeds your current " +
                    "${clampedLimitMb} MB upload limit. You can raise this up to " +
                    "${MAX_CONFIGURABLE_LIMIT_MB} MB (1 GB) in Settings > Storage."
            )
        }

        if (availableStorageBytes != null) {
            val requiredBytes = MINIMUM_STORAGE_HEADROOM_BYTES + (fileSizeBytes / 10L)
            if (availableStorageBytes < requiredBytes) {
                return ValidationResult.Rejected(
                    "Not enough free device storage to index and cache audio for this book " +
                        "(${formatByteSize(availableStorageBytes)} available, need at least " +
                        "${formatByteSize(requiredBytes)})."
                )
            }
        }

        return ValidationResult.Accepted(
            fileSizeBytes = fileSizeBytes,
            useLowMemoryStreaming = fileSizeBytes >= LARGE_FILE_STREAMING_THRESHOLD_BYTES
        )
    }
}

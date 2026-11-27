package com.polaraicoach.domain.source

import com.polaraicoach.domain.model.DataType
import java.time.Instant

/**
 * Abstraction for any wearable / cloud data provider (Polar AccessLink today; Garmin, Health Connect,
 * Oura etc. later). Implementations fetch remote data and write it into local storage.
 */
interface HealthDataSource {
    val id: String
    val displayName: String
    val supportedTypes: Set<DataType>

    suspend fun isConnected(): Boolean

    /** Fetches data and persists it. Must never fabricate values. */
    suspend fun sync(trigger: SyncTrigger): SyncResult

    /** Revokes the authorization at the provider and removes stored credentials. */
    suspend fun disconnect(): Result<Unit>
}

enum class SyncTrigger { MANUAL, PERIODIC, INITIAL }

data class SyncResult(
    val sourceId: String,
    val startedAt: Instant,
    val finishedAt: Instant,
    val perType: Map<DataType, TypeSyncOutcome>,
) {
    val success: Boolean get() = perType.values.none { it is TypeSyncOutcome.Failed && it.fatal }
}

sealed interface TypeSyncOutcome {
    data class Stored(val count: Int) : TypeSyncOutcome
    data object NoData : TypeSyncOutcome
    data class Failed(val message: String, val httpCode: Int?, val fatal: Boolean = false) : TypeSyncOutcome
    data object Skipped : TypeSyncOutcome
}

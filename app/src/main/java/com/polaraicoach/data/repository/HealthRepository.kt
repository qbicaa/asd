package com.polaraicoach.data.repository

import com.polaraicoach.data.local.AppDatabase
import com.polaraicoach.data.local.HealthDao
import com.polaraicoach.data.local.SyncLogEntity
import com.polaraicoach.data.local.toDomain
import com.polaraicoach.domain.model.AvailabilityStatus
import com.polaraicoach.domain.model.DataAvailability
import com.polaraicoach.domain.model.DataType
import com.polaraicoach.domain.model.HealthSnapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Instant
import java.time.LocalDate

/** Read side of local storage: exposes an always-up-to-date [HealthSnapshot] covering the analysis window. */
class HealthRepository(private val dao: HealthDao, private val db: AppDatabase) {

    @OptIn(ExperimentalCoroutinesApi::class)
    fun snapshot(days: Long = 180, lastSync: () -> Instant?): Flow<HealthSnapshot> {
        val from = LocalDate.now().minusDays(days).toString()
        val hrFrom = LocalDate.now().minusDays(45).toString()
        val a = combine(dao.activities(from), dao.sleep(from), dao.recharge(from)) { act, sl, rc ->
            Triple(act.map { it.toDomain() }, sl.map { it.toDomain() }, rc.map { it.toDomain() })
        }
        val b = combine(dao.heartRate(hrFrom), dao.exercises(from), dao.cardioLoad(from), dao.availability()) { hr, ex, cl, av ->
            listOf(hr.map { it.toDomain() }, ex.map { it.toDomain() }, cl.map { it.toDomain() }, av.mapNotNull { it.toDomain() })
        }
        val sw = combine(dao.alertness(from), dao.bedtimes(from)) { al, bt ->
            al.mapNotNull { it.toDomain() } to bt.mapNotNull { it.toDomain() }
        }
        return combine(a, b, sw) { (act, sl, rc), list, (al, bt) ->
            @Suppress("UNCHECKED_CAST")
            HealthSnapshot(
                activities = act,
                sleep = sl,
                recharge = rc,
                heartRate = list[0] as List<com.polaraicoach.domain.model.HeartRateDay>,
                exercises = list[1] as List<com.polaraicoach.domain.model.Exercise>,
                cardioLoad = list[2] as List<com.polaraicoach.domain.model.CardioLoadDay>,
                alertness = al,
                bedtimes = bt,
                availability = completeAvailability(list[3] as List<DataAvailability>),
                lastSync = lastSync(),
            )
        }
    }

    fun syncLog(): Flow<List<SyncLogEntity>> = dao.syncLog()

    /** Ensures every data type is listed, even if never checked. */
    private fun completeAvailability(found: List<DataAvailability>): List<DataAvailability> =
        DataType.entries.map { t -> found.firstOrNull { it.type == t } ?: DataAvailability(t, AvailabilityStatus.NOT_CHECKED, 0, null, null) }

    /** Irreversibly deletes all health data stored on the device (Room also VACUUMs the encrypted file). */
    fun wipe() {
        db.clearAllTables()
    }
}

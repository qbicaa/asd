package com.polaraicoach.data.remote.polar

import android.util.Log
import com.polaraicoach.data.local.HealthDao
import com.polaraicoach.data.local.SyncLogEntity
import com.polaraicoach.data.local.toEntity
import com.polaraicoach.data.security.SecureStore
import com.polaraicoach.domain.model.AvailabilityStatus
import com.polaraicoach.domain.model.DataAvailability
import com.polaraicoach.domain.model.DataType
import com.polaraicoach.domain.source.HealthDataSource
import com.polaraicoach.domain.source.SyncResult
import com.polaraicoach.domain.source.SyncTrigger
import com.polaraicoach.domain.source.TypeSyncOutcome
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import retrofit2.Response
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** Thrown to abort the whole sync (invalid token, rate limit). */
class FatalSyncException(message: String, val httpCode: Int?) : Exception(message)

/**
 * Polar AccessLink implementation of [HealthDataSource].
 * Uses only non-transactional endpoints, so data is never "consumed" and re-syncing is idempotent.
 */
class PolarAccessLinkSource(
    private val apiProvider: () -> AccessLinkApi,
    private val store: SecureStore,
    private val dao: HealthDao,
) : HealthDataSource {

    override val id = PolarParsers.SOURCE
    override val displayName = "Polar AccessLink"
    override val supportedTypes = DataType.entries.toSet()

    override suspend fun isConnected(): Boolean =
        store.get(SecureStore.KEY_ACCESS_TOKEN) != null && store.get(SecureStore.KEY_USER_ID) != null

    /** Registers the user with our AccessLink client. 409 = already registered (fine). */
    suspend fun registerUser(): Result<Unit> = runCatching {
        val body = buildJsonObject { put("member-id", JsonPrimitive("pac-" + UUID.randomUUID().toString())) }
        val r = apiProvider().registerUser(body)
        when (r.code()) {
            200, 201, 409 -> Unit
            403 -> throw PolarAuthException("Polar odmówił rejestracji (HTTP 403). Zaakceptuj wymagane zgody na udostępnianie danych w Polar Flow i spróbuj ponownie.", 403)
            else -> throw PolarAuthException("Rejestracja użytkownika w AccessLink nie powiodła się: HTTP ${r.code()}", r.code())
        }
    }

    override suspend fun disconnect(): Result<Unit> = runCatching {
        val uid = store.get(SecureStore.KEY_USER_ID)
        if (uid != null && store.get(SecureStore.KEY_ACCESS_TOKEN) != null) {
            try {
                val r = apiProvider().deleteUser(uid)
                if (r.code() !in listOf(200, 204, 401, 404)) Log.w(TAG, "DELETE user returned ${r.code()}")
            } catch (e: IOException) {
                Log.w(TAG, "Cannot reach Polar to revoke – removing local token anyway", e)
            }
        }
        store.clearPolar()
    }

    override suspend fun sync(trigger: SyncTrigger): SyncResult {
        val started = Instant.now()
        val out = linkedMapOf<DataType, TypeSyncOutcome>()
        val availability = mutableListOf<DataAvailability>()
        val details = mutableMapOf<DataType, String>()
        val api = apiProvider()
        val today = LocalDate.now()

        suspend fun step(type: DataType, block: suspend () -> Int) {
            val outcome: TypeSyncOutcome = try {
                val n = block()
                if (n > 0) TypeSyncOutcome.Stored(n) else TypeSyncOutcome.NoData
            } catch (e: FatalSyncException) {
                out[type] = TypeSyncOutcome.Failed(e.message ?: "błąd", e.httpCode, fatal = true)
                availability += DataAvailability(type, statusFor(e.httpCode), 0, Instant.now(), e.message)
                throw e
            } catch (e: HttpStatusException) {
                TypeSyncOutcome.Failed(e.message ?: "HTTP ${e.code}", e.code)
            } catch (e: IOException) {
                TypeSyncOutcome.Failed("Brak połączenia: ${e.message}", null)
            } catch (e: Exception) {
                Log.e(TAG, "Sync $type failed", e)
                TypeSyncOutcome.Failed("Błąd przetwarzania: ${e.javaClass.simpleName}", null)
            }
            out[type] = outcome
            availability += when (outcome) {
                is TypeSyncOutcome.Stored -> DataAvailability(type, AvailabilityStatus.AVAILABLE, outcome.count, Instant.now(), details[type])
                TypeSyncOutcome.NoData -> DataAvailability(type, AvailabilityStatus.NO_DATA, 0, Instant.now(), details[type] ?: "API zwróciło pustą odpowiedź")
                is TypeSyncOutcome.Failed -> DataAvailability(type, statusFor(outcome.httpCode), 0, Instant.now(), outcome.message)
                TypeSyncOutcome.Skipped -> DataAvailability(type, AvailabilityStatus.NOT_CHECKED, 0, null, null)
            }
        }

        try {
            if (!isConnected()) throw FatalSyncException("Nie połączono z Polar.", 401)

            step(DataType.DAILY_ACTIVITY) {
                // Window: initial = 90 days back; afterwards from last stored day - 2 (late syncs may update recent days).
                val last = dao.lastActivityDate(id)?.let(LocalDate::parse)
                val from = if (last == null || trigger == SyncTrigger.INITIAL) today.minusDays(89) else last.minusDays(2)
                var total = 0
                var windowEnd = today
                while (!windowEnd.isBefore(from)) {
                    val windowStart = maxOf(from, windowEnd.minusDays(27))
                    val r = api.activities(windowStart.toString(), windowEnd.toString())
                    if (r.code() == 400 && total > 0) break // range beyond what the API keeps
                    val body = r.bodyOrThrow() ?: break
                    val items = PolarParsers.list(body, "activities", "activity-log").mapNotNull(PolarParsers::activity)
                    dao.upsertActivities(items.map { it.toEntity() })
                    total += items.size
                    windowEnd = windowStart.minusDays(1)
                }
                total
            }

            step(DataType.SLEEP) {
                val items = PolarParsers.list(api.sleep().bodyOrThrow(), "nights").mapNotNull(PolarParsers::sleep)
                dao.upsertSleep(items.map { it.toEntity() }); items.size
            }

            step(DataType.NIGHTLY_RECHARGE) {
                val items = PolarParsers.list(api.nightlyRecharge().bodyOrThrow(), "recharges").mapNotNull(PolarParsers::recharge)
                dao.upsertRecharge(items.map { it.toEntity() }); items.size
            }

            step(DataType.CONTINUOUS_HR) {
                // Every day of the last 28 that is missing locally is (re)requested; the last 2 days are always
                // refreshed because today/yesterday are still filling up. Per-day HTTP outcomes are recorded.
                val from = today.minusDays(27)
                val have = dao.heartRateDates(id, from.toString()).toSet()
                val codes = sortedMapOf<String, Int>()
                var n = 0
                var asked = 0
                var d = from
                while (!d.isAfter(today)) {
                    if (d.toString() !in have || d.isAfter(today.minusDays(2))) {
                        asked++
                        val r = api.continuousHeartRate(d.toString())
                        var key = "?"
                        val day = try {
                            (if (r.code() == 404) null else PolarParsers.heartRateDay(r.bodyOrThrow(), d)).also {
                                key = when { it != null -> "200"; r.code() == 200 -> "200-pusty"; else -> r.code().toString() }
                            }
                        } catch (e: HttpStatusException) {
                            key = e.code.toString(); null
                        }
                        codes[key] = (codes[key] ?: 0) + 1
                        if (day != null) { dao.upsertHeartRate(listOf(day.toEntity())); n++ }
                    }
                    d = d.plusDays(1)
                }
                val stored = dao.heartRateDates(id, from.toString()).size
                details[DataType.CONTINUOUS_HR] = "Odpytano $asked dni, zapisane lokalnie $stored z 28. Odpowiedzi: " +
                    codes.entries.joinToString(", ") { "${it.key}×${it.value}" }
                stored
            }

            step(DataType.EXERCISES) {
                val items = PolarParsers.list(api.exercises().bodyOrThrow(), "exercises").mapNotNull(PolarParsers::exercise)
                dao.upsertExercises(items.map { it.toEntity() }); items.size
            }

            step(DataType.CARDIO_LOAD) {
                val items = PolarParsers.list(api.cardioLoad().bodyOrThrow(), "cardio_load", "cardio-load").mapNotNull(PolarParsers::cardioLoad)
                dao.upsertCardioLoad(items.map { it.toEntity() }); items.size
            }

            step(DataType.SLEEPWISE) {
                val al = PolarParsers.list(api.sleepwiseAlertness().bodyOrThrow(), "alertness", "periods").mapNotNull(PolarParsers::alertness)
                dao.upsertAlertness(al.map { it.toEntity() })
                // Bedtime is a separate endpoint; its failure must not discard alertness data.
                val bt = try {
                    PolarParsers.list(api.sleepwiseBedtime().bodyOrThrow(), "bedtimes", "periods").mapNotNull(PolarParsers::bedtime)
                } catch (e: HttpStatusException) {
                    details[DataType.SLEEPWISE] = "Okno snu (circadian-bedtime): ${e.message}"; emptyList()
                }
                dao.upsertBedtimes(bt.map { it.toEntity() })
                if (details[DataType.SLEEPWISE] == null) details[DataType.SLEEPWISE] = "Czujność: ${al.size}, okna snu: ${bt.size}"
                al.size + bt.size
            }
            // Feature probes: only record whether this account/device delivers the data.
            step(DataType.SKIN_TEMPERATURE) { probe(api.skinTemperature()) }
            step(DataType.SPO2) { probe(api.spo2()) }
            step(DataType.ECG) { probe(api.ecg()) }
        } catch (e: FatalSyncException) {
            Log.w(TAG, "Sync aborted: ${e.message}")
            if (e.httpCode == 401) store.clearPolar()
        }

        dao.upsertAvailability(availability.map { it.toEntity(id) })
        val result = SyncResult(id, started, Instant.now(), out)
        dao.insertSyncLog(
            SyncLogEntity(
                sourceId = id, startedAt = started.toEpochMilli(), finishedAt = result.finishedAt.toEpochMilli(),
                success = result.success, summary = summarize(result),
            ),
        )
        dao.trimSyncLog()
        return result
    }

    private fun probe(r: Response<JsonElement>): Int = if (r.code() == 404) 0 else PolarParsers.countItems(r.bodyOrThrow())

    private fun statusFor(code: Int?): AvailabilityStatus = when (code) {
        401, 403 -> AvailabilityStatus.NOT_AUTHORIZED
        404, 204 -> AvailabilityStatus.NO_DATA
        405, 501 -> AvailabilityStatus.NOT_SUPPORTED
        else -> AvailabilityStatus.ERROR
    }

    companion object {
        private const val TAG = "PolarSync"

        fun summarize(r: SyncResult): String = r.perType.entries.joinToString("; ") { (t, o) ->
            t.labelPl + ": " + when (o) {
                is TypeSyncOutcome.Stored -> "${o.count}"
                TypeSyncOutcome.NoData -> "brak"
                is TypeSyncOutcome.Failed -> "błąd ${o.httpCode ?: ""}".trim()
                TypeSyncOutcome.Skipped -> "pominięto"
            }
        }
    }
}

class HttpStatusException(val code: Int, message: String) : Exception(message)

/**
 * 200 -> body, 204 -> null (no data), 401 -> fatal (token revoked), 429 -> fatal (rate limit; WorkManager retries later),
 * 403 -> consent missing for this data type, others -> per-type error.
 */
internal fun <T> Response<T>.bodyOrThrow(): T? = when {
    code() == 204 -> null
    isSuccessful -> body()
    code() == 401 -> throw FatalSyncException("Token Polar jest nieważny lub odwołany (HTTP 401). Połącz konto ponownie.", 401)
    code() == 429 -> throw FatalSyncException(
        "Przekroczono limit zapytań AccessLink (HTTP 429). Reset za ${headers()["RateLimit-Reset"] ?: "?"} s.", 429,
    )
    code() == 403 -> throw HttpStatusException(403, "Brak zgody na ten typ danych (HTTP 403) – sprawdź zgody w Polar Flow.")
    code() == 404 -> throw HttpStatusException(404, "Brak danych (HTTP 404)")
    else -> throw HttpStatusException(code(), "HTTP ${code()}")
}

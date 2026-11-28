package com.polaraicoach.data.remote.polar

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * AccessLink v3 – non-transactional endpoints (data is not consumed by reading it, so re-syncs are safe).
 * Responses are kept as raw JSON and parsed leniently: Polar mixes snake_case and kebab-case keys.
 * Retrofit returns a null body for HTTP 204 (no content).
 */
interface AccessLinkApi {
    @POST("v3/users")
    suspend fun registerUser(@Body body: JsonObject): Response<JsonElement>

    @GET("v3/users/{userId}")
    suspend fun getUser(@Path("userId") userId: String): Response<JsonElement>

    @DELETE("v3/users/{userId}")
    suspend fun deleteUser(@Path("userId") userId: String): Response<Unit>

    /** Daily activity, max 28 days per request (from/to = yyyy-MM-dd). */
    @GET("v3/users/activities")
    suspend fun activities(@Query("from") from: String?, @Query("to") to: String?): Response<JsonElement>

    /** Sleep – last 28 nights. Response: {"nights":[...]}. */
    @GET("v3/users/sleep")
    suspend fun sleep(): Response<JsonElement>

    /** Nightly Recharge – last 28 nights. Response: {"recharges":[...]}. */
    @GET("v3/users/nightly-recharge")
    suspend fun nightlyRecharge(): Response<JsonElement>

    @GET("v3/users/continuous-heart-rate/{date}")
    suspend fun continuousHeartRate(@Path("date") date: String): Response<JsonElement>

    /** Exercises from the last 30 days. */
    @GET("v3/exercises")
    suspend fun exercises(): Response<JsonElement>

    @GET("v3/users/cardio-load")
    suspend fun cardioLoad(): Response<JsonElement>

    /** SleepWise – confirmed available for Polar Loop on a real account (11.2026). */
    @GET("v3/users/sleepwise/alertness")
    suspend fun sleepwiseAlertness(): Response<JsonElement>

    @GET("v3/users/sleepwise/circadian-bedtime")
    suspend fun sleepwiseBedtime(): Response<JsonElement>

    // --- Probed only for availability (feature support differs between Polar devices) ---

    @GET("v3/users/biosensing/skintemperature")
    suspend fun skinTemperature(): Response<JsonElement>

    @GET("v3/users/biosensing/spo2")
    suspend fun spo2(): Response<JsonElement>

    @GET("v3/users/biosensing/ecg")
    suspend fun ecg(): Response<JsonElement>
}

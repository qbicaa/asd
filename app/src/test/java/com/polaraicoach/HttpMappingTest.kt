package com.polaraicoach

import com.polaraicoach.data.remote.polar.AccessLinkApi
import com.polaraicoach.data.remote.polar.FatalSyncException
import com.polaraicoach.data.remote.polar.HttpStatusException
import com.polaraicoach.data.remote.polar.bodyOrThrow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class HttpMappingTest {
    private lateinit var server: MockWebServer
    private lateinit var api: AccessLinkApi

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
        api = Retrofit.Builder().baseUrl(server.url("/"))
            .addConverterFactory(Json.asConverterFactory("application/json".toMediaType()))
            .build().create(AccessLinkApi::class.java)
    }

    @After fun tearDown() = server.shutdown()

    @Test fun noContentIsNull() = runTest {
        server.enqueue(MockResponse().setResponseCode(204))
        assertNull(api.sleep().bodyOrThrow())
        assertEquals("/v3/users/sleep", server.takeRequest().path)
    }

    @Test fun activitiesQuery() = runTest {
        server.enqueue(MockResponse().setBody("[]"))
        api.activities("2026-11-01", "2026-11-27").bodyOrThrow()
        assertEquals("/v3/users/activities?from=2026-11-01&to=2026-11-27", server.takeRequest().path)
    }

    @Test fun unauthorizedIsFatal() = runTest {
        server.enqueue(MockResponse().setResponseCode(401))
        try { api.nightlyRecharge().bodyOrThrow(); fail() } catch (e: FatalSyncException) { assertEquals(401, e.httpCode) }
    }

    @Test fun rateLimitIsFatal() = runTest {
        server.enqueue(MockResponse().setResponseCode(429).addHeader("RateLimit-Reset", "120"))
        try { api.exercises().bodyOrThrow(); fail() } catch (e: FatalSyncException) { assertEquals(429, e.httpCode) }
    }

    @Test fun forbiddenIsPerType() = runTest {
        server.enqueue(MockResponse().setResponseCode(403))
        try { api.cardioLoad().bodyOrThrow(); fail() } catch (e: HttpStatusException) { assertEquals(403, e.code) }
    }
}

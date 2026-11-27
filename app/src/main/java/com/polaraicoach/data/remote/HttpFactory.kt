package com.polaraicoach.data.remote

import com.polaraicoach.BuildConfig
import com.polaraicoach.data.remote.polar.AccessLinkApi
import com.polaraicoach.data.remote.polar.PolarEndpoints
import com.polaraicoach.data.security.SecureStore
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

object HttpFactory {
    val json = Json { ignoreUnknownKeys = true; isLenient = true; explicitNulls = false }

    fun baseClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .apply {
            if (BuildConfig.DEBUG) {
                // BASIC never logs headers or bodies -> tokens and health data stay out of logcat.
                addInterceptor(HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC })
            }
        }
        .build()

    fun accessLinkApi(base: OkHttpClient, store: SecureStore, baseUrl: String = PolarEndpoints.API_BASE_URL): AccessLinkApi {
        val auth = Interceptor { chain ->
            val token = store.get(SecureStore.KEY_ACCESS_TOKEN)
            val req = chain.request().newBuilder()
                .header("Accept", "application/json")
                .apply { if (token != null) header("Authorization", "Bearer $token") }
                .build()
            chain.proceed(req)
        }
        val client = base.newBuilder().addInterceptor(auth).build()
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(AccessLinkApi::class.java)
    }
}

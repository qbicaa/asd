package com.polaraicoach.data.remote.polar

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Credentials
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.SecureRandom

data class PolarToken(val accessToken: String, val userId: String, val expiresInSec: Long?)

class PolarAuthException(message: String, val httpCode: Int? = null) : Exception(message)

/**
 * OAuth2 Authorization Code flow for AccessLink.
 * 1. Browser (Custom Tab) -> flow.polar.com/oauth2/authorization
 * 2. Redirect back with ?code=&state=
 * 3. POST polarremote.com/v2/oauth2/token with HTTP Basic (client_id:client_secret)
 * AccessLink does not issue refresh tokens; the access token is long-lived and is revoked by DELETE /v3/users/{id}.
 */
class PolarAuth(private val http: OkHttpClient, private val tokenUrl: String = PolarEndpoints.TOKEN_URL) {

    fun newState(): String {
        val b = ByteArray(24).also { SecureRandom().nextBytes(it) }
        return b.joinToString("") { "%02x".format(it) }
    }

    fun authorizationUri(clientId: String, redirectUri: String, state: String): Uri =
        Uri.parse(PolarEndpoints.AUTHORIZATION_URL).buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("redirect_uri", redirectUri)
            .appendQueryParameter("scope", PolarEndpoints.SCOPE)
            .appendQueryParameter("state", state)
            .build()

    suspend fun exchangeCode(clientId: String, clientSecret: String, code: String, redirectUri: String): PolarToken =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url(tokenUrl)
                .header("Authorization", Credentials.basic(clientId, clientSecret))
                .header("Accept", "application/json;charset=UTF-8")
                .post(
                    FormBody.Builder()
                        .add("grant_type", "authorization_code")
                        .add("code", code)
                        .add("redirect_uri", redirectUri)
                        .build(),
                )
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw PolarAuthException(
                        when (resp.code) {
                            400 -> "Polar odrzucił kod autoryzacji (HTTP 400). Sprawdź redirect URI – musi być identyczny z ustawionym w admin.polaraccesslink.com."
                            401 -> "Nieprawidłowy Client ID lub Client Secret (HTTP 401)."
                            else -> "Błąd wymiany tokenu: HTTP ${resp.code}"
                        },
                        resp.code,
                    )
                }
                parseToken(body)
            }
        }

    companion object {
        fun parseToken(body: String): PolarToken {
            val o: JsonObject = Json.parseToJsonElement(body).jsonObject
            val token = o["access_token"]?.jsonPrimitive?.content
                ?: throw PolarAuthException("Brak access_token w odpowiedzi Polar.")
            val uid = o["x_user_id"]?.jsonPrimitive?.content
                ?: throw PolarAuthException("Brak x_user_id w odpowiedzi Polar.")
            return PolarToken(token, uid, o["expires_in"]?.jsonPrimitive?.longOrNull)
        }
    }
}

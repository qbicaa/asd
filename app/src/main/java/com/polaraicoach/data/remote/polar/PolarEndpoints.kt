package com.polaraicoach.data.remote.polar

/**
 * Official Polar AccessLink v3 endpoints (see https://www.polar.com/accesslink-api/).
 * Verified against Polar's official example client (github.com/polarofficial/accesslink-example-python).
 */
object PolarEndpoints {
    const val AUTHORIZATION_URL = "https://flow.polar.com/oauth2/authorization"
    const val TOKEN_URL = "https://polarremote.com/v2/oauth2/token"
    const val API_BASE_URL = "https://www.polaraccesslink.com/"
    const val SCOPE = "accesslink.read_all"
}

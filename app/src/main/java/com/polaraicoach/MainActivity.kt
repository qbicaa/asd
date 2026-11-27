package com.polaraicoach

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import com.polaraicoach.ui.navigation.AppNav
import com.polaraicoach.ui.theme.Pc
import com.polaraicoach.ui.theme.PolarCoachTheme
import com.polaraicoach.ui.vm.CoachViewModel
import com.polaraicoach.ui.vm.HealthViewModel
import com.polaraicoach.ui.vm.VmFactory

class MainActivity : ComponentActivity() {
    private val factory by lazy { VmFactory((application as PolarCoachApp).container) }
    private val healthVm: HealthViewModel by viewModels { factory }
    private val coachVm: CoachViewModel by viewModels { factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleRedirect(intent)
        setContent {
            PolarCoachTheme {
                Box(Modifier.fillMaxSize().background(Pc.Bg).safeDrawingPadding()) {
                    AppNav(healthVm, coachVm)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleRedirect(intent)
    }

    /** OAuth2 redirect: polaraicoach://oauth2callback?code=...&state=... */
    private fun handleRedirect(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "polaraicoach" && data.host == "oauth2callback") {
            healthVm.handleOAuthCallback(data)
            intent.data = null
        }
    }
}

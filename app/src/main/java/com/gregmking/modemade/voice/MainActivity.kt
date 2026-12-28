package com.gregmking.modemade.voice

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.gregmking.modemade.design.api.ModemadeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        DictateActivity.offerShortcut(this)
        window.isNavigationBarContrastEnforced = false
        setContent { ModemadeTheme(SelectedSkin) { Shell() } }
    }
}

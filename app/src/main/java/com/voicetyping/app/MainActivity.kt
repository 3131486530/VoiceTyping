package com.voicetyping.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.voicetyping.app.data.sync.SyncLifecycleBinder
import com.voicetyping.app.navigation.VoiceTypingApp
import com.voicetyping.app.ui.theme.VoiceTypingTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        SyncLifecycleBinder.install(this)
        setContent {
            VoiceTypingTheme {
                VoiceTypingApp()
            }
        }
    }
}

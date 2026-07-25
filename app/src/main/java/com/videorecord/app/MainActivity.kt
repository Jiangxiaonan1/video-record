package com.videorecord.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.videorecord.app.data.SettingsRepository
import com.videorecord.app.recorder.RecordingConfig
import com.videorecord.app.ui.record.RecordScreen
import com.videorecord.app.ui.settings.SettingsScreen
import com.videorecord.app.ui.theme.VideoRecordTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VideoRecordTheme {
                val repo = remember { SettingsRepository(applicationContext) }
                val config by repo.configFlow.collectAsStateWithLifecycle(
                    initialValue = RecordingConfig()
                )
                val navController = rememberNavController()
                val scope = rememberCoroutineScope()

                NavHost(navController = navController, startDestination = "record") {
                    composable("record") {
                        RecordScreen(
                            config = config,
                            onOpenSettings = { navController.navigate("settings") }
                        )
                    }
                    composable("settings") {
                        SettingsScreen(
                            config = config,
                            onQualitySelected = { id ->
                                scope.launch { repo.setQualityId(id) }
                            },
                            onAudioSelected = { mode ->
                                scope.launch { repo.setAudioSource(mode) }
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}

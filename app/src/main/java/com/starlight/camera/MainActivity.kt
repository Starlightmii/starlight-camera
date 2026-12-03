package com.starlight.camera

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.starlight.camera.ui.screens.CameraScreen
import com.starlight.camera.ui.screens.SettingsScreen
import com.starlight.camera.ui.screens.StudioScreen
import com.starlight.camera.ui.theme.StarlightCameraTheme
import com.starlight.camera.viewmodel.StarlightViewModel
import kotlinx.serialization.Serializable

@Serializable
object CameraRoute

@Serializable
object SettingsRoute

@Serializable
object StudioRoute

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            StarlightApp()
        }
    }
}

@Composable
private fun StarlightApp(viewModel: StarlightViewModel = viewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = uiState.settings
    val navController = rememberNavController()

    StarlightCameraTheme(
        themeStyle = settings.themeStyle,
        accentStyle = settings.accentStyle,
        glassEnabled = settings.glassUi
    ) {
        NavHost(
            navController = navController,
            startDestination = CameraRoute
        ) {
            composable<CameraRoute> {
                CameraScreen(
                    viewModel = viewModel,
                    onOpenSettings = { navController.navigate(SettingsRoute) },
                    onOpenStudio = { navController.navigate(StudioRoute) }
                )
            }
            composable<SettingsRoute> {
                SettingsScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() }
                )
            }
            composable<StudioRoute> {
                StudioScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}

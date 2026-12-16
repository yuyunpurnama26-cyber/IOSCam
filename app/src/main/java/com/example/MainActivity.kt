package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ui.screens.CameraScreen
import com.example.ui.screens.GalleryScreen
import com.example.ui.theme.IOSCamTheme
import com.example.viewmodel.CameraViewModel
import com.example.viewmodel.GalleryViewModel

private const val ROUTE_CAMERA = "camera"
private const val ROUTE_GALLERY = "gallery"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            IOSCamTheme {
                val navController = rememberNavController()
                val cameraViewModel: CameraViewModel = viewModel()
                val galleryViewModel: GalleryViewModel = viewModel()

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_CAMERA,
                    enterTransition = { fadeIn() },
                    exitTransition = { fadeOut() }
                ) {
                    composable(ROUTE_CAMERA) {
                        CameraScreen(
                            viewModel = cameraViewModel,
                            onOpenGallery = {
                                navController.navigate(ROUTE_GALLERY) {
                                    launchSingleTop = true
                                }
                            }
                        )
                    }
                    composable(ROUTE_GALLERY) {
                        GalleryScreen(
                            viewModel = galleryViewModel,
                            onBackToCamera = {
                                navController.popBackStack()
                            }
                        )
                    }
                }
            }
        }
    }
}

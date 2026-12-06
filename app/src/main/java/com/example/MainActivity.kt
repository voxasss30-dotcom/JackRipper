package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.jackripper.ui.JackRipperApp
import com.example.jackripper.ui.JackRipperViewModel
import com.example.ui.theme.JackRipperTheme

class MainActivity : ComponentActivity() {

    private val viewModel: JackRipperViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())

        setContent {
            JackRipperTheme {
                JackRipperApp(
                    viewModel = viewModel,
                    onExitApp = { finishAffinity() }
                )
            }
        }
    }
}

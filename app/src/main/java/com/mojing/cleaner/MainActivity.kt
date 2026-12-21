package com.mojing.cleaner

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mojing.cleaner.ui.MainViewModel
import com.mojing.cleaner.ui.MojingApp
import com.mojing.cleaner.ui.theme.MojingTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: MainViewModel = viewModel()
            val useDark = vm.isDarkMode ?: isSystemInDarkTheme()
            LaunchedEffect(useDark) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { useDark }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            MojingTheme(darkTheme = vm.isDarkMode) {
                MojingApp(vm)
            }
        }
    }
}

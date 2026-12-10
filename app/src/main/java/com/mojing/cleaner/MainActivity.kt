package com.mojing.cleaner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
            MojingTheme(darkTheme = vm.isDarkMode) {
                MojingApp(vm)
            }
        }
    }
}

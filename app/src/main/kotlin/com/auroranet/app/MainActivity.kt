package com.auroranet.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.auroranet.app.ui.AuroraViewModel
import com.auroranet.app.ui.AuroraViewModelFactory
import com.auroranet.app.ui.navigation.AuroraRoot
import com.auroranet.app.ui.theme.AuroraTheme

class MainActivity : ComponentActivity() {

    private val viewModel: AuroraViewModel by viewModels {
        AuroraViewModelFactory((application as AuroraApp).locator)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            AuroraTheme(themeMode = state.settings.themeMode) {
                AuroraRoot(viewModel)
            }
        }
    }
}

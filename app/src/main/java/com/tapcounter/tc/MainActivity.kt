package com.tapcounter.tc

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tapcounter.tc.ui.TapBpmScreen
import com.tapcounter.tc.ui.theme.TCTheme

class MainActivity : ComponentActivity() {

    private val viewModel: TapViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
            TCTheme(themeMode = themeMode) {
                TapBpmScreen(viewModel = viewModel)
            }
        }
    }
}

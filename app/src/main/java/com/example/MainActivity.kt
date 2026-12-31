package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.firebase.configureAppCheck
import com.example.ui.OndaPrismaApp
import com.example.viewmodel.OndaPrismaViewModel

class MainActivity : ComponentActivity() {
    private val viewModel: OndaPrismaViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Configure Firebase App Check with launch intent before any UI, ViewModel, or Firebase call.
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            OndaPrismaApp(viewModel = viewModel)
        }
    }
    override fun onStart() {
        super.onStart()
        viewModel.onForegroundChanged(true)
    }

    override fun onStop() {
        viewModel.onForegroundChanged(false)
        super.onStop()
    }
}

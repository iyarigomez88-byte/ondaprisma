package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.ui.OndaPrismaApp
import com.example.viewmodel.OndaPrismaViewModel

class MainActivity : ComponentActivity() {
    private val viewModel: OndaPrismaViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OndaPrismaApp(viewModel = viewModel)
        }
    }
}

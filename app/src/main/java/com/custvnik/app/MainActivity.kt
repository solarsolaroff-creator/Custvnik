package com.custvnik.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.custvnik.app.data.Store
import com.custvnik.app.ui.AppRoot
import com.custvnik.app.ui.CustvnikTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val store = remember { Store(this) }
            val style by store.style.collectAsState(initial = "standard")
            CustvnikTheme(style = style) {
                AppRoot()
            }
        }
    }
}

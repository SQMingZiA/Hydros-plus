package org.cqutosp.hydros

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import org.cqutosp.hydros.ui.HydrosApp

class MainActivity : ComponentActivity() {
    private val launchRoute = androidx.compose.runtime.mutableStateOf<String?>(null)
    private fun accept(input: android.content.Intent) {
        val key = org.cqutosp.hydros.data.notify.HydrosNotifier.EXTRA_DEEP_LINK
        launchRoute.value = input.getStringExtra(key)
        input.removeExtra(key)
    }
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        accept(intent)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        accept(intent)
        enableEdgeToEdge()
        setContent {
            HydrosApp(launchRoute = launchRoute.value, consumed = { launchRoute.value = null })
        }
    }
}


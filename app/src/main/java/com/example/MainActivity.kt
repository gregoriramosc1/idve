package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.ui.IdgitalApp
import com.example.util.AppUpdateManager
import com.example.util.ShipmentReminderManager
import com.example.util.VaultCrypto
import com.example.util.configureAppCheck

class MainActivity : ComponentActivity() {
    private var pendingDestinationExtra by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        VaultCrypto.purgeTemporaryCache(this)
        configureAppCheck(this, intent)
        ShipmentReminderManager.ensureChannel(this)
        AppUpdateManager.ensureChannel(this)
        AppUpdateManager.checkAndNotifyAppUpdate(this)
        pendingDestinationExtra = intent?.getStringExtra(ShipmentReminderManager.EXTRA_OPEN_DESTINATION)
        enableEdgeToEdge()
        setContent {
            IdgitalApp(
                pendingDestinationExtra = pendingDestinationExtra,
                onConsumeDestinationExtra = { pendingDestinationExtra = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingDestinationExtra = intent.getStringExtra(ShipmentReminderManager.EXTRA_OPEN_DESTINATION)
    }
}

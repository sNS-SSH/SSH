package com.surnameservers.ssh

import android.os.Bundle
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.surnameservers.ssh.ui.SshApp
import com.surnameservers.ssh.ui.theme.SshTheme
import com.surnameservers.ssh.security.VaultSessionRegistry
import com.surnameservers.ssh.security.YubiKeyFido2Controller
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider

/** Activity-scoped state survives configuration changes, but is not restored after process death. */
class PendingSshImportState : ViewModel() {
    val privateKeyUri = androidx.compose.runtime.mutableStateOf<Uri?>(null)
    val publicKeyUri = androidx.compose.runtime.mutableStateOf<Uri?>(null)
    val importLabel = androidx.compose.runtime.mutableStateOf("")
}

class MainActivity : ComponentActivity() {
    private val yubiKeyFido2ControllerLazy = lazy {
        YubiKeyFido2Controller(applicationContext)
    }
    val yubiKeyFido2Controller: YubiKeyFido2Controller by yubiKeyFido2ControllerLazy
    private var screenOffReceiverRegistered = false
    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                VaultSessionRegistry.lockAll()
            }
        }
    }

    val pendingSshImportState: PendingSshImportState by lazy {
        ViewModelProvider(this).get(PendingSshImportState::class.java)
    }

    override fun onStart() {
        super.onStart()
        // A foreground transition never inherits a vault session from a previous background period.
        VaultSessionRegistry.lockAll()
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenOffReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(screenOffReceiver, filter)
        }
        screenOffReceiverRegistered = true
    }

    override fun onStop() {
        if (screenOffReceiverRegistered) {
            unregisterReceiver(screenOffReceiver)
            screenOffReceiverRegistered = false
        }
        // Backgrounding cancels hardware operations and closes foreground-only USB discovery.
        if (yubiKeyFido2ControllerLazy.isInitialized()) yubiKeyFido2Controller.stopUsbDiscovery()
        // Device lock, app switch, and activity backgrounding immediately clear in-memory vault keys.
        VaultSessionRegistry.lockAll()
        super.onStop()
    }

    override fun onDestroy() {
        if (yubiKeyFido2ControllerLazy.isInitialized()) yubiKeyFido2Controller.close()
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SshTheme {
                SshApp()
            }
        }
    }
}

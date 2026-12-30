package com.osesantos.bobiverse

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.osesantos.bobiverse.ui.AppRoot
import com.osesantos.bobiverse.ui.BobTheme
import com.osesantos.bobiverse.ui.MainViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels {
        viewModelFactory {
            initializer { (application as BobiverseApp).container.let { MainViewModel(it.feed, it.api, it.tokens, it.catalogue, it.actions, it.notified) } }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // The refresh loop runs only while the app is visible; in the background it is cancelled, so no requests.
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { vm.live() } }
        BackgroundChecks.apply(this)
        if (BackgroundChecks.enabled(this)) askForNotifications()
        intent?.getStringExtra(Notify.EXTRA_STATION)?.let(vm::goTo)
        setContent {
            BobTheme {
                val state by vm.state.collectAsStateWithLifecycle()
                var notifications by remember { mutableStateOf(BackgroundChecks.enabled(this)) }
                AppRoot(state, vm, notifications = notifications) { on ->
                    notifications = on
                    BackgroundChecks.set(this, on)
                    if (on) askForNotifications()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(Notify.EXTRA_STATION)?.let(vm::goTo)
    }

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    /** Android 13+ asks before an app may post notifications; asked when the switch is on. */
    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

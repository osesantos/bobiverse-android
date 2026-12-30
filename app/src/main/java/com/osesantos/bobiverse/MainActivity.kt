package com.osesantos.bobiverse

import android.os.Bundle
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
            initializer { (application as BobiverseApp).container.let { MainViewModel(it.feed, it.api, it.tokens, it.catalogue, it.actions) } }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // The refresh loop runs only while the app is visible; in the background it is cancelled, so no requests.
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { vm.live() } }
        setContent {
            BobTheme {
                val state by vm.state.collectAsStateWithLifecycle()
                AppRoot(state, vm)
            }
        }
    }
}

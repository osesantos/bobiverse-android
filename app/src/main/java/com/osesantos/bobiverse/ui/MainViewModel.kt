package com.osesantos.bobiverse.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.osesantos.bobiverse.data.Alert
import com.osesantos.bobiverse.data.Api
import com.osesantos.bobiverse.data.BodyDetails
import com.osesantos.bobiverse.data.Feed
import com.osesantos.bobiverse.data.Snapshot
import com.osesantos.bobiverse.data.StarSystem
import com.osesantos.bobiverse.data.Ttl
import com.osesantos.bobiverse.data.TokenStore
import com.osesantos.bobiverse.data.alerts
import com.osesantos.bobiverse.data.newAlerts
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SystemState(
    val star: String,
    val loading: Boolean = true,
    val system: StarSystem? = null,
    val error: String = "",
    val details: Map<String, BodyDetails> = emptyMap(),
    val reading: Set<String> = emptySet(),
)

data class UiState(
    val hasToken: Boolean,
    val checking: Boolean = false,
    val tokenError: String = "",
    val snapshot: Snapshot = Snapshot(),
    val alerts: List<Alert> = emptyList(),
    val banner: Alert? = null,
    val system: SystemState? = null,
)

class MainViewModel(private val feed: Feed, private val api: Api, private val tokens: TokenStore) : ViewModel() {
    private val _state = MutableStateFlow(UiState(hasToken = tokens.get() != null))
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** Event ids of the previous refresh; null until the first, so old events never pop up as new. */
    private var seen: Set<String>? = null

    /**
     * Refreshes every [periodMs] for as long as the caller runs. The screen runs it only while the app is
     * visible, so a backgrounded app makes no requests.
     */
    suspend fun live(periodMs: Long = 15_000) {
        while (true) {
            if (_state.value.hasToken) refreshOnce()
            delay(periodMs)
        }
    }

    suspend fun refreshOnce() {
        val s = feed.refresh()
        val fresh = newAlerts(seen, s)
        seen = s.events.map { it.id }.toSet()
        _state.update { it.copy(snapshot = s, alerts = alerts(s), banner = fresh.firstOrNull() ?: it.banner) }
    }

    fun dismissBanner() = _state.update { it.copy(banner = null) }

    /** Stores the token, then checks it with /v1/accounts/me; a rejected token is removed again. */
    fun saveToken(token: String) = viewModelScope.launch {
        _state.update { it.copy(checking = true, tokenError = "") }
        tokens.set(token.trim())
        api.invalidate("accounts/me")
        val me = api.get("accounts/me", "/v1/accounts/me", ttlMs = Ttl.ME)
        if (me.error != null) {
            tokens.clear()
            _state.update { it.copy(checking = false, tokenError = me.error) }
            return@launch
        }
        _state.update { it.copy(checking = false, hasToken = true) }
        refreshOnce()
    }

    fun signOut() {
        tokens.clear()
        seen = null
        _state.update { UiState(hasToken = false) }
    }

    /** Opens a system and reads every body's details at once (cached), so moving between bodies never waits. */
    fun openSystem(star: String) = viewModelScope.launch {
        _state.update { it.copy(system = SystemState(star)) }
        val (system, error) = feed.system(star)
        _state.update { it.copy(system = it.system?.takeIf { s -> s.star == star }?.copy(loading = false, system = system, error = error.orEmpty())) }
        val bodies = system?.bodies.orEmpty().map { it.designation }
        _state.update { it.copy(system = it.system?.copy(reading = bodies.toSet())) }
        bodies.map { code ->
            async {
                val (d, _) = feed.details(code)
                _state.update { st ->
                    st.copy(system = st.system?.takeIf { it.star == star }?.let { s -> s.copy(details = d?.let { s.details + (code to it) } ?: s.details, reading = s.reading - code) })
                }
            }
        }.awaitAll()
    }

    fun closeSystem() = _state.update { it.copy(system = null) }
}

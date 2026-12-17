package com.javi.javify.playback

import android.content.Context
import android.util.Log
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.framework.CastContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Busca Chromecast y altavoces Google en tu wifi y conecta/desconecta.
 * El paso de la música entre móvil y Cast lo hace PlaybackService.
 */
class CastDevices(context: Context) {

    data class Device(val id: String, val name: String, val description: String?, val isSpeaker: Boolean)

    data class State(
        /** false si el móvil no tiene Google Play Services (sin Cast). */
        val available: Boolean = false,
        val devices: List<Device> = emptyList(),
        val connected: Device? = null,
        val connecting: Device? = null,
        val scanning: Boolean = false,
    )

    private val castContext: CastContext? = runCatching { CastContext.getSharedInstance(context) }
        .onFailure { Log.w("CastDevices", "Cast no disponible", it) }
        .getOrNull()

    private val router: MediaRouter? = castContext?.let { MediaRouter.getInstance(context) }
    private val selector: MediaRouteSelector = castContext?.mergedSelector
        ?: MediaRouteSelector.Builder()
            .addControlCategory(
                CastMediaControlIntent.categoryForCast(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
            )
            .build()

    private val _state = MutableStateFlow(State(available = castContext != null))
    val state: StateFlow<State> = _state.asStateFlow()

    private val callback = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
        override fun onRouteSelected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) = refresh()
        override fun onRouteUnselected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) = refresh()
    }

    init {
        // Descubrimiento pasivo: basta para saber si hay algo a lo que emitir.
        router?.addCallback(selector, callback, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)
        refresh()
    }

    /**
     * Con Javify en segundo plano no hace falta buscar Chromecasts por la red (gasta batería).
     * Lo que ya esté emitiendo sigue igual: eso lo lleva la sesión de Cast, no esta búsqueda.
     */
    fun setForeground(visible: Boolean) {
        val r = router ?: return
        if (visible) {
            r.addCallback(selector, callback, MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY)
            refresh()
        } else {
            r.removeCallback(callback)
            _state.value = _state.value.copy(scanning = false)
        }
    }

    /** Búsqueda activa mientras está abierto el selector de dispositivos. */
    fun setScanning(active: Boolean) {
        val r = router ?: return
        r.addCallback(
            selector, callback,
            if (active) MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN or MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY
            else MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY,
        )
        _state.value = _state.value.copy(scanning = active)
    }

    fun connect(id: String) {
        router?.routes?.firstOrNull { it.id == id }?.select()
        refresh()
    }

    /** Vuelve a sonar en el móvil. */
    fun disconnect() {
        val sessions = castContext?.sessionManager
        if (sessions != null) sessions.endCurrentSession(true)
        else router?.unselect(MediaRouter.UNSELECT_REASON_STOPPED)
        refresh()
    }

    private fun refresh() {
        val r = router ?: return
        val castRoutes = r.routes.filter { !it.isDefaultOrBluetooth && it.isEnabled && it.matchesSelector(selector) }
        val devices = castRoutes.map { it.toDevice() }
        val selected = r.selectedRoute.takeIf { !it.isDefaultOrBluetooth && it.matchesSelector(selector) }
        val isConnecting = selected?.connectionState == MediaRouter.RouteInfo.CONNECTION_STATE_CONNECTING
        _state.value = _state.value.copy(
            devices = devices,
            connected = selected?.takeIf { !isConnecting }?.toDevice(),
            connecting = selected?.takeIf { isConnecting }?.toDevice(),
        )
    }

    private fun MediaRouter.RouteInfo.toDevice() = Device(
        id = id,
        name = name,
        description = description?.takeIf { it.isNotBlank() },
        isSpeaker = deviceType == MediaRouter.RouteInfo.DEVICE_TYPE_SPEAKER,
    )

    fun release() {
        router?.removeCallback(callback)
    }
}

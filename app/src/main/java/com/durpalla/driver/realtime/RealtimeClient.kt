package com.durpalla.driver.realtime

import com.durpalla.driver.domain.*
import com.pusher.client.ChannelAuthorizer
import com.pusher.client.Pusher
import com.pusher.client.PusherOptions
import com.pusher.client.channel.PrivateChannelEventListener
import com.pusher.client.channel.PusherEvent
import com.pusher.client.connection.ConnectionEventListener
import com.pusher.client.connection.ConnectionStateChange
import com.pusher.client.util.HttpChannelAuthorizer
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import com.pusher.client.connection.ConnectionState as PState

interface RealtimeClient {
    val connection: StateFlow<ConnectionState>
    val events: SharedFlow<RealtimeEvent>
    fun connect(driverId: String, authToken: () -> String?)
    fun resume() {}
    fun watchTrip(tripId: String)
    fun unwatchTrip(tripId: String)
    fun disconnect()
    /** Lets FCM-delivered events join the same stream (app in foreground). */
    fun inject(event: RealtimeEvent)
}

/** Pusher Channels client. Private channels are authorised by the Durpalla backend ([authUrl]). */
class PusherRealtimeClient(private val key: String, private val cluster: String, private val authUrl: String) : RealtimeClient {
    private val _conn = MutableStateFlow(ConnectionState.OFFLINE); override val connection: StateFlow<ConnectionState> = _conn
    private val _events = MutableSharedFlow<RealtimeEvent>(extraBufferCapacity = 64); override val events: SharedFlow<RealtimeEvent> = _events
    @Volatile private var pusher: Pusher? = null
    private var driverId: String? = null
    @Volatile private var tokenProvider: () -> String? = { null }
    private val watchedTrips = mutableSetOf<String>()

    private fun listener(client: Pusher, primary: Boolean) = object : PrivateChannelEventListener {
        override fun onEvent(event: PusherEvent) {
            if (pusher === client) EventParser.parse(event.eventName, event.data)?.let { _events.tryEmit(it) }
        }
        override fun onSubscriptionSucceeded(channelName: String) {
            if (primary && pusher === client) _conn.value = ConnectionState.LIVE
        }
        override fun onAuthenticationFailure(message: String?, e: Exception?) {
            if (primary && pusher === client) _conn.value = ConnectionState.RECONNECTING
        }
    }

    override fun connect(driverId: String, authToken: () -> String?) {
        disconnect()
        this.driverId = driverId
        tokenProvider = authToken
        openSocket(driverId)
    }

    override fun resume() {
        if (_conn.value != ConnectionState.LIVE) driverId?.let(::openSocket)
    }

    private fun openSocket(driverId: String) {
        val previous = pusher
        pusher = null
        previous?.disconnect()
        _conn.value = ConnectionState.CONNECTING
        val authorizer = ChannelAuthorizer { channel, socket ->
            HttpChannelAuthorizer(authUrl).apply {
                setHeaders(mapOf("Authorization" to "Bearer ${tokenProvider().orEmpty()}", "Accept" to "application/json"))
            }.authorize(channel, socket)
        }
        val p = Pusher(key, PusherOptions().setCluster(cluster).setUseTLS(true).setChannelAuthorizer(authorizer))
        pusher = p
        p.connect(object : ConnectionEventListener {
            override fun onConnectionStateChange(change: ConnectionStateChange) {
                if (pusher !== p) return
                _conn.value = when (change.currentState) {
                    PState.CONNECTED -> ConnectionState.CONNECTING
                    PState.CONNECTING -> if (change.previousState == PState.DISCONNECTED) ConnectionState.CONNECTING else ConnectionState.RECONNECTING
                    PState.RECONNECTING, PState.DISCONNECTING -> ConnectionState.RECONNECTING
                    else -> ConnectionState.OFFLINE
                }
            }
            override fun onError(message: String?, code: String?, e: Exception?) {
                if (pusher === p && _conn.value != ConnectionState.LIVE) _conn.value = ConnectionState.RECONNECTING
            }
        }, PState.ALL)
        p.subscribePrivate("private-driver.$driverId", listener(p, primary = true), *EventNames.ALL.toTypedArray())
        watchedTrips.forEach { subscribeTrip(p, it) }
    }

    private fun subscribeTrip(p: Pusher, tripId: String) {
        val channel = "private-trip.$tripId"
        if (p.getPrivateChannel(channel) == null) p.subscribePrivate(channel, listener(p, primary = false), *EventNames.ALL.toTypedArray())
    }

    override fun watchTrip(tripId: String) {
        watchedTrips.add(tripId)
        pusher?.let { subscribeTrip(it, tripId) }
    }

    override fun unwatchTrip(tripId: String) {
        watchedTrips.remove(tripId)
        pusher?.unsubscribe("private-trip.$tripId")
    }

    override fun disconnect() {
        val previous = pusher
        pusher = null
        driverId = null
        tokenProvider = { null }
        watchedTrips.clear()
        previous?.disconnect()
        _conn.value = ConnectionState.OFFLINE
    }
    override fun inject(event: RealtimeEvent) { _events.tryEmit(event) }
}

/** Used when PUSHER_KEY isn't configured: no live channel (lists still load from the API; FCM events are injected). */
class DisabledRealtimeClient : RealtimeClient {
    override val connection: StateFlow<ConnectionState> = MutableStateFlow(ConnectionState.OFFLINE)
    private val _events = MutableSharedFlow<RealtimeEvent>(extraBufferCapacity = 64); override val events: SharedFlow<RealtimeEvent> = _events
    override fun connect(driverId: String, authToken: () -> String?) {}
    override fun watchTrip(tripId: String) {}
    override fun unwatchTrip(tripId: String) {}
    override fun disconnect() {}
    override fun inject(event: RealtimeEvent) { _events.tryEmit(event) }
}

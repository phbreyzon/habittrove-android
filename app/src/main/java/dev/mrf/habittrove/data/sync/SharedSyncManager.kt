package dev.mrf.habittrove.data.sync

import android.os.Build
import dev.mrf.habittrove.data.local.AppStateStore
import dev.mrf.habittrove.data.local.SharedStore
import dev.mrf.habittrove.data.model.DeviceRole
import dev.mrf.habittrove.data.model.PairingInfo
import dev.mrf.habittrove.data.model.withCustomCoins
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended
import org.eclipse.paho.client.mqttv3.MqttClient
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttException
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import java.util.concurrent.ConcurrentHashMap

private data class MqttParams(
    val url: String,
    val username: String,
    val password: String,
)

private data class PairingParams(
    val role: DeviceRole,
    val spaceId: String,
    val readOnly: Boolean,
    val localDeviceId: String,
)

private data class SyncConfig(
    val url: String,
    val username: String,
    val password: String,
    val spaceId: String,
    val deviceId: String,
    val role: DeviceRole,
)

/**
 * Keeps a Mosquitto WebSocket connection open while the app is paired.
 *
 * Each device publishes a retained snapshot to its own topic and subscribes to
 * the partner's. Presence is a separate retained topic with a last-will so the
 * partner becomes offline even after a crash. MQTT credentials and TLS are
 * handled by the broker/Pangolin; this class only owns the topic protocol.
 */
@OptIn(FlowPreview::class)
class SharedSyncManager(
    private val store: AppStateStore,
    private val sharedStore: SharedStore,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val onlineDevices = ConcurrentHashMap.newKeySet<String>()
    private val deviceName: String = listOf(Build.MANUFACTURER, Build.MODEL)
        .map { it.trim() }
        .filter { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
        .distinct()
        .joinToString(" ")
        .ifBlank { "Android device" }

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    @Volatile private var sessionJob: Job? = null

    init {
        scope.launch {
            store.load()
            sharedStore.load()
        }
        scope.launch {
            combine(
                store.state.map {
                    MqttParams(
                        url = it.settings.mqttUrl.trim(),
                        username = it.settings.mqttUsername,
                        password = it.settings.mqttPassword,
                    )
                }.distinctUntilChanged(),
                sharedStore.state.map {
                    PairingParams(
                        role = it.pairing.role,
                        spaceId = it.pairing.spaceId,
                        readOnly = it.pairing.readOnly,
                        localDeviceId = it.localDeviceId,
                    )
                }.distinctUntilChanged(),
            ) { mqtt, pairing -> mqtt to pairing }
                .collectLatest { (mqtt, pairing) ->
                    sessionJob?.cancelAndJoin()
                    sessionJob = null
                    onlineDevices.clear()
                    _connected.value = false
                    _error.value = null

                    if (pairing.role == DeviceRole.NONE || pairing.readOnly) return@collectLatest
                    if (pairing.spaceId.isBlank()) {
                        _error.value = "Pair a device to start syncing."
                        return@collectLatest
                    }
                    if (!mqtt.url.startsWith("ws://") && !mqtt.url.startsWith("wss://")) {
                        _error.value = "Set an MQTT WebSocket URL starting with ws:// or wss://."
                        return@collectLatest
                    }

                    val config = SyncConfig(
                        url = mqtt.url,
                        username = mqtt.username,
                        password = mqtt.password,
                        spaceId = pairing.spaceId,
                        deviceId = pairing.localDeviceId,
                        role = pairing.role,
                    )
                    sessionJob = scope.launch { connectionLoop(config) }
                }
        }
        // Keep the application honest when there is no active pairing.
        _connected.value = false
    }

    private suspend fun connectionLoop(config: SyncConfig) {
        while (currentCoroutineContext().isActive) {
            try {
                runSession(config)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = mqttErrorMessage(e)
            } finally {
                _connected.value = false
                onlineDevices.clear()
            }
            delay(RECONNECT_DELAY_MS)
        }
    }

    private suspend fun runSession(config: SyncConfig) = withContext(Dispatchers.IO) {
        var client: MqttClient? = null
        val lost = CompletableDeferred<Unit>()
        try {
            val clientId = "ht-" + config.deviceId.filter { it.isLetterOrDigit() }.take(20)
            val next = MqttClient(config.url, clientId, MemoryPersistence())
            client = next
            next.setTimeToWait(10_000L)
            next.setCallback(object : MqttCallbackExtended {
                override fun connectComplete(reconnect: Boolean, serverURI: String?) = Unit

                override fun connectionLost(cause: Throwable?) {
                    _connected.value = false
                    if (isPairingActive()) {
                        _error.value = cause?.let { mqttErrorMessage(it) } ?: "MQTT connection lost."
                    }
                    lost.complete(Unit)
                }

                override fun messageArrived(topic: String?, message: MqttMessage?) {
                    if (topic == null || message == null) return
                    val payload = message.payload
                    scope.launch { handleMessage(topic, payload, config) }
                }

                override fun deliveryComplete(token: IMqttDeliveryToken?) = Unit
            })

            val presenceTopic = presenceTopic(config.spaceId, config.deviceId)
            val options = MqttConnectOptions().apply {
                isAutomaticReconnect = false
                isCleanSession = true
                connectionTimeout = 15
                keepAliveInterval = 30
                maxInflight = 20
                isHttpsHostnameVerificationEnabled = true
                if (config.username.isNotBlank()) userName = config.username
                if (config.password.isNotBlank()) password = config.password.toCharArray()
                setWill(
                    presenceTopic,
                    json.encodeToString(PresenceMessage(false, config.deviceId, deviceName)).toByteArray(),
                    1,
                    true,
                )
            }

            next.connect(options)
            _error.value = null
            next.subscribe(stateFilter(config.spaceId), 1)
            next.subscribe(presenceFilter(config.spaceId), 1)
            publishPresence(next, config, online = true)
            publishSnapshot(next, config, currentSnapshot(config))
            _connected.value = peerOnline()

            coroutineScope {
                val publishJob = launch {
                    combine(store.state, sharedStore.state) { local, shared ->
                        shared.toSnapshot(local, deviceName, sentAt = 0L)
                            .copy(spaceId = config.spaceId)
                    }
                        .debounce(250)
                        .distinctUntilChanged()
                        .collect { snapshot ->
                            runCatching {
                                publishSnapshot(next, config, snapshot.copy(sentAt = System.currentTimeMillis()))
                            }.onFailure { _error.value = it.message ?: "MQTT publish failed." }
                        }
                }
                try {
                    lost.await()
                } finally {
                    publishJob.cancel()
                }
            }
        } finally {
            _connected.value = false
            onlineDevices.clear()
            if (client?.isConnected == true) {
                runCatching { publishPresence(client, config, online = false) }
                runCatching { client.disconnectForcibly(1_000L, 1_000L, false) }
            }
            runCatching { client?.close() }
        }
    }

    private suspend fun handleMessage(topic: String, payload: ByteArray, config: SyncConfig) {
        val parts = topic.split('/')
        if (parts.size != 4 || parts[0] != "ht" || parts[1] != config.spaceId) return
        when (parts[2]) {
            "state" -> if (parts[3] != config.deviceId) handleState(payload, config)
            "presence" -> if (parts[3] != config.deviceId) handlePresence(payload, config)
        }
    }

    private suspend fun handleState(payload: ByteArray, config: SyncConfig) {
        val snapshot = runCatching {
            json.decodeFromString<SharedSnapshot>(payload.decodeToString())
        }.getOrNull() ?: return
        if (snapshot.protocolVersion != PROTOCOL_VERSION) return
        if (snapshot.spaceId != config.spaceId || snapshot.deviceId == config.deviceId) return
        if (!pairingMatches(config, sharedStore.state.value.pairing)) return
        if (!acceptsSnapshot(sharedStore.state.value.pairing, snapshot.deviceId, onlineDevices)) return

        // The main device owns the custom coin definitions. Import them once on
        // the agent and prune any local references to coins the main removed.
        if (config.role == DeviceRole.AGENT) {
            val local = store.state.value
            if (local.customCoins != snapshot.customCoins) {
                store.update { state -> state.withCustomCoins(snapshot.customCoins) }
            }
        }

        sharedStore.update { current ->
            // Re-check against the latest pairing: an unpair, a new partner, or
            // a new space may have happened while the message was queued.
            if (!pairingMatches(config, current.pairing)) return@update current
            if (!acceptsSnapshot(current.pairing, snapshot.deviceId, onlineDevices)) return@update current
            // The main owns the currency. Prune dangling references on both
            // sides: a stale snapshot must not reintroduce coins the main has
            // deleted, even if its item metadata is newer because of events.
            val coins = if (config.role == DeviceRole.AGENT) {
                snapshot.customCoins
            } else {
                store.state.value.customCoins
            }
            val merged = current.withCustomCoins(coins)
                .merge(snapshot)
                .withCustomCoins(coins)
            val pairing = peerPairing(merged.pairing, snapshot, onlineDevices)
            if (pairing == merged.pairing) merged else merged.copy(pairing = pairing)
        }
        _connected.value = peerOnline()
    }

    private suspend fun handlePresence(payload: ByteArray, config: SyncConfig) {
        val presence = runCatching {
            json.decodeFromString<PresenceMessage>(payload.decodeToString())
        }.getOrNull() ?: return
        if (presence.deviceId == config.deviceId) return
        if (!pairingMatches(config, sharedStore.state.value.pairing)) return

        if (presence.online) onlineDevices.add(presence.deviceId) else onlineDevices.remove(presence.deviceId)

        sharedStore.update { current ->
            val pair = current.pairing
            if (!pairingMatches(config, pair) || pair.role != DeviceRole.MAIN) {
                current
            } else {
                val currentPeer = pair.peerDeviceId
                val accept = currentPeer.isBlank() ||
                    currentPeer == presence.deviceId ||
                    (currentPeer !in onlineDevices && presence.online)
                if (!accept) {
                    current
                } else {
                    current.copy(
                        pairing = pair.copy(
                            peerDeviceId = presence.deviceId,
                            peerName = presence.deviceName.ifBlank { pair.peerName },
                        ),
                    )
                }
            }
        }
        _connected.value = peerOnline()
    }

    private fun pairingMatches(config: SyncConfig, pairing: PairingInfo): Boolean =
        !pairing.readOnly && pairing.role == config.role && pairing.spaceId == config.spaceId

    private fun acceptsSnapshot(
        pairing: PairingInfo,
        deviceId: String,
        online: Set<String>,
    ): Boolean = when (pairing.role) {
        DeviceRole.NONE -> false
        DeviceRole.AGENT -> pairing.peerDeviceId.isBlank() || pairing.peerDeviceId == deviceId
        DeviceRole.MAIN -> pairing.peerDeviceId.isBlank() ||
            pairing.peerDeviceId == deviceId ||
            (pairing.peerDeviceId !in online && deviceId in online)
    }

    private fun peerPairing(
        pairing: PairingInfo,
        snapshot: SharedSnapshot,
        online: Set<String>,
    ): PairingInfo {
        if (pairing.role == DeviceRole.AGENT) {
            if (pairing.peerDeviceId == snapshot.deviceId && pairing.peerName == snapshot.deviceName) {
                return pairing
            }
            return pairing.copy(
                peerDeviceId = snapshot.deviceId,
                peerName = snapshot.deviceName.ifBlank { pairing.peerName },
            )
        }
        if (pairing.role != DeviceRole.MAIN) return pairing

        val currentPeer = pairing.peerDeviceId
        val accept = currentPeer.isBlank() ||
            currentPeer == snapshot.deviceId ||
            (currentPeer !in online && snapshot.deviceId in online)
        if (!accept) return pairing
        if (currentPeer == snapshot.deviceId && pairing.peerName == snapshot.deviceName) return pairing
        return pairing.copy(
            peerDeviceId = snapshot.deviceId,
            peerName = snapshot.deviceName.ifBlank { pairing.peerName },
        )
    }

    private fun peerOnline(): Boolean {
        val pairing = sharedStore.state.value.pairing
        if (pairing.role == DeviceRole.NONE || pairing.readOnly) return false
        val peer = pairing.peerDeviceId
        return if (peer.isNotBlank()) peer in onlineDevices else onlineDevices.isNotEmpty()
    }

    private fun isPairingActive(): Boolean {
        val pairing = sharedStore.state.value.pairing
        return pairing.role != DeviceRole.NONE && !pairing.readOnly && pairing.spaceId.isNotBlank()
    }

    private fun currentSnapshot(config: SyncConfig): SharedSnapshot =
        sharedStore.state.value.toSnapshot(store.state.value, deviceName)
            .copy(spaceId = config.spaceId)

    private fun publishSnapshot(client: MqttClient, config: SyncConfig, snapshot: SharedSnapshot) {
        val message = MqttMessage(json.encodeToString(snapshot).toByteArray()).apply {
            qos = 1
            isRetained = true
        }
        client.publish(stateTopic(config.spaceId, config.deviceId), message)
    }

    private fun publishPresence(client: MqttClient, config: SyncConfig, online: Boolean) {
        val message = MqttMessage(
            json.encodeToString(PresenceMessage(online, config.deviceId, deviceName)).toByteArray(),
        ).apply {
            qos = 1
            isRetained = true
        }
        client.publish(presenceTopic(config.spaceId, config.deviceId), message)
    }

    private fun mqttErrorMessage(error: Throwable): String {
        val mqtt = error as? MqttException
        val causeText = generateSequence(error) { it.cause }
            .mapNotNull { it.message }
            .joinToString(" ")
        return when {
            mqtt?.reasonCode == MqttException.REASON_CODE_FAILED_AUTHENTICATION.toInt() ||
                mqtt?.reasonCode == MqttException.REASON_CODE_NOT_AUTHORIZED.toInt() ||
                causeText.contains("Already connected", ignoreCase = true) ->
                "MQTT authentication failed. Check the username and password."
            mqtt?.reasonCode == MqttException.REASON_CODE_SUBSCRIBE_FAILED.toInt() ->
                "MQTT broker rejected the shared-space topic subscription. Check the broker ACL."
            else -> error.message ?: "MQTT connection failed."
        }
    }

    private fun stateTopic(spaceId: String, deviceId: String) = "ht/$spaceId/state/$deviceId"
    private fun stateFilter(spaceId: String) = "ht/$spaceId/state/+"
    private fun presenceTopic(spaceId: String, deviceId: String) = "ht/$spaceId/presence/$deviceId"
    private fun presenceFilter(spaceId: String) = "ht/$spaceId/presence/+"

    private companion object {
        const val PROTOCOL_VERSION = 1
        const val RECONNECT_DELAY_MS = 5_000L
    }
}

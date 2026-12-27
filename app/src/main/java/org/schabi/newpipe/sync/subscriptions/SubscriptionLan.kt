package org.schabi.newpipe.sync.subscriptions

import android.content.Context
import android.net.Network
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.system.ErrnoException
import android.system.OsConstants
import android.util.Log
import org.java_websocket.WebSocket
import org.java_websocket.client.WebSocketClient
import org.java_websocket.drafts.Draft_6455
import org.java_websocket.handshake.ClientHandshake
import org.java_websocket.handshake.ServerHandshake
import org.java_websocket.protocols.Protocol
import org.java_websocket.server.WebSocketServer
import org.json.JSONObject
import org.schabi.newpipe.BuildConfig
import org.schabi.newpipe.NewPipeDatabase
import org.schabi.newpipe.R
import org.schabi.newpipe.sync.settings.SettingsExchange
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URI
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.net.ssl.SSLException
import javax.net.ssl.SSLParameters

internal data class DiscoveredSubscriptionPeer(
    val id: String,
    val name: String,
    val addresses: List<InetAddress>,
    val port: Int,
    val serviceName: String,
    val network: Network? = null
)

private val NsdServiceInfo.lanNetwork: Network?
    get() = if (Build.VERSION.SDK_INT >= 33) network else null

@Suppress("DEPRECATION")
private fun NsdServiceInfo.lanAddresses(): List<InetAddress> {
    val hosts = if (Build.VERSION.SDK_INT >= 34) hostAddresses else listOfNotNull(host)
    // Some TVs advertise a link-local IPv6 address ahead of a reachable IPv4 address.
    // Bound the wait to four connection attempts even for a large advertisement.
    return hosts.distinct().sortedByDescending { it is Inet4Address }.take(4)
}

internal class SubscriptionLan(
    private val context: Context,
    private val session: SyncSession,
    private val tls: SubscriptionTls,
    private val onDevices: (List<DiscoveredSubscriptionPeer>) -> Unit,
    private val onStatus: (String) -> Unit,
    private val onPairing: (String, String, (Boolean, Boolean) -> Unit) -> Unit,
    store: SubscriptionSyncStore? = null,
    private val bindAddress: InetSocketAddress = InetSocketAddress(0),
    val pairingOnly: Boolean = false,
    private val onPaired: () -> Unit = {},
    private val settingsAccess: ((String) -> Boolean)? = null,
    private val onSettings: (String) -> Unit = {},
    private val subscriptionAccess: ((String) -> Boolean)? = null,
    private val onSubscriptions: (String) -> Unit = {}
) : AutoCloseable {
    private val store by lazy { store ?: SubscriptionSyncStore(NewPipeDatabase.getInstance(context)) }
    private val discoveryType = if (settingsAccess != null) "_leadpipe-prefs._tcp." else SERVICE
    private val main = Handler(Looper.getMainLooper())
    private val nsd by lazy { context.getSystemService(Context.NSD_SERVICE) as NsdManager }
    private val exchanges = ConcurrentHashMap<WebSocket, Exchange>()
    private val pairingActions = Executors.newSingleThreadExecutor()
    private val devices = LinkedHashMap<String, DiscoveredSubscriptionPeer>()
    private val resolves = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    @Volatile private var closed = false
    @Volatile private var pairUntil = 0L
    @Volatile private var registration: NsdManager.RegistrationListener? = null
    private val clients = ConcurrentHashMap<String, WebSocketClient>()

    private val server = object : WebSocketServer(bindAddress, 2, listOf(draft())) {
        override fun onStart() {
            if (bindAddress.address.isLoopbackAddress) return
            val serverPort = this.port
            val service = NsdServiceInfo().apply {
                serviceName = "LeadPipe-" + session.deviceId.take(8)
                serviceType = discoveryType
                port = serverPort
                setAttribute("id", session.deviceId)
                setAttribute("name", Build.MODEL)
                setAttribute("pair", if (pairingOnly) "1" else "0")
            }
            main.post { if (!closed) advertise(service) }
        }

        override fun onOpen(conn: WebSocket, handshake: ClientHandshake) {
            if (closed) {
                conn.close()
                return
            }
            exchanges[conn] = Exchange(conn, null, false)
        }

        override fun onMessage(conn: WebSocket, message: String) {
            exchanges[conn]?.accept(message)
        }

        override fun onClose(conn: WebSocket, code: Int, reason: String?, remote: Boolean) {
            exchanges.remove(conn)?.disconnected()
        }

        override fun onError(conn: WebSocket?, ex: Exception) {
            if (conn == null && !closed) status("The LAN listener could not start.")
        }
    }.apply {
        connectionLostTimeout = 30
        setWebSocketFactory(tls.server { !closed &&
            (if (pairingOnly) canPair() else SubscriptionSync.knowsPin(context, it)) })
    }

    private val discovery = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) = Unit
        override fun onDiscoveryStopped(serviceType: String) = Unit
        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            status("LAN discovery failed ($errorCode).")
        }
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
            main.post { if (!closed) { resolves.addLast(serviceInfo); resolveNext() } }
        }
        override fun onServiceLost(serviceInfo: NsdServiceInfo) {
            main.post {
                val network = serviceInfo.lanNetwork
                resolves.removeAll { it.serviceName == serviceInfo.serviceName &&
                    (network == null || it.lanNetwork == network) }
                devices.values.removeAll { it.serviceName == serviceInfo.serviceName &&
                    (network == null || it.network == network) }
                if (!closed) onDevices(devices.values.toList())
            }
        }
    }

    val port: Int get() = server.port

    fun start() {
        server.start()
        if (!bindAddress.address.isLoopbackAddress) {
            nsd.discoverServices(discoveryType, NsdManager.PROTOCOL_DNS_SD, discovery)
        }
    }

    private fun advertise(service: NsdServiceInfo) {
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                status("LAN advertisement failed ($errorCode).")
            }
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        registration = listener
        runCatching { nsd.registerService(service, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onFailure { status("LAN advertisement failed.") }
    }

    @Suppress("DEPRECATION")
    private fun resolveNext() {
        if (resolving || closed) return
        val pending = resolves.peekFirst() ?: return
        resolving = true
        val listener = object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                main.post { resolves.remove(pending); resolving = false; resolveNext() }
            }

            override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                main.post {
                    resolving = false
                    if (closed) return@post
                    // A service can be lost while Android is resolving it.
                    if (!resolves.remove(pending)) {
                        resolveNext()
                        return@post
                    }
                    val id = serviceInfo.attributes["id"]?.decodeToString()
                    val addresses = serviceInfo.lanAddresses()
                    // A device may be open for pairing while foreground sync is active.
                    // Older versions advertised only one endpoint.
                    val pair = serviceInfo.attributes["pair"]?.decodeToString()
                    if ((pair == null || (pair == "1") == pairingOnly)
                        && id != null && id != session.deviceId && SubscriptionSnapshot.validOrigin(id)
                        && addresses.isNotEmpty() && serviceInfo.port in 1..65535) {
                        val name = serviceInfo.attributes["name"]?.decodeToString()
                            ?.take(100) ?: serviceInfo.serviceName
                        devices[id] = DiscoveredSubscriptionPeer(id, name, addresses, serviceInfo.port,
                            serviceInfo.serviceName, serviceInfo.lanNetwork ?: pending.lanNetwork)
                        onDevices(devices.values.toList())
                    }
                    resolveNext()
                }
            }
        }
        try {
            nsd.resolveService(pending, listener)
        } catch (failure: RuntimeException) {
            resolves.remove(pending)
            resolving = false
            status("Could not resolve a nearby device.")
            main.post { resolveNext() }
        }
    }

    fun allowPairing() {
        check(pairingOnly && settingsAccess == null)
        pairUntil = SystemClock.elapsedRealtime() + PAIR_WINDOW
        status("Ready to pair for two minutes.")
    }

    private fun canPair() = SystemClock.elapsedRealtime() < pairUntil

    fun connect(device: DiscoveredSubscriptionPeer) {
        check(!closed)
        val peer = SubscriptionSync.peer(context, device.id)
        check(pairingOnly == (peer == null)) { "Choose an unpaired device to pair or a paired device to sync." }
        val slot = if (pairingOnly) "" else device.id
        clients.remove(slot)?.close()
        status("Connecting to ${device.name}…")
        connectAddress(device, peer, slot, 0)
    }

    private fun connectAddress(
        device: DiscoveredSubscriptionPeer, peer: SubscriptionPeer?, slot: String, index: Int
    ) {
        val host = device.addresses[index]
        val address = URI("wss", null, host.hostAddress!!.substringBefore('%'), device.port, "/", null, null)
        val client = object : WebSocketClient(address, draft(), null, 4000) {
            lateinit var exchange: Exchange
            @Volatile private var failure: Exception? = null

            // The TrustManager checks the device key. LAN addresses can change after pairing.
            override fun onSetSSLParameters(sslParameters: SSLParameters) = Unit

            override fun onOpen(handshakedata: ServerHandshake) {
                if (closed || clients[slot] !== this) {
                    close()
                    return
                }
                exchange = Exchange(this, device.id, pairingOnly)
                exchanges[this] = exchange
                exchange.start(peer)
            }

            override fun onMessage(message: String) {
                if (::exchange.isInitialized) exchange.accept(message)
            }

            override fun onClose(code: Int, reason: String?, remote: Boolean) {
                val opened = exchanges.remove(this)
                val cause = failure
                main.post {
                    val current = clients.remove(slot, this) && !closed
                    if (opened != null) {
                        opened.disconnected(current)
                        return@post
                    }
                    if (!current) return@post
                    // Retry only a failed transport connection. Never restart an exchange,
                    // retry a certificate rejection or replace a newer attempt.
                    if ((cause is SocketException || cause is SocketTimeoutException) &&
                        socket?.isConnected != true && index < device.addresses.lastIndex) {
                        connectAddress(device, peer, slot, index + 1)
                        return@post
                    }
                    val message = if (pairingOnly) pairingFailure(cause) else R.string.cast_connect_failed
                    onStatus(context.getString(message, device.name))
                }
            }

            override fun onError(ex: Exception) {
                failure = ex
                if (BuildConfig.DEBUG && !closed) Log.d("SubscriptionLan", "Connection error", ex)
            }
        }
        client.setSocketFactory(tls.client(peer?.pin))
        // Java-WebSocket resolves after creating the TLS socket and before connecting it.
        // Preserve the discovery network and the scope on IPv6 addresses.
        client.setDnsResolver {
            device.network?.bindSocket(client.socket)
            host
        }
        clients[slot] = client
        client.connect()
    }

    private fun status(message: String) {
        main.post { if (!closed) onStatus(message) }
    }

    override fun close() {
        closed = true
        clients.values.forEach { it.close() }
        clients.clear()
        registration?.let { runCatching { nsd.unregisterService(it) } }
        if (!bindAddress.address.isLoopbackAddress) runCatching { nsd.stopServiceDiscovery(discovery) }
        pairingActions.shutdownNow()
        Thread({ runCatching { server.stop(500) } }, "LeadPipe subscription listener shutdown").start()
    }

    private inner class Exchange(
        private val socket: WebSocket,
        private val expected: String?,
        private var pairing: Boolean
    ) {
        private val settings = settingsAccess?.let { enabled ->
            SettingsExchange(context, session.deviceId, expected,
                { tls.peerPin(socket) }, { !closed && enabled(it) },
                { socket.send(it.toString()) }) { id ->
                finished = true
                main.removeCallbacks(timeout)
                main.post { if (!closed) onSettings(id) }
                if (expected != null) socket.close()
            }
        }
        private var remoteId: String? = null
        private var remotePin: String? = null
        private var remoteName = ""
        private var allowRemote = false
        private var grant: SubscriptionPeer? = null
        private var library: String? = null
        private var sendSnapshot = false
        private var receiveSnapshot = false
        private var receivedSnapshot = false
        private var localApproved = false
        private var remoteApproved = false
        private var localDone = false
        private var remoteDone = false
        private var finished = false
        private var skipped = 0
        private val timeout = Runnable {
            if (socket.isOpen) socket.close(1008, "Subscription session timed out")
        }

        init {
            main.postDelayed(timeout, if (expected == null || pairing) PAIR_WINDOW else 45_000L)
        }

        @Synchronized
        fun start(peer: SubscriptionPeer?) = attempt {
            if (settings != null) return@attempt settings.start()
            send("hello") {
                put("id", session.deviceId)
                put("name", Build.MODEL)
                put("pair", pairing)
                // Older clients must never interpret a shared library as ordinary Combine.
                put("send", peer?.send == true && peer.library == null && !peer.once)
                put("receive", peer?.receive == true && peer.library == null && !peer.once)
                put("library", peer?.library)
                put("copy", peer?.sharing?.takeIf { peer.once }?.name)
            }
        }

        @Synchronized
        fun accept(message: String) = attempt {
            check(!closed)
            val frame = JSONObject(message)
            if (settings != null) return@attempt settings.accept(frame)
            when (frame.getString("t")) {
                "hello" -> {
                    check(expected == null && remoteId == null)
                    pairing = frame.getBoolean("pair")
                    check(pairing == pairingOnly) { "Open the same pairing or sync screen on both devices." }
                    identify(frame)
                    val peer = pairedPeer()
                    if (pairing) check(canPair() && peer == null) { "Enable pairing on the receiving device." }
                    else check(peer != null) { "Pair this device before syncing." }
                    if (!pairing) negotiate(requireNotNull(peer), frame)
                    send("welcome") {
                        put("id", session.deviceId)
                        put("name", Build.MODEL)
                        put("library", peer?.library)
                        put("copy", peer?.sharing?.takeIf { peer.once }?.name)
                        put("send", sendSnapshot)
                        put("receive", receiveSnapshot)
                    }
                    proceed()
                }
                "welcome" -> {
                    check(expected != null && remoteId == null)
                    identify(frame)
                    if (!pairing) {
                        val peer = requireNotNull(pairedPeer())
                        negotiate(peer, frame)
                    }
                    proceed()
                }
                "approve" -> {
                    check(pairing && remoteId != null && !remoteApproved)
                    remoteApproved = true
                    completePair()
                }
                "subscriptions" -> {
                    check(!pairing && receiveSnapshot && !receivedSnapshot && !remoteDone)
                    val transfer = SubscriptionTransfer.read(frame, library)
                    check(!closed)
                    SubscriptionSync.receive(context, session, requireNotNull(grant), transfer, store)
                    receivedSnapshot = true
                    done()
                }
                "done" -> {
                    check(remoteId != null && !remoteDone)
                    check(if (pairing) remoteApproved else !receiveSnapshot || receivedSnapshot)
                    remoteDone = true
                    complete()
                }
                "error" -> {
                    finished = true
                    status("The peer declined pairing or could not sync.")
                    socket.close()
                }
                else -> error("Unsupported LAN subscription message")
            }
        }

        private fun negotiate(peer: SubscriptionPeer, frame: JSONObject) {
            check(subscriptionAccess?.invoke(peer.id) != false) { "Open subscription sync on the other device." }
            grant = peer
            val other = frame.optString("library")
            val copy = frame.optString("copy")
            when {
                peer.library != null || other.isNotEmpty() -> {
                    check(peer.library != null && SubscriptionSnapshot.validOrigin(other) && copy.isEmpty()) {
                        "Choose Shared library on both devices."
                    }
                    // A new relationship on either side starts with a union, never old removals.
                    library = peer.library + ":" + other
                    sendSnapshot = true
                    receiveSnapshot = true
                }
                peer.once || copy.isNotEmpty() -> {
                    check(peer.once && copy == (if (peer.send) "COPY_IN" else "COPY_OUT")) {
                        "Choose Send a copy on one device and Receive a copy on the other."
                    }
                    sendSnapshot = peer.send
                    receiveSnapshot = peer.receive
                }
                else -> {
                    sendSnapshot = peer.send && frame.getBoolean("receive")
                    receiveSnapshot = peer.receive && frame.getBoolean("send")
                }
            }
        }

        private fun identify(frame: JSONObject) {
            val id = frame.getString("id")
            check(SubscriptionSnapshot.validOrigin(id) && id != session.deviceId &&
                (expected == null || expected == id)) { "Unexpected device identity" }
            remoteId = id
            remoteName = frame.optString("name").filterNot(Char::isISOControl).take(64)
            remotePin = tls.peerPin(socket)
        }

        private fun pairedPeer(): SubscriptionPeer? {
            val stored = SubscriptionSync.peer(context, requireNotNull(remoteId)) ?: return null
            check(stored.pin == remotePin) { "This device's key changed. Forget it before pairing again." }
            return stored
        }

        private fun proceed() {
            if (pairing) {
                val code = tls.verificationCode(requireNotNull(remotePin))
                main.post {
                    if (!closed && socket.isOpen) onPairing(remoteName.ifBlank { requireNotNull(remoteId).take(8) }, code) { approved, remote ->
                        if (!closed) runCatching { pairingActions.execute { decide(approved, remote) } }
                    }
                }
                return
            }
            if (sendSnapshot) {
                val outgoing = SubscriptionSync.outgoing(context, session, store, requireNotNull(grant), library)
                check(!closed && pairedPeer() == grant) { "Sending is disabled for this peer." }
                skipped = outgoing.skipped
                send("subscriptions") { outgoing.transfer.write(this) }
            }
            if (!receiveSnapshot) done()
        }

        @Synchronized
        private fun decide(approve: Boolean, remote: Boolean) = attempt {
            check(approve && !closed && socket.isOpen && !localApproved) { "Pairing declined." }
            allowRemote = remote
            localApproved = true
            send("approve")
            completePair()
        }

        private fun completePair() {
            if (localApproved && remoteApproved && !localDone) {
                check(!closed && socket.isOpen)
                SubscriptionSync.addPair(context, session,
                    SubscriptionPeer(requireNotNull(remoteId), requireNotNull(remotePin), send = false, receive = false,
                        name = remoteName, allowRemote = allowRemote))
                pairUntil = 0
                done()
            }
        }

        private fun done() {
            localDone = true
            send("done")
            complete()
        }

        private fun complete() {
            if (!localDone || !remoteDone) return
            if (!pairing && (sendSnapshot || receiveSnapshot)) {
                val peer = requireNotNull(grant)
                if (peer.once && peer.send) SubscriptionSync.sentCopy(context, session, peer)
                main.post { if (!closed) onSubscriptions(peer.id) }
            }
            finished = true
            main.removeCallbacks(timeout)
            status(when {
                pairing -> "Device paired. Manage access under Paired devices."
                !sendSnapshot && !receiveSnapshot -> "Neither device allowed a subscription transfer."
                skipped > 0 -> "LAN sync complete. Skipped $skipped unsupported subscriptions."
                else -> "LAN subscription sync complete."
            })
            if (expected != null) socket.close()
            if (pairing) main.post { if (!closed) onPaired() }
        }

        @Synchronized
        fun disconnected(report: Boolean = true) {
            main.removeCallbacks(timeout)
            if (report && !finished) status(if (settings != null) context.getString(R.string.sync_peer_failed)
                else "The LAN subscription session ended before it completed.")
        }

        private inline fun attempt(block: () -> Unit) {
            if (finished) return
            try {
                block()
            } catch (error: Exception) {
                finished = true
                main.removeCallbacks(timeout)
                status(if (settings != null && error !is IllegalStateException)
                    context.getString(R.string.sync_peer_failed) else error.message ?: "LAN subscription sync failed.")
                runCatching { send("error") }
                socket.close(1008, "Subscription exchange refused")
            }
        }

        private fun send(type: String, build: JSONObject.() -> Unit = {}) =
            socket.send(JSONObject().put("t", type).apply(build).toString())
    }

    private fun draft() = Draft_6455(emptyList(), listOf(Protocol(
        if (settingsAccess != null) "leadpipe-settings.v1" else "leadpipe-subs.v1"
    )), SubscriptionSnapshot.MAX_BYTES * 3 + 16_384)

    companion object {
        // Android wraps both ECONNREFUSED and ENETUNREACH in ConnectException.
        // Report the cause without exposing host addresses or raw exceptions in the UI.
        internal fun pairingFailure(error: Exception?): Int {
            if (error is SSLException) return R.string.device_secure_connection_failed
            val errno = generateSequence<Throwable>(error) { it.cause }
                .take(6).filterIsInstance<ErrnoException>().firstOrNull()?.errno
            return when (errno) {
                OsConstants.EACCES, OsConstants.EPERM -> R.string.device_network_denied
                OsConstants.ECONNREFUSED -> R.string.device_connection_refused
                OsConstants.ENETUNREACH, OsConstants.EHOSTUNREACH -> R.string.device_no_route
                else -> when (error) {
                    is SecurityException -> R.string.device_network_denied
                    is SocketException, is SocketTimeoutException -> R.string.device_unreachable
                    else -> R.string.device_handshake_failed
                }
            }
        }

        private const val SERVICE = "_leadpipe-subs._tcp."
        private const val PAIR_WINDOW = 120_000L
    }
}

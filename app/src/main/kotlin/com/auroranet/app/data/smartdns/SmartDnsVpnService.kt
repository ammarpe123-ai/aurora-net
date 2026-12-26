package com.auroranet.app.data.smartdns

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.auroranet.app.MainActivity
import com.auroranet.app.R
import com.auroranet.app.core.smartdns.DnsMessage
import com.auroranet.app.core.smartdns.DnsPacket
import com.auroranet.app.core.smartdns.DnsPacketCodec
import com.auroranet.app.core.smartdns.DnsTransport
import com.auroranet.app.core.smartdns.PacketParse
import com.auroranet.app.core.smartdns.SmartDnsConnection
import com.auroranet.app.core.smartdns.SmartDnsError
import com.auroranet.app.core.smartdns.SmartDnsRuntimeState
import com.auroranet.app.core.smartdns.SmartDnsTunnelPlan
import com.auroranet.app.core.smartdns.TcpDnsRelay
import com.auroranet.app.core.smartdns.TcpFlowKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * DNS-only VpnService.
 *
 * The tunnel has no default route. Android is given two virtual resolver addresses and host routes
 * for exactly those addresses, so only DNS sent to them enters the tunnel. UDP and TCP DNS are
 * relayed to the selected resolver over DNS-over-TLS. No other traffic is read, proxied or changed.
 */
class SmartDnsVpnService : VpnService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tcpLock = Any()
    private val writeLock = Any()
    private val relay = TcpDnsRelay()
    private val templates = ConcurrentHashMap<TcpFlowKey, DnsPacket>()
    private val udpPermits = Semaphore(MAX_CONCURRENT_UDP)
    private val dnsRequests = com.auroranet.app.core.smartdns.DnsRequestCoordinator()
    private val queries = AtomicLong()
    private val failures = AtomicLong()

    @Volatile private var host: String? = null
    @Volatile private var providerId: String? = null
    @Volatile private var upstream: DotResolverClient? = null
    @Volatile private var tun: ParcelFileDescriptor? = null
    @Volatile private var output: FileOutputStream? = null
    @Volatile private var connectedSince: Long? = null
    @Volatile private var upstreamHealthy = false
    @Volatile private var networkAvailable = true
    @Volatile private var lastError: SmartDnsError? = null
    @Volatile private var stopping = false
    @Volatile private var failed = false
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var readJob: Job? = null
    private var startJob: Job? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown()
            return START_NOT_STICKY
        }
        if (intent?.action != ACTION_START) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (tun != null || stopping || startJob?.isActive == true) return START_NOT_STICKY

        val requestedHost = intent.getStringExtra(EXTRA_HOST)?.trim().orEmpty()
        val requestedProvider = intent.getStringExtra(EXTRA_PROVIDER).orEmpty()
        val addresses = intent.getStringArrayExtra(EXTRA_ADDRESSES)?.toList().orEmpty()
        if (requestedHost.isEmpty() || addresses.isEmpty()) {
            fail(SmartDnsError.RESOLVER_UNRESOLVED)
            return START_NOT_STICKY
        }

        host = requestedHost
        providerId = requestedProvider
        failed = false
        stopping = false
        lastError = null
        try {
            startForegroundNotification(requestedHost)
        } catch (e: Exception) {
            fail(SmartDnsError.BUILD_FAILED)
            return START_NOT_STICKY
        }
        if (anotherVpnActive()) {
            fail(SmartDnsError.OTHER_VPN)
            return START_NOT_STICKY
        }
        publish(SmartDnsConnection.CONNECTING)

        startJob = scope.launch {
            runTunnel(requestedHost, addresses)
        }
        return START_NOT_STICKY
    }

    private suspend fun runTunnel(selectedHost: String, addresses: List<String>) {
        try {
            val built = establishTunnel()
            if (built == null) {
                fail(SmartDnsError.BUILD_FAILED)
                return
            }
            tun = built
            output = FileOutputStream(built.fileDescriptor)
            val client = DotResolverClient(selectedHost, addresses, protector = { socket -> protect(socket) })
            upstream = client
            client.connect()
            // A TLS handshake alone is not a working resolver. Prove one real query resolves before
            // reporting Connected, so the UI never shows a tunnel that cannot answer DNS.
            if (!client.selfTest()) {
                client.close()
                fail(SmartDnsError.UPSTREAM_UNREACHABLE)
                return
            }
            connectedSince = System.currentTimeMillis()
            upstreamHealthy = true
            lastError = null
            publish(SmartDnsConnection.CONNECTED)
            registerNetworkCallback()
            readLoop(built)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SmartDnsUpstreamException) {
            fail(
                if (e.message == "tls" || e.message == "hostname_mismatch") {
                    SmartDnsError.TLS_FAILED
                } else {
                    SmartDnsError.UPSTREAM_UNREACHABLE
                },
            )
        } catch (e: SecurityException) {
            fail(SmartDnsError.BUILD_FAILED)
        } catch (e: Exception) {
            if (!stopping) fail(SmartDnsError.UNKNOWN)
        }
    }

    private fun establishTunnel(): ParcelFileDescriptor? {
        val builder = Builder()
            .setSession(getString(R.string.smart_dns_notification_title))
            .setMtu(SmartDnsTunnelPlan.MTU)
            .addAddress(SmartDnsTunnelPlan.IPV4_LOCAL_TEXT, 32)
            .addDnsServer(SmartDnsTunnelPlan.IPV4_DNS_TEXT)
            .addRoute(SmartDnsTunnelPlan.IPV4_DNS_TEXT, 32)
            .addAddress(SmartDnsTunnelPlan.IPV6_LOCAL_TEXT, 128)
            .addDnsServer(SmartDnsTunnelPlan.IPV6_DNS_TEXT)
            .addRoute(SmartDnsTunnelPlan.IPV6_DNS_TEXT, 128)
            .setBlocking(true)
        return builder.establish()
    }

    private fun readLoop(tunnel: ParcelFileDescriptor) {
        readJob = scope.launch {
            FileInputStream(tunnel.fileDescriptor).use { input ->
                val buffer = ByteArray(MAX_PACKET)
                while (!stopping) {
                    val read = try {
                        input.read(buffer)
                    } catch (e: IOException) {
                        if (!stopping) fail(SmartDnsError.UNKNOWN)
                        return@use
                    }
                    if (read <= 0) break
                    handlePacket(buffer, read)
                }
            }
        }
    }

    private fun handlePacket(buffer: ByteArray, length: Int) {
        val packet = (DnsPacketCodec.parse(buffer, length) as? PacketParse.Success)?.packet ?: return
        if (packet.destinationPort != SmartDnsTunnelPlan.DNS_PORT) return
        if (!SmartDnsTunnelPlan.isVirtualDns(packet.destination)) return
        when (packet.transport) {
            DnsTransport.UDP -> handleUdp(packet)
            DnsTransport.TCP -> handleTcp(packet)
        }
    }

    private fun handleUdp(packet: DnsPacket) {
        if (packet.payload.size < DnsMessage.MIN_MESSAGE_BYTES) return
        if (DnsMessage.isResponse(packet.payload)) return
        if (!udpPermits.tryAcquire()) {
            val busy = DnsMessage.errorResponse(packet.payload) ?: return
            DnsPacketCodec.buildUdpResponse(packet, busy)?.let(::writeTunnel)
            return
        }
        scope.launch {
            try {
                val answer = queryUpstream(packet.payload)
                val message = when {
                    answer == null -> DnsMessage.errorResponse(packet.payload)
                    answer.size > MAX_UDP_DNS_RESPONSE -> DnsMessage.truncatedResponse(packet.payload)
                    else -> answer
                } ?: return@launch
                val response = DnsPacketCodec.buildUdpResponse(packet, message) ?: return@launch
                writeTunnel(response)
            } finally {
                udpPermits.release()
            }
        }
    }

    private fun handleTcp(packet: DnsPacket) {
        val now = System.currentTimeMillis()
        val result = synchronized(tcpLock) {
            relay.expire(now)
            relay.handle(packet, now)
        }
        val key = result.key ?: return
        if (templates.size > MAX_TRACKED_TEMPLATES) templates.clear()
        templates[key] = packet
        result.segments.forEach { segment ->
            DnsPacketCodec.buildTcpPacket(packet, segment)?.let(::writeTunnel)
        }
        result.queries.forEach { query ->
            scope.launch {
                val answer = queryUpstream(query)
                val message = answer ?: DnsMessage.errorResponse(query) ?: return@launch
                val segments = synchronized(tcpLock) {
                    relay.onResponse(key, message, System.currentTimeMillis())
                }
                val template = templates[key] ?: packet
                segments.forEach { segment ->
                    DnsPacketCodec.buildTcpPacket(template, segment)?.let(::writeTunnel)
                }
            }
        }
    }

    private suspend fun queryUpstream(query: ByteArray): ByteArray? {
        val client = upstream ?: return null
        return try {
            val answer = dnsRequests.resolve(query) { request -> client.query(request) }
            if (answer == null) {
                failures.incrementAndGet()
                upstreamHealthy = false
                lastError = SmartDnsError.UPSTREAM_UNREACHABLE
                publish(SmartDnsConnection.CONNECTED)
            } else {
                queries.incrementAndGet()
                upstreamHealthy = true
                lastError = null
                publish(SmartDnsConnection.CONNECTED)
            }
            answer
        } catch (e: SmartDnsUpstreamException) {
            failures.incrementAndGet()
            upstreamHealthy = false
            lastError = if (e.message == "tls" || e.message == "hostname_mismatch") {
                SmartDnsError.TLS_FAILED
            } else {
                SmartDnsError.UPSTREAM_UNREACHABLE
            }
            publish(SmartDnsConnection.CONNECTED)
            null
        } catch (e: Exception) {
            failures.incrementAndGet()
            upstreamHealthy = false
            lastError = SmartDnsError.UPSTREAM_UNREACHABLE
            publish(SmartDnsConnection.CONNECTED)
            null
        }
    }

    private fun writeTunnel(packet: ByteArray) {
        val stream = output ?: return
        try {
            synchronized(writeLock) { stream.write(packet) }
        } catch (e: IOException) {
            if (!stopping) fail(SmartDnsError.UNKNOWN)
        }
    }

    private fun registerNetworkCallback() {
        val manager = getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                networkAvailable = true
                if (lastError == SmartDnsError.NETWORK_LOST) lastError = null
                publish(SmartDnsConnection.CONNECTED)
            }

            override fun onLost(network: Network) {
                val online = hasInternet()
                networkAvailable = online
                lastError = if (online) null else SmartDnsError.NETWORK_LOST
                publish(SmartDnsConnection.CONNECTED)
            }
        }
        networkCallback = callback
        runCatching { manager.registerDefaultNetworkCallback(callback) }
    }

    override fun onRevoke() {
        lastError = SmartDnsError.REVOKED
        failed = true
        publish(SmartDnsConnection.ERROR)
        shutdown()
    }

    override fun onDestroy() {
        shutdown()
        if (!failed) publish(SmartDnsConnection.IDLE)
        super.onDestroy()
    }

    private fun fail(error: SmartDnsError) {
        failed = true
        lastError = error
        publish(SmartDnsConnection.ERROR)
        shutdown()
    }

    private fun shutdown() {
        if (stopping) return
        stopping = true
        scope.cancel()
        runCatching { readJob?.cancel() }
        runCatching { output?.close() }
        runCatching { tun?.close() }
        output = null
        tun = null
        upstream?.close()
        upstream = null
        runCatching {
            networkCallback?.let {
                getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(it)
            }
        }
        networkCallback = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun publish(connection: SmartDnsConnection) {
        SmartDnsBridge.update(
            SmartDnsRuntimeState(
                connection = connection,
                host = host,
                providerId = providerId,
                error = lastError,
                connectedSinceMillis = connectedSince,
                queries = queries.get(),
                failures = failures.get(),
                upstreamHealthy = upstreamHealthy,
                networkAvailable = networkAvailable,
            ),
        )
    }

    private fun hasInternet(): Boolean = runCatching {
        val manager = getSystemService(ConnectivityManager::class.java) ?: return false
        val active = manager.activeNetwork ?: return false
        manager.getNetworkCapabilities(active)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }.getOrDefault(false)

    private fun anotherVpnActive(): Boolean = runCatching {
        val manager = getSystemService(ConnectivityManager::class.java) ?: return false
        val active = manager.activeNetwork
        if (active != null &&
            manager.getNetworkCapabilities(active)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        ) {
            return true
        }
        manager.allNetworks.any { network ->
            manager.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        }
    }.getOrDefault(false)

    private fun startForegroundNotification(selectedHost: String) {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.smart_dns_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.smart_dns_channel_desc)
                setShowBadge(false)
            }
            manager?.createNotificationChannel(channel)
        }
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, SmartDnsVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_smart_dns_notification)
            .setContentTitle(getString(R.string.smart_dns_notification_title))
            .setContentText(getString(R.string.smart_dns_notification_body, selectedHost))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, getString(R.string.smart_dns_notification_stop), stop)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    companion object {
        const val ACTION_START = "com.auroranet.app.action.SMART_DNS_START"
        const val ACTION_STOP = "com.auroranet.app.action.SMART_DNS_STOP"
        const val EXTRA_HOST = "host"
        const val EXTRA_PROVIDER = "provider"
        const val EXTRA_ADDRESSES = "addresses"

        private const val CHANNEL_ID = "smart_dns"
        private const val NOTIFICATION_ID = 42
        private const val MAX_PACKET = 32_768
        private const val MAX_UDP_DNS_RESPONSE = 1_400
        private const val MAX_CONCURRENT_UDP = 16
        private const val MAX_TRACKED_TEMPLATES = 64
    }
}

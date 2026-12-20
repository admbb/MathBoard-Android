package com.mathboard.nativeapp.collab.host

import android.app.*
import android.os.PowerManager
import android.content.Context
import android.content.Intent
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.content.pm.ServiceInfo
import androidx.core.app.ServiceCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import java.io.File

internal class CollabHostService : Service() {
    companion object {
        // Starts and stops share a process-wide serial dispatcher. A quick restart must
        // never delete the next service's files or race it for the same port.
        private val lifecycleIo = Dispatchers.IO.limitedParallelism(1)
        private val teardown = CoroutineScope(SupervisorJob() + lifecycleIo)
        private const val CHANNEL = "mathboard_collab_host"
        private const val STOP = "com.mathboard.nativeapp.STOP_LOCAL_ROOM"
        private var activeService: CollabHostService? = null
        var onReady: ((Int) -> Unit)? = null
        var onStopped: ((String?) -> Unit)? = null
        var onAddressChanged: ((String, Int) -> Unit)? = null
        fun start(context: Context, address: String) = ContextCompat.startForegroundService(context, Intent(context, CollabHostService::class.java).putExtra("address", address))
        fun stop(context: Context) { context.stopService(Intent(context, CollabHostService::class.java)) }
        fun updateRoom(code: String, members: Int) { activeService?.showNotification(code, members) }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var relay: EmbeddedCollabServer? = null
    private val cpuLease = HostCpuLease { limit ->
        val lock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MathBoard:collabHost")
        lock.setReferenceCounted(false)
        lock.acquire(limit)
        AutoCloseable { if (lock.isHeld) lock.release() }
    }
    private val relayLock = Any()
    private var stopping = false
    private var wifiLock: WifiManager.WifiLock? = null
    private var registration: NsdManager.RegistrationListener? = null
    private var started = false
    private var failure: String? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var networkRefresh: Job? = null
    private var selectedAddress = ""

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onCreate() {
        super.onCreate()
        activeService = this
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "局域网协作", NotificationManager.IMPORTANCE_LOW))
        ServiceCompat.startForeground(this, 718, notification("", 0), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }
    private fun notification(code: String, members: Int): android.app.Notification {
        val open = PendingIntent.getActivity(this, 0, packageManager.getLaunchIntentForPackage(packageName) ?: Intent(Intent.ACTION_MAIN).setPackage(packageName), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop = PendingIntent.getService(this, 1, Intent(this, CollabHostService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(applicationInfo.icon)
            .setContentTitle("MathBoard 本机协作服务运行中")
            .setContentText(if (code.isBlank()) "正在启动本机房间" else "房间 $code · $members 人在线")
            .setContentIntent(open).setOngoing(true).addAction(0, "停止房间", stop).build()
    }
    private fun showNotification(code: String, members: Int) {
        if (getSystemService(NotificationManager::class.java).areNotificationsEnabled()) {
            getSystemService(NotificationManager::class.java).notify(718, notification(code, members))
        }
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { stopSelf(); return START_NOT_STICKY }
        if (started) return START_NOT_STICKY
        started = true
        selectedAddress = intent?.getStringExtra("address").orEmpty()
        scope.launch {
            try {
                val port = withContext(lifecycleIo) {
                    var selected = 0
                    File(cacheDir, "collab_host_blobs").deleteRecursively()
                    for (p in 8787..8800) {
                        ensureActive()
                        val instance = EmbeddedCollabServer(File(cacheDir, "collab_host_blobs")) { path ->
                            runCatching { assets.open("collab/$path").use { it.readBytes() } }.getOrNull()
                        }
                        try {
                            instance.start(p)
                            val abandoned = synchronized(relayLock) {
                                if (!stopping) relay = instance
                                stopping
                            }
                            if (abandoned) {
                                instance.stop()
                                throw CancellationException("服务已停止")
                            }
                            selected = p; break
                        }
                        catch (e: CancellationException) { throw e }
                        catch (e: Exception) { Log.w("CollabHost", "port $p unavailable", e) }
                    }
                    check(selected != 0) { "8787–8800 端口均不可用" }
                    selected
                }
                @Suppress("DEPRECATION")
                wifiLock = runCatching { (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
                    .createWifiLock(if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else WifiManager.WIFI_MODE_FULL_HIGH_PERF, "MathBoard:collab").apply { acquire() } }.getOrNull()
                val nsd = getSystemService(NsdManager::class.java)
                val listener = object : NsdManager.RegistrationListener {
                    override fun onServiceRegistered(info: NsdServiceInfo) {}
                    override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) { Log.w("CollabHost", "mDNS registration failed: $error") }
                    override fun onServiceUnregistered(info: NsdServiceInfo) {}
                    override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) {}
                }
                registration = listener
                runCatching { nsd.registerService(NsdServiceInfo().apply { serviceName = "MathBoard"; serviceType = "_mathboard._tcp."; setPort(port) }, NsdManager.PROTOCOL_DNS_SD, listener) }
                fun refreshNetwork() {
                    networkRefresh?.cancel()
                    networkRefresh = scope.launch {
                        delay(600)
                        val addresses = withContext(Dispatchers.IO) { runCatching { LocalNetworkResolver.addresses() }.getOrDefault(emptyList()) }
                        val address = addresses.firstOrNull { it.address == selectedAddress }?.address ?: addresses.firstOrNull()?.address
                        if (address != null) selectedAddress = address
                        onAddressChanged?.invoke(address.orEmpty(), port)
                    }
                }
                val network = object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) { refreshNetwork() }
                    override fun onLost(network: Network) { refreshNetwork() }
                    override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) { refreshNetwork() }
                }
                networkCallback = network
                runCatching { getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(network) }
                // Tethering interfaces are not necessarily reported as the default network.
                scope.launch {
                    while (isActive) {
                        delay(5000)
                        refreshNetwork()
                    }
                }
                runCatching { cpuLease.start() }.onFailure { Log.w("CollabHost", "CPU lock unavailable", it) }
                onReady?.invoke(port)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                failure = e.message ?: "启动本机协作服务失败"; stopSelf()
            }
        }
        return START_NOT_STICKY
    }
    override fun onDestroy() {
        if (activeService === this) activeService = null
        scope.cancel()
        val active = synchronized(relayLock) { stopping = true; relay.also { relay = null } }
        registration?.let { runCatching { getSystemService(NsdManager::class.java).unregisterService(it) } }
        networkCallback?.let { runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) } }
        runCatching { cpuLease.close() }.onFailure { Log.w("CollabHost", "CPU lock release failed", it) }
        runCatching { wifiLock?.let { if (it.isHeld) it.release() } }
            .onFailure { Log.w("CollabHost", "Wi-Fi lock release failed", it) }
        if (active != null) teardown.launch {
            runCatching { active.stop() }.onFailure { Log.w("CollabHost", "Relay cleanup failed", it) }
        }
        onReady = null
        onAddressChanged = null
        val callback = onStopped; onStopped = null; callback?.invoke(failure)
        super.onDestroy()
    }
    override fun onTimeout(startId: Int, fgsType: Int) {
        failure = "系统已结束长时间运行的协作服务"
        stopSelf(startId)
    }
}

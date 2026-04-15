package com.gnssrtk.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.PowerManager
import com.gnssrtk.app.R
import com.gnssrtk.app.data.gnss.GnssDataSource
import com.gnssrtk.app.data.gnss.MockLocationProvider
import com.gnssrtk.app.data.remote.NtripClient
import com.gnssrtk.app.data.rtk.RtkEngine
import com.gnssrtk.app.data.sensor.SensorDataSource
import com.gnssrtk.app.domain.model.FixType
import com.gnssrtk.app.domain.model.GnssPosition
import com.gnssrtk.app.domain.model.NtripConfig
import com.gnssrtk.app.domain.model.NtripState
import com.gnssrtk.app.domain.usecase.GenerateGgaUseCase
import com.gnssrtk.app.domain.usecase.ParseRtcmStreamUseCase
import com.gnssrtk.app.presentation.MainActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@AndroidEntryPoint
class GnssService : Service() {

    companion object {
        const val CHANNEL_ID = "gnss_service_channel"
        const val NOTIFICATION_ID = 1
        const val ACTION_START = "com.gnssrtk.app.START"
        const val ACTION_STOP = "com.gnssrtk.app.STOP"
        const val EXTRA_CONFIG_HOST = "config_host"
        const val EXTRA_CONFIG_PORT = "config_port"
        const val EXTRA_CONFIG_MOUNT = "config_mount"
        const val EXTRA_CONFIG_USER = "config_user"
        const val EXTRA_CONFIG_PASS = "config_pass"
        const val EXTRA_CONFIG_VERSION = "config_version"
        const val EXTRA_CONFIG_GGA_INTERVAL = "config_gga_interval"
        const val EXTRA_MOCK_LOCATION = "mock_location_enabled"
        const val MOCK_STALE_TIMEOUT_MS = 10000L  // pause mock if no genuine update for 10s
        const val MOCK_PAUSE_DURATION_MS = 2000L   // let real GPS flow for 2s before resuming

        @Volatile
        private var lastConfig: NtripConfig? = null  // BUG-006: survive service restart
        @Volatile
        private var lastMockLocationEnabled: Boolean = false  // survive service restart

        fun startIntent(context: Context, config: NtripConfig, mockLocationEnabled: Boolean = false): Intent {
            return Intent(context, GnssService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_CONFIG_HOST, config.host)
                putExtra(EXTRA_CONFIG_PORT, config.port)
                putExtra(EXTRA_CONFIG_MOUNT, config.mountpoint)
                putExtra(EXTRA_CONFIG_USER, config.username)
                putExtra(EXTRA_CONFIG_PASS, config.password)
                putExtra(EXTRA_CONFIG_VERSION, config.ntripVersion.name)
                putExtra(EXTRA_CONFIG_GGA_INTERVAL, config.ggaInterval)
                putExtra(EXTRA_MOCK_LOCATION, mockLocationEnabled)
            }
        }

        fun stopIntent(context: Context): Intent {
            return Intent(context, GnssService::class.java).apply {
                action = ACTION_STOP
            }
        }
    }

    @Inject lateinit var ntripClient: NtripClient
    @Inject lateinit var gnssDataSource: GnssDataSource
    @Inject lateinit var mockLocationProvider: MockLocationProvider
    @Inject lateinit var rtkEngine: RtkEngine
    @Inject lateinit var parseRtcm: ParseRtcmStreamUseCase
    @Inject lateinit var generateGga: GenerateGgaUseCase
    @Inject lateinit var serviceState: GnssServiceState
    @Inject lateinit var sensorDataSource: SensorDataSource

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var ntripJob: Job? = null
    private var ggaJob: Job? = null
    private var stateJob: Job? = null
    private var connectionStartTime = 0L

    @Volatile
    private var running = false
    @Volatile private var mockLocationEnabled = false
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var networkCallback: android.net.ConnectivityManager.NetworkCallback? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        Timber.d("GnssService created")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val config = extractConfig(intent)
                lastConfig = config  // BUG-006: save for restart
                mockLocationEnabled = intent.getBooleanExtra(EXTRA_MOCK_LOCATION, false)
                lastMockLocationEnabled = mockLocationEnabled  // persist for restart
                running = true
                // Safety: clean up any leftover test provider BEFORE starting GPS listener
                mockLocationProvider.cleanupTestProvider()
                startForeground(NOTIFICATION_ID, createNotification("Connecting..."))
                acquireLocks()
                startRtkEngine()
                startGnss()
                startNtrip(config)
                serviceState.updateIsRunning(true)
                serviceState.log("Service started")
            }
            ACTION_STOP -> {
                stopAll()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            null -> {
                // BUG-006: Service restarted by system after kill — restore last config
                val config = lastConfig
                if (config != null && !running) {
                    mockLocationEnabled = lastMockLocationEnabled  // restore mock setting
                    running = true
                    // Safety: clean up any leftover test provider from crash
                    mockLocationProvider.cleanupTestProvider()
                    startForeground(NOTIFICATION_ID, createNotification("Reconnecting..."))
                    acquireLocks()
                    startRtkEngine()
                    startGnss()
                    startNtrip(config)
                    serviceState.updateIsRunning(true)
                    serviceState.log("Service restarted after system kill (mock=$mockLocationEnabled)")
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopAll()
        serviceScope.cancel()
        super.onDestroy()
        Timber.d("GnssService destroyed")
    }

    private fun startRtkEngine() {
        try {
            rtkEngine.start()  // nf=1 (L1 only) — dual-freq needs deeper RTKLIB changes
            serviceState.log("RTK engine initialized")
        } catch (e: Exception) {
            Timber.e(e, "RTK engine init failed")
            serviceState.log("RTK engine FAILED: ${e.message}")
        } catch (e: UnsatisfiedLinkError) {
            Timber.e(e, "RTKLIB native library not found")
            serviceState.log("RTK engine FAILED: native lib not loaded")
        }
    }

    private fun startMockLocation() {
        if (!mockLocationEnabled) return
        val started = mockLocationProvider.start()
        serviceState.updateMockLocationActive(started)
        if (started) {
            serviceState.log("Mock location provider started")
        } else {
            serviceState.log("Mock location provider FAILED - app as mock location provider selected?")
        }
    }

    @Volatile private var mockLocationStarted = false
    @Volatile private var lastGpsPosition: GnssPosition? = null
    @Volatile private var lastPositionUpdateTime = 0L  // SystemClock.elapsedRealtime() of last genuine position update
    @Volatile private var mockPaused = false

    @Volatile private var barometerCalibrated = false

    private fun startGnss() {
        gnssDataSource.startUpdates()
        sensorDataSource.startUpdates()
        registerNetworkCallback()

        stateJob = serviceScope.launch {
            // GPS position — always the baseline (only fires when mock is NOT active,
            // because mock replaces GPS_PROVIDER and all locations are filtered as isMock)
            launch {
                gnssDataSource.position.collect { pos ->
                    pos?.let {
                        // Calibrate barometer with first GPS altitude for absolute accuracy
                        if (!barometerCalibrated && it.altitude != 0.0) {
                            sensorDataSource.calibrateWithGnssAltitude(it.altitude)
                            barometerCalibrated = true
                        }
                        val baroAlt = sensorDataSource.barometricAltitude.value
                        val gpsPos = it.copy(
                            fixType = FixType.SPP,
                            barometricAltitude = baroAlt
                        )
                        lastGpsPosition = gpsPos
                        lastPositionUpdateTime = android.os.SystemClock.elapsedRealtime()
                        serviceState.updateGpsAccuracy(it.accuracy)

                        // Always update serviceState with GPS position —
                        // RTK collector will overwrite with better solution when available
                        serviceState.updatePosition(gpsPos)
                        serviceState.updateFixType(FixType.SPP)

                        // Start mock location on first GPS fix (delayed start)
                        if (!mockLocationStarted && mockLocationEnabled) {
                            mockLocationStarted = true
                            startMockLocation()
                        }
                    }
                }
            }
            // Fused/real GPS fallback — keeps lastGpsPosition fresh even when
            // mock is active and GPS_PROVIDER only delivers mock locations.
            // Without this, lastGpsPosition freezes when mock starts, causing
            // stale position injection and eventually mock pause with no recovery.
            launch {
                gnssDataSource.realGpsPosition.collect { pos ->
                    pos?.let {
                        val gpsPos = it.copy(fixType = FixType.SPP)
                        lastGpsPosition = gpsPos
                        lastPositionUpdateTime = android.os.SystemClock.elapsedRealtime()
                        serviceState.updateGpsAccuracy(it.accuracy)
                    }
                }
            }
            // Periodic mock location injection (1 Hz).
            // Safety-first: always inject a position so navigation never freezes.
            // Priority: RTK/DGNSS > GPS. If no update for 5s, fall back to GPS.
            // If no position at all, pause mock so real GPS flows to other apps.
            launch {
                while (true) {
                    delay(1000)
                    if (!mockLocationEnabled) continue

                    val statePos = serviceState.position.value
                    val gpsPos = lastGpsPosition
                    val now = android.os.SystemClock.elapsedRealtime()
                    val posAge = now - lastPositionUpdateTime

                    // Use serviceState position if fresh (< 5s), otherwise GPS fallback
                    val pos = if (statePos != null && posAge < 5000L) {
                        statePos
                    } else {
                        // Position is stale — fall back to raw GPS for navigation safety
                        if (statePos != null && posAge >= 5000L) {
                            Timber.w("Mock: position stale (%.1fs), falling back to GPS", posAge / 1000.0)
                            serviceState.updateFixType(FixType.SPP)
                        }
                        gpsPos
                    }
                    if (pos != null) {
                        // Resume mock provider if it was paused
                        if (mockPaused) {
                            val resumed = mockLocationProvider.start()
                            if (resumed) {
                                mockPaused = false
                                serviceState.updateMockLocationActive(true)
                                Timber.d("Mock: resumed — valid position available")
                            } else {
                                Timber.e("Mock: resume FAILED — mock location app not set? GPS stays real.")
                                mockPaused = false  // don't retry endlessly
                                mockLocationEnabled = false  // disable mock for this session
                                serviceState.updateMockLocationActive(false)
                            }
                        }
                        if (mockLocationProvider.isActive) {
                            mockLocationProvider.setLocation(pos)
                        }
                    } else if (mockLocationProvider.isActive) {
                        // No position at all — pause mock so real GPS flows to other apps
                        mockLocationProvider.stop()
                        mockPaused = true
                        serviceState.updateMockLocationActive(false)
                        Timber.w("Mock: paused — no valid position, letting real GPS through")
                    }
                }
            }
            launch {
                gnssDataSource.satellites.collect { sats ->
                    serviceState.updateSatellites(sats)
                }
            }
            launch {
                ntripClient.state.collect { state ->
                    serviceState.updateNtripState(state)
                    if (state is NtripState.Connected) {
                        connectionStartTime = System.currentTimeMillis()
                    }
                    // BUG-017: Update foreground notification with current state
                    val text = when (state) {
                        is NtripState.Connected -> "RTK active"
                        is NtripState.Connecting -> "Connecting..."
                        is NtripState.Error -> "Error: ${state.message}"
                        is NtripState.Disconnected -> "Disconnected"
                    }
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
                    nm.notify(NOTIFICATION_ID, createNotification(text))
                }
            }
            launch {
                parseRtcm.stats.collect { stats ->
                    serviceState.updateRtcmStats(stats)
                }
            }
            // Feed navigation messages to RTK engine for ephemeris
            launch {
                gnssDataSource.navigationMessages.collect { navMsg ->
                    if (rtkEngine.isInitialized) {
                        rtkEngine.inputNavigationMessage(navMsg)
                    }
                }
            }
            // Process raw measurements through RTK engine
            launch {
                gnssDataSource.rawMeasurements.collect { event ->
                    if (rtkEngine.isInitialized) {
                        try {
                            val solution = rtkEngine.processEpoch(event)
                            if (solution != null && solution.fixType != FixType.NONE) {
                                serviceState.updateRtkSolution(solution)
                                lastPositionUpdateTime = android.os.SystemClock.elapsedRealtime()

                                // Debug dashboard log for remote monitoring
                                val gpsRef = lastGpsPosition
                                val gpsAcc = serviceState.gpsAccuracy.value
                                val baroAlt = sensorDataSource.barometricAltitude.value
                                Timber.i("DASHBOARD | fix=${solution.fixType} rtkAcc=%.1fm gpsAcc=%.1fm lat=%.8f lon=%.8f alt=%.1f baroAlt=%.1f nSat=${solution.satellitesUsed} age=%.1f",
                                    solution.accuracy, gpsAcc, solution.latitude, solution.longitude, solution.altitude, baroAlt, solution.correctionAge)

                                // Decision: use RTK position only if genuinely better than phone GPS.
                                // Phone GPS uses multi-GNSS + carrier smoothing + sensor fusion,
                                // so RTKLIB SPP with few sats is almost always worse.
                                val useRtk = when (solution.fixType) {
                                    // RTK Fix/Float and DGNSS: use if accuracy < 10m
                                    // (avoids injecting wild RTK solutions during convergence)
                                    FixType.RTK_FIX -> solution.accuracy < 5f
                                    FixType.RTK_FLOAT -> solution.accuracy < 10f
                                    FixType.DGNSS -> solution.accuracy < 10f
                                    // SPP: only if clearly better than phone GPS
                                    FixType.SPP -> gpsRef != null && solution.accuracy < gpsRef.accuracy * 0.8f
                                    else -> false
                                }

                                if (useRtk && gpsRef != null) {
                                    // Re-calibrate barometer with RTK altitude (more accurate)
                                    if (solution.fixType == FixType.RTK_FIX) {
                                        sensorDataSource.calibrateWithGnssAltitude(solution.altitude)
                                    }
                                    serviceState.updateFixType(solution.fixType)
                                    val correctedPos = GnssPosition(
                                        latitude = solution.latitude,
                                        longitude = solution.longitude,
                                        altitude = solution.altitude,
                                        accuracy = solution.accuracy,
                                        speed = gpsRef.speed,
                                        bearing = gpsRef.bearing,
                                        timestamp = solution.timestamp,
                                        fixType = solution.fixType,
                                        satellitesUsed = solution.satellitesUsed,
                                        satellitesVisible = gpsRef.satellitesVisible,
                                        correctionAge = solution.correctionAge,
                                        barometricAltitude = baroAlt
                                    )
                                    serviceState.updatePosition(correctedPos)
                                    Timber.d("RTK position USED (${solution.fixType} %.1fm)", solution.accuracy)
                                } else {
                                    // Keep GPS position — it's better right now
                                    Timber.d("RTK position SKIPPED (${solution.fixType} %.1fm, gps=%.1fm)",
                                        solution.accuracy, gpsRef?.accuracy ?: -1f)
                                }
                            }
                        } catch (e: Exception) {
                            Timber.e(e, "RTK processEpoch failed")
                        }
                    }
                }
            }
            // Update connection duration
            launch {
                while (true) {
                    delay(1000)
                    if (ntripClient.state.value is NtripState.Connected) {
                        serviceState.updateConnectionDuration(
                            System.currentTimeMillis() - connectionStartTime
                        )
                    }
                }
            }
        }
    }

    private fun startNtrip(config: NtripConfig) {
        parseRtcm.reset()

        ntripJob = serviceScope.launch {
            // Collect RTCM data and feed to RTK engine
            launch {
                ntripClient.dataFlow.collect { data ->
                    // Feed raw RTCM bytes to RTKLIB for base station data
                    try {
                        if (rtkEngine.isInitialized) {
                            rtkEngine.inputRtcm(data)
                        }
                    } catch (e: Exception) {
                        Timber.e(e, "RTK inputRtcm failed")
                    }
                    val frames = parseRtcm.parse(data)
                    for (frame in frames) {
                        serviceState.log("RTCM ${frame.messageDescription} (${frame.length} bytes)")
                    }
                }
            }

            // Connect with auto-reconnect
            while (running) {
                ntripClient.connect(config)
                // If we get here, connection ended — reconnect after delay
                if (running) {
                    serviceState.log("Connection lost, reconnecting in ${config.reconnectInterval}s...")
                    delay(config.reconnectInterval * 1000L)
                }
            }
        }

        // GGA feedback
        ggaJob = serviceScope.launch {
            while (true) {
                delay(config.ggaInterval * 1000L)
                // Use serviceState position (includes RTK solutions) instead of
                // gnssDataSource.position which may be empty when mock is active
                val pos = serviceState.position.value
                if (pos != null && ntripClient.state.value is NtripState.Connected) {
                    val gga = generateGga.generate(pos)
                    ntripClient.sendGga(gga)
                    serviceState.log("GGA sent")
                }
            }
        }
    }

    private fun stopAll() {
        running = false
        ntripJob?.cancel()
        ggaJob?.cancel()
        stateJob?.cancel()
        serviceScope.launch { ntripClient.disconnect() }
        gnssDataSource.stopUpdates()
        sensorDataSource.stopUpdates()
        barometerCalibrated = false
        unregisterNetworkCallback()
        rtkEngine.destroy()
        mockLocationProvider.stop()
        mockLocationStarted = false
        mockPaused = false
        lastPositionUpdateTime = 0L
        serviceState.updateMockLocationActive(false)
        releaseLocks()
        serviceState.updateIsRunning(false)
        serviceState.log("Service stopped")
    }

    private fun extractConfig(intent: Intent): NtripConfig {
        return NtripConfig(
            host = intent.getStringExtra(EXTRA_CONFIG_HOST) ?: "192.168.1.100",
            port = intent.getIntExtra(EXTRA_CONFIG_PORT, 2101),
            mountpoint = intent.getStringExtra(EXTRA_CONFIG_MOUNT) ?: "BASE1",
            username = intent.getStringExtra(EXTRA_CONFIG_USER) ?: "",
            password = intent.getStringExtra(EXTRA_CONFIG_PASS) ?: "",
            ntripVersion = try {
                com.gnssrtk.app.domain.model.NtripVersion.valueOf(
                    intent.getStringExtra(EXTRA_CONFIG_VERSION) ?: "V1"
                )
            } catch (_: Exception) {
                com.gnssrtk.app.domain.model.NtripVersion.V1
            },
            ggaInterval = intent.getIntExtra(EXTRA_CONFIG_GGA_INTERVAL, 5)
        )
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_description)
        }
        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.createNotificationChannel(channel)
    }

    private fun createNotification(text: String): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )

        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("GNSS RTK")
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_satellite)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    // BUG-007: Network monitoring for fast NTRIP reconnect
    private fun registerNetworkCallback() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val cb = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onLost(network: android.net.Network) {
                Timber.w("Network lost — forcing NTRIP disconnect for fast reconnect")
                serviceScope.launch { ntripClient.disconnect() }
            }
        }
        cm.registerDefaultNetworkCallback(cb)
        networkCallback = cb
    }

    private fun unregisterNetworkCallback() {
        networkCallback?.let {
            try {
                val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
                cm.unregisterNetworkCallback(it)
            } catch (e: Exception) {
                Timber.e(e, "Failed to unregister network callback")
            }
        }
        networkCallback = null
    }

    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "GnssRtkApp::GnssService"
        ).apply { acquire(5 * 60 * 1000L) } // 5 min timeout, re-acquired by service loop

        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        wifiLock = wm.createWifiLock(
            WifiManager.WIFI_MODE_FULL_HIGH_PERF,
            "GnssRtkApp::GnssService"
        ).apply { acquire() }
    }

    private fun releaseLocks() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wifiLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        wifiLock = null
    }
}

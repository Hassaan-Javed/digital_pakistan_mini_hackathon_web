package com.hxh.besafe.engine

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.hxh.besafe.util.LocationThrottle
import com.hxh.besafe.util.Permissions
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

class LocationTracker(
    private val context: Context,
    private val onLocation: (lat: Double, lon: Double, accuracyM: Double) -> Unit,
) {
    private val client = LocationServices.getFusedLocationProviderClient(context)
    private val locationManager = context.getSystemService(LocationManager::class.java)
    private val throttle = LocationThrottle()
    private var tracking = false

    private val fusedCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val loc = result.lastLocation ?: return
            handleLocation(loc)
        }
    }

    private val platformListener = LocationListener { loc ->
        handleLocation(loc)
    }

    /**
     * Fetches the fastest available fix right when an incident starts so the initial
     * Firestore document already has a non-null GeoPoint whenever Location is enabled.
     */
    @SuppressLint("MissingPermission")
    suspend fun fetchBestImmediateLocation(): Location? {
        if (!Permissions.hasLocation(context)) return null

        // 1. Try Play Services cached lastLocation (< 20 ms)
        val fusedLast = withTimeoutOrNull(800L) {
            runCatching { client.lastLocation.await() }.getOrNull()
        }
        if (fusedLast != null) return fusedLast

        // 2. Try Android LocationManager last known across GPS / Network / Passive
        val platformLast = getBestPlatformLastKnown()
        if (platformLast != null) return platformLast

        // 3. Request a fresh Wi-Fi / Cell / GPS fix with a short timeout
        return withTimeoutOrNull(2_500L) {
            val cts = CancellationTokenSource()
            runCatching {
                client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token).await()
            }.getOrNull()
        }
    }

    @SuppressLint("MissingPermission")
    private fun getBestPlatformLastKnown(): Location? {
        val lm = locationManager ?: return null
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        )
        return providers.mapNotNull { p ->
            runCatching { lm.getLastKnownLocation(p) }.getOrNull()
        }.maxByOrNull { it.time }
    }

    @SuppressLint("MissingPermission")
    fun start(seedAlreadyWritten: Location? = null) {
        if (tracking || !Permissions.hasLocation(context)) return
        tracking = true
        throttle.reset()
        if (seedAlreadyWritten != null) {
            // Prime throttle so we don't duplicate the exact same seed fix within 5 s.
            throttle.shouldWrite(
                seedAlreadyWritten.latitude,
                seedAlreadyWritten.longitude,
                System.currentTimeMillis(),
            )
        }

        // Immediate cached check if no seed fix was found yet
        if (seedAlreadyWritten == null) {
            client.lastLocation.addOnSuccessListener { loc ->
                if (loc != null && tracking) handleLocation(loc)
                else getBestPlatformLastKnown()?.let { if (tracking) handleLocation(it) }
            }
        }

        // Request fresh high-accuracy fix + balanced indoor fix
        client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, CancellationTokenSource().token)
            .addOnSuccessListener { loc -> if (loc != null && tracking) handleLocation(loc) }
        client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, CancellationTokenSource().token)
            .addOnSuccessListener { loc -> if (loc != null && tracking) handleLocation(loc) }

        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5_000L)
            .setMinUpdateIntervalMillis(3_000L)
            .setWaitForAccurateLocation(false)
            .build()
        runCatching {
            client.requestLocationUpdates(request, fusedCallback, Looper.getMainLooper())
        }

        // Platform LocationManager fallback (works even if Play Services Fused stalls indoors)
        val lm = locationManager
        if (lm != null) {
            for (provider in listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)) {
                if (runCatching { lm.isProviderEnabled(provider) }.getOrDefault(false)) {
                    runCatching {
                        lm.requestLocationUpdates(provider, 5_000L, 3f, platformListener, Looper.getMainLooper())
                    }
                }
            }
        }
    }

    private fun handleLocation(location: Location) {
        if (throttle.shouldWrite(location.latitude, location.longitude, System.currentTimeMillis())) {
            onLocation(location.latitude, location.longitude, location.accuracy.toDouble())
        }
    }

    fun stop() {
        if (!tracking) return
        tracking = false
        runCatching { client.removeLocationUpdates(fusedCallback) }
        runCatching { locationManager?.removeUpdates(platformListener) }
        throttle.reset()
    }
}

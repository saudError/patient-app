package com.example.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class Coordinates(
    val latitude: Double,
    val longitude: Double
)

object LocationUtils {
    private const val EARTH_RADIUS_KM = 6371.0

    /**
     * Haversine great-circle distance in kilometers between patient's dynamic coordinates
     * and the doctor's permanently registered static clinic coordinates.
     */
    fun distanceKm(
        fromLat: Double,
        fromLng: Double,
        toLat: Double,
        toLng: Double
    ): Double {
        val dLat = Math.toRadians(toLat - fromLat)
        val dLng = Math.toRadians(toLng - fromLng)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(fromLat)) *
            cos(Math.toRadians(toLat)) *
            sin(dLng / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return EARTH_RADIUS_KM * c
    }

    fun formatDistance(distanceKm: Double?): String {
        if (distanceKm == null) return "Distance N/A"
        return if (distanceKm < 1.0) {
            "${(distanceKm * 1000).toInt()} m away"
        } else {
            String.format("%.1f km away", distanceKm)
        }
    }

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    fun isMapsSdkKeyConfigured(): Boolean {
        val key = BuildConfig.MAPS_API_KEY
        return key.isNotBlank() && key != "YOUR_GOOGLE_MAPS_API_KEY"
    }

    fun openClinicNavigation(
        context: Context,
        clinicLat: Double,
        clinicLng: Double,
        clinicLabel: String
    ) {
        val uri = Uri.parse(
            "google.navigation:q=$clinicLat,$clinicLng"
        )
        val mapIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("com.google.android.apps.maps")
        }
        val fallbackUri = Uri.parse(
            "https://www.google.com/maps/dir/?api=1&destination=$clinicLat,$clinicLng&destination_place_id=${Uri.encode(clinicLabel)}"
        )
        val chooser = if (mapIntent.resolveActivity(context.packageManager) != null) {
            mapIntent
        } else {
            Intent(Intent.ACTION_VIEW, fallbackUri)
        }
        context.startActivity(chooser)
    }

    fun openClinicOnMap(
        context: Context,
        clinicLat: Double,
        clinicLng: Double,
        clinicName: String
    ) {
        val geoUri = Uri.parse("geo:$clinicLat,$clinicLng?q=$clinicLat,$clinicLng(${Uri.encode(clinicName)})")
        val intent = Intent(Intent.ACTION_VIEW, geoUri)
        if (intent.resolveActivity(context.packageManager) != null) {
            context.startActivity(intent)
        } else {
            val webUri = Uri.parse("https://www.google.com/maps/search/?api=1&query=$clinicLat,$clinicLng")
            context.startActivity(Intent(Intent.ACTION_VIEW, webUri))
        }
    }
}

class PatientLocationTracker(private val context: Context) {
    private val fusedClient: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context.applicationContext)

    @SuppressLint("MissingPermission")
    suspend fun getCurrentCoordinates(): Coordinates? {
        if (!LocationUtils.hasLocationPermission(context)) return null
        return try {
            val fresh = fusedClient.getCurrentLocation(
                Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                null
            ).await()
            if (fresh != null) {
                Coordinates(fresh.latitude, fresh.longitude)
            } else {
                fusedClient.lastLocation.await()?.let { Coordinates(it.latitude, it.longitude) }
            }
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    fun observeLocationUpdates(intervalMs: Long = 30_000L): Flow<Coordinates> = callbackFlow {
        if (!LocationUtils.hasLocationPermission(context)) {
            close()
            return@callbackFlow
        }
        val request = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, intervalMs)
            .setMinUpdateDistanceMeters(100f)
            .build()
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.lastLocation?.let { loc ->
                    trySend(Coordinates(loc.latitude, loc.longitude))
                }
            }
        }
        try {
            fusedClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
        } catch (_: SecurityException) {
            close()
            return@callbackFlow
        }
        awaitClose {
            fusedClient.removeLocationUpdates(callback)
        }
    }
}

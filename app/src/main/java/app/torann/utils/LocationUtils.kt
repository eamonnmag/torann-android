package app.torann.utils

import android.annotation.SuppressLint
import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import java.io.IOException
import java.util.Locale

object LocationUtils {
    
    @SuppressLint("MissingPermission")
    fun getLastKnownLocation(context: Context): Location? {
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        
        return try {
            val gpsLocation = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            val networkLocation = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            
            when {
                gpsLocation == null -> networkLocation
                networkLocation == null -> gpsLocation
                gpsLocation.time > networkLocation.time -> gpsLocation
                else -> networkLocation
            }
        } catch (e: SecurityException) {
            null
        }
    }
    
    fun getLocationAddress(context: Context, latitude: Double, longitude: Double): String {
        return try {
            val geocoder = Geocoder(context, Locale.getDefault())
            val addresses: List<Address>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                geocoder.getFromLocation(latitude, longitude, 1)
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(latitude, longitude, 1)
            }
            
            if (!addresses.isNullOrEmpty()) {
                val address = addresses[0]
                buildString {
                    address.getAddressLine(0)?.let { append(it) }
                }
            } else {
                "${latitude.toString().take(6)}, ${longitude.toString().take(6)}"
            }
        } catch (e: IOException) {
            "${latitude.toString().take(6)}, ${longitude.toString().take(6)}"
        } catch (e: Exception) {
            "${latitude.toString().take(6)}, ${longitude.toString().take(6)}"
        }
    }
    
    fun formatLocation(latitude: Double?, longitude: Double?): String {
        if (latitude == null || longitude == null) return app.torann.L10n.str(app.torann.R.string.location_unknown)
        return "${latitude.toString().take(6)}°, ${longitude.toString().take(6)}°"
    }
}

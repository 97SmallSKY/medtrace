package com.example.util

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import android.net.Uri
import android.widget.Toast
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class UserLocation(val city: String, val lat: Double, val lon: Double)

@Suppress("DEPRECATION")
suspend fun resolveUserLocation(context: Context): UserLocation? = withContext(Dispatchers.IO) {
  if (context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
    return@withContext null
  }
  val manager = context.getSystemService(LocationManager::class.java) ?: return@withContext null
  try {
    val location = manager.getProviders(true).mapNotNull { manager.getLastKnownLocation(it) }
      .maxByOrNull { it.elapsedRealtimeNanos } ?: return@withContext null
    val address = if (Geocoder.isPresent()) {
      Geocoder(context, Locale.CHINA).getFromLocation(location.latitude, location.longitude, 1)?.firstOrNull()
    } else null
    UserLocation(address?.locality ?: address?.adminArea.orEmpty(), location.latitude, location.longitude)
  } catch (_: SecurityException) {
    null
  } catch (_: IOException) {
    null
  }
}

fun openMapNavigation(context: Context, name: String, address: String, lat: Double?, lon: Double?) {
  val label = Uri.encode("$name $address".trim())
  val coords = if (lat != null && lon != null) "$lat,$lon" else "0,0"
  val geo = Uri.parse("geo:$coords?q=$label")
  val web = Uri.parse("https://uri.amap.com/search?keyword=$label")
  for (uri in listOf(geo, web)) {
    try {
      context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      return
    } catch (_: ActivityNotFoundException) {
      continue
    }
  }
  Toast.makeText(context, "请先安装地图应用或浏览器", Toast.LENGTH_SHORT).show()
}

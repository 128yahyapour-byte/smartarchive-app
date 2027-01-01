package com.smartarchive.tv.processing

import android.content.Context
import android.location.Address
import android.location.Geocoder
import com.smartarchive.tv.data.ArchiveDatabase
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class ResolvedPlace(
    val name: String,
    val address: String,
    val precise: Boolean
)

/**
 * تبدیل مختصات GPS به نشانی فارسی: ابتدا Geocoder خود دستگاه، سپس سرویس معکوس
 * OpenStreetMap (با زبان فارسی)، و در نهایت فهرست آفلاین شهرهای ایران و جهان.
 * نتیجه‌های آنلاین در geocode_cache ذخیره می‌شوند تا هر مکان فقط یک بار پرسیده شود.
 */
object LocationResolver {
    private data class OfflinePlace(
        val latitude: Double,
        val longitude: Double,
        val city: String,
        val province: String,
        val country: String
    )

    private const val OFFLINE_ASSET = "places/offline_places.txt"
    private const val NOMINATIM_MIN_INTERVAL_MS = 1_100L
    private const val NEAR_CITY_KM = 55.0
    private const val NEAR_REGION_KM = 350.0

    @Volatile
    private var offlinePlaces: List<OfflinePlace> = emptyList()
    private val throttleLock = Any()
    @Volatile
    private var lastNominatimAt = 0L

    /** کلید سلول مکانی با دقت حدود ۱۱ متر برای کش کردن نتیجهٔ جست‌وجوی معکوس. */
    fun cellKey(latitude: Double, longitude: Double): String =
        String.format(Locale.ROOT, "%.4f,%.4f", latitude, longitude)

    /** حدس سریع و آفلاین از روی نزدیک‌ترین شهر شناخته‌شده؛ بدون هیچ درخواست شبکه‌ای. */
    fun offlineGuess(context: Context, latitude: Double, longitude: Double): ResolvedPlace {
        val (nearest, distanceKm) = nearestOffline(context, latitude, longitude) ?: return ResolvedPlace("", "", false)
        if (distanceKm <= NEAR_CITY_KM) {
            val parts = buildList {
                add(nearest.city)
                if (nearest.province.isNotBlank() && nearest.province != nearest.city) add(nearest.province)
                if (nearest.country.isNotBlank()) add(nearest.country)
            }.distinct()
            return ResolvedPlace(nearest.city, parts.joinToString("، "), false)
        }
        if (distanceKm <= NEAR_REGION_KM) {
            val region = nearest.province.ifBlank { nearest.country }
            val parts = buildList {
                add("نزدیک ${nearest.city}")
                if (nearest.province.isNotBlank() && nearest.province != nearest.city) add(nearest.province)
                if (nearest.country.isNotBlank()) add(nearest.country)
            }.distinct()
            return ResolvedPlace(region, parts.joinToString("، "), false)
        }
        return ResolvedPlace("", "", false)
    }

    fun resolve(
        context: Context,
        database: ArchiveDatabase?,
        latitude: Double,
        longitude: Double
    ): ResolvedPlace {
        val cell = cellKey(latitude, longitude)
        if (database != null) {
            val cached = runCatching { database.geocodeCacheGet(cell) }.getOrNull()
            if (cached != null && cached.first.isNotBlank()) {
                return ResolvedPlace(cached.first, cached.second, true)
            }
        }
        val fromAndroid = runCatching { androidGeocode(context, latitude, longitude) }.getOrNull()
        if (fromAndroid != null && fromAndroid.name.isNotBlank()) {
            if (database != null) runCatching { database.geocodeCachePut(cell, fromAndroid.name, fromAndroid.address) }
            return fromAndroid
        }
        val fromNominatim = runCatching { nominatimReverse(latitude, longitude) }.getOrNull()
        if (fromNominatim != null && fromNominatim.name.isNotBlank()) {
            if (database != null) runCatching { database.geocodeCachePut(cell, fromNominatim.name, fromNominatim.address) }
            return fromNominatim
        }
        return offlineGuess(context, latitude, longitude)
    }

    private fun androidGeocode(context: Context, latitude: Double, longitude: Double): ResolvedPlace? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(context, Locale.forLanguageTag("fa-IR"))
        @Suppress("DEPRECATION")
        val results: List<Address>? = geocoder.getFromLocation(latitude, longitude, 1)
        val address = results?.firstOrNull() ?: return null
        val road = address.thoroughfare?.trim().orEmpty()
        val number = address.subThoroughfare?.trim().orEmpty()
        val street = listOf(road, number).filter { it.isNotBlank() }.joinToString(" ")
        val neighbourhood = address.subLocality?.trim().orEmpty()
        val locality = address.locality?.trim().orEmpty()
        val admin = address.adminArea?.trim().orEmpty()
        val country = address.countryName?.trim().orEmpty()
        if (locality.isBlank() && admin.isBlank() && neighbourhood.isBlank()) return null
        val name = listOf(neighbourhood, locality).firstOrNull { it.isNotBlank() } ?: admin
        val parts = buildList {
            if (street.isNotBlank()) add(street)
            if (neighbourhood.isNotBlank() && neighbourhood != locality) add(neighbourhood)
            if (locality.isNotBlank() && locality != admin) add(locality)
            if (admin.isNotBlank() && admin != country) add(admin)
            if (country.isNotBlank()) add(country)
        }.distinct()
        val fullAddress = parts.joinToString("، ").ifBlank { address.getAddressLine(0).orEmpty() }
        return ResolvedPlace(name, fullAddress, true)
    }

    private fun nominatimReverse(latitude: Double, longitude: Double): ResolvedPlace? {
        synchronized(throttleLock) {
            val waitMs = NOMINATIM_MIN_INTERVAL_MS - (System.currentTimeMillis() - lastNominatimAt)
            if (waitMs > 0) {
                try {
                    Thread.sleep(waitMs)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return null
                }
            }
            lastNominatimAt = System.currentTimeMillis()
        }
        val url = URL(
            "https://nominatim.openstreetmap.org/reverse?format=jsonv2&addressdetails=1&zoom=18" +
                "&accept-language=fa&lat=$latitude&lon=$longitude"
        )
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5_000
            readTimeout = 6_000
            setRequestProperty("User-Agent", "SmartArchiveTV/0.5.2 (https://128y.ir)")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Accept-Language", "fa")
        }
        return try {
            if (connection.responseCode !in 200..299) return null
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (body.isBlank()) return null
            val root = JSONObject(body)
            val address = root.optJSONObject("address")
            fun field(vararg names: String): String {
                if (address == null) return ""
                for (name in names) {
                    val value = address.optString(name, "").trim()
                    if (value.isNotEmpty()) return value
                }
                return ""
            }
            val road = field("road", "pedestrian", "residential", "footway", "highway")
            val houseNumber = field("house_number")
            val neighbourhood = field("neighbourhood", "quarter", "suburb")
            val city = field("city", "town", "village", "municipality", "hamlet", "county")
            val state = field("state", "province", "region")
            val country = field("country")
            val street = listOf(road, houseNumber).filter { it.isNotBlank() }.joinToString(" ")
            val name = listOf(neighbourhood, city)
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString("، ")
                .ifBlank { state.ifBlank { country } }
            if (name.isBlank() && street.isBlank()) return null
            val parts = buildList {
                if (street.isNotBlank()) add(street)
                if (neighbourhood.isNotBlank() && neighbourhood != city) add(neighbourhood)
                if (city.isNotBlank() && city != state) add(city)
                if (state.isNotBlank() && state != country) add(state)
                if (country.isNotBlank()) add(country)
            }.distinct()
            val fullAddress = parts.joinToString("، ").ifBlank { root.optString("display_name", "").trim() }
            ResolvedPlace(name, fullAddress, true)
        } finally {
            connection.disconnect()
        }
    }

    private fun nearestOffline(context: Context, latitude: Double, longitude: Double): Pair<OfflinePlace, Double>? {
        val places = loadOfflinePlaces(context)
        if (places.isEmpty()) return null
        var best: OfflinePlace? = null
        var bestKm = Double.MAX_VALUE
        for (place in places) {
            val km = haversineKm(latitude, longitude, place.latitude, place.longitude)
            if (km < bestKm) {
                bestKm = km
                best = place
            }
        }
        val match = best ?: return null
        return match to bestKm
    }

    private fun loadOfflinePlaces(context: Context): List<OfflinePlace> {
        val current = offlinePlaces
        if (current.isNotEmpty()) return current
        return synchronized(this) {
            val again = offlinePlaces
            if (again.isNotEmpty()) {
                again
            } else {
                val loaded = ArrayList<OfflinePlace>()
                runCatching {
                    context.applicationContext.assets.open(OFFLINE_ASSET)
                        .bufferedReader(Charsets.UTF_8)
                        .useLines { lines ->
                            for (raw in lines) {
                                val line = raw.trim()
                                if (line.isEmpty() || line.startsWith("#")) continue
                                val parts = line.split('|')
                                if (parts.size < 5) continue
                                val lat = parts[0].trim().toDoubleOrNull() ?: continue
                                val lon = parts[1].trim().toDoubleOrNull() ?: continue
                                loaded.add(
                                    OfflinePlace(
                                        latitude = lat,
                                        longitude = lon,
                                        city = parts[2].trim(),
                                        province = parts[3].trim(),
                                        country = parts[4].trim()
                                    )
                                )
                            }
                        }
                }
                val result = loaded.toList()
                offlinePlaces = result
                result
            }
        }
    }

    private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val radius = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        return radius * 2 * atan2(sqrt(a), sqrt(1 - a))
    }
}

package com.smartarchive.tv.data

data class PlaceSummary(
    val id: Long,
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val mediaCount: Int,
    val previewUri: String?
)

/** موقعیت مکانی دقیق یک رسانه برای نمایش در جزئیات. */
data class MediaLocation(
    val name: String,
    val address: String,
    val latitude: Double?,
    val longitude: Double?,
    val precise: Boolean = false,
    val fromPlaceSuggestion: Boolean = false
)

data class MediaLocationBase(
    val latitude: Double?,
    val longitude: Double?,
    val placeName: String?,
    val placeAddress: String?
)

/** تبدیل ارقام لاتین به ارقام فارسی با جداکنندهٔ اعشار فارسی. */
fun toPersianDigits(text: String): String = buildString(text.length) {
    for (char in text) {
        append(
            when (char) {
                in '0'..'9' -> ('۰'.code + (char - '0')).toChar()
                '.' -> '٫'
                ',' -> '،'
                '-' -> '−'
                else -> char
            }
        )
    }
}

fun formatPersianNumber(value: Double, decimals: Int = 5): String =
    toPersianDigits(String.format(java.util.Locale.ROOT, "%.${decimals.coerceIn(0, 7)}f", value))

fun formatPersianLatLng(latitude: Double, longitude: Double): String {
    val latText = formatPersianNumber(kotlin.math.abs(latitude), 5) + if (latitude >= 0) " شمالی" else " جنوبی"
    val lngText = formatPersianNumber(kotlin.math.abs(longitude), 5) + if (longitude >= 0) " شرقی" else " غربی"
    return "$latText، $lngText"
}

fun formatPersianPair(latitude: Double, longitude: Double): String =
    "${formatPersianNumber(latitude, 5)}، ${formatPersianNumber(longitude, 5)}"

data class PlacesPage(
    val places: List<PlaceSummary>,
    val hasMore: Boolean
)

data class PlaceProgress(
    val imagesTotal: Int = 0,
    val imagesScanned: Int = 0,
    val imagesLocated: Int = 0,
    val assignedCount: Int = 0,
    val pendingAssign: Int = 0,
    val pendingSuggest: Int = 0,
    val totalPlaces: Int = 0
) {
    val isWorking: Boolean
        get() = imagesScanned < imagesTotal || pendingAssign > 0 || pendingSuggest > 0
}

data class PlaceSuggestion(
    val mediaUri: String,
    val mediaName: String,
    val placeId: Long,
    val placeName: String
)

data class PlaceSuggestionsPage(
    val suggestions: List<PlaceSuggestion>,
    val hasMore: Boolean
)

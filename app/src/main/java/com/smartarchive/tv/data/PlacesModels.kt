package com.smartarchive.tv.data

data class PlaceSummary(
    val id: Long,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val mediaCount: Int,
    val previewUri: String?
)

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

package com.zero.todo.core.geofence

import android.content.Context
import com.amap.api.services.core.LatLonPoint
import com.amap.api.services.core.ServiceSettings
import com.amap.api.maps.model.LatLng as AmapLatLng
import com.amap.api.services.geocoder.GeocodeQuery
import com.amap.api.services.geocoder.GeocodeSearch
import com.amap.api.services.geocoder.RegeocodeQuery
import com.amap.api.services.poisearch.PoiSearch
import com.amap.apis.utils.core.api.AMapUtilCoreApi
import com.google.android.gms.maps.model.LatLng
import com.zero.todo.feature.execute.AmapCoordinates
import com.zero.todo.feature.execute.AtlasMainlandBoundary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

internal class AmapPlaceSearch(
    context: Context,
    private val key: String,
    private val boundary: AtlasMainlandBoundary
) {
    private val app = context.applicationContext

    suspend fun search(query: String, near: LatLng?): List<PlaceSearchResult> =
        withContext(Dispatchers.IO) {
            val coordinates = AmapCoordinates(app, boundary)
            activateSearch()
            val request = PoiSearch.Query(query, "").apply {
                pageSize = 16
                pageNum = 1
                location = near?.let { coordinates.toAmap(it) }?.let { LatLonPoint(it.latitude, it.longitude) }
            }
            val results = PoiSearch(app, request).searchPOI()?.pois.orEmpty().mapNotNull { poi ->
                val point = poi.latLonPoint ?: return@mapNotNull null
                val wgs = coordinates.toWgs(AmapLatLng(point.latitude, point.longitude))
                val address = listOf(poi.cityName, poi.adName, poi.snippet).filterNotNull()
                    .filter(String::isNotBlank).distinct().joinToString(" ")
                PlaceSearchResult(poi.title.orEmpty().ifBlank { query }, address, wgs.latitude, wgs.longitude)
            }
            val matches = results.ifEmpty {
                GeocodeSearch(app).getFromLocationName(GeocodeQuery(query, "")).orEmpty().mapNotNull { address ->
                    val point = address.latLonPoint ?: return@mapNotNull null
                    val wgs = coordinates.toWgs(AmapLatLng(point.latitude, point.longitude))
                    PlaceSearchResult(query, address.formatAddress.orEmpty(), wgs.latitude, wgs.longitude)
                }
            }
            PlaceSearchEngine.mergeAndSortByDistance(matches, near?.latitude, near?.longitude)
        }

    suspend fun reverse(point: LatLng): Pair<String, String> = withContext(Dispatchers.IO) {
        activateSearch()
        val coordinates = AmapCoordinates(app, boundary)
        val gcj = coordinates.toAmap(point)
        val query = RegeocodeQuery(LatLonPoint(gcj.latitude, gcj.longitude), 150f, GeocodeSearch.AMAP)
        val address = GeocodeSearch(app).getFromLocation(query)
        val coordinate = formatPlaceCoordinates(point)
        val formatted = address?.formatAddress.orEmpty().ifBlank { coordinate }
        val nearbyName = address?.pois?.firstOrNull { it.distance <= 40f }?.title
        nearbyName.orEmpty().ifBlank { formatted } to formatted
    }

    private fun activateSearch() {
        ServiceSettings.updatePrivacyShow(app, true, true)
        ServiceSettings.updatePrivacyAgree(app, true)
        AMapUtilCoreApi.setCollectInfoEnable(false)
        ServiceSettings.getInstance().apply {
            setApiKey(key)
            setProtocol(ServiceSettings.HTTPS)
        }
    }
}

internal fun formatPlaceCoordinates(point: LatLng): String =
    "%.5f, %.5f".format(Locale.ROOT, point.latitude, point.longitude)

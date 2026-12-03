package com.zero.todo.core.geofence

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale

internal sealed interface GooglePlacesOutcome<out T> {
    data class Success<T>(val value: T) : GooglePlacesOutcome<T>
    data object ApiNotEnabled : GooglePlacesOutcome<Nothing>
    data object Unavailable : GooglePlacesOutcome<Nothing>
}

internal object GooglePlacesSearch {

    private const val META_KEY_MAPS = "com.google.android.geo.API_KEY"
    private const val CONNECT_TIMEOUT_MS = 6_000
    private const val READ_TIMEOUT_MS = 8_000
    private const val NOT_ENABLED_COOLDOWN_MS = 30_000L

    @Volatile
    private var cachedApiKey: String? = null

    @Volatile
    private var cachedCertSha1: String? = null

    @Volatile
    private var lastNotEnabledAtMs: Long = 0L

    fun autocomplete(
        context: Context,
        query: String,
        biasLat: Double?,
        biasLng: Double?,
        sessionToken: String,
        bypassCooldown: Boolean = false
    ): GooglePlacesOutcome<List<PlaceSuggestion>> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return GooglePlacesOutcome.Success(emptyList())

        val apiKey = readManifestApiKey(context) ?: return GooglePlacesOutcome.ApiNotEnabled
        if (!bypassCooldown && isWithinNotEnabledCooldown()) {
            return GooglePlacesOutcome.ApiNotEnabled
        }

        val bodyJson = JSONObject().apply {
            put("input", trimmed)
            put("languageCode", currentLanguageCode())
            if (sessionToken.isNotBlank()) {
                put("sessionToken", sessionToken)
            }
            if (biasLat != null && biasLng != null) {
                put(
                    "locationBias",
                    JSONObject().put(
                        "circle",
                        JSONObject()
                            .put(
                                "center",
                                JSONObject()
                                    .put("latitude", biasLat)
                                    .put("longitude", biasLng)
                            )
                            .put("radius", 10_000.0)
                    )
                )
                put(
                    "origin",
                    JSONObject()
                        .put("latitude", biasLat)
                        .put("longitude", biasLng)
                )
            }
        }

        val response = executePost(
            context = context,
            urlString = "https://places.googleapis.com/v1/places:autocomplete",
            apiKey = apiKey,
            fieldMask = "suggestions.placePrediction.placeId," +
                "suggestions.placePrediction.text.text," +
                "suggestions.placePrediction.structuredFormat.mainText.text," +
                "suggestions.placePrediction.structuredFormat.secondaryText.text," +
                "suggestions.placePrediction.distanceMeters",
            payload = bodyJson.toString()
        )
        return when (response) {
            is HttpOutcome.Success -> {
                lastNotEnabledAtMs = 0L
                GooglePlacesOutcome.Success(parseAutocompleteJson(response.body))
            }
            HttpOutcome.ApiNotEnabled -> {
                lastNotEnabledAtMs = System.currentTimeMillis()
                GooglePlacesOutcome.ApiNotEnabled
            }
            HttpOutcome.Unavailable -> GooglePlacesOutcome.Unavailable
        }
    }

    fun fetchPlaceDetails(
        context: Context,
        placeId: String,
        biasLat: Double?,
        biasLng: Double?,
        sessionToken: String
    ): GooglePlacesOutcome<PlaceSearchResult?> {
        val cleanId = placeId.trim()
        if (cleanId.isEmpty()) return GooglePlacesOutcome.Success(null)
        val apiKey = readManifestApiKey(context) ?: return GooglePlacesOutcome.ApiNotEnabled

        val encodedId = URLEncoder.encode(cleanId, "UTF-8")
        val encodedLang = URLEncoder.encode(currentLanguageCode(), "UTF-8")
        val sessionParam = if (sessionToken.isNotBlank()) {
            "&sessionToken=${URLEncoder.encode(sessionToken, "UTF-8")}"
        } else {
            ""
        }
        val url = "https://places.googleapis.com/v1/places/$encodedId?languageCode=$encodedLang$sessionParam"

        val response = executeGet(
            context = context,
            urlString = url,
            apiKey = apiKey,
            fieldMask = "id,displayName,formattedAddress,location"
        )
        return when (response) {
            is HttpOutcome.Success -> {
                lastNotEnabledAtMs = 0L
                GooglePlacesOutcome.Success(parsePlaceDetailsJson(response.body, biasLat, biasLng))
            }
            HttpOutcome.ApiNotEnabled -> {
                lastNotEnabledAtMs = System.currentTimeMillis()
                GooglePlacesOutcome.ApiNotEnabled
            }
            HttpOutcome.Unavailable -> GooglePlacesOutcome.Unavailable
        }
    }

    fun searchText(
        context: Context,
        query: String,
        biasLat: Double?,
        biasLng: Double?
    ): GooglePlacesOutcome<List<PlaceSearchResult>> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return GooglePlacesOutcome.Success(emptyList())
        val apiKey = readManifestApiKey(context) ?: return GooglePlacesOutcome.ApiNotEnabled

        val bodyJson = JSONObject().apply {
            put("textQuery", trimmed)
            put("languageCode", currentLanguageCode())
            put("maxResultCount", 10)
            if (biasLat != null && biasLng != null) {
                put(
                    "locationBias",
                    JSONObject().put(
                        "circle",
                        JSONObject()
                            .put(
                                "center",
                                JSONObject()
                                    .put("latitude", biasLat)
                                    .put("longitude", biasLng)
                            )
                            .put("radius", 10_000.0)
                    )
                )
            }
        }

        val response = executePost(
            context = context,
            urlString = "https://places.googleapis.com/v1/places:searchText",
            apiKey = apiKey,
            fieldMask = "places.id,places.displayName,places.formattedAddress,places.location",
            payload = bodyJson.toString()
        )
        return when (response) {
            is HttpOutcome.Success -> {
                lastNotEnabledAtMs = 0L
                GooglePlacesOutcome.Success(parseSearchTextJson(response.body, biasLat, biasLng, trimmed))
            }
            HttpOutcome.ApiNotEnabled -> {
                lastNotEnabledAtMs = System.currentTimeMillis()
                GooglePlacesOutcome.ApiNotEnabled
            }
            HttpOutcome.Unavailable -> GooglePlacesOutcome.Unavailable
        }
    }

    internal fun parseAutocompleteJson(rawJson: String): List<PlaceSuggestion> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val array = root.optJSONArray("suggestions") ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val pred = item.optJSONObject("placePrediction") ?: continue
                val placeId = pred.optString("placeId").trim().takeIf { it.isNotEmpty() } ?: continue
                val fullText = pred.optJSONObject("text")?.optString("text")?.trim().orEmpty()
                val structured = pred.optJSONObject("structuredFormat")
                val mainText = structured?.optJSONObject("mainText")?.optString("text")?.trim().orEmpty()
                val secondaryText = structured?.optJSONObject("secondaryText")?.optString("text")?.trim().orEmpty()
                val label = mainText.ifBlank {
                    fullText.substringBefore(',').trim().ifBlank { fullText }
                }
                if (label.isBlank()) continue
                val address = secondaryText.ifBlank {
                    fullText.takeUnless { it.equals(label, ignoreCase = true) }.orEmpty()
                }
                val distance = if (pred.has("distanceMeters") && !pred.isNull("distanceMeters")) {
                    pred.optInt("distanceMeters").takeIf { it >= 0 }
                } else {
                    null
                }
                add(
                    PlaceSuggestion(
                        label = label,
                        address = address,
                        latitude = null,
                        longitude = null,
                        distanceMeters = distance,
                        googlePlaceId = placeId
                    )
                )
            }
        }
    }

    internal fun parsePlaceDetailsJson(
        rawJson: String,
        biasLat: Double?,
        biasLng: Double?
    ): PlaceSearchResult? {
        val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        return parsePlaceObject(obj, biasLat, biasLng, fallbackQuery = "")
    }

    internal fun parseSearchTextJson(
        rawJson: String,
        biasLat: Double?,
        biasLng: Double?,
        fallbackQuery: String
    ): List<PlaceSearchResult> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val array = root.optJSONArray("places") ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                parsePlaceObject(obj, biasLat, biasLng, fallbackQuery)?.let { add(it) }
            }
        }
    }

    internal fun isApiNotEnabledResponse(httpCode: Int, errorBody: String): Boolean {
        if (httpCode == 403) return true
        if (httpCode !in 400..499) return false
        val upper = errorBody.uppercase(Locale.US)
        return upper.contains("PERMISSION_DENIED") ||
            upper.contains("ACCESS_DENIED") ||
            upper.contains("SERVICE_DISABLED") ||
            upper.contains("API_KEY_SERVICE_BLOCKED") ||
            upper.contains("LEGACYAPINOTACTIVATED") ||
            upper.contains("NOT ACTIVATED")
    }

    private fun parsePlaceObject(
        obj: JSONObject,
        biasLat: Double?,
        biasLng: Double?,
        fallbackQuery: String
    ): PlaceSearchResult? {
        val loc = obj.optJSONObject("location") ?: return null
        if (!loc.has("latitude") || !loc.has("longitude")) return null
        val lat = loc.optDouble("latitude", Double.NaN)
        val lng = loc.optDouble("longitude", Double.NaN)
        if (lat.isNaN() || lng.isNaN()) return null

        val displayName = obj.optJSONObject("displayName")?.optString("text")?.trim().orEmpty()
        val formattedAddress = obj.optString("formattedAddress").trim()
        val coordFallback = "%.5f, %.5f".format(Locale.US, lat, lng)
        val label = displayName.ifBlank {
            formattedAddress.substringBefore(',').trim()
                .ifBlank { fallbackQuery.ifBlank { coordFallback } }
        }
        val address = formattedAddress.ifBlank { label }
        val distance = if (biasLat != null && biasLng != null) {
            PlaceSearchEngine.haversineDistanceMeters(biasLat, biasLng, lat, lng)
        } else {
            null
        }
        return PlaceSearchResult(
            label = label,
            address = address,
            latitude = lat,
            longitude = lng,
            distanceMeters = distance
        )
    }

    private fun isWithinNotEnabledCooldown(): Boolean {
        val prev = lastNotEnabledAtMs
        if (prev <= 0L) return false
        val elapsed = System.currentTimeMillis() - prev
        return elapsed in 0..NOT_ENABLED_COOLDOWN_MS
    }

    private fun currentLanguageCode(): String =
        Locale.getDefault().toLanguageTag().ifBlank { "en" }

    private fun readManifestApiKey(context: Context): String? {
        cachedApiKey?.let { return it }
        val resolved = runCatching {
            val app = context.applicationContext
            val pm = app.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(
                    app.packageName,
                    PackageManager.ApplicationInfoFlags.of(PackageManager.GET_META_DATA.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(app.packageName, PackageManager.GET_META_DATA)
            }
            info.metaData?.getString(META_KEY_MAPS)
                ?.trim()
                ?.takeIf { it.isNotEmpty() && !it.startsWith("\${") }
        }.getOrNull()
        if (resolved != null) {
            cachedApiKey = resolved
        }
        return resolved
    }

    private fun readSigningCertSha1Hex(context: Context): String? {
        cachedCertSha1?.let { return it }
        val resolved = runCatching {
            val app = context.applicationContext
            val pm = app.packageManager
            val signerBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val pkgInfo = pm.getPackageInfo(app.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                val info = pkgInfo.signingInfo
                val sigs = if (info?.hasMultipleSigners() == true) {
                    info.apkContentsSigners
                } else {
                    info?.signingCertificateHistory
                }
                sigs?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(app.packageName, PackageManager.GET_SIGNATURES)
                    .signatures
                    ?.firstOrNull()
                    ?.toByteArray()
            } ?: return@runCatching null

            val digest = MessageDigest.getInstance("SHA-1").digest(signerBytes)
            digest.joinToString(separator = "") { b -> "%02X".format(Locale.US, b) }
        }.getOrNull()
        if (resolved != null) {
            cachedCertSha1 = resolved
        }
        return resolved
    }

    private sealed interface HttpOutcome {
        data class Success(val body: String) : HttpOutcome
        data object ApiNotEnabled : HttpOutcome
        data object Unavailable : HttpOutcome
    }

    private fun executeGet(
        context: Context,
        urlString: String,
        apiKey: String,
        fieldMask: String
    ): HttpOutcome = executeRequest(
        context = context,
        urlString = urlString,
        method = "GET",
        apiKey = apiKey,
        fieldMask = fieldMask,
        payload = null
    )

    private fun executePost(
        context: Context,
        urlString: String,
        apiKey: String,
        fieldMask: String,
        payload: String
    ): HttpOutcome = executeRequest(
        context = context,
        urlString = urlString,
        method = "POST",
        apiKey = apiKey,
        fieldMask = fieldMask,
        payload = payload
    )

    private fun executeRequest(
        context: Context,
        urlString: String,
        method: String,
        apiKey: String,
        fieldMask: String,
        payload: String?
    ): HttpOutcome {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
                setRequestProperty("X-Goog-Api-Key", apiKey)
                setRequestProperty("X-Android-Package", context.applicationContext.packageName)
                readSigningCertSha1Hex(context)?.let { sha1 ->
                    setRequestProperty("X-Android-Cert", sha1)
                }
                setRequestProperty("X-Goog-FieldMask", fieldMask)
                if (payload != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    val bytes = payload.toByteArray(Charsets.UTF_8)
                    setFixedLengthStreamingMode(bytes.size)
                    outputStream.use { it.write(bytes) }
                }
            }
            val code = conn.responseCode
            if (code in 200..299) {
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                HttpOutcome.Success(body)
            } else {
                val errBody = conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (isApiNotEnabledResponse(code, errBody)) {
                    HttpOutcome.ApiNotEnabled
                } else {
                    HttpOutcome.Unavailable
                }
            }
        } catch (_: Exception) {
            HttpOutcome.Unavailable
        } finally {
            conn?.disconnect()
        }
    }
}

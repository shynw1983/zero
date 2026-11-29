package com.zero.todo.feature.execute

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.google.android.gms.maps.model.LatLng

internal fun navigationIntents(
    point: LatLng,
    name: String,
    useAmap: Boolean,
    destinationInMainland: Boolean
): List<Intent> {
    val lat = point.latitude.toString()
    val lng = point.longitude.toString()
    if (useAmap) {
        val app = Uri.parse("amapuri://route/plan/").buildUpon()
            .appendQueryParameter("sourceApplication", "ZERO")
            .appendQueryParameter("dlat", lat)
            .appendQueryParameter("dlon", lng)
            .appendQueryParameter("dname", name)
            .appendQueryParameter("dev", if (destinationInMainland) "1" else "0")
            .appendQueryParameter("t", "2")
            .appendQueryParameter("m", "0")
            .build()
        val web = Uri.parse("https://uri.amap.com/marker").buildUpon()
            .appendQueryParameter("position", "$lng,$lat")
            .appendQueryParameter("coordinate", "wgs84")
            .appendQueryParameter("name", name)
            .appendQueryParameter("src", "ZERO")
            .build()
        return listOf(viewIntent(app, "com.autonavi.minimap"), viewIntent(web))
    }
    return listOf(
        viewIntent(Uri.parse("google.navigation:q=$lat,$lng&mode=w"), "com.google.android.apps.maps"),
        viewIntent(Uri.parse("geo:$lat,$lng?q=$lat,$lng(${Uri.encode(name)})"))
    )
}

private fun viewIntent(uri: Uri, pkg: String? = null): Intent =
    Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

internal fun launchMapNavigation(context: Context, intents: List<Intent>, onFallback: () -> Unit = {}): Boolean = intents.withIndex().any { (index, intent) ->
    try {
        context.startActivity(intent)
        if (index > 0) onFallback()
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

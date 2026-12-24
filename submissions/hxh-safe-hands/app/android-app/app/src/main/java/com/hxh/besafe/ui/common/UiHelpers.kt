package com.hxh.besafe.ui.common

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.ContextCompat
import com.hxh.besafe.BuildConfig
import com.hxh.besafe.R
import com.hxh.besafe.data.model.Incident
import com.hxh.besafe.data.model.IncidentLevel
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

object UiHelpers {
    const val OPEN_FREE_MAP_STYLE = "https://tiles.openfreemap.org/styles/positron"

    fun dialNumber(context: Context, phone: String?) {
        if (phone.isNullOrBlank()) return
        val intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", phone, null))
        runCatching { context.startActivity(intent) }
    }

    fun navigateTo(context: Context, lat: Double, lon: Double, label: String) {
        val encoded = Uri.encode(label)
        val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$lat,$lon($encoded)"))
        if (geoIntent.resolveActivity(context.packageManager) != null) {
            context.startActivity(geoIntent)
        } else {
            val web = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$lat,$lon")
            context.startActivity(Intent(Intent.ACTION_VIEW, web))
        }
    }

    fun openResponderMap(context: Context) {
        val url = Uri.parse(BuildConfig.RESPONDER_MAP_URL)
        val params = CustomTabColorSchemeParams.Builder()
            .setToolbarColor(ContextCompat.getColor(context, R.color.plum_primary))
            .build()
        val tabs = CustomTabsIntent.Builder()
            .setDefaultColorSchemeParams(params)
            .build()
        runCatching { tabs.launchUrl(context, url) }.onFailure {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url)) }
        }
    }

    private const val SOURCE_INCIDENTS = "safehands-incidents-src"
    private const val LAYER_INCIDENTS = "safehands-incidents-layer"

    fun renderIncidentMarkers(
        map: MapLibreMap,
        style: Style,
        incidents: List<Incident>,
        focusIncident: Incident? = null,
        zoom: Double = 14.0,
    ) {
        IncidentLevel.entries.forEach { level ->
            val key = "emblem_${level.code}"
            if (style.getImage(key) == null) {
                style.addImage(key, EmblemDrawable.toBitmap(level, 96))
            }
        }

        val features = incidents.filter { it.hasLocation }.map { inc ->
            Feature.fromGeometry(Point.fromLngLat(inc.longitude!!, inc.latitude!!)).apply {
                addStringProperty("incidentId", inc.id)
                addStringProperty("icon", "emblem_${inc.level}")
            }
        }
        val fc = FeatureCollection.fromFeatures(features)
        val existing = style.getSourceAs<GeoJsonSource>(SOURCE_INCIDENTS)
        if (existing != null) {
            existing.setGeoJson(fc)
        } else {
            style.addSource(GeoJsonSource(SOURCE_INCIDENTS, fc))
            val layer = SymbolLayer(LAYER_INCIDENTS, SOURCE_INCIDENTS).withProperties(
                PropertyFactory.iconImage("{icon}"),
                PropertyFactory.iconSize(0.75f),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            )
            style.addLayer(layer)
        }

        val target = focusIncident?.takeIf { it.hasLocation }
            ?: incidents.firstOrNull { it.hasLocation }
        if (target != null) {
            map.animateCamera(
                CameraUpdateFactory.newLatLngZoom(LatLng(target.latitude!!, target.longitude!!), zoom)
            )
        }
    }
}

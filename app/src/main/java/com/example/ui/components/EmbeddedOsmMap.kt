package com.example.ui.components

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocationOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.util.Locale

/**
 * Free embedded OpenStreetMap / Leaflet WebView (zero billing, no Google Maps API key).
 * Buffers coordinate updates until Leaflet finishes loading so no initial fix is dropped,
 * and supports follow/auto-center toggle for live device tracking.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun EmbeddedOsmMap(
    latitude: Double,
    longitude: Double,
    accuracy: Double,
    hasCoords: Boolean,
    follow: Boolean = true,
    markerLabel: String = "Live",
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    if (!hasCoords) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(210.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(colors.surfaceContainer),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(16.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.LocationOff,
                    contentDescription = "No location",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(34.dp)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "लाइव लोकेशन अभी उपलब्ध नहीं है",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "GPS और शेयरिंग चालू करें, फिर कुछ सेकंड प्रतीक्षा करें",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    val safeLat = latitude.coerceIn(-90.0, 90.0)
    val safeLng = longitude.coerceIn(-180.0, 180.0)
    val safeAcc = accuracy.coerceIn(5.0, 5000.0)
    val safeLabel = markerLabel.replace("'", "").replace("\n", " ").take(40)

    val html = remember {
        """
        <!DOCTYPE html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no"/>
          <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css"/>
          <style>
            html, body, #map { height: 100%; width: 100%; margin: 0; padding: 0; background: #e8f1ef; }
            .badge { position: absolute; bottom: 8px; left: 8px; z-index: 999; background: rgba(16,86,84,0.92); color: #fff; font: 600 11px sans-serif; padding: 4px 9px; border-radius: 999px; }
          </style>
        </head>
        <body>
          <div id="map"></div>
          <div class="badge" id="coords">लोड हो रहा है...</div>
          <script>
            var map, marker, circle;
            var pending = null;
            function applyPos(lat, lng, acc, follow, label) {
              var el = document.getElementById('coords');
              if (el) el.textContent = label + ': ' + lat.toFixed(5) + ', ' + lng.toFixed(5);
              if (typeof L === 'undefined') {
                pending = [lat, lng, acc, follow, label];
                return;
              }
              if (!map) {
                map = L.map('map', { zoomControl: true, attributionControl: true }).setView([lat, lng], 16);
                var tiles = L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 19, attribution: 'OpenStreetMap' }).addTo(map); tiles.on('tileerror', function() { if (!window._fb) { window._fb = 1; L.tileLayer('https://basemaps.cartocdn.com/light_all/{z}/{x}/{y}.png', { maxZoom: 19 }).addTo(map); } });
                marker = L.circleMarker([lat, lng], { radius: 9, color: '#ffffff', weight: 3, fillColor: '#105654', fillOpacity: 1 }).addTo(map);
                circle = L.circle([lat, lng], { radius: acc, color: '#105654', weight: 1, fillColor: '#105654', fillOpacity: 0.14 }).addTo(map);
                setTimeout(function() { if (map) map.invalidateSize(); }, 250);
              } else {
                marker.setLatLng([lat, lng]);
                circle.setLatLng([lat, lng]);
                circle.setRadius(acc);
                if (follow) {
                  map.setView([lat, lng], Math.max(map.getZoom(), 15), { animate: true });
                }
              }
            }
            function updatePos(lat, lng, acc, follow, label) {
              pending = [lat, lng, acc, follow, label];
              applyPos(lat, lng, acc, follow, label);
            }
            function onLeafletReady() {
              if (pending) applyPos(pending[0], pending[1], pending[2], pending[3], pending[4]);
            }
          </script>
          <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js" onload="onLeafletReady()" onerror="var s=document.createElement('script');s.src='https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/leaflet.min.js';s.onload=onLeafletReady;document.body.appendChild(s);"></script>
        </body>
        </html>
        """.trimIndent()
    }

    val jsCall = remember(safeLat, safeLng, safeAcc, follow, safeLabel) {
        String.format(
            Locale.US,
            "updatePos(%.6f, %.6f, %.1f, %s, '%s');",
            safeLat, safeLng, safeAcc, if (follow) "true" else "false", safeLabel
        )
    }

    AndroidView(
        modifier = modifier
            .fillMaxWidth()
            .height(340.dp)
            .clip(RoundedCornerShape(18.dp)),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.apply {
                    javaScriptEnabled = true; userAgentString = "EZAANFind/1.5 (Android; consent-based family location)"
                    domStorageEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    setGeolocationEnabled(false)
                    cacheMode = WebSettings.LOAD_DEFAULT
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                }
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        val latest = view?.tag as? String ?: jsCall
                        view?.evaluateJavascript(latest, null)
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean = true
                }
                tag = jsCall
                loadDataWithBaseURL("https://ezaan.find/", html, "text/html", "UTF-8", null)
            }
        },
        update = { webView ->
            if (webView.tag != jsCall) {
                webView.tag = jsCall
                webView.evaluateJavascript(jsCall, null)
            }
        }
    )
}

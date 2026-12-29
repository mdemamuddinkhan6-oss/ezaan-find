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
import androidx.compose.foundation.layout.fillMaxSize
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
 * Free embedded OpenStreetMap / Leaflet WebView (zero billing, no Google Maps API key required).
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun EmbeddedOsmMap(
    latitude: Double,
    longitude: Double,
    accuracy: Double,
    hasCoords: Boolean,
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
                    text = "शेयरिंग चालू करें और GPS मिलने की प्रतीक्षा करें",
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

    val html = remember {
        """
        <!DOCTYPE html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no"/>
          <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css"/>
          <style>
            html, body, #map { height: 100%; width: 100%; margin: 0; padding: 0; background: #e8f1ef; }
            .badge { position: absolute; bottom: 8px; left: 8px; z-index: 999; background: rgba(16,86,84,0.92); color: #fff; font: 600 11px sans-serif; padding: 4px 8px; border-radius: 999px; }
          </style>
        </head>
        <body>
          <div id="map"></div>
          <div class="badge" id="coords">OpenStreetMap</div>
          <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
          <script>
            var map, marker, circle;
            function updatePos(lat, lng, acc) {
              var txt = lat.toFixed(5) + ', ' + lng.toFixed(5);
              var el = document.getElementById('coords');
              if (el) el.textContent = txt;
              if (typeof L === 'undefined') return;
              if (!map) {
                map = L.map('map', { zoomControl: false, attributionControl: false }).setView([lat, lng], 16);
                L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 19 }).addTo(map);
                marker = L.circleMarker([lat, lng], { radius: 9, color: '#ffffff', weight: 3, fillColor: '#105654', fillOpacity: 1 }).addTo(map);
                circle = L.circle([lat, lng], { radius: acc, color: '#105654', weight: 1, fillColor: '#105654', fillOpacity: 0.14 }).addTo(map);
              } else {
                map.setView([lat, lng], Math.max(map.getZoom(), 15));
                marker.setLatLng([lat, lng]);
                circle.setLatLng([lat, lng]);
                circle.setRadius(acc);
              }
            }
          </script>
        </body>
        </html>
        """.trimIndent()
    }

    val jsCall = remember(safeLat, safeLng, safeAcc) {
        String.format(Locale.US, "updatePos(%.6f, %.6f, %.1f);", safeLat, safeLng, safeAcc)
    }

    AndroidView(
        modifier = modifier
            .fillMaxWidth()
            .height(220.dp)
            .clip(RoundedCornerShape(18.dp)),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    setGeolocationEnabled(false)
                    cacheMode = WebSettings.LOAD_DEFAULT
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                }
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        view?.evaluateJavascript(jsCall, null)
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean = true // keep sandboxed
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

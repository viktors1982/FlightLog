package com.flightlog.aviation.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.flightlog.aviation.data.map.MapTileCacheManager
import com.flightlog.aviation.data.model.Airport
import com.flightlog.aviation.data.model.CountryPolygon
import com.flightlog.aviation.data.model.MapProjectionMode
import com.flightlog.aviation.data.model.MapTileSource
import com.flightlog.aviation.data.model.WorldCity
import com.flightlog.aviation.domain.AviationGeoMath
import com.flightlog.aviation.domain.GeoPoint
import com.flightlog.aviation.domain.PassportRouteArc
import com.flightlog.aviation.domain.SolarTerminatorEngine
import com.flightlog.aviation.ui.theme.FlightColors
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/**
 * 100% Offline Planet-Level Aviation Map & 3D Orthographic Earth Globe Canvas.
 * Works completely offline in Airplane Mode using bundled Natural Earth 110m countries,
 * populated cities, and OurAirports commercial airports.
 * Optionally layers user-opted cached OSM/CartoDark/OpenTopo tiles in 2D mode.
 */
@Composable
fun WorldFlightMapCanvas(
    modifier: Modifier = Modifier,
    countries: List<CountryPolygon>,
    cities: List<WorldCity>,
    airports: List<Airport>,
    projectionMode: MapProjectionMode,
    tileSource: MapTileSource,
    allowOnlineTiles: Boolean,
    tileCacheManager: MapTileCacheManager?,
    aircraftLat: Double?,
    aircraftLon: Double?,
    aircraftHeadingDeg: Float = 0f,
    aircraftLabel: String = "",
    originAirport: Airport? = null,
    destinationAirport: Airport? = null,
    flownTrack: List<Pair<Double, Double>> = emptyList(),
    passportArcs: List<PassportRouteArc> = emptyList(),
    showTerminator: Boolean = true,
    showGraticule: Boolean = true,
    showCities: Boolean = true,
    showAirports: Boolean = true,
    followAircraft: Boolean = false,
    recenterNonce: Int = 0,
    epochMs: Long = System.currentTimeMillis()
) {
    var centerLat by remember { mutableDoubleStateOf(aircraftLat ?: 48.0) }
    var centerLon by remember { mutableDoubleStateOf(aircraftLon ?: 15.0) }
    var zoom by remember { mutableFloatStateOf(if (projectionMode == MapProjectionMode.PLANET_GLOBE_3D) 1.05f else 1.8f) }
    var tileTrigger by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(recenterNonce, followAircraft, aircraftLat, aircraftLon) {
        if ((followAircraft || recenterNonce > 0) && aircraftLat != null && aircraftLon != null) {
            centerLat = aircraftLat
            centerLon = aircraftLon
        }
    }

    val routeArc = remember(originAirport, destinationAirport) {
        if (originAirport != null && destinationAirport != null) {
            AviationGeoMath.sampleGreatCircleArc(
                originAirport.lat, originAirport.lon, destinationAirport.lat, destinationAirport.lon, 72
            )
        } else emptyList()
    }

    val terminatorPoints = remember(epochMs / 60_000L, showTerminator) {
        if (showTerminator) SolarTerminatorEngine.terminatorCurve(epochMs, 4) else emptyList()
    }
    val subsolar = remember(epochMs / 60_000L, showTerminator) {
        if (showTerminator) SolarTerminatorEngine.computeSubsolarPoint(epochMs) else null
    }

    val majorAirports = remember(airports) {
        airports.filter { it.tier == 1 }
    }

    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#B6D4EA")
            textSize = 24f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
    }
    val cityPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#8FA9BF")
            textSize = 21f
        }
    }
    val iataPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 28f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
    }

    // Touch pan & pinch zoom
    val gestureModifier = modifier.pointerInput(projectionMode) {
        detectTransformGestures { _, pan, zoomChange, _ ->
            zoom = (zoom * zoomChange).coerceIn(0.8f, if (projectionMode == MapProjectionMode.PLANET_GLOBE_3D) 4.2f else 28f)
            val degScale = if (projectionMode == MapProjectionMode.PLANET_GLOBE_3D) {
                0.24 / zoom
            } else {
                0.35 / zoom
            }
            centerLon = AviationGeoMath.normalizeLongitude(centerLon - pan.x * degScale)
            centerLat = (centerLat + pan.y * degScale).coerceIn(-82.0, 82.0)
        }
    }

    Canvas(modifier = gestureModifier) {
        // Trigger recomposition when newly fetched online tiles arrive
        @Suppress("UNUSED_EXPRESSION")
        tileTrigger

        if (projectionMode == MapProjectionMode.PLANET_GLOBE_3D) {
            draw3DPlanetGlobe(
                countries = countries,
                cities = cities,
                majorAirports = majorAirports,
                centerLat = centerLat,
                centerLon = centerLon,
                zoom = zoom,
                aircraftLat = aircraftLat,
                aircraftLon = aircraftLon,
                aircraftHeadingDeg = aircraftHeadingDeg,
                aircraftLabel = aircraftLabel,
                originAirport = originAirport,
                destinationAirport = destinationAirport,
                routeArc = routeArc,
                flownTrack = flownTrack,
                passportArcs = passportArcs,
                subsolar = subsolar,
                showTerminator = showTerminator,
                showGraticule = showGraticule,
                showCities = showCities,
                showAirports = showAirports,
                cityPaint = cityPaint,
                iataPaint = iataPaint
            )
        } else {
            draw2DWorldMap(
                countries = countries,
                cities = cities,
                majorAirports = majorAirports,
                centerLat = centerLat,
                centerLon = centerLon,
                zoom = zoom,
                tileSource = tileSource,
                allowOnlineTiles = allowOnlineTiles,
                tileCacheManager = tileCacheManager,
                onRequestTileFetch = { z, x, y ->
                    scope.launch {
                        val bmp = tileCacheManager?.fetchTileIfAllowed(tileSource, z, x, y, allowOnlineTiles)
                        if (bmp != null) tileTrigger++
                    }
                },
                aircraftLat = aircraftLat,
                aircraftLon = aircraftLon,
                aircraftHeadingDeg = aircraftHeadingDeg,
                aircraftLabel = aircraftLabel,
                originAirport = originAirport,
                destinationAirport = destinationAirport,
                routeArc = routeArc,
                flownTrack = flownTrack,
                passportArcs = passportArcs,
                terminatorPoints = terminatorPoints,
                subsolar = subsolar,
                showTerminator = showTerminator,
                showGraticule = showGraticule,
                showCities = showCities,
                showAirports = showAirports,
                labelPaint = labelPaint,
                cityPaint = cityPaint,
                iataPaint = iataPaint
            )
        }
    }
}

private fun DrawScope.draw3DPlanetGlobe(
    countries: List<CountryPolygon>,
    cities: List<WorldCity>,
    majorAirports: List<Airport>,
    centerLat: Double,
    centerLon: Double,
    zoom: Float,
    aircraftLat: Double?,
    aircraftLon: Double?,
    aircraftHeadingDeg: Float,
    aircraftLabel: String,
    originAirport: Airport?,
    destinationAirport: Airport?,
    routeArc: List<GeoPoint>,
    flownTrack: List<Pair<Double, Double>>,
    passportArcs: List<PassportRouteArc>,
    subsolar: com.flightlog.aviation.domain.SubsolarPoint?,
    showTerminator: Boolean,
    showGraticule: Boolean,
    showCities: Boolean,
    showAirports: Boolean,
    cityPaint: Paint,
    iataPaint: Paint
) {
    // Deep space backdrop
    drawRect(color = Color(0xFF02060C))

    val cx = size.width / 2f
    val cy = size.height / 2f
    val radius = (minOf(size.width, size.height) * 0.45f) * zoom

    // Atmospheric outer limb glow
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF0A2A47), Color(0xFF041426), Color(0x0002060C)),
            center = Offset(cx, cy),
            radius = radius * 1.12f
        ),
        radius = radius * 1.12f,
        center = Offset(cx, cy)
    )

    // Ocean sphere body
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF0B2540), Color(0xFF061629), Color(0xFF030B16)),
            center = Offset(cx - radius * 0.2f, cy - radius * 0.2f),
            radius = radius * 1.2f
        ),
        radius = radius,
        center = Offset(cx, cy)
    )

    fun proj(lat: Double, lon: Double) =
        AviationGeoMath.projectOrthographic(lat, lon, centerLat, centerLon, radius, cx, cy)

    // Graticule grid (30 deg parallels & meridians)
    if (showGraticule) {
        val gridColor = Color(0xFF14314A)
        val eqColor = Color(0xFF21527A)
        for (lat in -60..60 step 30) {
            val path = Path()
            var started = false
            for (lon in -180..180 step 6) {
                val p = proj(lat.toDouble(), lon.toDouble())
                if (p.visible) {
                    if (!started) {
                        path.moveTo(p.x, p.y)
                        started = true
                    } else {
                        path.lineTo(p.x, p.y)
                    }
                } else {
                    started = false
                }
            }
            drawPath(path, color = if (lat == 0) eqColor else gridColor, style = Stroke(width = if (lat == 0) 2f else 1.2f))
        }
        for (lon in -150..180 step 30) {
            val path = Path()
            var started = false
            for (lat in -84..84 step 6) {
                val p = proj(lat.toDouble(), lon.toDouble())
                if (p.visible) {
                    if (!started) {
                        path.moveTo(p.x, p.y)
                        started = true
                    } else {
                        path.lineTo(p.x, p.y)
                    }
                } else {
                    started = false
                }
            }
            drawPath(path, color = if (lon == 0) eqColor else gridColor, style = Stroke(width = if (lon == 0) 1.8f else 1.2f))
        }
    }

    // Natural Earth Continents & 177 Country Borders
    val landFill = Color(0xFF132D45)
    val landStroke = Color(0xFF2B5B84)
    for (country in countries) {
        // Quick hemisphere visibility check on bounding box center
        val midLat = (country.minLat + country.maxLat) / 2.0
        val midLon = (country.minLon + country.maxLon) / 2.0
        val centerCheck = proj(midLat, midLon)
        if (centerCheck.zDepth < -0.55f) continue

        for (ring in country.rings) {
            val path = Path()
            var started = false
            var visibleCount = 0
            val n = ring.size / 2
            for (i in 0 until n) {
                val p = proj(ring[i * 2 + 1].toDouble(), ring[i * 2].toDouble())
                if (p.visible) {
                    visibleCount++
                    if (!started) {
                        path.moveTo(p.x, p.y)
                        started = true
                    } else {
                        path.lineTo(p.x, p.y)
                    }
                } else {
                    started = false
                }
            }
            if (visibleCount >= 3) {
                path.close()
                drawPath(path, color = landFill)
                drawPath(path, color = landStroke, style = Stroke(width = 1.4f))
            }
        }
    }

    // Real-time Solar Day/Night Terminator Overlay on 3D Globe
    if (showTerminator && subsolar != null) {
        val phiS = AviationGeoMath.toRad(subsolar.latDeg)
        val lamS = AviationGeoMath.toRad(subsolar.lonDeg)
        // Draw crisp terminator line & night-side twilight dots/shading along terminator band
        val termPts = SolarTerminatorEngine.terminatorCurve(System.currentTimeMillis(), 3)
        val termPath = Path()
        var started = false
        for (pt in termPts) {
            val p = proj(pt.lat, pt.lon)
            if (p.visible) {
                if (!started) {
                    termPath.moveTo(p.x, p.y)
                    started = true
                } else {
                    termPath.lineTo(p.x, p.y)
                }
            } else {
                started = false
            }
        }
        drawPath(termPath, color = Color(0x99F59E0B), style = Stroke(width = 3f))

        // Subtle night-hemisphere shadow grid cells clipped visually within sphere
        val step = 12
        for (lat in -78..78 step step) {
            for (lon in -174..174 step step) {
                val p = proj(lat.toDouble(), lon.toDouble())
                if (!p.visible || p.zDepth < 0.08f) continue
                val phi = AviationGeoMath.toRad(lat.toDouble())
                val lam = AviationGeoMath.toRad(lon.toDouble())
                val cosZenith = sin(phi) * sin(phiS) + cos(phi) * cos(phiS) * cos(lam - lamS)
                if (cosZenith < -0.02) {
                    val alpha = ((-cosZenith).coerceIn(0.0, 0.6) * 0.55).toFloat()
                    drawCircle(
                        color = Color(0xFF01040A).copy(alpha = alpha),
                        radius = (radius * 0.145f).coerceAtLeast(8f),
                        center = Offset(p.x, p.y)
                    )
                }
            }
        }

        // Subsolar Sun indicator if on visible hemisphere
        val sunP = proj(subsolar.latDeg, subsolar.lonDeg)
        if (sunP.visible) {
            drawCircle(color = Color(0x44F59E0B), radius = 16f, center = Offset(sunP.x, sunP.y))
            drawCircle(color = FlightColors.Amber, radius = 6f, center = Offset(sunP.x, sunP.y))
        }
    }

    // Historical Passport Route Arcs
    for (arc in passportArcs) {
        val pts = AviationGeoMath.sampleGreatCircleArc(
            arc.originLat, arc.originLon, arc.destLat, arc.destLon, 36
        )
        drawGlobePolyline(pts.map { it.lat to it.lon }, ::proj, Color(0x88A855F7), 2.8f, dashed = false)
    }

    // Active Planned Great Circle Route Arc
    if (routeArc.size >= 2) {
        drawGlobePolyline(routeArc.map { it.lat to it.lon }, ::proj, FlightColors.Sky.copy(alpha = 0.85f), 4f, dashed = true)
    }

    // Recorded Live Flight Track
    if (flownTrack.size >= 2) {
        drawGlobePolyline(flownTrack, ::proj, FlightColors.Cyan, 5.5f, dashed = false)
    }

    // Major cities
    if (showCities) {
        val maxCities = when {
            zoom >= 2.2f -> 140
            zoom >= 1.4f -> 75
            else -> 32
        }
        for (city in cities.take(maxCities)) {
            val p = proj(city.lat, city.lon)
            if (!p.visible || p.zDepth < 0.25f) continue
            drawCircle(color = Color(0xAA94A3B8), radius = 3.2f, center = Offset(p.x, p.y))
            if (zoom >= 1.25f || city.population >= 5_000_000) {
                drawContext.canvas.nativeCanvas.drawText(city.name, p.x + 7f, p.y + 5f, cityPaint)
            }
        }
    }

    // Major hub airports
    if (showAirports && zoom >= 1.4f) {
        for (ap in majorAirports) {
            val p = proj(ap.lat, ap.lon)
            if (!p.visible || p.zDepth < 0.25f) continue
            drawCircle(color = FlightColors.Sky.copy(alpha = 0.65f), radius = 3.5f, center = Offset(p.x, p.y))
        }
    }

    // Origin & Destination Pins
    originAirport?.let { ap ->
        val p = proj(ap.lat, ap.lon)
        if (p.visible) {
            drawCircle(color = FlightColors.Emerald, radius = 9f, center = Offset(p.x, p.y))
            drawCircle(color = Color.White, radius = 4f, center = Offset(p.x, p.y))
            drawContext.canvas.nativeCanvas.drawText(ap.iata, p.x + 12f, p.y - 8f, iataPaint)
        }
    }
    destinationAirport?.let { ap ->
        val p = proj(ap.lat, ap.lon)
        if (p.visible) {
            drawCircle(color = FlightColors.Amber, radius = 9f, center = Offset(p.x, p.y))
            drawCircle(color = Color.White, radius = 4f, center = Offset(p.x, p.y))
            drawContext.canvas.nativeCanvas.drawText(ap.iata, p.x + 12f, p.y - 8f, iataPaint)
        }
    }

    // Live Aircraft Marker
    if (aircraftLat != null && aircraftLon != null) {
        val p = proj(aircraftLat, aircraftLon)
        if (p.visible) {
            drawAircraftMarker(Offset(p.x, p.y), aircraftHeadingDeg, aircraftLabel, iataPaint)
        }
    }

    // Crisp planet rim border
    drawCircle(
        color = Color(0x6638BDF8),
        radius = radius,
        center = Offset(cx, cy),
        style = Stroke(width = 2.5f)
    )
}

private fun DrawScope.drawGlobePolyline(
    coords: List<Pair<Double, Double>>,
    proj: (Double, Double) -> com.flightlog.aviation.domain.GlobePoint2D,
    color: Color,
    strokeWidth: Float,
    dashed: Boolean
) {
    val path = Path()
    var started = false
    for ((lat, lon) in coords) {
        val p = proj(lat, lon)
        if (p.visible) {
            if (!started) {
                path.moveTo(p.x, p.y)
                started = true
            } else {
                path.lineTo(p.x, p.y)
            }
        } else {
            started = false
        }
    }
    val style = if (dashed) {
        Stroke(width = strokeWidth, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)))
    } else {
        Stroke(width = strokeWidth, cap = StrokeCap.Round)
    }
    drawPath(path, color = color, style = style)
}

private fun DrawScope.draw2DWorldMap(
    countries: List<CountryPolygon>,
    cities: List<WorldCity>,
    majorAirports: List<Airport>,
    centerLat: Double,
    centerLon: Double,
    zoom: Float,
    tileSource: MapTileSource,
    allowOnlineTiles: Boolean,
    tileCacheManager: MapTileCacheManager?,
    onRequestTileFetch: (Int, Int, Int) -> Unit,
    aircraftLat: Double?,
    aircraftLon: Double?,
    aircraftHeadingDeg: Float,
    aircraftLabel: String,
    originAirport: Airport?,
    destinationAirport: Airport?,
    routeArc: List<GeoPoint>,
    flownTrack: List<Pair<Double, Double>>,
    passportArcs: List<PassportRouteArc>,
    terminatorPoints: List<GeoPoint>,
    subsolar: com.flightlog.aviation.domain.SubsolarPoint?,
    showTerminator: Boolean,
    showGraticule: Boolean,
    showCities: Boolean,
    showAirports: Boolean,
    labelPaint: Paint,
    cityPaint: Paint,
    iataPaint: Paint
) {
    // Deep oceanic OLED backdrop
    drawRect(color = Color(0xFF040E1A))

    // Web-Mercator world width in pixels
    val worldPx = (size.width * zoom).coerceAtLeast(size.width * 0.8f)

    fun mercYNorm(latDeg: Double): Double {
        val latRad = AviationGeoMath.toRad(latDeg.coerceIn(-85.0, 85.0))
        return (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0
    }

    val centerXWorld = ((centerLon + 180.0) / 360.0) * worldPx
    val centerYWorld = mercYNorm(centerLat) * worldPx

    fun lonToX(lon: Double): Float {
        val raw = ((lon + 180.0) / 360.0) * worldPx - centerXWorld
        // Wrap seamlessly around antimeridian to nearest horizontal copy
        var wrapped = ((raw + worldPx / 2.0) % worldPx + worldPx) % worldPx - worldPx / 2.0
        if (abs(wrapped) > worldPx / 2.0) wrapped = raw
        return (size.width / 2.0 + wrapped).toFloat()
    }

    fun latToY(lat: Double): Float {
        val yWorld = mercYNorm(lat) * worldPx
        return (size.height / 2.0 + (yWorld - centerYWorld)).toFloat()
    }

    // Optional cached online tiles (strictly opt-in; never breaks offline)
    if (tileSource != MapTileSource.OFFLINE_VECTOR && tileCacheManager != null) {
        val z = floor(ln((worldPx / 256.0).coerceAtLeast(1.0)) / ln(2.0)).toInt().coerceIn(1, tileSource.maxZoom)
        val n = 1 shl z
        val tileSizePx = (worldPx / n).toFloat()
        val (cxTile, cyTile) = MapTileCacheManager.latLonToTile(centerLat, centerLon, z)
        val halfCols = ((size.width / tileSizePx) / 2f).roundToInt() + 2
        val halfRows = ((size.height / tileSizePx) / 2f).roundToInt() + 2

        for (dx in -halfCols..halfCols) {
            for (dy in -halfRows..halfRows) {
                val tx = ((cxTile + dx) % n + n) % n
                val ty = cyTile + dy
                if (ty < 0 || ty >= n) continue
                val bmp = tileCacheManager.getCachedBitmap(tileSource, z, tx, ty)
                if (bmp != null) {
                    val left = (size.width / 2.0 + (tx * tileSizePx - centerXWorld)).toFloat()
                    // Handle horizontal world wrap copies
                    val wrappedLeft = if (left < -tileSizePx) left + worldPx else if (left > size.width + tileSizePx) left - worldPx else left
                    val top = (size.height / 2.0 + (ty * tileSizePx - centerYWorld)).toFloat()
                    drawImage(
                        image = bmp.asImageBitmap(),
                        dstOffset = IntOffset(wrappedLeft.roundToInt(), top.roundToInt()),
                        dstSize = IntSize(tileSizePx.roundToInt() + 1, tileSizePx.roundToInt() + 1)
                    )
                } else if (allowOnlineTiles) {
                    onRequestTileFetch(z, tx, ty)
                }
            }
        }
    }

    // Graticule (Equator, Tropics, Polar Circles, 15/30 deg lines)
    if (showGraticule) {
        val step = if (zoom >= 4f) 10 else if (zoom >= 2f) 15 else 30
        for (lat in -60..60 step step) {
            val y = latToY(lat.toDouble())
            if (y in -20f..(size.height + 20f)) {
                drawLine(
                    color = if (lat == 0) Color(0xFF1F4E73) else Color(0xFF0E253A),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = if (lat == 0) 2.2f else 1.1f
                )
            }
        }
        for (lon in -180..180 step step) {
            val x = lonToX(lon.toDouble())
            if (x in -20f..(size.width + 20f)) {
                drawLine(
                    color = if (lon == 0) Color(0xFF1F4E73) else Color(0xFF0E253A),
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = if (lon == 0) 2f else 1.1f
                )
            }
        }
    }

    // Always draw crisp Natural Earth vector landmass when in Offline Vector mode (or subtle borders over tiles)
    val fillAlpha = if (tileSource == MapTileSource.OFFLINE_VECTOR) 1f else 0.18f
    val landFill = Color(0xFF10283E).copy(alpha = fillAlpha)
    val landStroke = Color(0xFF285980).copy(alpha = if (tileSource == MapTileSource.OFFLINE_VECTOR) 0.9f else 0.4f)

    for (country in countries) {
        for (ring in country.rings) {
            val path = Path()
            val n = ring.size / 2
            var prevX = 0f
            var started = false
            for (i in 0 until n) {
                val x = lonToX(ring[i * 2].toDouble())
                val y = latToY(ring[i * 2 + 1].toDouble())
                if (!started || abs(x - prevX) > worldPx * 0.45f) {
                    path.moveTo(x, y)
                    started = true
                } else {
                    path.lineTo(x, y)
                }
                prevX = x
            }
            path.close()
            if (tileSource == MapTileSource.OFFLINE_VECTOR) {
                drawPath(path, color = landFill)
            }
            drawPath(path, color = landStroke, style = Stroke(width = 1.4f))
        }
    }

    // Real-time Solar Day/Night Terminator Overlay on 2D World Map
    if (showTerminator && terminatorPoints.size >= 2 && subsolar != null) {
        val termPath = Path()
        val nightPoly = Path()
        val nightPoleY = if (subsolar.declinationDeg >= 0.0) latToY(-84.5) else latToY(84.5)
        var prevX = 0f
        var started = false
        for (pt in terminatorPoints) {
            val x = lonToX(pt.lon)
            val y = latToY(pt.lat)
            if (!started || abs(x - prevX) > worldPx * 0.45f) {
                termPath.moveTo(x, y)
                if (!started) {
                    nightPoly.moveTo(x, nightPoleY)
                    nightPoly.lineTo(x, y)
                }
                started = true
            } else {
                termPath.lineTo(x, y)
                nightPoly.lineTo(x, y)
            }
            prevX = x
        }
        drawPath(termPath, color = Color(0xAAF59E0B), style = Stroke(width = 3f))

        // Subsolar sun point
        val sx = lonToX(subsolar.lonDeg)
        val sy = latToY(subsolar.latDeg)
        if (sx in -30f..(size.width + 30f) && sy in -30f..(size.height + 30f)) {
            drawCircle(color = Color(0x44F59E0B), radius = 16f, center = Offset(sx, sy))
            drawCircle(color = FlightColors.Amber, radius = 6f, center = Offset(sx, sy))
        }
    }

    // Historical Passport Route Arcs
    for (arc in passportArcs) {
        val pts = AviationGeoMath.sampleGreatCircleArc(
            arc.originLat, arc.originLon, arc.destLat, arc.destLon, 40
        )
        draw2DGeoPolyline(pts.map { it.lat to it.lon }, ::lonToX, ::latToY, worldPx, Color(0x88A855F7), 2.8f, false)
    }

    // Active Great Circle Route Arc
    if (routeArc.size >= 2) {
        draw2DGeoPolyline(routeArc.map { it.lat to it.lon }, ::lonToX, ::latToY, worldPx, FlightColors.Sky.copy(alpha = 0.85f), 4f, true)
    }

    // Recorded Flight Track
    if (flownTrack.size >= 2) {
        draw2DGeoPolyline(flownTrack, ::lonToX, ::latToY, worldPx, FlightColors.Cyan, 5.5f, false)
    }

    // Cities
    if (showCities) {
        val maxCities = when {
            zoom >= 6f -> cities.size
            zoom >= 3f -> 150
            zoom >= 1.5f -> 70
            else -> 30
        }
        for (city in cities.take(maxCities)) {
            val x = lonToX(city.lon)
            val y = latToY(city.lat)
            if (x !in -20f..(size.width + 20f) || y !in -20f..(size.height + 20f)) continue
            drawCircle(color = Color(0xBB94A3B8), radius = 3.2f, center = Offset(x, y))
            drawContext.canvas.nativeCanvas.drawText(city.name, x + 7f, y + 6f, cityPaint)
        }
    }

    // Major Hub Airports
    if (showAirports && zoom >= 2.0f) {
        for (ap in majorAirports) {
            val x = lonToX(ap.lon)
            val y = latToY(ap.lat)
            if (x !in -20f..(size.width + 20f) || y !in -20f..(size.height + 20f)) continue
            drawCircle(color = FlightColors.Sky.copy(alpha = 0.7f), radius = 3.6f, center = Offset(x, y))
            if (zoom >= 3.8f) {
                drawContext.canvas.nativeCanvas.drawText(ap.iata, x + 6f, y - 5f, labelPaint)
            }
        }
    }

    // Origin & Destination Pins
    originAirport?.let { ap ->
        val x = lonToX(ap.lon)
        val y = latToY(ap.lat)
        drawCircle(color = FlightColors.Emerald, radius = 9f, center = Offset(x, y))
        drawCircle(color = Color.White, radius = 4f, center = Offset(x, y))
        drawContext.canvas.nativeCanvas.drawText(ap.iata, x + 12f, y - 8f, iataPaint)
    }
    destinationAirport?.let { ap ->
        val x = lonToX(ap.lon)
        val y = latToY(ap.lat)
        drawCircle(color = FlightColors.Amber, radius = 9f, center = Offset(x, y))
        drawCircle(color = Color.White, radius = 4f, center = Offset(x, y))
        drawContext.canvas.nativeCanvas.drawText(ap.iata, x + 12f, y - 8f, iataPaint)
    }

    // Live Aircraft Icon
    if (aircraftLat != null && aircraftLon != null) {
        val x = lonToX(aircraftLon)
        val y = latToY(aircraftLat)
        drawAircraftMarker(Offset(x, y), aircraftHeadingDeg, aircraftLabel, iataPaint)
    }
}

private fun DrawScope.draw2DGeoPolyline(
    coords: List<Pair<Double, Double>>,
    lonToX: (Double) -> Float,
    latToY: (Double) -> Float,
    worldPx: Float,
    color: Color,
    strokeWidth: Float,
    dashed: Boolean
) {
    val path = Path()
    var started = false
    var prevX = 0f
    for ((lat, lon) in coords) {
        val x = lonToX(lon)
        val y = latToY(lat)
        if (!started || abs(x - prevX) > worldPx * 0.45f) {
            path.moveTo(x, y)
            started = true
        } else {
            path.lineTo(x, y)
        }
        prevX = x
    }
    val style = if (dashed) {
        Stroke(width = strokeWidth, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)))
    } else {
        Stroke(width = strokeWidth, cap = StrokeCap.Round)
    }
    drawPath(path, color = color, style = style)
}

private fun DrawScope.drawAircraftMarker(
    center: Offset,
    headingDeg: Float,
    label: String,
    labelPaint: Paint
) {
    // Radar pulse halo
    drawCircle(color = FlightColors.Cyan.copy(alpha = 0.22f), radius = 24f, center = center)
    drawCircle(color = FlightColors.Sky.copy(alpha = 0.45f), radius = 14f, center = center, style = Stroke(2f))

    // Rotated jet silhouette pointing along true heading (0 deg = North/Up)
    rotate(degrees = headingDeg, pivot = center) {
        val p = Path().apply {
            moveTo(center.x, center.y - 16f) // Nose
            lineTo(center.x + 3.5f, center.y - 4f)
            lineTo(center.x + 15f, center.y + 4f) // Right wing
            lineTo(center.x + 15f, center.y + 8f)
            lineTo(center.x + 3.5f, center.y + 4f)
            lineTo(center.x + 2.5f, center.y + 12f)
            lineTo(center.x + 7.5f, center.y + 15f) // Right tail
            lineTo(center.x + 7.5f, center.y + 17.5f)
            lineTo(center.x, center.y + 15f)
            lineTo(center.x - 7.5f, center.y + 17.5f) // Left tail
            lineTo(center.x - 7.5f, center.y + 15f)
            lineTo(center.x - 2.5f, center.y + 12f)
            lineTo(center.x - 3.5f, center.y + 4f)
            lineTo(center.x - 15f, center.y + 8f) // Left wing
            lineTo(center.x - 15f, center.y + 4f)
            lineTo(center.x - 3.5f, center.y - 4f)
            close()
        }
        drawPath(p, color = Color.White)
    }

    if (label.isNotBlank()) {
        drawContext.canvas.nativeCanvas.drawText(label, center.x + 22f, center.y - 12f, labelPaint)
    }
}

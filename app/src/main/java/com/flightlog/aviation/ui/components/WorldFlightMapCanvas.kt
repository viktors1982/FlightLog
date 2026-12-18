package com.flightlog.aviation.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.flightlog.aviation.data.map.MapTileCacheManager
import com.flightlog.aviation.data.model.Airport
import com.flightlog.aviation.data.model.CountryPolygon
import com.flightlog.aviation.data.model.MapProjectionMode
import com.flightlog.aviation.data.model.MapTileSource
import com.flightlog.aviation.data.model.TrackColorMode
import com.flightlog.aviation.data.model.TrackRenderSample
import com.flightlog.aviation.data.model.TurbulenceLevel
import com.flightlog.aviation.data.model.WorldCity
import com.flightlog.aviation.domain.AviationGeoMath
import com.flightlog.aviation.domain.GeoPoint
import com.flightlog.aviation.domain.PassportRouteArc
import com.flightlog.aviation.domain.SolarTerminatorEngine
import com.flightlog.aviation.domain.SubsolarPoint
import com.flightlog.aviation.ui.theme.FlightColors
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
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
    trackSamples: List<TrackRenderSample> = emptyList(),
    trackColorMode: TrackColorMode = TrackColorMode.SOLID,
    passportArcs: List<PassportRouteArc> = emptyList(),
    showTerminator: Boolean = true,
    showGraticule: Boolean = true,
    showCities: Boolean = true,
    showAirports: Boolean = true,
    followAircraft: Boolean = false,
    recenterNonce: Int = 0,
    onUserPan: () -> Unit = {},
    epochMs: Long = System.currentTimeMillis()
) {
    var centerLat by remember { mutableDoubleStateOf(aircraftLat ?: 48.0) }
    var centerLon by remember { mutableDoubleStateOf(aircraftLon ?: 15.0) }
    var zoom by remember { mutableFloatStateOf(if (projectionMode == MapProjectionMode.PLANET_GLOBE_3D) 1.05f else 1.8f) }
    var tileTrigger by remember { mutableIntStateOf(0) }
    val cacheVersionState = tileCacheManager?.cacheVersion?.collectAsState()
    val cacheVersion = cacheVersionState?.value ?: 0
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density

    // Clamp zoom smoothly when toggling between 2D Flat World and 3D Planet Globe
    LaunchedEffect(projectionMode) {
        zoom = if (projectionMode == MapProjectionMode.PLANET_GLOBE_3D) {
            zoom.coerceIn(0.85f, 4.2f)
        } else {
            zoom.coerceIn(0.85f, 28f)
        }
    }

    // One-shot recenter when user taps Recenter FAB (does not permanently lock free-pan)
    LaunchedEffect(recenterNonce) {
        if (recenterNonce > 0 && aircraftLat != null && aircraftLon != null) {
            centerLat = aircraftLat
            centerLon = aircraftLon
        }
    }

    // Continuous follow only while followAircraft is actively enabled
    LaunchedEffect(followAircraft, aircraftLat, aircraftLon) {
        if (followAircraft && aircraftLat != null && aircraftLon != null) {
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

    // Pre-sample passport arcs outside DrawScope for smooth 60fps gestures
    val sampledPassportArcs = remember(passportArcs) {
        passportArcs.map { arc ->
            AviationGeoMath.sampleGreatCircleArc(
                arc.originLat, arc.originLon, arc.destLat, arc.destLon, 36
            ).map { it.lat to it.lon }
        }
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

    val labelPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#B6D4EA")
            textSize = 9.5f * density
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
    }
    val cityPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#8FA9BF")
            textSize = 8.5f * density
        }
    }
    val iataPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 11f * density
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
    }

    // Touch pan & pinch zoom
    val gestureModifier = modifier.pointerInput(projectionMode) {
        detectTransformGestures { _, pan, zoomChange, _ ->
            if (hypot(pan.x.toDouble(), pan.y.toDouble()) > 2.0) {
                onUserPan()
            }
            val maxZ = if (projectionMode == MapProjectionMode.PLANET_GLOBE_3D) 4.2f else 28f
            zoom = (zoom * zoomChange).coerceIn(0.85f, maxZ)
            val degScale = if (projectionMode == MapProjectionMode.PLANET_GLOBE_3D) {
                (0.24 / zoom) / density.coerceAtLeast(1f) * 2.5
            } else {
                (0.35 / zoom) / density.coerceAtLeast(1f) * 2.5
            }
            centerLon = AviationGeoMath.normalizeLongitude(centerLon - pan.x * degScale)
            centerLat = (centerLat + pan.y * degScale).coerceIn(-82.0, 82.0)
        }
    }

    Canvas(modifier = gestureModifier) {
        // Trigger recomposition when newly fetched, prefetched, or cleared tiles change
        @Suppress("UNUSED_EXPRESSION")
        tileTrigger
        @Suppress("UNUSED_EXPRESSION")
        cacheVersion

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
                trackSamples = trackSamples,
                trackColorMode = trackColorMode,
                sampledPassportArcs = sampledPassportArcs,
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
                    val mgr = tileCacheManager ?: return@draw2DWorldMap
                    if (!mgr.isFetchSuppressed(tileSource, z, x, y)) {
                        scope.launch {
                            val bmp = mgr.fetchTileIfAllowed(tileSource, z, x, y, allowOnlineTiles)
                            if (bmp != null) tileTrigger++
                        }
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
                trackSamples = trackSamples,
                trackColorMode = trackColorMode,
                sampledPassportArcs = sampledPassportArcs,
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

private fun sampleSegmentColor(sample: TrackRenderSample, mode: TrackColorMode): Color = when (mode) {
    TrackColorMode.ALTITUDE -> FlightColors.altitudeColor(sample.altitudeM)
    TrackColorMode.SPEED -> FlightColors.speedColor(sample.speedMps)
    TrackColorMode.PHASE -> FlightColors.forPhase(sample.phase)
    TrackColorMode.TURBULENCE -> {
        val delta = abs(sample.verticalG - 1.0f)
        val lvl = when {
            delta < 0.06f -> TurbulenceLevel.SMOOTH
            delta < 0.16f -> TurbulenceLevel.LIGHT
            delta < 0.30f -> TurbulenceLevel.MODERATE
            else -> TurbulenceLevel.SEVERE
        }
        FlightColors.forTurbulence(lvl)
    }
    TrackColorMode.SOLID -> FlightColors.Cyan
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
    trackSamples: List<TrackRenderSample>,
    trackColorMode: TrackColorMode,
    sampledPassportArcs: List<List<Pair<Double, Double>>>,
    subsolar: SubsolarPoint?,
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

    // Clip all planetary geometry cleanly inside Earth's circular limb
    val globeClipPath = Path().apply {
        addOval(Rect(cx - radius, cy - radius, cx + radius, cy + radius))
    }

    clipPath(globeClipPath) {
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
        // Wide-span countries (Russia, Fiji, Antarctica, USA, Canada) bypass midpoint culling so they never disappear over the Pacific.
        val landFill = Color(0xFF132D45)
        val landStroke = Color(0xFF2B5B84)
        for (country in countries) {
            val lonSpan = country.maxLon - country.minLon
            val latSpan = country.maxLat - country.minLat
            if (lonSpan < 90f && latSpan < 60f) {
                val midLat = (country.minLat + country.maxLat) / 2.0
                val midLon = (country.minLon + country.maxLon) / 2.0
                if (proj(midLat, midLon).zDepth < -0.50f) continue
            }

            for (ring in country.rings) {
                val n = ring.size / 2
                if (n < 3) continue
                var anyVisible = false
                for (i in 0 until n) {
                    if (proj(ring[i * 2 + 1].toDouble(), ring[i * 2].toDouble()).visible) {
                        anyVisible = true
                        break
                    }
                }
                if (!anyVisible) continue

                // Project ring clamping far-hemisphere vertices radially onto the globe limb so polygons
                // crossing the horizon close smoothly along the rim with no interior chord cuts.
                val path = Path()
                for (i in 0 until n) {
                    val p = proj(ring[i * 2 + 1].toDouble(), ring[i * 2].toDouble())
                    val px: Float
                    val py: Float
                    if (p.zDepth >= 0f) {
                        px = p.x
                        py = p.y
                    } else {
                        val dx = p.x - cx
                        val dy = p.y - cy
                        val d = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1e-3f)
                        px = cx + (dx / d) * radius
                        py = cy + (dy / d) * radius
                    }
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
                drawPath(path, color = landFill)
                drawPath(path, color = landStroke, style = Stroke(width = 1.4f))
            }
        }

        // Exact Analytical 3D Solar Day/Night Terminator Overlay (works for any epochMs, equinox, or polar season)
        if (showTerminator && subsolar != null) {
            drawGlobeSolarTerminator(
                subsolar = subsolar,
                centerLat = centerLat,
                centerLon = centerLon,
                cx = cx,
                cy = cy,
                radius = radius
            )
            val sunP = proj(subsolar.latDeg, subsolar.lonDeg)
            if (sunP.visible) {
                drawCircle(color = Color(0x44F59E0B), radius = 16f, center = Offset(sunP.x, sunP.y))
                drawCircle(color = FlightColors.Amber, radius = 6f, center = Offset(sunP.x, sunP.y))
            }
        }

        // Historical Passport Route Arcs
        for (pts in sampledPassportArcs) {
            drawGlobePolyline(pts, ::proj, Color(0x88A855F7), 2.8f, dashed = false)
        }

        // Active Planned Great Circle Route Arc
        if (routeArc.size >= 2) {
            drawGlobePolyline(routeArc.map { it.lat to it.lon }, ::proj, FlightColors.Sky.copy(alpha = 0.85f), 4f, dashed = true)
        }

        // Recorded Flight Track (color-coded by Altitude / Speed / Phase / Turbulence or Solid)
        if (trackSamples.size >= 2 && trackColorMode != TrackColorMode.SOLID) {
            drawColoredGlobeTrack(trackSamples, trackColorMode, ::proj, 5.5f)
        } else if (flownTrack.size >= 2) {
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
    }

    // Origin & Destination Pins (drawn unclipped so labels near the limb stay readable)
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

/**
 * Analytically computes the exact 3D Orthographic Day/Night Terminator curve and closed night hemisphere
 * from the unit Sun direction vector in camera space — zero equinox/polar singularities, zero dot artifacts.
 */
private fun DrawScope.drawGlobeSolarTerminator(
    subsolar: SubsolarPoint,
    centerLat: Double,
    centerLon: Double,
    cx: Float,
    cy: Float,
    radius: Float
) {
    val phiS = AviationGeoMath.toRad(subsolar.latDeg)
    val phi0 = AviationGeoMath.toRad(centerLat)
    val dLam = AviationGeoMath.toRad(subsolar.lonDeg - centerLon)

    val cosPhiS = cos(phiS)
    val sinPhiS = sin(phiS)
    val cosPhi0 = cos(phi0)
    val sinPhi0 = sin(phi0)
    val cosDLam = cos(dLam)

    // Sun unit vector in screen-aligned orthographic camera space (+x right, +y down, +z toward viewer)
    val sx = cosPhiS * sin(dLam)
    val sy = -(cosPhi0 * sinPhiS - sinPhi0 * cosPhiS * cosDLam)
    val sz = sinPhi0 * sinPhiS + cosPhi0 * cosPhiS * cosDLam

    val hLen = hypot(sx, sy)
    if (hLen < 1e-4) {
        if (sz < 0.0) {
            // Entire visible hemisphere faces away from the Sun
            drawCircle(color = Color(0x6B01050D), radius = radius, center = Offset(cx, cy))
        }
        return
    }

    // Orthonormal basis (u, v) spanning the terminator great-circle plane (orthogonal to S):
    // u lies on the sphere limb (z = 0), v points toward the front hemisphere (v.z = hLen > 0)
    val ux = -sy / hLen
    val uy = sx / hLen
    val vx = -sz * sx / hLen
    val vy = -sz * sy / hLen

    val termPath = Path()
    val nightPath = Path()
    val steps = 60
    for (i in 0..steps) {
        val theta = PI * i.toDouble() / steps.toDouble()
        val px = cx + radius * (cos(theta) * ux + sin(theta) * vx).toFloat()
        val py = cy + radius * (cos(theta) * uy + sin(theta) * vy).toFloat()
        if (i == 0) {
            termPath.moveTo(px, py)
            nightPath.moveTo(px, py)
        } else {
            termPath.lineTo(px, py)
            nightPath.lineTo(px, py)
        }
    }

    // Close night hemisphere along the outer sphere limb from -u back to +u through the antisolar side (-sx, -sy)
    val angleMinusU = atan2(-uy, -ux)
    val rimSteps = 48
    for (i in 1..rimSteps) {
        val a = angleMinusU - PI * i.toDouble() / rimSteps.toDouble()
        val rx = cx + radius * cos(a).toFloat()
        val ry = cy + radius * sin(a).toFloat()
        nightPath.lineTo(rx, ry)
    }
    nightPath.close()

    drawPath(nightPath, color = Color(0x6B01050D))
    drawPath(termPath, color = Color(0x99F59E0B), style = Stroke(width = 3f, cap = StrokeCap.Round))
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

private fun DrawScope.drawColoredGlobeTrack(
    samples: List<TrackRenderSample>,
    mode: TrackColorMode,
    proj: (Double, Double) -> com.flightlog.aviation.domain.GlobePoint2D,
    strokeWidth: Float
) {
    for (i in 1 until samples.size) {
        val a = proj(samples[i - 1].lat, samples[i - 1].lon)
        val b = proj(samples[i].lat, samples[i].lon)
        if (a.visible && b.visible) {
            drawLine(
                color = sampleSegmentColor(samples[i], mode),
                start = Offset(a.x, a.y),
                end = Offset(b.x, b.y),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )
        }
    }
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
    trackSamples: List<TrackRenderSample>,
    trackColorMode: TrackColorMode,
    sampledPassportArcs: List<List<Pair<Double, Double>>>,
    terminatorPoints: List<GeoPoint>,
    subsolar: SubsolarPoint?,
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
    val worldPx = (size.width * zoom).coerceAtLeast(size.width * 0.85f)

    fun mercYNorm(latDeg: Double): Double {
        val latRad = AviationGeoMath.toRad(latDeg.coerceIn(-85.0, 85.0))
        return (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0
    }

    val centerXWorld = ((centerLon + 180.0) / 360.0) * worldPx
    val centerYWorld = mercYNorm(centerLat) * worldPx

    /** Unwrapped X for a single world copy shifted by `shift * worldPx` (eliminates wrap-seam fill bugs!) */
    fun rawLonToX(lon: Double, shift: Int = 0): Float =
        (size.width / 2.0 + (((lon + 180.0) / 360.0) * worldPx - centerXWorld) + shift * worldPx).toFloat()

    /** Wrapped X for point markers (cities, airports, aircraft) centered on viewport */
    fun lonToX(lon: Double): Float {
        val raw = ((lon + 180.0) / 360.0) * worldPx - centerXWorld
        var wrapped = ((raw + worldPx / 2.0) % worldPx + worldPx) % worldPx - worldPx / 2.0
        if (abs(wrapped) > worldPx / 2.0) wrapped = raw
        return (size.width / 2.0 + wrapped).toFloat()
    }

    fun latToY(lat: Double): Float {
        val yWorld = mercYNorm(lat) * worldPx
        return (size.height / 2.0 + (yWorld - centerYWorld)).toFloat()
    }

    // 1. Always render crisp offline Natural Earth vector landmass as the base layer so
    // Airplane Mode NEVER shows blank ocean even when outside a cached raster corridor!
    val landFill = Color(0xFF10283E)
    val landStrokeBase = Color(0xFF285980)
    for (shift in -1..1) {
        val shiftOffset = shift * worldPx
        for (country in countries) {
            val minX = rawLonToX(country.minLon.toDouble(), shift)
            val maxX = rawLonToX(country.maxLon.toDouble(), shift)
            if (maxX < -16f || minX > size.width + 16f) continue
            val minY = latToY(country.maxLat.toDouble())
            val maxY = latToY(country.minLat.toDouble())
            if (maxY < -16f || minY > size.height + 16f) continue

            for (ring in country.rings) {
                val n = ring.size / 2
                if (n < 3) continue
                val path = Path()
                for (i in 0 until n) {
                    val x = (size.width / 2.0 + (((ring[i * 2].toDouble() + 180.0) / 360.0) * worldPx - centerXWorld) + shiftOffset).toFloat()
                    val y = latToY(ring[i * 2 + 1].toDouble())
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                drawPath(path, color = landFill)
                drawPath(path, color = landStrokeBase, style = Stroke(width = 1.4f))
            }
        }
    }

    // 2. Optional cached / opt-in online Web-Mercator raster tiles layered cleanly over vector base
    if (tileSource != MapTileSource.OFFLINE_VECTOR && tileCacheManager != null) {
        val z = floor(ln((worldPx / 256.0).coerceAtLeast(1.0)) / ln(2.0)).toInt().coerceIn(1, tileSource.maxZoom)
        val n = 1 shl z
        val tileSizePx = (worldPx / n).toFloat()
        val (cxTile, cyTile) = MapTileCacheManager.latLonToTile(centerLat, centerLon, z)
        val halfCols = ((size.width / tileSizePx) / 2f).roundToInt() + 2
        val halfRows = ((size.height / tileSizePx) / 2f).roundToInt() + 2

        for (dx in -halfCols..halfCols) {
            val unwrappedTx = cxTile + dx
            val tx = ((unwrappedTx % n) + n) % n
            val left = (size.width / 2.0 + (unwrappedTx * tileSizePx - centerXWorld)).toFloat()
            if (left + tileSizePx < -4f || left > size.width + 4f) continue
            for (dy in -halfRows..halfRows) {
                val ty = cyTile + dy
                if (ty < 0 || ty >= n) continue
                val top = (size.height / 2.0 + (ty * tileSizePx - centerYWorld)).toFloat()
                if (top + tileSizePx < -4f || top > size.height + 4f) continue
                val bmp = tileCacheManager.getCachedBitmap(tileSource, z, tx, ty)
                if (bmp != null) {
                    drawImage(
                        image = bmp.asImageBitmap(),
                        dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                        dstSize = IntSize(tileSizePx.roundToInt() + 1, tileSizePx.roundToInt() + 1)
                    )
                } else if (allowOnlineTiles) {
                    onRequestTileFetch(z, tx, ty)
                }
            }
        }
    }

    // 3. Graticule (Equator, Tropics, Polar Circles, 10/15/30 deg lines)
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
        for (shift in -1..1) {
            for (lon in -180 until 180 step step) {
                val x = rawLonToX(lon.toDouble(), shift)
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
    }

    // 4. Real-time Solar Day/Night Terminator Shading & Twilight Curve on 2D World Map (unwrapped across shifts)
    if (showTerminator && terminatorPoints.size >= 2 && subsolar != null) {
        val nightPoleY = if (subsolar.declinationDeg >= 0.0) latToY(-85.0) else latToY(85.0)
        for (shift in -1..1) {
            val firstX = rawLonToX(terminatorPoints.first().lon, shift)
            val lastX = rawLonToX(terminatorPoints.last().lon, shift)
            if (lastX < -20f || firstX > size.width + 20f) continue

            val termPath = Path()
            val nightPoly = Path()
            nightPoly.moveTo(firstX, nightPoleY)
            for (idx in terminatorPoints.indices) {
                val pt = terminatorPoints[idx]
                val x = rawLonToX(pt.lon, shift)
                val y = latToY(pt.lat)
                if (idx == 0) termPath.moveTo(x, y) else termPath.lineTo(x, y)
                nightPoly.lineTo(x, y)
            }
            nightPoly.lineTo(lastX, nightPoleY)
            nightPoly.close()

            drawPath(nightPoly, color = Color(0x5501050D))
            drawPath(termPath, color = Color(0xAAF59E0B), style = Stroke(width = 3f, cap = StrokeCap.Round))
        }

        // Subsolar sun marker
        val sx = lonToX(subsolar.lonDeg)
        val sy = latToY(subsolar.latDeg)
        if (sx in -30f..(size.width + 30f) && sy in -30f..(size.height + 30f)) {
            drawCircle(color = Color(0x44F59E0B), radius = 16f, center = Offset(sx, sy))
            drawCircle(color = FlightColors.Amber, radius = 6f, center = Offset(sx, sy))
        }
    }

    // 5. Historical Passport Route Arcs
    for (pts in sampledPassportArcs) {
        draw2DGeoPolyline(pts, ::lonToX, ::latToY, worldPx, Color(0x88A855F7), 2.8f, false)
    }

    // 6. Active Great Circle Route Arc
    if (routeArc.size >= 2) {
        draw2DGeoPolyline(routeArc.map { it.lat to it.lon }, ::lonToX, ::latToY, worldPx, FlightColors.Sky.copy(alpha = 0.85f), 4f, true)
    }

    // 7. Recorded Flight Track (color-coded by TrackColorMode or Solid)
    if (trackSamples.size >= 2 && trackColorMode != TrackColorMode.SOLID) {
        drawColored2DTrack(trackSamples, trackColorMode, ::lonToX, ::latToY, worldPx, 5.5f)
    } else if (flownTrack.size >= 2) {
        draw2DGeoPolyline(flownTrack, ::lonToX, ::latToY, worldPx, FlightColors.Cyan, 5.5f, false)
    }

    // 8. Cities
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

    // 9. Major Hub Airports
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

    // 10. Origin & Destination Pins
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

    // 11. Live Aircraft Icon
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

private fun DrawScope.drawColored2DTrack(
    samples: List<TrackRenderSample>,
    mode: TrackColorMode,
    lonToX: (Double) -> Float,
    latToY: (Double) -> Float,
    worldPx: Float,
    strokeWidth: Float
) {
    var prevX = lonToX(samples[0].lon)
    var prevY = latToY(samples[0].lat)
    for (i in 1 until samples.size) {
        val x = lonToX(samples[i].lon)
        val y = latToY(samples[i].lat)
        if (abs(x - prevX) <= worldPx * 0.45f) {
            drawLine(
                color = sampleSegmentColor(samples[i], mode),
                start = Offset(prevX, prevY),
                end = Offset(x, y),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )
        }
        prevX = x
        prevY = y
    }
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

package com.flightlog.aviation.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.flightlog.aviation.data.local.FlightEntity
import com.flightlog.aviation.data.local.FlightPointEntity
import com.flightlog.aviation.data.model.CountryPolygon
import com.flightlog.aviation.data.model.FlightUnitSystem
import com.flightlog.aviation.domain.AircraftCatalog
import com.flightlog.aviation.domain.AviationGeoMath
import com.flightlog.aviation.domain.TurbulenceAndLandingEngine
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Generates a crisp 1080x1350 OLED Pure Black Aviation Boarding-Pass & Planet Map Story Card PNG.
 */
object FlightCardRenderer {

    fun renderToFile(
        context: Context,
        flight: FlightEntity,
        points: List<FlightPointEntity>,
        countries: List<CountryPolygon>,
        units: FlightUnitSystem
    ): File {
        val width = 1080
        val height = 1350
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        // Pure OLED black backdrop with subtle midnight radial atmosphere
        canvas.drawColor(Color.BLACK)
        val bgPaint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, 0f, height.toFloat(),
                intArrayOf(Color.parseColor("#04111F"), Color.BLACK, Color.parseColor("#030A12")),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        val contentWidth = width - 128f

        // Header branding
        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#38BDF8")
            textSize = 34f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.14f
        }
        drawFittedText(canvas, "FLIGHTLOG // AVIATION DOSSIER", 64f, 88f, contentWidth, brandPaint, minTextSize = 24f)

        val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#94A3B8")
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val routeSub = buildString {
            if (flight.flightNumber.isNotBlank()) append("${flight.flightNumber} · ")
            append(AircraftCatalog.displayName(flight.aircraftCode))
            append(" · ")
            append(FlightFormatUtils.formatDateShort(flight.startTimeMs))
        }
        drawFittedText(canvas, routeSub, 64f, 130f, contentWidth, datePaint, minTextSize = 20f)

        // Big IATA Route Headline
        val iataPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 108f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val originTxt = flight.originIata.ifBlank { "DEP" }
        val destTxt = flight.destIata.ifBlank { "ARR" }
        drawFittedText(canvas, "$originTxt → $destTxt", 64f, 245f, contentWidth, iataPaint, minTextSize = 64f)

        val cityPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CBD5E1")
            textSize = 30f
        }
        val cityLine = if (flight.originName.isNotBlank() && flight.destName.isNotBlank()) {
            "${flight.originName}  to  ${flight.destName}"
        } else {
            flight.title
        }
        drawFittedText(canvas, cityLine, 64f, 290f, contentWidth, cityPaint, minTextSize = 22f)

        // World Map / Planet Globe Window
        val mapRect = RectF(64f, 330f, width - 64f, 870f)
        val mapBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#061321") }
        canvas.drawRoundRect(mapRect, 28f, 28f, mapBgPaint)

        val clipPath = Path().apply { addRoundRect(mapRect, 28f, 28f, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clipPath)
        drawMapInsideCard(canvas, mapRect, flight, points, countries)
        canvas.restore()

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1D3B56")
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRoundRect(mapRect, 28f, 28f, borderPaint)

        // 6 Telemetry Metric Cards
        val distM = maxOf(flight.distanceFlownM, flight.greatCircleDistanceM)
        val durMs = ((flight.endTimeMs ?: flight.startTimeMs) - flight.startTimeMs)
            .takeIf { it > 60_000L } ?: (flight.scheduledDurationMin * 60_000L)

        val metrics = listOf(
            "DISTANCE" to FlightFormatUtils.formatDistance(distM, units),
            "DURATION" to FlightFormatUtils.formatDurationMs(durMs),
            "MAX ALTITUDE" to FlightFormatUtils.formatAltitudeWithFl(flight.maxAltitudeM, units),
            "MAX SPEED" to FlightFormatUtils.formatSpeed(flight.maxSpeedMps, units),
            "COSMIC DOSE" to String.format(Locale.US, "%.1f µSv", flight.cosmicDoseMicroSv),
            "LANDING / CO₂" to (flight.landingScore?.let { "$it/100 ${TurbulenceAndLandingEngine.landingGradeLabel(it)}" }
                ?: String.format(Locale.US, "%.0f kg CO₂", flight.co2KgIcao))
        )

        val cardW = (width - 128f - 24f) / 2f
        val cardH = 122f
        val cardFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0B1622") }
        val cardStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1B3146")
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#7DD3FC")
            textSize = 22f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.08f
        }
        val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 36f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }

        val cardTextMaxW = cardW - 52f
        for (idx in metrics.indices) {
            val col = idx % 2
            val row = idx / 2
            val left = 64f + col * (cardW + 24f)
            val top = 905f + row * (cardH + 20f)
            val rect = RectF(left, top, left + cardW, top + cardH)
            canvas.drawRoundRect(rect, 20f, 20f, cardFill)
            canvas.drawRoundRect(rect, 20f, 20f, cardStroke)
            drawFittedText(canvas, metrics[idx].first, left + 26f, top + 44f, cardTextMaxW, labelPaint, minTextSize = 18f)
            drawFittedText(canvas, metrics[idx].second, left + 26f, top + 96f, cardTextMaxW, valPaint, minTextSize = 24f)
        }

        val outDir = File(context.cacheDir, "cards").apply { mkdirs() }
        val file = File(outDir, "FlightLog_${originTxt}_${destTxt}_${flight.id}.png")
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
        }
        bmp.recycle()
        return file
    }

    internal data class FittedText(val text: String, val textSize: Float)

    internal fun fitTextToWidth(
        text: String,
        maxWidth: Float,
        baseTextSize: Float,
        minTextSize: Float,
        measureWidth: (String, Float) -> Float,
        breakPrefixCount: ((String, Float, Float) -> Int)? = null
    ): FittedText {
        if (text.isEmpty() || maxWidth <= 0f) return FittedText("", baseTextSize)
        val floorSize = minTextSize.coerceAtMost(baseTextSize)
        var size = baseTextSize
        val initialWidth = measureWidth(text, size)
        if (initialWidth > maxWidth && size > floorSize) {
            size = (size * (maxWidth / initialWidth) * 0.99f).coerceAtLeast(floorSize)
            var guard = 0
            while (measureWidth(text, size) > maxWidth && size > floorSize && guard < 16) {
                size = (size - 1f).coerceAtLeast(floorSize)
                guard++
            }
        }
        if (measureWidth(text, size) <= maxWidth) {
            return FittedText(text, size)
        }
        val ellipsis = "…"
        val avail = (maxWidth - measureWidth(ellipsis, size)).coerceAtLeast(0f)
        val count = if (breakPrefixCount != null) {
            breakPrefixCount(text, size, avail)
        } else {
            var lo = 0
            var hi = text.length
            while (lo < hi) {
                val mid = (lo + hi + 1) / 2
                if (measureWidth(text.substring(0, mid), size) <= avail) {
                    lo = mid
                } else {
                    hi = mid - 1
                }
            }
            lo
        }
        var end = count.coerceIn(0, text.length)
        var candidate = if (end > 0) text.substring(0, end).trimEnd() + ellipsis else ellipsis
        while (end > 0 && measureWidth(candidate, size) > maxWidth) {
            end--
            candidate = if (end > 0) text.substring(0, end).trimEnd() + ellipsis else ellipsis
        }
        return FittedText(candidate, size)
    }

    private fun drawFittedText(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        maxWidth: Float,
        basePaint: Paint,
        minTextSize: Float
    ) {
        if (text.isEmpty() || maxWidth <= 0f) return
        val paint = Paint(basePaint)
        val fitted = fitTextToWidth(
            text = text,
            maxWidth = maxWidth,
            baseTextSize = basePaint.textSize,
            minTextSize = minTextSize,
            measureWidth = { s, sz ->
                paint.textSize = sz
                paint.measureText(s)
            },
            breakPrefixCount = { s, sz, avail ->
                paint.textSize = sz
                paint.breakText(s, true, avail, null)
            }
        )
        if (fitted.text.isEmpty()) return
        paint.textSize = fitted.textSize
        canvas.drawText(fitted.text, x, y, paint)
    }

    private fun drawMapInsideCard(
        canvas: Canvas,
        rect: RectF,
        flight: FlightEntity,
        points: List<FlightPointEntity>,
        countries: List<CountryPolygon>
    ) {
        val landFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#11263B")
            style = Paint.Style.FILL
        }
        val landStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#24496B")
            style = Paint.Style.STROKE
            strokeWidth = 1.4f
        }

        // Equirectangular planet map fit
        fun lonToX(lon: Double): Float = rect.left + ((lon + 180.0) / 360.0).toFloat() * rect.width()
        fun latToY(lat: Double): Float = rect.top + ((90.0 - lat) / 180.0).toFloat() * rect.height()

        for (c in countries) {
            for (ring in c.rings) {
                val path = Path()
                val n = ring.size / 2
                for (i in 0 until n) {
                    val x = lonToX(ring[i * 2].toDouble())
                    val y = latToY(ring[i * 2 + 1].toDouble())
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                canvas.drawPath(path, landFill)
                canvas.drawPath(path, landStroke)
            }
        }

        // Great circle dashed route
        if (flight.originLat != null && flight.originLon != null && flight.destLat != null && flight.destLon != null) {
            val arc = AviationGeoMath.sampleGreatCircleArc(
                flight.originLat, flight.originLon, flight.destLat, flight.destLon, 72
            )
            val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#38BDF8")
                style = Paint.Style.STROKE
                strokeWidth = 5f
                pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
            }
            drawGeoPolyline(canvas, arc.map { it.lat to it.lon }, ::lonToX, ::latToY, arcPaint)
        }

        // Recorded GPS path
        if (points.size >= 2) {
            val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#00E5FF")
                style = Paint.Style.STROKE
                strokeWidth = 6f
                strokeCap = Paint.Cap.ROUND
            }
            drawGeoPolyline(canvas, points.map { it.lat to it.lon }, ::lonToX, ::latToY, trackPaint)
        }

        // Origin & Destination Pins
        val pinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#10B981") }
        val destPinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F59E0B") }
        flight.originLat?.let { oLat ->
            flight.originLon?.let { oLon ->
                canvas.drawCircle(lonToX(oLon), latToY(oLat), 10f, pinPaint)
            }
        }
        flight.destLat?.let { dLat ->
            flight.destLon?.let { dLon ->
                canvas.drawCircle(lonToX(dLon), latToY(dLat), 10f, destPinPaint)
            }
        }
    }

    private fun drawGeoPolyline(
        canvas: Canvas,
        coords: List<Pair<Double, Double>>,
        lonToX: (Double) -> Float,
        latToY: (Double) -> Float,
        paint: Paint
    ) {
        val path = Path()
        var started = false
        var prevLon = 0.0
        for ((lat, lon) in coords) {
            val x = lonToX(lon)
            val y = latToY(lat)
            if (!started || kotlin.math.abs(lon - prevLon) > 180.0) {
                path.moveTo(x, y)
                started = true
            } else {
                path.lineTo(x, y)
            }
            prevLon = lon
        }
        canvas.drawPath(path, paint)
    }
}

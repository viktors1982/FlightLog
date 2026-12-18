package com.flightlog.aviation.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.flightlog.aviation.FlightLogApp
import com.flightlog.aviation.MainActivity
import com.flightlog.aviation.data.model.FlightUnitSystem
import com.flightlog.aviation.domain.FlightPassportEngine
import com.flightlog.aviation.service.LiveFlightTelemetryBus
import com.flightlog.aviation.util.FlightFormatUtils
import kotlinx.coroutines.flow.first
import java.util.Locale

class FlightLogGlanceWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as? FlightLogApp
        val units = runCatching { app?.settingsRepository?.settingsFlow?.first()?.unitSystem }
            .getOrNull() ?: FlightUnitSystem.AVIATION
        val flights = runCatching { app?.flightRepository?.getAllFlightsOnce() }.getOrNull().orEmpty()
        val passport = FlightPassportEngine.compute(flights, includeSimulated = false)
        val live = LiveFlightTelemetryBus.telemetry.value

        provideContent {
            FlightWidgetContent(
                isLive = live.isRecording,
                routeTitle = if (live.originAirport != null && live.destinationAirport != null) {
                    "${live.originAirport.iata} → ${live.destinationAirport.iata}"
                } else "FLIGHTLOG",
                altText = FlightFormatUtils.formatAltitudeWithFl(live.altitudeM, units),
                speedText = FlightFormatUtils.formatSpeed(live.groundSpeedMps, units),
                remText = if (live.totalRouteDistanceM > 1000.0) {
                    "${(live.progressFraction * 100).toInt()}% · ${FlightFormatUtils.formatDistance(live.distanceRemainingM, units)} left"
                } else live.overflownCountry.ifBlank { "Offline Planet Radar" },
                totalFlights = passport.totalFlights,
                totalKm = passport.totalDistanceKm,
                uniqueAirports = passport.uniqueAirports
            )
        }
    }
}

@Composable
private fun FlightWidgetContent(
    isLive: Boolean,
    routeTitle: String,
    altText: String,
    speedText: String,
    remText: String,
    totalFlights: Int,
    totalKm: Double,
    uniqueAirports: Int
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(Color(0xFF040B14))
            .cornerRadius(16.dp)
            .padding(14.dp)
            .clickable(actionStartActivity<MainActivity>()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            Text(
                text = if (isLive) "✈ $routeTitle" else "✈ FLIGHTLOG PASSPORT",
                style = TextStyle(
                    color = ColorProvider(Color(0xFF38BDF8)),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            )
        }
        Spacer(GlanceModifier.height(6.dp))
        if (isLive) {
            Text(
                text = "$altText · $speedText",
                style = TextStyle(
                    color = ColorProvider(Color.White),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            )
            Spacer(GlanceModifier.height(4.dp))
            Text(
                text = remText,
                style = TextStyle(
                    color = ColorProvider(Color(0xFF94A3B8)),
                    fontSize = 12.sp
                )
            )
        } else {
            Text(
                text = String.format(Locale.US, "%d flights · %,.0f km", totalFlights, totalKm),
                style = TextStyle(
                    color = ColorProvider(Color.White),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
            )
            Spacer(GlanceModifier.height(4.dp))
            Text(
                text = "$uniqueAirports airports · Offline Globe Ready",
                style = TextStyle(
                    color = ColorProvider(Color(0xFF94A3B8)),
                    fontSize = 12.sp
                )
            )
        }
    }
}

class FlightLogWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FlightLogGlanceWidget()
}

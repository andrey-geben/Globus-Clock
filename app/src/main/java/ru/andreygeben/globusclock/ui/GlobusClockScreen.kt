package ru.andreygeben.globusclock.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import ru.andreygeben.globusclock.weather.ClockWeather
import ru.andreygeben.globusclock.weather.ClockWeatherClient
import ru.andreygeben.globusclock.weather.WeatherPlaces
import ru.andreygeben.globusclock.weather.formatCelsius
import kotlin.math.abs
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private data class DialTick(val position: Offset, val inward: Offset)

/** One distant star: low-discrepancy position, size, colour and its own slow twinkle phase. */
private data class NightStar(
    val fx: Float,
    val fy: Float,
    val radiusPx: Float,
    val baseAlpha: Float,
    val twinkleAmplitude: Float,
    val phase: Float,
    val speed: Float,
    val colorIndex: Int
)

/**
 * A red city beacon on the hologram globe plus a compact two-line label:
 * the city name above, its numeric HH:MM:SS below. Both lines share one ink
 * and one type size. columnX is the common left rail for the left column and
 * the mirrored right rail for the right column (which is right-aligned);
 * attachY is the vertical centre of the two-line block as a screen fraction.
 */
private data class GlobeCityClock(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val timeZoneId: String,
    val russianCity: Boolean,
    val leftColumn: Boolean,
    val columnX: Float,
    val attachY: Float
)

private const val CLOCK_LEFT_COLUMN = .142f
private const val CLOCK_RIGHT_COLUMN = 1f - CLOCK_LEFT_COLUMN // mirrored right rail, .858w
private const val CLOCK_ROW_1 = .252f
private const val CLOCK_ROW_2 = .321f
private const val CLOCK_ROW_3 = .390f
private const val CLOCK_ROW_4 = .610f
private const val CLOCK_ROW_5 = .679f
private const val CLOCK_ROW_6 = .748f

private val GLOBE_CITY_CLOCKS = listOf(
    // Left column: dots run west→east, rows run top→bottom without crossing.
    GlobeCityClock("London", 51.5074, -0.1278, "Europe/London", false, true, CLOCK_LEFT_COLUMN, CLOCK_ROW_1),
    GlobeCityClock("Paris", 48.8566, 2.3522, "Europe/Paris", false, true, CLOCK_LEFT_COLUMN, CLOCK_ROW_2),
    GlobeCityClock("Berlin", 52.5200, 13.4050, "Europe/Berlin", false, true, CLOCK_LEFT_COLUMN, CLOCK_ROW_3),
    GlobeCityClock("Санкт-Петербург", 59.9343, 30.3351, "Europe/Moscow", true, true, CLOCK_LEFT_COLUMN, CLOCK_ROW_4),
    GlobeCityClock("Москва", 55.7558, 37.6173, "Europe/Moscow", true, true, CLOCK_LEFT_COLUMN, CLOCK_ROW_5),
    GlobeCityClock("Симферополь", 44.9521, 34.1024, "Europe/Simferopol", true, true, CLOCK_LEFT_COLUMN, CLOCK_ROW_6),
    // Right column: three Russian cities on top (Petropavlovsk→Magadan→Vladivostok),
    // three green foreign cities below. The 3+3 grid mirrors the left column
    // under a 180° turn: green top-left ↔ green bottom-right, burgundy vice versa.
    GlobeCityClock("Петропавловск-Камчатский", 53.0370, 158.6559, "Asia/Kamchatka", true, false, CLOCK_RIGHT_COLUMN, CLOCK_ROW_1),
    GlobeCityClock("Магадан", 59.5638, 150.8035, "Asia/Magadan", true, false, CLOCK_RIGHT_COLUMN, CLOCK_ROW_2),
    GlobeCityClock("Владивосток", 43.1155, 131.8855, "Asia/Vladivostok", true, false, CLOCK_RIGHT_COLUMN, CLOCK_ROW_3),
    GlobeCityClock("Beijing", 39.9042, 116.4074, "Asia/Shanghai", false, false, CLOCK_RIGHT_COLUMN, CLOCK_ROW_4),
    GlobeCityClock("Karachi", 24.8607, 67.0011, "Asia/Karachi", false, false, CLOCK_RIGHT_COLUMN, CLOCK_ROW_5),
    GlobeCityClock("Dubai", 25.2048, 55.2708, "Asia/Dubai", false, false, CLOCK_RIGHT_COLUMN, CLOCK_ROW_6)
)

private data class CityClockFormatters(
    val city: GlobeCityClock,
    val time: SimpleDateFormat
)

/**
 * Orthographic projection matching tools/generate_globe_map.py:
 * centre 55N 70E, unit disk +y down. Returns the point on the visible sphere
 * in screen pixels, or null if a city lies beyond the globe horizon.
 */
private fun projectCityOnGlobe(latitude: Double, longitude: Double, cx: Float, cy: Float, radius: Float): Offset? {
    val phi = Math.toRadians(latitude)
    val dLambda = Math.toRadians(longitude) - Math.toRadians(70.0)
    val phi0 = Math.toRadians(55.0)
    val cosC = kotlin.math.sin(phi0) * kotlin.math.sin(phi) + kotlin.math.cos(phi0) * kotlin.math.cos(phi) * kotlin.math.cos(dLambda)
    if (cosC <= 0.002) return null
    val x = kotlin.math.cos(phi) * kotlin.math.sin(dLambda)
    val y = -(kotlin.math.cos(phi0) * kotlin.math.sin(phi) - kotlin.math.sin(phi0) * kotlin.math.cos(phi) * kotlin.math.cos(dLambda))
    return Offset(cx + radius * x.toFloat(), cy + radius * y.toFloat())
}

/** City name for the time zone currently selected on the TV (not hard-coded to Yekaterinburg). */
private fun homeZoneCity(zoneId: String): String = when (zoneId) {
    "Europe/Kaliningrad" -> "Калининград"
    "Europe/Moscow" -> "Москва"
    "Europe/Samara" -> "Самара"
    "Asia/Yekaterinburg" -> "Екатеринбург"
    "Asia/Omsk" -> "Омск"
    "Asia/Krasnoyarsk" -> "Красноярск"
    "Asia/Irkutsk" -> "Иркутск"
    "Asia/Yakutsk" -> "Якутск"
    "Asia/Vladivostok" -> "Владивосток"
    "Asia/Magadan" -> "Магадан"
    "Asia/Kamchatka" -> "Петропавловск-Камчатский"
    "Europe/Simferopol" -> "Симферополь"
    else -> zoneId.substringAfterLast('/').replace('_', ' ')
}

private fun utcOffsetLabel(offsetMillis: Int): String {
    val minutes = offsetMillis / 60000
    val sign = if (minutes >= 0) "+" else "−"
    val absolute = abs(minutes)
    return String.format(Locale.ROOT, "UTC%s%02d:%02d", sign, absolute / 60, absolute % 60)
}

/** Smooth 0..1 transition; edges may be in either order for a reversed ramp. */
private fun smoothStep(edge0: Float, edge1: Float, value: Float): Float {
    val t = ((value - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun mixColor(from: Color, to: Color, amount: Float): Color {
    val t = amount.coerceIn(0f, 1f)
    return Color(
        red = from.red + (to.red - from.red) * t,
        green = from.green + (to.green - from.green) * t,
        blue = from.blue + (to.blue - from.blue) * t,
        alpha = from.alpha + (to.alpha - from.alpha) * t
    )
}

/**
 * Walks clockwise from 12 o'clock around a rounded rectangle border.
 * Position is relative to the dial centre; inward is a unit vector.
 */
private fun tickOnRoundedRect(distance: Float, halfWidth: Float, halfHeight: Float, radius: Float): DialTick {
    val r = radius.coerceIn(1f, minOf(halfWidth, halfHeight) - 1f)
    val sx = halfWidth - r
    val sy = halfHeight - r
    val arc = (PI.toFloat() * r) / 2f
    val perimeter = 4f * (sx + sy) + 4f * arc
    var d = distance % perimeter
    if (d <= sx) return DialTick(Offset(d, -halfHeight), Offset(0f, 1f))
    d -= sx
    if (d <= arc) {
        val cx = sx; val cy = -sy; val angle = -PI.toFloat() / 2f + d / r
        val pos = Offset(cx + r * cos(angle), cy + r * sin(angle))
        return DialTick(pos, Offset((cx - pos.x) / r, (cy - pos.y) / r))
    }
    d -= arc
    if (d <= 2f * sy) return DialTick(Offset(halfWidth, -sy + d), Offset(-1f, 0f))
    d -= 2f * sy
    if (d <= arc) {
        val cx = sx; val cy = sy; val angle = d / r
        val pos = Offset(cx + r * cos(angle), cy + r * sin(angle))
        return DialTick(pos, Offset((cx - pos.x) / r, (cy - pos.y) / r))
    }
    d -= arc
    if (d <= 2f * sx) return DialTick(Offset(sx - d, halfHeight), Offset(0f, -1f))
    d -= 2f * sx
    if (d <= arc) {
        val cx = -sx; val cy = sy; val angle = PI.toFloat() / 2f + d / r
        val pos = Offset(cx + r * cos(angle), cy + r * sin(angle))
        return DialTick(pos, Offset((cx - pos.x) / r, (cy - pos.y) / r))
    }
    d -= arc
    if (d <= 2f * sy) return DialTick(Offset(-halfWidth, sy - d), Offset(1f, 0f))
    d -= 2f * sy
    if (d <= arc) {
        val cx = -sx; val cy = -sy; val angle = PI.toFloat() + d / r
        val pos = Offset(cx + r * cos(angle), cy + r * sin(angle))
        return DialTick(pos, Offset((cx - pos.x) / r, (cy - pos.y) / r))
    }
    d -= arc
    return DialTick(Offset(-sx + d.coerceAtMost(sx), -halfHeight), Offset(0f, 1f))
}

/**
 * Globus Clock — full-screen real-time analog clock.
 * Rectangular TV-panel dial; hologram globe, world city times and the
 * blue/violet/cyan/amber launch palette. Hands stay well inside the panel.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun GlobusClockScreen(onExit: () -> Unit) {
    val context = LocalContext.current
    val weatherPlace = remember { WeatherPlaces.forZone(TimeZone.getDefault().id) }
    var weather by remember { mutableStateOf<ClockWeather?>(null) }
    var compactSettingsButton by remember { mutableStateOf(false) }
    // Start the HTTPS request immediately, but only reveal its result at the
    // ten-second mark. A failed/offline request leaves `weather` null forever,
    // so the original GLOBUS CLOCK wordmark stays exactly where it was.
    LaunchedEffect(Unit) {
        val firstForecast = async(Dispatchers.IO) { ClockWeatherClient.fetch(weatherPlace) }
        delay(10_000)
        // After ten seconds the wordmark may become weather (when online), and
        // the bottom-right button always collapses to a small, lighter gear tile.
        compactSettingsButton = true
        val first = firstForecast.await()
        if (first != null) {
            weather = first
            while (isActive) {
                delay(15 * 60 * 1000L)
                val fresh = withContext(Dispatchers.IO) { ClockWeatherClient.fetch(weatherPlace) }
                if (fresh != null) weather = fresh
            }
        }
    }
    fun openScreensaverSettings() {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_DREAM_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            // Some vendor builds expose only the main settings screen.
            runCatching {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
    var settingsFocused by remember { mutableStateOf(false) }
    BackHandler(onBack = onExit)
    Box(
        Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown && event.key == Key.Back) {
                onExit()
                true
            } else false
        }
    ) {
        GlobusClockContent(isDreamMode = false, weather = weather)
        // Opens the system screensaver chooser where Android TV lists Globus Clock.
        // No silent/hidden settings write is attempted.
        Box(
            Modifier.align(Alignment.BottomEnd).padding(end = 42.dp, bottom = 17.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    when {
                        settingsFocused && compactSettingsButton -> Color(0xFF223645).copy(alpha = .96f)
                        settingsFocused -> Color(0xFF2B2114).copy(alpha = .88f)
                        compactSettingsButton -> Color(0xFF192B3A).copy(alpha = .93f)
                        else -> Color(0xFF0B1B28).copy(alpha = .74f)
                    }
                )
                .border(
                    1.dp,
                    when {
                        settingsFocused && compactSettingsButton -> Color(0xFFE2C482).copy(alpha = .80f)
                        settingsFocused -> Color(0xFFE2C482).copy(alpha = .92f)
                        compactSettingsButton -> Color(0xFF9DB6C8).copy(alpha = .34f)
                        else -> Color(0xFF8CA5B5).copy(alpha = .27f)
                    },
                    RoundedCornerShape(8.dp)
                )
                .onFocusChanged { settingsFocused = it.isFocused }
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && (event.key == Key.DirectionCenter || event.key == Key.Enter)) {
                        openScreensaverSettings()
                        true
                    } else false
                }
                .focusable()
                .clickable(onClick = { openScreensaverSettings() })
                .padding(
                    horizontal = if (compactSettingsButton) 14.dp else 15.dp,
                    vertical = if (compactSettingsButton) 8.dp else 9.dp
                )
        ) {
            Text(
                if (compactSettingsButton) "⚙" else "⚙  ЗАСТАВКА ТВ",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = if (compactSettingsButton) 17.sp else 11.sp,
                    fontWeight = if (compactSettingsButton) FontWeight.Medium else FontWeight.SemiBold,
                    letterSpacing = if (compactSettingsButton) 0.sp else 1.2.sp
                ),
                color = when {
                    settingsFocused && compactSettingsButton -> Color(0xFFF2DCA6)
                    settingsFocused -> Color(0xFFF2DCA6)
                    compactSettingsButton -> Color(0xFFC6D5E0).copy(alpha = .88f)
                    else -> VhsColors.TextSecondary.copy(alpha = .72f)
                },
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/** The same live clock, drawn inside the system Android TV screensaver (DreamService). */
@Composable
fun GlobusClockDreamContent() {
    GlobusClockContent(isDreamMode = true)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GlobusClockContent(isDreamMode: Boolean, weather: ClockWeather? = null) {
    val now by produceState(System.currentTimeMillis()) {
        while (isActive) {
            value = System.currentTimeMillis()
            delay(100)
        }
    }
    // The real solar terminator moves only ~1 px per minute on this globe.
    // One fresh illumination mask per wall-clock second keeps it continuous
    // with real time while leaving CPU headroom for hands and star twinkle.
    val solarShade by produceState<Bitmap?>(initialValue = null, now / 1000L) {
        value = withContext(Dispatchers.Default) { renderSolarShade(now, 256) }
    }
    val locale = Locale.forLanguageTag("ru-RU")
    val nowDate = Date(now)
    val dateText = SimpleDateFormat("EEEE, d MMMM yyyy", locale).format(nowDate)
        .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
    val cityClockFormats = remember {
        GLOBE_CITY_CLOCKS.map { city ->
            val zone = TimeZone.getTimeZone(city.timeZoneId)
            CityClockFormatters(
                city = city,
                time = SimpleDateFormat("HH:mm:ss", Locale.ROOT).apply { timeZone = zone }
            )
        }
    }
    val systemZone = TimeZone.getDefault()
    val homeZoneText = "ВАШ ПОЯС  ·  ${homeZoneCity(systemZone.id).uppercase(locale)}  ·  ${utcOffsetLabel(systemZone.getOffset(now))}"
    val globe = remember { ProjectedGlobe() }
    val starColors = remember {
        listOf(Color(0xFFEAF5FF), Color(0xFFB9DDF5), Color(0xFFC7C0FF), Color(0xFFA7ECE2), Color(0xFFFFF0D5))
    }
    // 104 stars distributed by the R2 low-discrepancy sequence, so there are no
    // clumps or diagonal rows. Only ~10 are noticeably larger; the rest are dust.
    val nightStars = remember {
        List(104) { i ->
            val tier = i % 11
            val baseRadius = when {
                tier == 0 -> 2.15f
                tier <= 3 -> 1.42f
                else -> 0.82f
            }
            NightStar(
                fx = (0.137f + i * 0.7548776662f) % 1f,
                fy = (0.219f + i * 0.5698402909f) % 1f,
                radiusPx = baseRadius * (0.86f + (i * 0.317f) % 1f * 0.34f),
                baseAlpha = 0.11f + (i * 0.271f) % 1f * 0.13f,
                twinkleAmplitude = 0.13f + (i * 0.619f) % 1f * 0.25f,
                phase = (i * 0.913f) % 1f * 2f * PI.toFloat(),
                speed = 0.48f + (i * 0.337f) % 1f * 0.82f,
                colorIndex = if (i % 13 == 0) 4 else i % 4
            )
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF02070D))) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val dial = Rect(w * .065f, h * .108f, w * .935f, h * .862f)
            val center = dial.center
            val phase = (now % 60000L) / 60000f * 2f * PI.toFloat()
            val pulse = (now % 5200L) / 5200f
            val breathe = 0.80f + 0.20f * (0.5f + 0.5f * sin(phase * 2f))
            val cyan = Color(0xFFE2F2FF)

            // One real Sun drives the whole scene. Its vector changes smoothly with
            // UTC (about 15° per hour), so the glass wash, bezel bevel, numeral ink,
            // globe terminator, rim glow and city windows all drift together.
            val solar = solarDirectionAt(now)
            val sunEast = solar.east.toFloat()
            val sunNorth = solar.north.toFloat()
            val sunFront = solar.front.toFloat()
            val sunProjected = sqrt(sunEast * sunEast + sunNorth * sunNorth)
            // Screen y grows downward, hence north maps to negative y.
            val sunUx = if (sunProjected > 0.0001f) sunEast / sunProjected else 0f
            val sunUy = if (sunProjected > 0.0001f) -sunNorth / sunProjected else -1f
            val daylight = smoothStep(0f, .35f, sunFront)
            val nightDepth = smoothStep(-.06f, -.58f, sunFront)
            val lightReach = w * .48f
            val lightward = Offset(center.x + sunUx * lightReach, center.y + sunUy * lightReach)
            val shadowward = Offset(center.x - sunUx * lightReach, center.y - sunUy * lightReach)

            // Launch-animation palette: deep space + breathing cyan/violet aura.
            drawRect(Brush.verticalGradient(listOf(Color(0xFF030912), Color(0xFF061421), Color(0xFF02060C))))
            drawCircle(
                Brush.radialGradient(listOf(VhsColors.Blue.copy(alpha = .135f * breathe), VhsColors.Violet.copy(alpha = .09f * breathe), Color.Transparent), center = Offset(w * .5f, h * .45f), radius = w * .47f),
                radius = w * .47f, center = Offset(w * .5f, h * .45f)
            )
            drawCircle(
                Brush.radialGradient(listOf(VhsColors.Teal.copy(alpha = .065f), Color.Transparent), center = Offset(w * .82f, h * .63f), radius = w * .30f),
                radius = w * .30f, center = Offset(w * .82f, h * .63f)
            )

            // Half as thick, strictly square corners, muted antique gold.
            val thin = h * .0028f
            val wide = h * .011f
            // Antique brass has a cool, softly backlit night state and a warm,
            // sunlit day state. In both, colours run from the side facing the Sun
            // to the side facing away: the bevel itself becomes the dial's light.
            val goldSoft = mixColor(mixColor(Color(0xFFB59B66), Color(0xFF9A816C), nightDepth), Color(0xFFE7C68C), daylight)
            val goldMid = mixColor(mixColor(Color(0xFF9F8554), Color(0xFF766D6C), nightDepth), Color(0xFFD0AC6F), daylight)
            val goldDeep = mixColor(mixColor(Color(0xFF806A43), Color(0xFF474855), nightDepth), Color(0xFF9B7A4B), daylight)
            val goldLight = mixColor(mixColor(Color(0xFFD0B57B), Color(0xFFC99A67), nightDepth), Color(0xFFFFE5B0), daylight)
            val goldShadow = mixColor(mixColor(Color(0xFF352817), Color(0xFF232836), nightDepth), Color(0xFF3C2D19), daylight)
            // Very restrained warm aura behind the TV-panel bezel.
            drawRect(
                color = goldDeep.copy(alpha = .07f),
                topLeft = Offset(dial.left - wide * .32f, dial.top - wide * .32f),
                size = Size(dial.width + wide * .64f, dial.height + wide * .64f),
                style = Stroke(width = wide * 1.25f)
            )
            // Glass screen of the TV panel — sharp rectangular screen, no rounded corners.
            drawRect(
                brush = Brush.verticalGradient(listOf(Color(0xFF0A1D2D), Color(0xFF061320), Color(0xFF030912))),
                topLeft = dial.topLeft, size = dial.size
            )
            // Subtle colour wash inside the screen, like the hologram glow.
            drawRect(
                brush = Brush.linearGradient(
                    listOf(VhsColors.Blue.copy(alpha = .052f), Color.Transparent, VhsColors.Violet.copy(alpha = .045f)),
                    start = dial.topLeft, end = Offset(dial.right, dial.bottom)
                ),
                topLeft = dial.topLeft, size = dial.size
            )

            // Soft star dust on the darker night glass. Every star breathes on
            // its own slow sine (period ≈4–14 s) — smooth, never a hard blink.
            // Use monotonic uptime reduced to an hour: a raw epoch divided into Float
            // seconds (~1.8e9) loses sub-second precision and would freeze the twinkle.
            val starAnimationSeconds = (android.os.SystemClock.elapsedRealtime() % 3_600_000L) / 1000f
            val starScale = h / 1080f
            // Same sky, different daylight: stars are quiet backdrop by day, then
            // grow brighter and slightly larger as true night falls over the view.
            val starNightBoost = smoothStep(.12f, -.30f, sunFront)
            val starGain = .45f + .95f * starNightBoost
            for (star in nightStars) {
                val wave = 0.5f + 0.5f * sin(star.phase + starAnimationSeconds * star.speed)
                val alpha = ((star.baseAlpha + star.twinkleAmplitude * wave) * starGain).coerceAtMost(.88f)
                val radius = star.radiusPx * starScale * (0.86f + 0.14f * wave) * (0.88f + 0.17f * starNightBoost)
                val starCenter = Offset(star.fx * w, star.fy * h)
                val tint = starColors[star.colorIndex]
                if (star.radiusPx >= 1.6f) {
                    drawCircle(tint.copy(alpha = alpha * (.12f + .05f * starNightBoost)), radius = radius * 3.1f, center = starCenter)
                }
                drawCircle(tint.copy(alpha = alpha), radius = radius, center = starCenter)
            }

            // A slow directional wash across the glass: warm sun-side air by day,
            // a barely warm afterglow toward the hidden source and deep cool shade
            // on the opposite side after sunset. It moves continuously, not in steps.
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFFFD28A).copy(alpha = .070f * daylight + .024f * nightDepth),
                        Color.Transparent,
                        Color(0xFF01040C).copy(alpha = .15f * nightDepth + .035f * daylight)
                    ),
                    start = lightward,
                    end = shadowward
                ),
                topLeft = dial.topLeft,
                size = dial.size
            )

            // Three square trim bands in dim gold. The outer lip catches light,
            // the wide bevel shades diagonally, and the inner lip is a dark recessed shadow.
            val insetOuter = thin / 2f
            drawRect(
                brush = Brush.linearGradient(
                    listOf(goldLight.copy(alpha = .90f), goldSoft.copy(alpha = .82f), goldDeep.copy(alpha = .92f)),
                    start = lightward, end = shadowward
                ),
                topLeft = Offset(dial.left + insetOuter, dial.top + insetOuter),
                size = Size(dial.width - 2f * insetOuter, dial.height - 2f * insetOuter),
                style = Stroke(width = thin)
            )
            val insetWide = thin + wide / 2f
            drawRect(
                brush = Brush.linearGradient(
                    listOf(goldSoft.copy(alpha = .90f), goldMid.copy(alpha = .92f), goldDeep.copy(alpha = .96f), goldShadow.copy(alpha = .94f)),
                    start = lightward, end = shadowward
                ),
                topLeft = Offset(dial.left + insetWide, dial.top + insetWide),
                size = Size(dial.width - 2f * insetWide, dial.height - 2f * insetWide),
                style = Stroke(width = wide)
            )
            val insetInner = thin + wide + thin / 2f
            drawRect(
                brush = Brush.linearGradient(
                    listOf(goldShadow.copy(alpha = .96f), mixColor(goldShadow, goldSoft, .42f).copy(alpha = .94f), goldShadow.copy(alpha = .96f)),
                    start = shadowward, end = lightward
                ),
                topLeft = Offset(dial.left + insetInner, dial.top + insetInner),
                size = Size(dial.width - 2f * insetInner, dial.height - 2f * insetInner),
                style = Stroke(width = thin)
            )
            // Soft cast shadow inside the bezel + a faint warm lip at the lower/right
            // inner edge: the face now reads as a slightly recessed TV glass panel.
            val faceInset = thin + wide + thin
            val faceTopLeft = Offset(dial.left + faceInset, dial.top + faceInset)
            val faceSize = Size(dial.width - 2f * faceInset, dial.height - 2f * faceInset)
            drawRect(
                brush = Brush.verticalGradient(
                    listOf(Color.Black.copy(alpha = .43f), Color.Black.copy(alpha = .15f), Color.Transparent, Color(0xFFD0B57B).copy(alpha = .040f)),
                    startY = faceTopLeft.y, endY = faceTopLeft.y + faceSize.height
                ), topLeft = faceTopLeft, size = faceSize
            )
            drawRect(
                brush = Brush.horizontalGradient(
                    listOf(Color.Black.copy(alpha = .27f), Color.Black.copy(alpha = .07f), Color.Transparent, Color(0xFFD0B57B).copy(alpha = .028f)),
                    startX = faceTopLeft.x, endX = faceTopLeft.x + faceSize.width
                ), topLeft = faceTopLeft, size = faceSize
            )

            // Minute track follows the square rectangular bezel; every mark points inward.
            val tickInset = insetInner + thin / 2f + h * .020f
            val halfW = dial.width / 2f - tickInset
            val halfH = dial.height / 2f - tickInset
            val tickRadius = 1f
            val perimeter = 4f * ((halfW - tickRadius) + (halfH - tickRadius)) + 2f * PI.toFloat() * tickRadius
            for (i in 0 until 60) {
                val p = tickOnRoundedRect(i / 60f * perimeter, halfW, halfH, tickRadius)
                val at = Offset(center.x + p.position.x, center.y + p.position.y)
                val major = i % 5 == 0
                // XII, III, VI, IX are numerals only — no tick underneath them.
                if (i % 15 == 0) continue
                val length = if (major) h * .040f else h * .017f
                // Radial pointers: from every position on the square track straight toward the dial centre.
                val vx = center.x - at.x
                val vy = center.y - at.y
                val distance = sqrt(vx * vx + vy * vy)
                val inside = Offset(at.x + vx / distance * length, at.y + vy / distance * length)
                drawLine(
                    color = if (major) cyan.copy(alpha = .84f) else VhsColors.BlueSoft.copy(alpha = .34f),
                    start = at, end = inside,
                    strokeWidth = if (major) h * .0062f else h * .0027f, cap = StrokeCap.Round
                )
            }

            val verticalLabelInset = h * .039f
            val sideLabelInset = h * .093f
            val numerals = listOf(
                "XII" to Offset(center.x, center.y - halfH + verticalLabelInset),
                "III" to Offset(center.x + halfW - sideLabelInset, center.y),
                "VI" to Offset(center.x, center.y + halfH - verticalLabelInset),
                "IX" to Offset(center.x - halfW + sideLabelInset, center.y)
            )
            // Each Roman numeral is a single global gradient, not four separate
            // tints: the one nearest the Sun is gilded, the far one falls into
            // bronze/cool shadow. At night the sunward ink still catches a low
            // amber afterglow while the opposite inscription is cool slate.
            val numeralInkBase = Color(0xFFBFA36A)
            val numeralLit = mixColor(
                mixColor(numeralInkBase, Color(0xFFD8A15B), nightDepth),
                Color(0xFFFFE6AE), daylight
            ).copy(alpha = .95f)
            val numeralMidTone = mixColor(
                mixColor(numeralInkBase, Color(0xFFA39484), nightDepth),
                Color(0xFFD4B275), daylight
            ).copy(alpha = .94f)
            val numeralShade = mixColor(
                mixColor(numeralInkBase, Color(0xFF6C7C8C), nightDepth),
                Color(0xFF8A693C), daylight
            ).copy(alpha = .94f)
            val numeralInk = LinearGradient(
                lightward.x, lightward.y, shadowward.x, shadowward.y,
                intArrayOf(numeralLit.toArgb(), numeralMidTone.toArgb(), numeralShade.toArgb()),
                floatArrayOf(0f, .48f, 1f),
                Shader.TileMode.CLAMP
            )
            val numeralPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                textSize = h * .080f
                typeface = Typeface.create("serif", Typeface.NORMAL)
                color = Color(0xFFBFA36A).copy(alpha = .94f).toArgb()
                shader = numeralInk
                letterSpacing = 0.035f
            }
            numerals.forEach { (label, at) ->
                drawContext.canvas.nativeCanvas.drawText(label, at.x, at.y - (numeralPaint.ascent() + numeralPaint.descent()) / 2f, numeralPaint)
            }

            // The exact hologram globe from the introductory animation, seated at the dial centre.
            drawHologramGlobe(center.x, center.y, h * .203f, pulse, 0.86f + .10f * breathe, globe, solarShade, solar)

            val cal = Calendar.getInstance(TimeZone.getDefault()).apply { timeInMillis = now }
            val hours = cal.get(Calendar.HOUR_OF_DAY) % 12
            val minutes = cal.get(Calendar.MINUTE)
            val seconds = cal.get(Calendar.SECOND)
            val millis = cal.get(Calendar.MILLISECOND)
            val smoothSeconds = seconds + millis / 1000f

            fun hand(length: Float, units: Float, width: Float, color: Color, tail: Float = 0f) {
                val angle = (units * 6f - 90f) * PI.toFloat() / 180f
                val dx = cos(angle); val dy = sin(angle)
                val px = -dy; val py = dx
                val base = Offset(center.x - dx * tail, center.y - dy * tail)
                val tip = Offset(center.x + dx * length, center.y + dy * length)
                fun blade(baseWidth: Float, tipWidth: Float): Path {
                    val half = baseWidth / 2f
                    val tipHalf = tipWidth / 2f
                    return Path().apply {
                        moveTo(base.x + px * half, base.y + py * half)
                        // Flat, narrow truncated-cone end — no round caps, no needle point.
                        lineTo(tip.x + px * tipHalf, tip.y + py * tipHalf)
                        lineTo(tip.x - px * tipHalf, tip.y - py * tipHalf)
                        lineTo(base.x - px * half, base.y - py * half)
                        close()
                    }
                }
                // Soft halo + slim contrasting edge + solid tapered blade.
                val tipWidth = width * .40f
                drawPath(blade(width + h * .0075f, tipWidth + h * .003f), color.copy(alpha = .16f))
                drawPath(blade(width + h * .0032f, tipWidth + h * .0013f), Color(0xFF041321).copy(alpha = .76f))
                drawPath(blade(width, tipWidth), color)
            }

            // Slender truncated-cone blades: second is longest, minute next, hour shortest.
            hand(h * .185f, hours * 5f + minutes / 12f + seconds / 720f, h * .030f, Color(0xFFF5FAFF), tail = h * .006f)
            hand(h * .225f, minutes + seconds / 60f + millis / 60000f, h * .019f, Color(0xFFE8F5FF), tail = h * .010f)
            hand(h * .260f, smoothSeconds, h * .0075f, VhsColors.Amber, tail = h * .011f)

            // Small warm jewel at the exact centre; diameters are half the previous hub.
            drawCircle(Color.Black.copy(alpha = .38f), radius = h * .018f, center = center)
            drawCircle(Color(0xFF041321).copy(alpha = .88f), radius = h * .0155f, center = center)
            drawCircle(VhsColors.Amber.copy(alpha = .30f), radius = h * .0115f, center = center)
            drawCircle(Color(0xFFE7B55C), radius = h * .007f, center = center)
            drawCircle(Color(0xFF07131F), radius = h * .00275f, center = center)

            // Every city name and its clock share one pale frost-white ink at
            // 47% opacity — light, airy and calm. Dashed leaders stay quieter.
            // Only the tiny beacon starts red by day and warms after local dusk.
            val beaconRed = Color(0xFFFF5B55)
            val cityLight = Color(0xFFFFD58A)
            val cityInk = Color(0xFFD8E9F3).copy(alpha = .47f)
            val cityText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = h * .021f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                letterSpacing = .012f
                fontFeatureSettings = "tnum"
                color = cityInk.toArgb()
            }
            val metrics = cityText.fontMetrics
            val lineStep = h * .030f
            val calloutLine = Color(0xFF9BBACB).copy(alpha = .22f)
            for ((cityIndex, formatter) in cityClockFormats.withIndex()) {
                val city = formatter.city
                val dot = projectCityOnGlobe(city.latitude, city.longitude, center.x, center.y, h * .203f) ?: continue
                // Local sunset, not a global switch: a beacon warms into a living
                // window as the real terminator reaches its own city. All twelve
                // use the same astronomical function that shades the globe.
                val localSun = solarElevationSinAt(city.latitude, city.longitude, now).toFloat()
                val cityAfterDark = smoothStep(.06f, -.12f, localSun)
                val cityPulse = .86f + .14f * sin(now / 1150f + cityIndex * 1.73f)
                val cityGlow = cityAfterDark * cityPulse
                val cityName = city.name
                val cityTime = formatter.time.format(nowDate)
                val blockWidth = maxOf(cityText.measureText(cityName), cityText.measureText(cityTime))
                // Mirror symmetry: the left column is left-aligned and its leaders
                // meet each block's actual right edge; the right column is right-
                // aligned on a mirrored rail and its leaders meet each actual left edge.
                val anchorX = w * city.columnX
                val attachY = h * city.attachY
                val gap = w * .0125f
                val end = Offset(
                    if (city.leftColumn) anchorX + blockWidth + gap else anchorX - blockWidth - gap,
                    attachY
                )
                // Dashed leader: each dash is drawn inward from the dot to the label.
                val vx = end.x - dot.x
                val vy = end.y - dot.y
                val lineLength = sqrt(vx * vx + vy * vy)
                val ux = vx / lineLength
                val uy = vy / lineLength
                val dash = h * .0064f
                val step = h * .0125f
                var along = 0f
                while (along < lineLength) {
                    val to = minOf(along + dash, lineLength)
                    drawLine(
                        calloutLine,
                        start = Offset(dot.x + ux * along, dot.y + uy * along),
                        end = Offset(dot.x + ux * to, dot.y + uy * to),
                        strokeWidth = h * .0013f, cap = StrokeCap.Round
                    )
                    along += step
                }
                // By day these stay tiny red survey beacons. After local dusk the
                // same dots become warm city windows with a soft breathing halo;
                // the transition is continuous and staggered by each city's sunset.
                if (cityGlow > .01f) {
                    val haloRadius = h * (.0150f + .0014f * cityAfterDark)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFFFC66E).copy(alpha = .48f * cityGlow),
                                Color(0xFFFF9145).copy(alpha = .17f * cityGlow),
                                Color.Transparent
                            ),
                            center = dot,
                            radius = haloRadius
                        ),
                        radius = haloRadius,
                        center = dot
                    )
                }
                val beaconInk = mixColor(beaconRed, cityLight, cityAfterDark)
                drawCircle(beaconInk.copy(alpha = .18f + .13f * cityAfterDark), radius = h * (.0070f + .0012f * cityAfterDark), center = dot)
                drawCircle(beaconInk, radius = h * (.0028f + .00045f * cityAfterDark) * (.94f + .06f * cityPulse), center = dot)
                drawCircle(
                    mixColor(Color(0xFF9B302B).copy(alpha = .55f), Color(0xFFFFF1C9).copy(alpha = .92f), cityAfterDark),
                    radius = h * (.00070f + .00050f * cityAfterDark),
                    center = dot
                )

                val firstBaseline = attachY - (lineStep + metrics.descent + metrics.ascent) / 2f
                val secondBaseline = firstBaseline + lineStep
                cityText.textAlign = if (city.leftColumn) Paint.Align.LEFT else Paint.Align.RIGHT
                drawContext.canvas.nativeCanvas.apply {
                    drawText(cityName, anchorX, firstBaseline, cityText)
                    drawText(cityTime, anchorX, secondBaseline, cityText)
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 46.dp, vertical = 30.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val headerWeather = if (isDreamMode) null else weather
            if (headerWeather == null) {
                // Offline state (and the dream screensaver): original wordmark remains.
                Text("GLOBUS CLOCK", style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.0.sp), color = VhsColors.BlueSoft.copy(alpha = .86f))
            } else {
                // Online, from the 10-second mark: the top-left wordmark becomes
                // live weather. The settings button at bottom-right is untouched.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WeatherGlyph(
                        kind = headerWeather.kind,
                        isDay = headerWeather.isDay,
                        modifier = Modifier.size(23.dp)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        formatCelsius(headerWeather.temperatureC),
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = .5.sp),
                        color = Color(0xFFF0D39B).copy(alpha = .94f),
                        maxLines = 1,
                        softWrap = false
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        headerWeather.description.uppercase(locale),
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.25.sp),
                        color = VhsColors.TextSecondary.copy(alpha = .82f),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    homeZoneText,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.25.sp),
                    color = Color(0xFFCDB37B).copy(alpha = .76f), maxLines = 1, softWrap = false
                )
            }
            Text(dateText.uppercase(locale), style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp), color = VhsColors.TextSecondary.copy(alpha = .9f))
        }
        Text(
            if (isDreamMode) "GLOBUS CLOCK  ·  ЗАСТАВКА  ·  НАЖМИТЕ ЛЮБУЮ КНОПКУ ПУЛЬТА, ЧТОБЫ ВЕРНУТЬСЯ"
            else "Back — выйти из часов",
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 25.dp),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 1.2.sp),
            color = VhsColors.BlueSoft.copy(alpha = .34f)
        )
    }
}

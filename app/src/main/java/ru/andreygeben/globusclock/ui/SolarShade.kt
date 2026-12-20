package ru.andreygeben.globusclock.ui

import android.graphics.Bitmap
import android.graphics.Color
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Where the centre of the sunlit hemisphere is, in geographic degrees. */
internal data class SolarPosition(
    val declinationDegrees: Double,
    val subsolarLongitudeDegrees: Double
)

/**
 * Unit vector from the Earth's centre toward the Sun, expressed in the same
 * camera basis as the orthographic globe: +east is screen right, +north is
 * screen up, +front points from the globe toward the viewer. The same vector
 * drives the globe mask, its sunward rim, the frame bevel and the numeral ink,
 * so every light in the scene agrees on where the Sun is.
 */
internal data class SolarDirection(
    val east: Double,
    val north: Double,
    val front: Double
)

/**
 * Low-precision NOAA solar ephemeris (fractional-year declination + equation of time).
 * Accurate to a fraction of a degree for a wall clock; the clock only needs the soft
 * day/night boundary, not an astronomical ephemeris. Pure function of UTC epoch time.
 */
internal fun solarPositionAt(epochMillis: Long): SolarPosition {
    val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT).apply { timeInMillis = epochMillis }
    val day = utc.get(Calendar.DAY_OF_YEAR)
    val hour = utc.get(Calendar.HOUR_OF_DAY) + utc.get(Calendar.MINUTE) / 60.0 +
        utc.get(Calendar.SECOND) / 3600.0 + utc.get(Calendar.MILLISECOND) / 3_600_000.0
    val gamma = 2.0 * PI / 365.0 * (day - 1 + (hour - 12.0) / 24.0)
    val declination = 0.006918 -
        0.399912 * cos(gamma) + 0.070257 * sin(gamma) -
        0.006758 * cos(2.0 * gamma) + 0.000907 * sin(2.0 * gamma) -
        0.002697 * cos(3.0 * gamma) + 0.001480 * sin(3.0 * gamma)
    val equationOfTimeMinutes = 229.18 * (
        0.000075 + 0.001868 * cos(gamma) - 0.032077 * sin(gamma) -
            0.014615 * cos(2.0 * gamma) - 0.040849 * sin(2.0 * gamma)
        )
    // At 12:00 UTC the mean sun is over Greenwich; Earth turns west→east,
    // so the sunlit hemisphere's longitude moves westward as UTC advances.
    val rawLongitude = 180.0 - 15.0 * hour - equationOfTimeMinutes / 4.0
    val longitude = ((rawLongitude + 180.0) % 360.0 + 360.0) % 360.0 - 180.0
    return SolarPosition(Math.toDegrees(declination), longitude)
}

/** Direction toward the real Sun in screen-aligned camera coordinates. */
internal fun solarDirectionAt(epochMillis: Long): SolarDirection {
    val sun = solarPositionAt(epochMillis)
    val phi0 = Math.toRadians(55.0)
    val centerLon = Math.toRadians(70.0)
    val decl = Math.toRadians(sun.declinationDegrees)
    val dLon = Math.toRadians(sun.subsolarLongitudeDegrees) - centerLon
    return SolarDirection(
        east = cos(decl) * sin(dLon),
        north = cos(phi0) * sin(decl) - sin(phi0) * cos(decl) * cos(dLon),
        front = sin(phi0) * sin(decl) + cos(phi0) * cos(decl) * cos(dLon)
    )
}

/**
 * Sine of the Sun's elevation above the horizon at a geographic point:
 * positive in daylight, zero at sunrise/sunset, negative at night. Used to
 * turn each city beacon into a warm lit window only after its own local dusk.
 */
internal fun solarElevationSinAt(latitude: Double, longitude: Double, epochMillis: Long): Double {
    val sun = solarPositionAt(epochMillis)
    val phi = Math.toRadians(latitude)
    val decl = Math.toRadians(sun.declinationDegrees)
    val hourAngle = Math.toRadians(longitude - sun.subsolarLongitudeDegrees)
    return sin(phi) * sin(decl) + cos(phi) * cos(decl) * cos(hourAngle)
}

/**
 * Builds a soft illumination mask for the current orthographic globe.
 * Only brightness is painted: a warm sunlit tint over areas receiving sun,
 * fading to transparent at the terminator, deep blue-black where the sun has set.
 * There is deliberately no sun disc or lens flare.
 *
 * The map is baked for a camera centred at 55°N 70°E (see GlobeMapData).
 * For each pixel on the visible unit sphere we reconstruct its surface normal
 * and take its dot product with the sun direction. That cosine is the sine of
 * solar elevation: >0 day, <0 night, zero the terminator. Since both the globe
 * and the city projections are static in this build, the light sweeps across
 * the geography from east to west as the real UTC hour advances.
 */
internal fun renderSolarShade(epochMillis: Long, size: Int = 256): Bitmap {
    // Components of the Earth→Sun vector in the camera basis (right/east, north/up, toward viewer).
    val direction = solarDirectionAt(epochMillis)
    val east = direction.east
    val north = direction.north
    val front = direction.front

    val pixels = IntArray(size * size)
    val half = size / 2.0
    val dayColor = android.graphics.Color.argb(255, 255, 233, 183)
    val nightColor = android.graphics.Color.argb(255, 1, 4, 14)
    for (row in 0 until size) {
        val yDown = (row + 0.5 - half) / half
        for (col in 0 until size) {
            val x = (col + 0.5 - half) / half
            val rho2 = x * x + yDown * yDown
            if (rho2 >= 1.0) continue // outside the visible sphere: fully transparent
            val z = sqrt(1.0 - rho2)
            // North is up: camera yDown is the negative of the north component.
            val solarElevationSin = (x * east - yDown * north + z * front).coerceIn(-1.0, 1.0)
            pixels[row * size + col] = if (solarElevationSin >= 0.0) {
                // Daylight: a restrained warm sun, strongest under the subsolar point,
                // zero at the terminator so the boundary is continuous and never hard.
                val strength = solarElevationSin.pow(0.55)
                val alpha = (255.0 * 0.32 * strength).roundToInt().coerceIn(0, 255)
                android.graphics.Color.argb(alpha, Color.red(dayColor), Color.green(dayColor), Color.blue(dayColor))
            } else {
                // Night: a deep astronomy-style eclipse of the map. The steep-ish
                // curve makes the first part of dusk readable, and at local midnight
                // the home side goes almost black while its city windows light up.
                val strength = (-solarElevationSin).pow(0.46)
                val alpha = (255.0 * 0.94 * strength).roundToInt().coerceIn(0, 255)
                android.graphics.Color.argb(alpha, Color.red(nightColor), Color.green(nightColor), Color.blue(nightColor))
            }
        }
    }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}

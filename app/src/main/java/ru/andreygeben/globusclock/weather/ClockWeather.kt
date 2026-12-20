package ru.andreygeben.globusclock.weather

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

/** A city whose clock can be the TV's home-zone clock, with its real coordinates for weather. */
internal data class WeatherPlace(
    val name: String,
    val latitude: Double,
    val longitude: Double
)

internal object WeatherPlaces {
    private val yekaterinburg = WeatherPlace("Екатеринбург", 56.8389, 60.6057)

    /** Same supported home zones as the clock header; an unknown zone falls back to Yekaterinburg. */
    fun forZone(zoneId: String): WeatherPlace = when (zoneId) {
        "Europe/Kaliningrad" -> WeatherPlace("Калининград", 54.7104, 20.4522)
        "Europe/Moscow" -> WeatherPlace("Москва", 55.7558, 37.6173)
        "Europe/Samara" -> WeatherPlace("Самара", 53.1959, 50.1002)
        "Asia/Yekaterinburg" -> yekaterinburg
        "Asia/Omsk" -> WeatherPlace("Омск", 54.9885, 73.3242)
        "Asia/Krasnoyarsk" -> WeatherPlace("Красноярск", 56.0153, 92.8932)
        "Asia/Irkutsk" -> WeatherPlace("Иркутск", 52.2871, 104.3050)
        "Asia/Yakutsk" -> WeatherPlace("Якутск", 62.0355, 129.6755)
        "Asia/Vladivostok" -> WeatherPlace("Владивосток", 43.1155, 131.8855)
        "Asia/Magadan" -> WeatherPlace("Магадан", 59.5638, 150.8035)
        "Asia/Kamchatka" -> WeatherPlace("Петропавловск-Камчатский", 53.0370, 158.6559)
        "Europe/Simferopol" -> WeatherPlace("Симферополь", 44.9521, 34.1024)
        else -> yekaterinburg
    }
}

internal enum class WeatherKind { CLEAR, PARTLY_CLOUDY, CLOUDY, FOG, RAIN, SNOW, THUNDER }

internal data class ClockWeather(
    val temperatureC: Int,
    val apparentC: Int,
    val description: String,
    val kind: WeatherKind,
    val isDay: Boolean
)

/** Minimal, keyless HTTPS forecast client. Any failure simply returns null (button stays). */
internal object ClockWeatherClient {
    private const val TIMEOUT_MS = 6_000

    suspend fun fetch(place: WeatherPlace): ClockWeather? = withContext(Dispatchers.IO) {
        val url = "https://api.open-meteo.com/v1/forecast" +
            "?latitude=${place.latitude}&longitude=${place.longitude}" +
            "&current=temperature_2m,apparent_temperature,weather_code,is_day" +
            "&timezone=auto&temperature_unit=celsius&forecast_days=1"
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                useCaches = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "GlobusClock/0.5")
            }
            if (connection.responseCode !in 200..299) return@withContext null
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val current = JSONObject(body).getJSONObject("current")
            val temperature = current.getDouble("temperature_2m")
            val apparent = current.optDouble("apparent_temperature", temperature)
            val code = current.optInt("weather_code", -1)
            val description = describe(code)
            if (!temperature.isFinite() || !apparent.isFinite()) return@withContext null
            ClockWeather(
                temperatureC = temperature.roundToInt(),
                apparentC = apparent.roundToInt(),
                description = description.first,
                kind = description.second,
                isDay = current.optInt("is_day", 0) == 1
            )
        } catch (_: Throwable) {
            // Offline, DNS failure, timeout, blocked endpoint or malformed reply:
            // caller keeps the settings button in place rather than showing a stub.
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun describe(code: Int): Pair<String, WeatherKind> = when (code) {
        0 -> "Ясно" to WeatherKind.CLEAR
        1, 2 -> "Малооблачно" to WeatherKind.PARTLY_CLOUDY
        3 -> "Пасмурно" to WeatherKind.CLOUDY
        45, 48 -> "Туман" to WeatherKind.FOG
        51, 53, 55, 56, 57 -> "Морось" to WeatherKind.RAIN
        61, 63, 65, 66, 67, 80, 81, 82 -> "Дождь" to WeatherKind.RAIN
        71, 73, 75, 77, 85, 86 -> "Снег" to WeatherKind.SNOW
        95, 96, 99 -> "Гроза" to WeatherKind.THUNDER
        else -> "Облачно" to WeatherKind.CLOUDY
    }
}

internal fun formatCelsius(value: Int): String {
    return if (value > 0) "+${value}°" else {
        val digits = if (value == Int.MIN_VALUE) 0 else kotlin.math.abs(value)
        "−${digits}°"
    }
}

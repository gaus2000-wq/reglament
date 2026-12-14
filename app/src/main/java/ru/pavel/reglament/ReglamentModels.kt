package ru.pavel.reglament

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class PeriodUnit(val title: String, val genitive: String) {
    ONCE("Разово", "разово"),
    DAYS("Дни", "дн."),
    MONTHS("Месяцы", "мес."),
    YEARS("Годы", "г.")
}

data class VehicleItem(
    val id: Long,
    val title: String,          // Например: "Замена масла ДВС"
    val targetKm: Int,          // Например: 250000
    val intervalKm: Int = 7500  // Шаг при нажатии "Заменено"
)

data class ReglamentTask(
    val id: Long,
    val title: String,
    val nextDate: String,       // Формат ДД.ММ.ГГГГ
    val periodValue: Int = 1,
    val periodUnit: PeriodUnit = PeriodUnit.YEARS,
    val note: String = ""
)

data class ReglamentData(
    val darkTheme: Boolean = false,
    val notifyHour: Int = 10,
    val currentMileage: Int = 246500,
    val vehicleItems: List<VehicleItem> = emptyList(),
    val tasks: List<ReglamentTask> = emptyList()
)

object ReglamentDate {
    private val fmt = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault())

    fun today(): String = fmt.format(Date())

    fun parseMillis(dateStr: String): Long? {
        return try {
            val d = fmt.parse(dateStr.trim()) ?: return null
            val cal = Calendar.getInstance().apply {
                time = d
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            cal.timeInMillis
        } catch (_: Exception) {
            null
        }
    }

    fun todayStartMillis(): Long {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun daysFromToday(dateStr: String): Long {
        val target = parseMillis(dateStr) ?: return 0L
        return TimeUnit.MILLISECONDS.toDays(target - todayStartMillis())
    }

    fun addDays(baseDateStr: String, days: Int): String {
        val start = parseMillis(baseDateStr) ?: todayStartMillis()
        val cal = Calendar.getInstance().apply {
            timeInMillis = start
            add(Calendar.DAY_OF_YEAR, days)
        }
        return fmt.format(cal.time)
    }

    fun nextCycleDate(periodValue: Int, periodUnit: PeriodUnit): String {
        val cal = Calendar.getInstance()
        val v = periodValue.coerceAtLeast(1)
        when (periodUnit) {
            PeriodUnit.ONCE -> {}
            PeriodUnit.DAYS -> cal.add(Calendar.DAY_OF_YEAR, v)
            PeriodUnit.MONTHS -> cal.add(Calendar.MONTH, v)
            PeriodUnit.YEARS -> cal.add(Calendar.YEAR, v)
        }
        return fmt.format(cal.time)
    }
}

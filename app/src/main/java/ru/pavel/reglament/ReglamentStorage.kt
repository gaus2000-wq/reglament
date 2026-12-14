package ru.pavel.reglament

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object ReglamentStorage {
    private const val FILE_NAME = "reglament_db.json"

    fun load(context: Context): ReglamentData {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) {
            val initial = createInitialData()
            save(context, initial)
            return initial
        }
        return try {
            fromJson(file.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            createInitialData()
        }
    }

    fun save(context: Context, data: ReglamentData) {
        val file = File(context.filesDir, FILE_NAME)
        file.writeText(toJson(data), Charsets.UTF_8)
    }

    fun toJson(data: ReglamentData): String {
        val root = JSONObject()
        root.put("darkTheme", data.darkTheme)
        root.put("notifyHour", data.notifyHour)
        root.put("currentMileage", data.currentMileage)

        val vArr = JSONArray()
        data.vehicleItems.forEach { v ->
            val o = JSONObject()
            o.put("id", v.id)
            o.put("title", v.title)
            o.put("targetKm", v.targetKm)
            o.put("intervalKm", v.intervalKm)
            vArr.put(o)
        }
        root.put("vehicleItems", vArr)

        val tArr = JSONArray()
        data.tasks.forEach { t ->
            val o = JSONObject()
            o.put("id", t.id)
            o.put("title", t.title)
            o.put("nextDate", t.nextDate)
            o.put("periodValue", t.periodValue)
            o.put("periodUnit", t.periodUnit.name)
            o.put("note", t.note)
            tArr.put(o)
        }
        root.put("tasks", tArr)

        return root.toString(2)
    }

    fun fromJson(raw: String): ReglamentData {
        val root = JSONObject(raw)
        val darkTheme = root.optBoolean("darkTheme", false)
        val notifyHour = root.optInt("notifyHour", 10)
        val currentMileage = root.optInt("currentMileage", 246500)

        val vList = mutableListOf<VehicleItem>()
        val vArr = root.optJSONArray("vehicleItems") ?: JSONArray()
        for (i in 0 until vArr.length()) {
            val o = vArr.getJSONObject(i)
            vList.add(
                VehicleItem(
                    id = o.getLong("id"),
                    title = o.getString("title"),
                    targetKm = o.optInt("targetKm", 250000),
                    intervalKm = o.optInt("intervalKm", 7500)
                )
            )
        }

        val tList = mutableListOf<ReglamentTask>()
        val tArr = root.optJSONArray("tasks") ?: JSONArray()
        for (i in 0 until tArr.length()) {
            val o = tArr.getJSONObject(i)
            val uName = o.optString("periodUnit", PeriodUnit.YEARS.name)
            val unit = try { PeriodUnit.valueOf(uName) } catch (_: Exception) { PeriodUnit.YEARS }
            tList.add(
                ReglamentTask(
                    id = o.getLong("id"),
                    title = o.getString("title"),
                    nextDate = o.optString("nextDate", ReglamentDate.today()),
                    periodValue = o.optInt("periodValue", 1),
                    periodUnit = unit,
                    note = o.optString("note", "")
                )
            )
        }

        return ReglamentData(darkTheme, notifyHour, currentMileage, vList, tList)
    }

    fun createInitialData(): ReglamentData {
        val vItems = listOf(
            VehicleItem(1L, "Замена масла ДВС (Мимимишка)", 250000, 7500)
        )
        val tasks = listOf(
            ReglamentTask(101L, "Почистить дымоход", ReglamentDate.nextCycleDate(1, PeriodUnit.YEARS), 1, PeriodUnit.YEARS, "Проверка тяги и сажи"),
            ReglamentTask(102L, "Почистить бойлер", ReglamentDate.nextCycleDate(1, PeriodUnit.YEARS), 1, PeriodUnit.YEARS, "Накипь и анод"),
            ReglamentTask(103L, "Заменить масло в генераторе", ReglamentDate.nextCycleDate(3, PeriodUnit.MONTHS), 3, PeriodUnit.MONTHS, "Проверка уровня и замена"),
            ReglamentTask(104L, "Проверить давление в насосной станции", ReglamentDate.nextCycleDate(3, PeriodUnit.MONTHS), 3, PeriodUnit.MONTHS, "Груша гидроаккумулятора")
        )
        return ReglamentData(
            darkTheme = false,
            notifyHour = 10,
            currentMileage = 246500,
            vehicleItems = vItems,
            tasks = tasks
        )
    }
}

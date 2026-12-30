package com.myshift.app.data.repository

import android.content.Context
import com.myshift.app.data.local.MyShiftDatabase
import com.myshift.app.data.local.ShiftEntryEntity
import com.myshift.app.data.local.ShiftTemplateEntity
import com.myshift.app.data.preferences.PreferencesManager
import com.myshift.app.data.preferences.UserSettings
import com.myshift.app.util.DateTimeUtils
import com.myshift.app.util.ShiftCatalog
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

class ShiftRepository(context: Context) {
    private val db = MyShiftDatabase.getInstance(context)
    private val dao = db.shiftDao()
    val preferences = PreferencesManager(context)

    val allShiftsFlow: Flow<List<ShiftEntryEntity>> = dao.observeAllShifts()
    val templatesFlow: Flow<List<ShiftTemplateEntity>> = dao.observeTemplates()
    val settingsFlow: Flow<UserSettings> = preferences.settingsFlow

    suspend fun ensureDefaultTemplates() {
        val existing = dao.getTemplatesOnce()
        if (existing.isEmpty()) {
            val entities = ShiftCatalog.defaults.map { tpl ->
                ShiftTemplateEntity(
                    code = tpl.code,
                    name = tpl.name,
                    startTime = DateTimeUtils.formatTime24(tpl.startTime),
                    endTime = DateTimeUtils.formatTime24(tpl.endTime),
                    category = tpl.category.name,
                    colorHex = tpl.colorHex
                )
            }
            dao.upsertTemplates(entities)
        }
    }

    suspend fun getAllShiftsOnce(): List<ShiftEntryEntity> = dao.getAllShiftsOnce()

    suspend fun getShiftByDate(date: LocalDate): ShiftEntryEntity? =
        dao.getShiftByDate(date.format(DateTimeUtils.isoDateFormatter))

    suspend fun getShiftsFromDate(date: LocalDate): List<ShiftEntryEntity> =
        dao.getShiftsFromDate(date.format(DateTimeUtils.isoDateFormatter))

    suspend fun getTemplatesOnce(): List<ShiftTemplateEntity> {
        ensureDefaultTemplates()
        return dao.getTemplatesOnce()
    }

    suspend fun upsertShift(entry: ShiftEntryEntity) {
        dao.upsertShift(entry)
    }

    suspend fun upsertShifts(entries: List<ShiftEntryEntity>) {
        dao.upsertShifts(entries)
    }

    suspend fun deleteShiftByDate(date: String) {
        dao.deleteShiftByDate(date)
    }

    suspend fun deleteAllShifts() {
        dao.deleteAllShifts()
    }

    suspend fun updateTemplate(template: ShiftTemplateEntity) {
        dao.upsertTemplate(template)
    }

    suspend fun exportBackupJson(): String {
        val shifts = dao.getAllShiftsOnce()
        val templates = getTemplatesOnce()
        val settings = preferences.getCurrentSettings()

        val root = JSONObject()
        root.put("app", "My Shift")
        root.put("version", 1)
        root.put("exportedAt", LocalDate.now().toString())

        val settingsJson = JSONObject().apply {
            put("reminderMinutesBefore", settings.reminderMinutesBefore)
            put("remindersEnabled", settings.remindersEnabled)
            put("soundEnabled", settings.soundEnabled)
            put("vibrationEnabled", settings.vibrationEnabled)
            put("themeMode", settings.themeMode.name)
            put("weekStart", settings.weekStart.name)
        }
        root.put("settings", settingsJson)

        val templatesArray = JSONArray()
        templates.forEach { tpl ->
            templatesArray.put(JSONObject().apply {
                put("code", tpl.code)
                put("name", tpl.name)
                put("startTime", tpl.startTime ?: JSONObject.NULL)
                put("endTime", tpl.endTime ?: JSONObject.NULL)
                put("category", tpl.category)
                put("colorHex", tpl.colorHex)
            })
        }
        root.put("templates", templatesArray)

        val shiftsArray = JSONArray()
        shifts.forEach { s ->
            shiftsArray.put(JSONObject().apply {
                put("date", s.date)
                put("shiftCode", s.shiftCode)
                put("shiftName", s.shiftName)
                put("startTime", s.startTime ?: JSONObject.NULL)
                put("endTime", s.endTime ?: JSONObject.NULL)
                put("category", s.category)
                put("customReminderMinutes", s.customReminderMinutes ?: JSONObject.NULL)
                put("note", s.note)
                put("source", s.source)
            })
        }
        root.put("shifts", shiftsArray)
        return root.toString(2)
    }

    suspend fun importBackupJson(rawJson: String): Int {
        val root = JSONObject(rawJson)
        val shiftsArray = root.optJSONArray("shifts") ?: JSONArray()
        val imported = mutableListOf<ShiftEntryEntity>()
        for (i in 0 until shiftsArray.length()) {
            val obj = shiftsArray.getJSONObject(i)
            val date = obj.getString("date")
            imported += ShiftEntryEntity(
                date = date,
                shiftCode = obj.getString("shiftCode"),
                shiftName = obj.optString("shiftName", obj.getString("shiftCode")),
                startTime = if (obj.isNull("startTime")) null else obj.optString("startTime"),
                endTime = if (obj.isNull("endTime")) null else obj.optString("endTime"),
                category = obj.optString("category", "WORKING"),
                customReminderMinutes = if (obj.isNull("customReminderMinutes")) null else obj.optInt("customReminderMinutes"),
                note = obj.optString("note", ""),
                source = obj.optString("source", "backup")
            )
        }
        if (imported.isNotEmpty()) {
            dao.upsertShifts(imported)
        }

        val templatesArray = root.optJSONArray("templates")
        if (templatesArray != null && templatesArray.length() > 0) {
            val tplList = mutableListOf<ShiftTemplateEntity>()
            for (i in 0 until templatesArray.length()) {
                val obj = templatesArray.getJSONObject(i)
                tplList += ShiftTemplateEntity(
                    code = obj.getString("code"),
                    name = obj.optString("name", obj.getString("code")),
                    startTime = if (obj.isNull("startTime")) null else obj.optString("startTime"),
                    endTime = if (obj.isNull("endTime")) null else obj.optString("endTime"),
                    category = obj.optString("category", "WORKING"),
                    colorHex = obj.optLong("colorHex", 0xFF757575)
                )
            }
            dao.upsertTemplates(tplList)
        }

        return imported.size
    }
}

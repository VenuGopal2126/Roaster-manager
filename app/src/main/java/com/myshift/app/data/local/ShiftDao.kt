package com.myshift.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ShiftDao {
    @Query("SELECT * FROM shift_entries ORDER BY date ASC")
    fun observeAllShifts(): Flow<List<ShiftEntryEntity>>

    @Query("SELECT * FROM shift_entries WHERE date BETWEEN :startDate AND :endDate ORDER BY date ASC")
    fun observeShiftsInRange(startDate: String, endDate: String): Flow<List<ShiftEntryEntity>>

    @Query("SELECT * FROM shift_entries ORDER BY date ASC")
    suspend fun getAllShiftsOnce(): List<ShiftEntryEntity>

    @Query("SELECT * FROM shift_entries WHERE date = :date LIMIT 1")
    suspend fun getShiftByDate(date: String): ShiftEntryEntity?

    @Query("SELECT * FROM shift_entries WHERE date >= :fromDate ORDER BY date ASC")
    suspend fun getShiftsFromDate(fromDate: String): List<ShiftEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShift(entry: ShiftEntryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertShifts(entries: List<ShiftEntryEntity>)

    @Query("DELETE FROM shift_entries WHERE date = :date")
    suspend fun deleteShiftByDate(date: String)

    @Query("DELETE FROM shift_entries")
    suspend fun deleteAllShifts()

    @Query("SELECT * FROM shift_templates ORDER BY code ASC")
    fun observeTemplates(): Flow<List<ShiftTemplateEntity>>

    @Query("SELECT * FROM shift_templates")
    suspend fun getTemplatesOnce(): List<ShiftTemplateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTemplates(templates: List<ShiftTemplateEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTemplate(template: ShiftTemplateEntity)
}

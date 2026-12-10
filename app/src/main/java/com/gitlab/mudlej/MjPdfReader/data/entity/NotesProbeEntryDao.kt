// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.data.entity

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface NotesProbeEntryDao {

    @Query("SELECT * FROM NotesProbeCache")
    fun findAll(): List<NotesProbeEntry>

    @Query("SELECT * FROM NotesProbeCache WHERE rules = :rulesVersion")
    fun findByRulesVersion(rulesVersion: Int): List<NotesProbeEntry>

    @Query("DELETE FROM NotesProbeCache WHERE rules != :rulesVersion")
    fun deleteOtherRulesVersions(rulesVersion: Int)

    @Query("DELETE FROM NotesProbeCache")
    fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun upsertAll(entries: List<NotesProbeEntry>)

    @Query("DELETE FROM NotesProbeCache WHERE uri IN (:uris)")
    fun deleteByUris(uris: List<String>)
}

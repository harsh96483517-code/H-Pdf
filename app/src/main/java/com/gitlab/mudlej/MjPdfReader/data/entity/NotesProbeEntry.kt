// Written by Mudlej. License is GPLv3.

package com.gitlab.mudlej.MjPdfReader.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "NotesProbeCache")
data class NotesProbeEntry(
    @PrimaryKey val uri: String,
    val size: Long,
    val lastModified: Long,
    val hasNotes: Boolean,
    @ColumnInfo(name = "rules") val rulesVersion: Int = 0,
    val crashes: Int = 0,
)

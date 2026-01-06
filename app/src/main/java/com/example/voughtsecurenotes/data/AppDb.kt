package com.example.voughtsecurenotes.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [NoteEntity::class],
    version = 3, // Incremented to add nonce field for AES/GCM encryption
    exportSchema = false // Set to true if you want to export schema for version control
)
abstract class AppDb : RoomDatabase() {
    abstract fun noteDao(): NoteDao
}

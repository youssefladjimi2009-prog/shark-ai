package com.example.data

import android.content.Context
import androidx.room.Room

object DatabaseHelper {
    private var dbInstance: AssistantDatabase? = null

    fun getDatabase(context: Context): AssistantDatabase {
        return dbInstance ?: synchronized(this) {
            val instance = Room.databaseBuilder(
                context.applicationContext,
                AssistantDatabase::class.java,
                "assistant_database"
            )
            .fallbackToDestructiveMigration()
            .build()
            dbInstance = instance
            instance
        }
    }
}

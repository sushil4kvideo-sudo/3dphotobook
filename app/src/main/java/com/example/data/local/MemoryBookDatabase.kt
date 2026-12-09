package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.example.data.model.BookEntity
import com.example.data.model.BookPageEntity
import com.example.data.model.PhotoEntity

@Database(
    entities = [BookEntity::class, BookPageEntity::class, PhotoEntity::class],
    version = 1,
    exportSchema = false
)
@TypeConverters(MemoryConverters::class)
abstract class MemoryBookDatabase : RoomDatabase() {
    abstract fun memoryBookDao(): MemoryBookDao

    companion object {
        @Volatile
        private var INSTANCE: MemoryBookDatabase? = null

        fun getInstance(context: Context): MemoryBookDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MemoryBookDatabase::class.java,
                    "memory_book_3d.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

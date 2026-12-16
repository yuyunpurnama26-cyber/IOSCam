package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.example.model.MediaType

class MediaTypeConverters {
    @TypeConverter
    fun fromMediaType(type: MediaType): String = type.name

    @TypeConverter
    fun toMediaType(name: String): MediaType =
        runCatching { MediaType.valueOf(name) }.getOrDefault(MediaType.PHOTO)
}

@Database(entities = [MediaEntity::class], version = 1, exportSchema = false)
@TypeConverters(MediaTypeConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "ioscam_gallery.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}

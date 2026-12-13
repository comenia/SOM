package io.github.comenia.som.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import io.github.comenia.som.data.Platform

class Converters {
    @TypeConverter
    fun platformToString(value: Platform): String = value.name

    @TypeConverter
    fun stringToPlatform(value: String): Platform = Platform.valueOf(value)
}

@Database(
    entities = [PlatformAccountEntity::class, StoreEntity::class],
    version = 1,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun platformAccountDao(): PlatformAccountDao
    abstract fun storeDao(): StoreDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "som.db").build()
    }
}

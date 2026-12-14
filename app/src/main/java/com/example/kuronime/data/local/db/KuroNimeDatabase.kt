package com.example.kuronime.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.kuronime.data.local.db.dao.FavoriteAnimeDao
import com.example.kuronime.data.local.db.dao.ProviderConfigDao
import com.example.kuronime.data.local.db.dao.WatchProgressDao
import com.example.kuronime.data.local.db.entity.FavoriteAnimeEntity
import com.example.kuronime.data.local.db.entity.ProviderConfigEntity
import com.example.kuronime.data.local.db.entity.WatchProgressEntity

@Database(
    entities = [
        ProviderConfigEntity::class,
        WatchProgressEntity::class,
        FavoriteAnimeEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class KuroNimeDatabase : RoomDatabase() {
    abstract fun providerConfigDao(): ProviderConfigDao
    abstract fun watchProgressDao(): WatchProgressDao
    abstract fun favoriteAnimeDao(): FavoriteAnimeDao

    companion object {
        @Volatile
        private var INSTANCE: KuroNimeDatabase? = null

        fun getInstance(context: Context): KuroNimeDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    KuroNimeDatabase::class.java,
                    "kuronime_database"
                )
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}

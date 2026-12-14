package io.github.comenia.som.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import io.github.comenia.som.data.ItemKind
import io.github.comenia.som.data.Platform

class Converters {
    @TypeConverter
    fun platformToString(value: Platform): String = value.name

    @TypeConverter
    fun stringToPlatform(value: String): Platform = Platform.valueOf(value)

    @TypeConverter
    fun itemKindToString(value: ItemKind): String = value.name

    @TypeConverter
    fun stringToItemKind(value: String): ItemKind = ItemKind.valueOf(value)
}

/** v0.3.0(DB 1) → DB 2: 플랫폼 매장/항목 테이블 추가. 기존 계정·매장 데이터는 그대로 둔다. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `platform_store` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`account_id` INTEGER NOT NULL, `platform` TEXT NOT NULL, `external_id` TEXT NOT NULL, " +
                "`name` TEXT NOT NULL, `extra` TEXT NOT NULL, `store_id` INTEGER, `items_loaded_at` INTEGER)",
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_platform_store_account_id_external_id` " +
                "ON `platform_store` (`account_id`, `external_id`)",
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_platform_store_store_id` ON `platform_store` (`store_id`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `platform_item` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`platform_store_id` INTEGER NOT NULL, `kind` TEXT NOT NULL, `external_id` TEXT NOT NULL, " +
                "`name` TEXT NOT NULL, `group_name` TEXT NOT NULL, `price` INTEGER NOT NULL, " +
                "`sold_out` INTEGER NOT NULL, `hidden` INTEGER NOT NULL, `locked` INTEGER NOT NULL, " +
                "`sort_order` INTEGER NOT NULL)",
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_platform_item_platform_store_id_kind_external_id` " +
                "ON `platform_item` (`platform_store_id`, `kind`, `external_id`)",
        )
    }
}

/** DB 2 → 3: 손으로 정한 품목 묶음 테이블 추가 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `item_link` (`platform_store_id` INTEGER NOT NULL, " +
                "`kind` TEXT NOT NULL, `external_id` TEXT NOT NULL, `group_key` TEXT NOT NULL, " +
                "PRIMARY KEY(`platform_store_id`, `kind`, `external_id`))",
        )
    }
}

/** DB 3 → 4: 매장 숨김 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `store` ADD COLUMN `hidden` INTEGER NOT NULL DEFAULT 0")
    }
}

@Database(
    entities = [
        PlatformAccountEntity::class,
        StoreEntity::class,
        PlatformStoreEntity::class,
        PlatformItemEntity::class,
        ItemLinkEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun platformAccountDao(): PlatformAccountDao
    abstract fun storeDao(): StoreDao
    abstract fun platformStoreDao(): PlatformStoreDao
    abstract fun platformItemDao(): PlatformItemDao
    abstract fun itemLinkDao(): ItemLinkDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "som.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .build()
    }
}

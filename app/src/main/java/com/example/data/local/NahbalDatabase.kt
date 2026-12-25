package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        SupplierEntity::class,
        ActiveIngredientEntity::class,
        IngredientAliasEntity::class,
        DosageFormEntity::class,
        MeasurementUnitEntity::class,
        CurrencyEntity::class,
        ProductEntity::class,
        ProductIngredientEntity::class,
        ProductMediaEntity::class,
        ExpiryAlertSettingsEntity::class,
        ScheduledExpiryAlertEntity::class,
        NotificationHistoryEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class NahbalDatabase : RoomDatabase() {
    abstract fun supplierDao(): SupplierDao
    abstract fun productDao(): ProductDao
    abstract fun activeIngredientDao(): ActiveIngredientDao
    abstract fun referenceDao(): ReferenceDao
    abstract fun alertDao(): AlertDao

    companion object {
        const val DATABASE_NAME = "nahbal_pharma.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE products ADD COLUMN country_of_origin TEXT NOT NULL DEFAULT ''"
                )
            }
        }

        @Volatile
        private var INSTANCE: NahbalDatabase? = null

        fun getInstance(context: Context): NahbalDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NahbalDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(MIGRATION_1_2)
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

package app.torann.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [NoiseMeasurement::class, Annotation::class], version = 3, exportSchema = false)
abstract class TorannDatabase : RoomDatabase() {

    abstract fun noiseMeasurementDao(): NoiseMeasurementDao
    abstract fun annotationDao(): AnnotationDao

    companion object {
        @Volatile
        private var INSTANCE: TorannDatabase? = null

        /** v2: index on timestamp so range queries don't scan the whole table. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_noise_measurements_timestamp` " +
                        "ON `noise_measurements` (`timestamp`)"
                )
            }
        }

        /** v3: user notes / annotations. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `annotations` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`timestamp` INTEGER NOT NULL, `tags` TEXT NOT NULL, `text` TEXT, " +
                        "`decibelLevel` REAL, `latitude` REAL, `longitude` REAL)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_annotations_timestamp` ON `annotations` (`timestamp`)"
                )
            }
        }

        fun getInstance(context: Context): TorannDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TorannDatabase::class.java,
                    "torann.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

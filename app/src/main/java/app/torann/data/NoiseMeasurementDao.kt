package app.torann.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface NoiseMeasurementDao {
    
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(measurement: NoiseMeasurement)
    
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(measurements: List<NoiseMeasurement>)
    
    @Query("SELECT * FROM noise_measurements ORDER BY timestamp DESC")
    fun getAllMeasurements(): Flow<List<NoiseMeasurement>>
    
    @Query("SELECT * FROM noise_measurements WHERE date(timestamp / 1000, 'unixepoch') = date(:dateStr)")
    fun getMeasurementsByDate(dateStr: String): Flow<List<NoiseMeasurement>>
    
    @Query("""
        SELECT 
            strftime('%H', timestamp / 1000, 'unixepoch') as hour,
            AVG(decibelLevel) as avgDecibel,
            MAX(decibelLevel) as maxDecibel,
            MIN(decibelLevel) as minDecibel
        FROM noise_measurements 
        WHERE date(timestamp / 1000, 'unixepoch') = :dateStr
        GROUP BY hour
        ORDER BY hour
    """)
    fun getHourlyAverages(dateStr: String): Flow<List<HourlyStats>>
    
    @Query("""
        SELECT 
            strftime('%Y-%m-%d', timestamp / 1000, 'unixepoch') as day,
            AVG(decibelLevel) as avgDecibel,
            MAX(decibelLevel) as maxDecibel,
            MIN(decibelLevel) as minDecibel,
            COUNT(*) as count
        FROM noise_measurements 
        GROUP BY day
        ORDER BY day DESC
        LIMIT :limit
    """)
    fun getDailyStats(limit: Int = 30): Flow<List<DailyStats>>
    
    @Query("SELECT MAX(decibelLevel) FROM noise_measurements")
    fun getMaxDecibel(): Flow<Float?>
    
    @Query("SELECT AVG(decibelLevel) FROM noise_measurements")
    fun getAvgDecibel(): Flow<Float?>
    
    @Query("DELETE FROM noise_measurements")
    suspend fun deleteAll()
    
    @Query("SELECT * FROM noise_measurements WHERE timestamp < :beforeTimestamp ORDER BY timestamp")
    suspend fun getBefore(beforeTimestamp: Long): List<NoiseMeasurement>
    
    @Query("DELETE FROM noise_measurements WHERE timestamp < :beforeTimestamp")
    suspend fun deleteBefore(beforeTimestamp: Long)
    
    @Query("""
        SELECT 
            ROUND(latitude, 3) as lat,
            ROUND(longitude, 3) as lng,
            COUNT(*) as count,
            AVG(decibelLevel) as avgDb,
            MIN(decibelLevel) as minDb,
            MAX(decibelLevel) as maxDb
        FROM noise_measurements 
        WHERE latitude IS NOT NULL AND decibelLevel > 0
        GROUP BY lat, lng
        ORDER BY count DESC
        LIMIT 100
    """)
    suspend fun getLocationClusters(): List<LocationCluster>
    
    @Query("""
        SELECT decibelLevel
        FROM noise_measurements
        WHERE latitude IS NOT NULL AND decibelLevel > 0
          AND ROUND(latitude, 3) = :lat
          AND ROUND(longitude, 3) = :lng
        ORDER BY decibelLevel
    """)
    suspend fun getLevelsAtLocation(lat: Double, lng: Double): List<Float>
    
    @Query("""
        SELECT 
            CASE 
                WHEN CAST(strftime('%H', timestamp / 1000, 'unixepoch', 'localtime') AS INT) BETWEEN 6 AND 17 THEN 'day'
                WHEN CAST(strftime('%H', timestamp / 1000, 'unixepoch', 'localtime') AS INT) BETWEEN 18 AND 22 THEN 'evening'
                ELSE 'night'
            END as period,
            AVG(decibelLevel) as avgDb,
            MAX(decibelLevel) as maxDb,
            MIN(decibelLevel) as minDb,
            COUNT(*) as count
        FROM noise_measurements
        WHERE latitude IS NOT NULL AND decibelLevel > 0
          AND ROUND(latitude, 3) = :lat
          AND ROUND(longitude, 3) = :lng
        GROUP BY period
    """)
    suspend fun getPeriodsByLocation(lat: Double, lng: Double): List<PeriodStats>
    
    @Query("""
        SELECT 
            CASE
                WHEN decibelLevel < 40 THEN 'quiet'
                WHEN decibelLevel < 60 THEN 'moderate'
                WHEN decibelLevel < 75 THEN 'busy'
                WHEN decibelLevel < 90 THEN 'loud'
                ELSE 'extreme'
            END as bucket,
            COUNT(*) as count
        FROM noise_measurements
        WHERE latitude IS NOT NULL AND decibelLevel > 0
          AND ROUND(latitude, 3) = :lat
          AND ROUND(longitude, 3) = :lng
        GROUP BY bucket
    """)
    suspend fun getBucketCounts(lat: Double, lng: Double): List<BucketCount>

    @Query("""
        SELECT timestamp, decibelLevel FROM noise_measurements
        WHERE timestamp BETWEEN :from AND :to AND decibelLevel > 0 ORDER BY timestamp
    """)
    suspend fun timeline(from: Long, to: Long): List<TimelinePoint>

    @Query("SELECT timestamp, decibelLevel, latitude, longitude FROM noise_measurements WHERE decibelLevel > 0 ORDER BY timestamp")
    suspend fun allForBackfill(): List<BackfillRow>

    @Query("SELECT decibelLevel FROM noise_measurements WHERE timestamp BETWEEN :from AND :to AND decibelLevel > 0")
    suspend fun levelsBetween(from: Long, to: Long): List<Float>

    /** Time-bucketed averages for charting without loading every row. */
    @Query("""
        SELECT
            (timestamp / :bucketMs) * :bucketMs AS bucketStart,
            AVG(decibelLevel) AS avgDb,
            MIN(decibelLevel) AS minDb,
            MAX(decibelLevel) AS maxDb,
            COUNT(*) AS count
        FROM noise_measurements
        WHERE timestamp >= :since AND decibelLevel > 0
        GROUP BY timestamp / :bucketMs
        ORDER BY bucketStart
    """)
    fun getBucketedSince(since: Long, bucketMs: Long): Flow<List<TimeBucket>>

    @Query("""
        SELECT AVG(decibelLevel) AS avgDb, MIN(decibelLevel) AS minDb,
               MAX(decibelLevel) AS maxDb, COUNT(*) AS count
        FROM noise_measurements
        WHERE timestamp >= :since AND decibelLevel > 0
    """)
    fun getStatsSince(since: Long): Flow<RangeStats>

    /** Average level per local hour-of-day (0–23) — the "daily rhythm". */
    @Query("""
        SELECT CAST(strftime('%H', timestamp / 1000, 'unixepoch', 'localtime') AS INTEGER) AS hour,
               AVG(decibelLevel) AS avgDb,
               COUNT(*) AS count
        FROM noise_measurements
        WHERE timestamp >= :since AND decibelLevel > 0
        GROUP BY hour
    """)
    fun getHourOfDaySince(since: Long): Flow<List<HourAvg>>

    @Query("""
        SELECT
            CASE
                WHEN decibelLevel < 40 THEN 'quiet'
                WHEN decibelLevel < 60 THEN 'moderate'
                WHEN decibelLevel < 75 THEN 'busy'
                WHEN decibelLevel < 90 THEN 'loud'
                ELSE 'extreme'
            END as bucket,
            COUNT(*) as count
        FROM noise_measurements
        WHERE timestamp >= :since AND decibelLevel > 0
        GROUP BY bucket
    """)
    fun getBucketCountsSince(since: Long): Flow<List<BucketCount>>
}

data class BackfillRow(val timestamp: Long, val decibelLevel: Float, val latitude: Double?, val longitude: Double?)

data class TimeBucket(
    val bucketStart: Long,
    val avgDb: Float,
    val minDb: Float,
    val maxDb: Float,
    val count: Int
)

data class HourAvg(
    val hour: Int,
    val avgDb: Float,
    val count: Int
)

data class RangeStats(
    val avgDb: Float?,
    val minDb: Float?,
    val maxDb: Float?,
    val count: Int
)

data class LocationCluster(
    val lat: Double,
    val lng: Double,
    val count: Int,
    val avgDb: Float,
    val minDb: Float,
    val maxDb: Float
)

data class PeriodStats(
    val period: String,
    val avgDb: Float,
    val maxDb: Float,
    val minDb: Float,
    val count: Int
)

data class HourlyAtLocation(
    val hour: String,
    val avgDb: Float
)

data class BucketCount(
    val bucket: String,
    val count: Int
)

data class HourlyStats(
    val hour: String,
    val avgDecibel: Float,
    val maxDecibel: Float,
    val minDecibel: Float
)

data class DailyStats(
    val day: String,
    val avgDecibel: Float,
    val maxDecibel: Float,
    val minDecibel: Float,
    val count: Int
)

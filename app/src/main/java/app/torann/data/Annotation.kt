package app.torann.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * A user note describing what was heard: quick tags (e.g. "construction,cars")
 * and/or free text, stamped with time, location and the level at that moment.
 */
@Entity(tableName = "annotations", indices = [Index("timestamp")])
data class Annotation(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    /** Comma-separated tag ids (built-in ids or "custom:<label>"). */
    val tags: String,
    val text: String?,
    val decibelLevel: Float?,
    val latitude: Double?,
    val longitude: Double?
) {
    val tagList: List<String> get() = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }
}

@Dao
interface AnnotationDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(a: Annotation): Long

    @Delete
    suspend fun delete(a: Annotation)

    @Query("SELECT * FROM annotations WHERE id = :id")
    suspend fun get(id: Long): Annotation?

    @Query("SELECT * FROM annotations WHERE timestamp >= :since ORDER BY timestamp DESC")
    fun since(since: Long): Flow<List<Annotation>>

    @Query("""
        SELECT * FROM annotations
        WHERE latitude IS NOT NULL
          AND ROUND(latitude, 3) = :lat AND ROUND(longitude, 3) = :lng
        ORDER BY timestamp DESC
    """)
    suspend fun atLocation(lat: Double, lng: Double): List<Annotation>

    @Query("SELECT * FROM annotations WHERE timestamp >= :since ORDER BY timestamp ASC")
    suspend fun listSince(since: Long): List<Annotation>

    @Query("SELECT * FROM annotations ORDER BY timestamp DESC LIMIT :limit")
    fun recent(limit: Int): Flow<List<Annotation>>
}

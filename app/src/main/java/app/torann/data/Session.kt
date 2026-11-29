package app.torann.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** One recording, from Start to Stop. Levels are dBA. */
@Entity(tableName = "sessions", indices = [Index("startTs")])
data class Session(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startTs: Long,
    val endTs: Long? = null,
    /** Energy-averaged level over the session. */
    val leq: Float? = null,
    val minDb: Float? = null,
    /** Highest Fast-weighted level. */
    val peakDb: Float? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val title: String? = null,
    /** Compact timeline (see SessionTimeline); null for sessions recorded before v5. */
    val timelineStepMs: Long? = null,
    val timelineLeq: ByteArray? = null,
    val timelineMax: ByteArray? = null
) {
    fun timeline(): SessionTimeline? {
        val step = timelineStepMs ?: return null
        val l = timelineLeq ?: return null
        val m = timelineMax ?: return null
        return SessionTimeline(startTs, step, SessionTimeline.decode(l), SessionTimeline.decode(m))
    }

    val durationMs: Long get() = (endTs ?: startTs) - startTs
}

@Dao
interface SessionDao {
    @Insert suspend fun insert(s: Session): Long
    @Insert suspend fun insertAll(s: List<Session>)
    @Update suspend fun update(s: Session)

    @Query("DELETE FROM sessions WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM sessions WHERE id = :id")
    suspend fun get(id: Long): Session?

    @Query("SELECT COUNT(*) FROM sessions")
    suspend fun count(): Int

    @Query("SELECT * FROM sessions WHERE endTs IS NOT NULL AND startTs >= :since ORDER BY startTs DESC LIMIT :limit")
    fun recent(since: Long, limit: Int = 20): Flow<List<Session>>
}

/** A stored reading for timelines. */
data class TimelinePoint(val timestamp: Long, val decibelLevel: Float)

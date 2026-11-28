package app.torann.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "noise_measurements",
    indices = [Index("timestamp")]
)
data class NoiseMeasurement(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    val timestamp: Long,
    val decibelLevel: Float,
    val location: String?,
    val latitude: Double?,
    val longitude: Double?,
    val note: String?,
    val isPeak: Boolean = false
)

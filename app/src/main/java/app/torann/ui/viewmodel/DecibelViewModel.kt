package app.torann.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.torann.data.TorannDatabase
import app.torann.data.NoiseMeasurement
import app.torann.data.DailyStats
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class DecibelViewModel(application: Application) : AndroidViewModel(application) {
    
    private val dao = TorannDatabase.getInstance(application).noiseMeasurementDao()
    
    val allMeasurements: Flow<List<NoiseMeasurement>> = dao.getAllMeasurements()
    val maxDecibel: Flow<Float?> = dao.getMaxDecibel()
    val avgDecibel: Flow<Float?> = dao.getAvgDecibel()
    
    fun insertMeasurement(measurement: NoiseMeasurement) = viewModelScope.launch {
        dao.insert(measurement)
    }
    
    fun insertAllMeasurements(measurements: List<NoiseMeasurement>) = viewModelScope.launch {
        dao.insertAll(measurements)
    }
    
    fun deleteAllMeasurements() = viewModelScope.launch {
        dao.deleteAll()
    }
    
    fun deleteOlderThan(timestamp: Long) = viewModelScope.launch {
        dao.deleteBefore(timestamp)
    }
    fun getMeasurementsByDate(dateStr: String): Flow<List<NoiseMeasurement>> {
        return dao.getMeasurementsByDate(dateStr)
    }
    
    fun getHourlyAverages(dateStr: String): Flow<List<app.torann.data.HourlyStats>> {
        return dao.getHourlyAverages(dateStr)
    }
    
    fun getDailyStats(limit: Int = 30): Flow<List<DailyStats>> {
        return dao.getDailyStats(limit)
    }
    
    fun getRecentMeasurements(limit: Int): Flow<List<NoiseMeasurement>> {
        return allMeasurements.map { measurements ->
            measurements.sortedBy { it.timestamp }.takeLast(limit)
        }
    }
}

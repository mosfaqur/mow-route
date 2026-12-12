package nz.volunteer.mowroute.delivery

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Live GPS speed for the delivery run in progress, in metres per second. Null until the first GPS fix.
 * The service writes it; the delivery screen reads it to lock the outcome buttons while driving.
 */
object DeliverySession {
    private val _speedMs = MutableStateFlow<Float?>(null)
    val speedMs: StateFlow<Float?> = _speedMs.asStateFlow()

    internal fun update(speedMs: Float?) {
        _speedMs.value = speedMs
    }

    internal fun reset() {
        _speedMs.value = null
    }
}

package com.danielealbano.androidremotecontrolmcp.services.device

/** Reads the phone's state through public framework APIs, with no permission, off the caller's thread. */
interface DeviceStatusProvider {
    suspend fun deviceInfo(): DeviceInfo

    suspend fun battery(): BatteryStatus

    /** Every storage volume Android lists for this user, the primary one first. */
    suspend fun storage(): List<StorageVolumeStatus>

    suspend fun memory(): MemoryStatus

    suspend fun thermal(): ThermalStatus
}

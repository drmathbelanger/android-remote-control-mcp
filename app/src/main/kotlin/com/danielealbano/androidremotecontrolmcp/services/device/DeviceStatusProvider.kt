package com.danielealbano.androidremotecontrolmcp.services.device

/** Reads the phone's state through public framework APIs, with no permission. */
interface DeviceStatusProvider {
    fun deviceInfo(): DeviceInfo

    fun battery(): BatteryStatus

    /** Every storage volume Android lists for this user, the primary one first. */
    fun storage(): List<StorageVolumeStatus>

    fun memory(): MemoryStatus

    fun thermal(): ThermalStatus
}

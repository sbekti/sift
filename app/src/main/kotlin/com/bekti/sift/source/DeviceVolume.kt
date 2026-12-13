package com.bekti.sift.source

import android.content.Context
import android.os.Environment
import android.os.storage.StorageManager

/** A mounted storage volume on this device: internal storage, an SD card, or a USB drive. */
data class DeviceVolume(val location: Location, val label: String, val removable: Boolean)

/** The device's mounted volumes, internal storage first. */
fun deviceVolumes(context: Context): List<DeviceVolume> = context.getSystemService(StorageManager::class.java)
    .storageVolumes
    .filter { it.state == Environment.MEDIA_MOUNTED }
    .mapNotNull { volume ->
        val name = volume.mediaStoreVolumeName ?: return@mapNotNull null
        DeviceVolume(Location("${DeviceSource.PREFIX}$name"), volume.getDescription(context), volume.isRemovable)
    }
    .sortedBy { it.removable }

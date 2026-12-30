package com.example.data

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import java.util.Locale

class DeviceSnapshotProvider(private val context: Context) {

  fun capture(): DeviceSnapshot {
    val manufacturer = Build.MANUFACTURER.orEmpty()
      .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
    val model = Build.MODEL.orEmpty().trim()
    val rawModel = when {
      model.isEmpty() -> "Android Device"
      manufacturer.isEmpty() || model.startsWith(manufacturer, ignoreCase = true) -> model
      else -> "$manufacturer $model"
    }.take(80)

    val release = Build.VERSION.RELEASE.orEmpty().ifBlank { "Unknown" }
    val androidVersion = "$release (SDK ${Build.VERSION.SDK_INT})".take(40)

    val batteryIntent = runCatching {
      context.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()

    val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
    val batteryPercent = if (level >= 0 && scale > 0) {
      ((level * 100f) / scale).toInt().coerceIn(0, 100)
    } else {
      null
    }

    val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val charging = if (status == -1) {
      null
    } else {
      status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL
    }

    val (freeStorageMb, totalStorageMb) = runCatching {
      val stat = StatFs(Environment.getDataDirectory().path)
      val freeBytes = stat.availableBlocksLong * stat.blockSizeLong
      val totalBytes = stat.blockCountLong * stat.blockSizeLong
      (freeBytes / BYTES_PER_MB).coerceIn(0L, MAX_STORAGE_MB) to
        (totalBytes / BYTES_PER_MB).coerceAtLeast(0L)
    }.getOrDefault(0L to 0L)

    val (freeRamMb, totalRamMb) = runCatching {
      val activityManager = context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
      val memInfo = ActivityManager.MemoryInfo()
      activityManager?.getMemoryInfo(memInfo)
      (memInfo.availMem / BYTES_PER_MB).coerceIn(0L, MAX_RAM_MB) to
        (memInfo.totalMem / BYTES_PER_MB).coerceAtLeast(0L)
    }.getOrDefault(0L to 0L)

    return DeviceSnapshot(
      deviceModel = rawModel,
      androidVersion = androidVersion,
      batteryPercent = batteryPercent,
      charging = charging,
      freeStorageMb = freeStorageMb,
      totalStorageMb = totalStorageMb,
      freeRamMb = freeRamMb,
      totalRamMb = totalRamMb,
    )
  }

  private companion object {
    const val BYTES_PER_MB = 1024L * 1024L
    const val MAX_STORAGE_MB = 100_000_000L
    const val MAX_RAM_MB = 10_000_000L
  }
}

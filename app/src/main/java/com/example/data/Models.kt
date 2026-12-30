package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class HistoryEntryType(val label: String) {
  CHECKUP("Checkup"),
  NOTE("Note"),
  EVENT("Event");

  companion object {
    fun fromRaw(raw: String?): HistoryEntryType =
      entries.firstOrNull { it.name == raw } ?: NOTE
  }
}

enum class HistoryFilter(val label: String) {
  ALL("All"),
  CHECKUP("Checkups"),
  NOTE("Notes"),
  EVENT("Events"),
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
  @DocumentId val id: String = "",
  val userId: String = "",
  val displayName: String = "",
  val email: String? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PhoneHistoryEntry(
  @DocumentId val id: String = "",
  val userId: String = "",
  val entryType: String = HistoryEntryType.NOTE.name,
  val title: String = "",
  val summary: String = "",
  val deviceModel: String = "",
  val androidVersion: String = "",
  val batteryPercent: Long? = null,
  val charging: Boolean? = null,
  val freeStorageMb: Long? = null,
  val freeRamMb: Long? = null,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  val parsedType: HistoryEntryType
    get() = HistoryEntryType.fromRaw(entryType)
}

data class DeviceSnapshot(
  val deviceModel: String,
  val androidVersion: String,
  val batteryPercent: Int?,
  val charging: Boolean?,
  val freeStorageMb: Long,
  val totalStorageMb: Long,
  val freeRamMb: Long,
  val totalRamMb: Long,
)

sealed interface UiState<out T> {
  data object Loading : UiState<Nothing>
  data class Success<T>(val data: T) : UiState<T>
  data class Error(val message: String) : UiState<Nothing>
}

package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DeviceSnapshot
import com.example.data.DeviceSnapshotProvider
import com.example.data.HistoryFilter
import com.example.data.PhoneHistoryEntry
import com.example.data.PhoneHistoryRepository
import com.example.data.UiState
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HistoryViewModel(
  private val repository: PhoneHistoryRepository,
  private val snapshotProvider: DeviceSnapshotProvider,
  private val currentUserId: String,
  user: FirebaseUser,
) : ViewModel() {

  private val _currentSnapshot = MutableStateFlow(snapshotProvider.capture())
  val currentSnapshot: StateFlow<DeviceSnapshot> = _currentSnapshot.asStateFlow()

  private val _selectedFilter = MutableStateFlow(HistoryFilter.ALL)
  val selectedFilter: StateFlow<HistoryFilter> = _selectedFilter.asStateFlow()

  private val _isSaving = MutableStateFlow(false)
  val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

  private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 1)
  val messages: SharedFlow<String> = _messages.asSharedFlow()

  val historyState: StateFlow<UiState<List<PhoneHistoryEntry>>> = repository
    .observeHistory(currentUserId)
    .map<List<PhoneHistoryEntry>, UiState<List<PhoneHistoryEntry>>> { UiState.Success(it) }
    .catch { error ->
      val firestoreError = generateSequence(error) { it.cause }
        .filterIsInstance<FirebaseFirestoreException>()
        .firstOrNull()
      if (firestoreError == null && error is CancellationException) throw error
      val rootError = firestoreError ?: error
      Log.w(TAG, "Error observing phone history", rootError)
      emit(UiState.Error(rootError.localizedMessage ?: "Failed to load saved history."))
    }
    .stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
      initialValue = UiState.Loading,
    )

  init {
    viewModelScope.launch {
      val result = repository.ensureUserProfileAndWelcomeEvent(user, _currentSnapshot.value)
      result.onFailure { error ->
        _messages.tryEmit(error.localizedMessage ?: "Could not sync account profile.")
      }
    }
  }

  fun selectFilter(filter: HistoryFilter) {
    _selectedFilter.value = filter
  }

  fun refreshDeviceStatus() {
    _currentSnapshot.value = snapshotProvider.capture()
    _messages.tryEmit("Phone status refreshed")
  }

  fun savePhoneSnapshot() {
    if (_isSaving.value) return
    val freshSnapshot = snapshotProvider.capture()
    _currentSnapshot.value = freshSnapshot
    _isSaving.value = true
    viewModelScope.launch {
      try {
        val result = repository.saveCheckup(currentUserId, freshSnapshot)
        result
          .onSuccess { _messages.tryEmit("Phone snapshot saved to your account") }
          .onFailure { error ->
            _messages.tryEmit(error.localizedMessage ?: "Could not save snapshot.")
          }
      } finally {
        _isSaving.value = false
      }
    }
  }

  fun saveNote(title: String, summary: String, onSaved: () -> Unit) {
    if (_isSaving.value) return
    val freshSnapshot = snapshotProvider.capture()
    _currentSnapshot.value = freshSnapshot
    _isSaving.value = true
    viewModelScope.launch {
      try {
        val result = repository.saveNote(currentUserId, title, summary, freshSnapshot)
        result
          .onSuccess {
            _messages.tryEmit("History note saved")
            onSaved()
          }
          .onFailure { error ->
            _messages.tryEmit(error.localizedMessage ?: "Could not save note.")
          }
      } finally {
        _isSaving.value = false
      }
    }
  }

  fun updateNote(entryId: String, title: String, summary: String, onSaved: () -> Unit) {
    if (_isSaving.value) return
    _isSaving.value = true
    viewModelScope.launch {
      try {
        val result = repository.updateNote(currentUserId, entryId, title, summary)
        result
          .onSuccess {
            _messages.tryEmit("Note updated")
            onSaved()
          }
          .onFailure { error ->
            _messages.tryEmit(error.localizedMessage ?: "Could not update note.")
          }
      } finally {
        _isSaving.value = false
      }
    }
  }

  fun deleteEntry(entryId: String) {
    if (_isSaving.value) return
    _isSaving.value = true
    viewModelScope.launch {
      try {
        val result = repository.deleteEntry(currentUserId, entryId)
        result
          .onSuccess { _messages.tryEmit("History item deleted") }
          .onFailure { error ->
            _messages.tryEmit(error.localizedMessage ?: "Could not delete item.")
          }
      } finally {
        _isSaving.value = false
      }
    }
  }

  private companion object {
    const val TAG = "HistoryVM"
    const val STOP_TIMEOUT_MILLIS = 5000L
  }
}

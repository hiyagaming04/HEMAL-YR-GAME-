package com.example.data

import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Locale

class PhoneHistoryRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
) {

  private fun requireMatchingUser(expectedUserId: String): String {
    val uid = auth.currentUser?.uid
      ?: throw IllegalStateException("Please sign in with Google before accessing your history.")
    check(uid == expectedUserId) { "Signed-in account changed. Please try again." }
    return uid
  }

  fun observeHistory(userId: String): Flow<List<PhoneHistoryEntry>> {
    val path = "users/$userId/history"
    return db.collection("users")
      .document(userId)
      .collection("history")
      .orderBy("createdAt", Query.Direction.DESCENDING)
      .snapshots()
      .map { snapshot ->
        snapshot.toObjects(
          PhoneHistoryEntry::class.java,
          DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
        )
      }
      .catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
          .filterIsInstance<FirebaseFirestoreException>()
          .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == userId) {
          handleFirestoreError(exceptionToLog, OperationType.LIST, path)
        }
        throw error
      }
  }

  suspend fun ensureUserProfileAndWelcomeEvent(
    user: FirebaseUser,
    snapshot: DeviceSnapshot,
  ): Result<Unit> {
    val profilePath = "users/${user.uid}"
    return try {
      val uid = requireMatchingUser(user.uid)
      val profileRef = db.collection("users").document(uid)
      val existingDoc = profileRef.get().await()

      val cleanDisplayName = user.displayName
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: user.email?.substringBefore("@")?.takeIf { it.isNotEmpty() }
        ?: "Phone Owner"
      val safeDisplayName = cleanDisplayName.take(MAX_DISPLAY_NAME_LEN)
      val safeEmail = user.email?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_EMAIL_LEN)

      if (!existingDoc.exists()) {
        val profilePayload = buildMap<String, Any> {
          put("userId", uid)
          put("displayName", safeDisplayName)
          if (safeEmail != null) put("email", safeEmail)
          put("createdAt", FieldValue.serverTimestamp())
          put("updatedAt", FieldValue.serverTimestamp())
        }
        profileRef.set(profilePayload).await()

        val welcomeRef = profileRef.collection("history").document()
        val welcomePayload = buildMap<String, Any> {
          put("userId", uid)
          put("entryType", HistoryEntryType.EVENT.name)
          put("title", "Cloud history backup enabled")
          put("summary", "Signed in to save phone checkups and maintenance notes for ${snapshot.deviceModel}.")
          put("deviceModel", snapshot.deviceModel.take(MAX_MODEL_LEN))
          put("androidVersion", snapshot.androidVersion.take(MAX_OS_LEN))
          put("createdAt", FieldValue.serverTimestamp())
          put("updatedAt", FieldValue.serverTimestamp())
        }
        welcomeRef.set(welcomePayload).await()
      } else {
        val updatePayload = buildMap<String, Any> {
          put("displayName", safeDisplayName)
          if (safeEmail != null) put("email", safeEmail)
          put("updatedAt", FieldValue.serverTimestamp())
        }
        profileRef.update(updatePayload).await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, profilePath)
      Result.failure(e)
    }
  }

  suspend fun saveCheckup(
    userId: String,
    snapshot: DeviceSnapshot,
    customTitle: String = "Phone checkup",
  ): Result<Unit> {
    var docPath = "users/$userId/history"
    return try {
      val uid = requireMatchingUser(userId)
      val docRef = db.collection("users").document(uid).collection("history").document()
      docPath = docRef.path

      val freeStorageGb = snapshot.freeStorageMb / 1024.0
      val freeRamGb = snapshot.freeRamMb / 1024.0
      val summaryParts = mutableListOf<String>()
      if (snapshot.batteryPercent != null) {
        val chargeLabel = if (snapshot.charging == true) " (charging)" else ""
        summaryParts.add("Battery ${snapshot.batteryPercent}%$chargeLabel")
      }
      summaryParts.add(String.format(Locale.US, "%.1f GB storage free", freeStorageGb))
      summaryParts.add(String.format(Locale.US, "%.1f GB RAM available", freeRamGb))

      val rawMap = mapOf(
        "userId" to uid,
        "entryType" to HistoryEntryType.CHECKUP.name,
        "title" to customTitle.trim().ifEmpty { "Phone checkup" }.take(MAX_TITLE_LEN),
        "summary" to summaryParts.joinToString(" • ").take(MAX_SUMMARY_LEN),
        "deviceModel" to snapshot.deviceModel.take(MAX_MODEL_LEN),
        "androidVersion" to snapshot.androidVersion.take(MAX_OS_LEN),
        "batteryPercent" to snapshot.batteryPercent?.coerceIn(0, 100),
        "charging" to snapshot.charging,
        "freeStorageMb" to snapshot.freeStorageMb.coerceIn(0L, MAX_STORAGE_MB),
        "freeRamMb" to snapshot.freeRamMb.coerceIn(0L, MAX_RAM_MB),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      @Suppress("UNCHECKED_CAST")
      val payload = rawMap.filterValues { it != null } as Map<String, Any>
      docRef.set(payload).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun saveNote(
    userId: String,
    title: String,
    summary: String,
    snapshot: DeviceSnapshot,
  ): Result<Unit> {
    var docPath = "users/$userId/history"
    return try {
      val uid = requireMatchingUser(userId)
      val trimmedTitle = title.trim()
      val trimmedSummary = summary.trim()
      require(trimmedTitle.isNotEmpty()) { "Title cannot be empty." }
      require(trimmedTitle.length <= MAX_TITLE_LEN) { "Title must be $MAX_TITLE_LEN characters or fewer." }
      require(trimmedSummary.length <= MAX_SUMMARY_LEN) { "Details must be $MAX_SUMMARY_LEN characters or fewer." }

      val docRef = db.collection("users").document(uid).collection("history").document()
      docPath = docRef.path
      val payload = mapOf(
        "userId" to uid,
        "entryType" to HistoryEntryType.NOTE.name,
        "title" to trimmedTitle,
        "summary" to trimmedSummary,
        "deviceModel" to snapshot.deviceModel.take(MAX_MODEL_LEN),
        "androidVersion" to snapshot.androidVersion.take(MAX_OS_LEN),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      docRef.set(payload).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun updateNote(
    userId: String,
    entryId: String,
    title: String,
    summary: String,
  ): Result<Unit> {
    val docPath = "users/$userId/history/$entryId"
    return try {
      val uid = requireMatchingUser(userId)
      require(entryId.isNotBlank()) { "Entry ID is required." }
      val trimmedTitle = title.trim()
      val trimmedSummary = summary.trim()
      require(trimmedTitle.isNotEmpty()) { "Title cannot be empty." }
      require(trimmedTitle.length <= MAX_TITLE_LEN) { "Title must be $MAX_TITLE_LEN characters or fewer." }
      require(trimmedSummary.length <= MAX_SUMMARY_LEN) { "Details must be $MAX_SUMMARY_LEN characters or fewer." }

      db.collection("users")
        .document(uid)
        .collection("history")
        .document(entryId)
        .update(
          mapOf(
            "title" to trimmedTitle,
            "summary" to trimmedSummary,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun deleteEntry(userId: String, entryId: String): Result<Unit> {
    val docPath = "users/$userId/history/$entryId"
    return try {
      val uid = requireMatchingUser(userId)
      require(entryId.isNotBlank()) { "Entry ID is required." }
      db.collection("users")
        .document(uid)
        .collection("history")
        .document(entryId)
        .delete()
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, docPath)
      Result.failure(e)
    }
  }

  companion object {
    const val MAX_DISPLAY_NAME_LEN = 80
    const val MAX_EMAIL_LEN = 160
    const val MAX_TITLE_LEN = 80
    const val MAX_SUMMARY_LEN = 500
    const val MAX_MODEL_LEN = 80
    const val MAX_OS_LEN = 40
    const val MAX_STORAGE_MB = 100_000_000L
    const val MAX_RAM_MB = 10_000_000L
  }
}

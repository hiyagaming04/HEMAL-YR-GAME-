package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.BatteryStd
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EventNote
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.auth.signOutUser
import com.example.data.DeviceSnapshot
import com.example.data.DeviceSnapshotProvider
import com.example.data.HistoryEntryType
import com.example.data.HistoryFilter
import com.example.data.PhoneHistoryEntry
import com.example.data.PhoneHistoryRepository
import com.example.data.UiState
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import java.text.DateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryDashboardScreen(
  user: FirebaseUser,
  isDarkTheme: Boolean,
  onToggleDarkTheme: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }

  val currentUserId = user.uid
  val viewModel: HistoryViewModel = viewModel(
    key = currentUserId,
    factory = viewModelFactory {
      initializer {
        val app = checkNotNull(this[APPLICATION_KEY]) {
          "APPLICATION_KEY missing from CreationExtras"
        }
        val databaseId = app.getString(R.string.firestore_database_id)
        val db = FirebaseFirestore.getInstance(databaseId)
        HistoryViewModel(
          repository = PhoneHistoryRepository(db),
          snapshotProvider = DeviceSnapshotProvider(app),
          currentUserId = currentUserId,
          user = user,
        )
      }
    },
  )

  val snapshot by viewModel.currentSnapshot.collectAsStateWithLifecycle()
  val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
  val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
  val historyState by viewModel.historyState.collectAsStateWithLifecycle()

  val snackbarHostState = remember { SnackbarHostState() }
  LaunchedEffect(viewModel) {
    viewModel.messages.collect { message ->
      snackbarHostState.showSnackbar(message)
    }
  }

  var showNoteDialog by remember { mutableStateOf(false) }
  var editingEntry by remember { mutableStateOf<PhoneHistoryEntry?>(null) }
  var pendingDeleteEntry by remember { mutableStateOf<PhoneHistoryEntry?>(null) }

  val accountLabel = remember(user.displayName, user.email) {
    user.displayName?.takeIf { it.isNotBlank() }
      ?: user.email?.substringBefore("@")?.takeIf { it.isNotBlank() }
      ?: "Account"
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    contentWindowInsets = WindowInsets.safeDrawing,
    containerColor = MaterialTheme.colorScheme.background,
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text(
              text = stringResource(R.string.app_name),
              style = MaterialTheme.typography.titleLarge,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = accountLabel,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        },
        actions = {
          IconButton(
            onClick = { onToggleDarkTheme(!isDarkTheme) },
            modifier = Modifier.testTag("toggle_theme_button"),
          ) {
            Icon(
              imageVector = if (isDarkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
              contentDescription = stringResource(R.string.toggle_theme_cd),
            )
          }
          IconButton(
            onClick = {
              signOutUser(credentialManager = credentialManager, scope = scope)
            },
            modifier = Modifier.testTag("sign_out_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.Logout,
              contentDescription = stringResource(R.string.sign_out_cd),
            )
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.background,
        ),
      )
    },
    floatingActionButton = {
      ExtendedFloatingActionButton(
        onClick = {
          editingEntry = null
          showNoteDialog = true
        },
        icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
        text = { Text(stringResource(R.string.add_note_button)) },
        modifier = Modifier.testTag("add_note_fab"),
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .widthIn(max = 680.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        item(key = "device_card") {
          LiveDeviceStatusCard(
            snapshot = snapshot,
            isSaving = isSaving,
            onRefresh = { viewModel.refreshDeviceStatus() },
            onSaveSnapshot = { viewModel.savePhoneSnapshot() },
          )
        }

        item(key = "filters") {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = stringResource(R.string.saved_history_heading),
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onBackground,
              modifier = Modifier.padding(top = 8.dp, start = 4.dp),
            )
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              HistoryFilter.entries.forEach { filter ->
                FilterChip(
                  selected = selectedFilter == filter,
                  onClick = { viewModel.selectFilter(filter) },
                  label = { Text(filter.label) },
                  modifier = Modifier
                    .height(48.dp)
                    .testTag("filter_chip_${filter.name.lowercase(Locale.US)}"),
                )
              }
            }
          }
        }

        when (val state = historyState) {
          is UiState.Loading -> {
            item(key = "loading") {
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(vertical = 48.dp),
                contentAlignment = Alignment.Center,
              ) {
                CircularProgressIndicator(modifier = Modifier.testTag("history_loading_indicator"))
              }
            }
          }

          is UiState.Error -> {
            item(key = "error") {
              Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("history_error_card"),
              ) {
                Text(
                  text = state.message,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onErrorContainer,
                  modifier = Modifier.padding(20.dp),
                )
              }
            }
          }

          is UiState.Success -> {
            val filtered = when (selectedFilter) {
              HistoryFilter.ALL -> state.data
              HistoryFilter.CHECKUP -> state.data.filter { it.parsedType == HistoryEntryType.CHECKUP }
              HistoryFilter.NOTE -> state.data.filter { it.parsedType == HistoryEntryType.NOTE }
              HistoryFilter.EVENT -> state.data.filter { it.parsedType == HistoryEntryType.EVENT }
            }

            if (filtered.isEmpty()) {
              item(key = "empty") {
                EmptyHistoryCard(
                  isFiltered = selectedFilter != HistoryFilter.ALL && state.data.isNotEmpty(),
                )
              }
            } else {
              items(
                items = filtered,
                key = { it.id.ifBlank { "${it.entryType}_${it.title}_${it.createdAt?.seconds ?: 0L}" } },
              ) { entry ->
                HistoryEntryCard(
                  entry = entry,
                  onEdit = if (entry.parsedType == HistoryEntryType.NOTE) {
                    {
                      editingEntry = entry
                      showNoteDialog = true
                    }
                  } else {
                    null
                  },
                  onDelete = { pendingDeleteEntry = entry },
                )
              }
            }
          }
        }
      }
    }
  }

  if (showNoteDialog) {
    NoteEditorDialog(
      initialEntry = editingEntry,
      isSaving = isSaving,
      onDismiss = {
        showNoteDialog = false
        editingEntry = null
      },
      onSave = { title, summary ->
        val current = editingEntry
        if (current == null) {
          viewModel.saveNote(title, summary) {
            showNoteDialog = false
          }
        } else {
          viewModel.updateNote(current.id, title, summary) {
            showNoteDialog = false
            editingEntry = null
          }
        }
      },
    )
  }

  pendingDeleteEntry?.let { entry ->
    AlertDialog(
      onDismissRequest = { pendingDeleteEntry = null },
      title = { Text(stringResource(R.string.delete_dialog_title)) },
      text = {
        Text(stringResource(R.string.delete_dialog_body, entry.title))
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.deleteEntry(entry.id)
            pendingDeleteEntry = null
          },
          modifier = Modifier.testTag("confirm_delete_button"),
        ) {
          Text(stringResource(R.string.delete_action))
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingDeleteEntry = null }) {
          Text(stringResource(R.string.cancel_action))
        }
      },
    )
  }
}

@Composable
private fun LiveDeviceStatusCard(
  snapshot: DeviceSnapshot,
  isSaving: Boolean,
  onRefresh: () -> Unit,
  onSaveSnapshot: () -> Unit,
) {
  ElevatedCard(
    shape = RoundedCornerShape(24.dp),
    colors = CardDefaults.elevatedCardColors(
      containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("device_status_card"),
  ) {
    Column(modifier = Modifier.padding(20.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          modifier = Modifier.weight(1f),
        ) {
          Box(
            modifier = Modifier
              .size(44.dp)
              .clip(CircleShape)
              .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Outlined.Smartphone,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
          }
          Column {
            Text(
              text = snapshot.deviceModel,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = stringResource(R.string.android_version_format, snapshot.androidVersion),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        IconButton(
          onClick = onRefresh,
          modifier = Modifier.testTag("refresh_device_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Refresh,
            contentDescription = stringResource(R.string.refresh_status_cd),
          )
        }
      }

      Spacer(modifier = Modifier.height(16.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        MetricChip(
          icon = if (snapshot.charging == true) Icons.Outlined.BatteryChargingFull else Icons.Outlined.BatteryStd,
          label = stringResource(R.string.metric_battery),
          value = snapshot.batteryPercent?.let { "$it%" } ?: "—",
          modifier = Modifier.weight(1f),
        )
        MetricChip(
          icon = Icons.Outlined.SdStorage,
          label = stringResource(R.string.metric_storage),
          value = formatGb(snapshot.freeStorageMb),
          modifier = Modifier.weight(1f),
        )
        MetricChip(
          icon = Icons.Outlined.Memory,
          label = stringResource(R.string.metric_ram),
          value = formatGb(snapshot.freeRamMb),
          modifier = Modifier.weight(1f),
        )
      }

      Spacer(modifier = Modifier.height(16.dp))

      Button(
        onClick = onSaveSnapshot,
        enabled = !isSaving,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
          .fillMaxWidth()
          .height(52.dp)
          .testTag("save_snapshot_button"),
      ) {
        Icon(
          imageVector = Icons.Outlined.Save,
          contentDescription = null,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = if (isSaving) {
            stringResource(R.string.saving_label)
          } else {
            stringResource(R.string.save_snapshot_button)
          },
        )
      }
    }
  }
}

@Composable
private fun MetricChip(
  icon: ImageVector,
  label: String,
  value: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHighest,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier.size(18.dp),
        tint = MaterialTheme.colorScheme.primary,
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = value,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
      )
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun HistoryEntryCard(
  entry: PhoneHistoryEntry,
  onEdit: (() -> Unit)?,
  onDelete: () -> Unit,
) {
  val icon = when (entry.parsedType) {
    HistoryEntryType.CHECKUP -> Icons.Rounded.CheckCircle
    HistoryEntryType.NOTE -> Icons.AutoMirrored.Outlined.StickyNote2
    HistoryEntryType.EVENT -> Icons.Outlined.EventNote
  }

  val formattedDate = remember(entry.createdAt, entry.updatedAt) {
    val ts = entry.createdAt ?: entry.updatedAt ?: Timestamp.now()
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(ts.toDate())
  }

  OutlinedCard(
    shape = RoundedCornerShape(20.dp),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("history_entry_card"),
  ) {
    Column(modifier = Modifier.padding(16.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          modifier = Modifier.weight(1f),
        ) {
          Box(
            modifier = Modifier
              .size(40.dp)
              .clip(CircleShape)
              .background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = icon,
              contentDescription = entry.parsedType.label,
              modifier = Modifier.size(20.dp),
              tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
          }
          Column {
            Text(
              text = entry.title,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.SemiBold,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "${entry.parsedType.label} • $formattedDate",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        Row {
          if (onEdit != null) {
            IconButton(
              onClick = onEdit,
              modifier = Modifier.testTag("edit_entry_button"),
            ) {
              Icon(
                imageVector = Icons.Outlined.Edit,
                contentDescription = stringResource(R.string.edit_note_cd),
              )
            }
          }
          IconButton(
            onClick = onDelete,
            modifier = Modifier.testTag("delete_entry_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.DeleteOutline,
              contentDescription = stringResource(R.string.delete_entry_cd),
              tint = MaterialTheme.colorScheme.error,
            )
          }
        }
      }

      if (entry.summary.isNotBlank()) {
        Spacer(modifier = Modifier.height(10.dp))
        Text(
          text = entry.summary,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }

      if (entry.deviceModel.isNotBlank() || entry.androidVersion.isNotBlank()) {
        Spacer(modifier = Modifier.height(10.dp))
        val deviceText = listOf(entry.deviceModel, entry.androidVersion.takeIf { it.isNotBlank() }?.let { "Android $it" })
          .filterNotNull()
          .filter { it.isNotBlank() }
          .joinToString(" • ")
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
          Text(
            text = deviceText,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun EmptyHistoryCard(isFiltered: Boolean) {
  OutlinedCard(
    shape = RoundedCornerShape(20.dp),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("empty_history_card"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 24.dp, vertical = 32.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Icon(
        imageVector = Icons.Outlined.History,
        contentDescription = null,
        modifier = Modifier.size(40.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Spacer(modifier = Modifier.height(12.dp))
      Text(
        text = if (isFiltered) {
          stringResource(R.string.empty_filtered_title)
        } else {
          stringResource(R.string.empty_history_title)
        },
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Medium,
      )
      Spacer(modifier = Modifier.height(6.dp))
      Text(
        text = if (isFiltered) {
          stringResource(R.string.empty_filtered_body)
        } else {
          stringResource(R.string.empty_history_body)
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun NoteEditorDialog(
  initialEntry: PhoneHistoryEntry?,
  isSaving: Boolean,
  onDismiss: () -> Unit,
  onSave: (title: String, summary: String) -> Unit,
) {
  var title by remember(initialEntry) { mutableStateOf(initialEntry?.title.orEmpty()) }
  var summary by remember(initialEntry) { mutableStateOf(initialEntry?.summary.orEmpty()) }
  var validationError by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        if (initialEntry == null) {
          stringResource(R.string.dialog_new_note_title)
        } else {
          stringResource(R.string.dialog_edit_note_title)
        }
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
          value = title,
          onValueChange = {
            if (it.length <= PhoneHistoryRepository.MAX_TITLE_LEN) {
              title = it
              validationError = null
            }
          },
          label = { Text(stringResource(R.string.note_title_label)) },
          placeholder = { Text(stringResource(R.string.note_title_placeholder)) },
          singleLine = true,
          supportingText = { Text("${title.length}/${PhoneHistoryRepository.MAX_TITLE_LEN}") },
          isError = validationError != null,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("note_title_input"),
        )
        OutlinedTextField(
          value = summary,
          onValueChange = {
            if (it.length <= PhoneHistoryRepository.MAX_SUMMARY_LEN) {
              summary = it
            }
          },
          label = { Text(stringResource(R.string.note_details_label)) },
          placeholder = { Text(stringResource(R.string.note_details_placeholder)) },
          minLines = 3,
          maxLines = 5,
          supportingText = { Text("${summary.length}/${PhoneHistoryRepository.MAX_SUMMARY_LEN}") },
          modifier = Modifier
            .fillMaxWidth()
            .testTag("note_summary_input"),
        )
        if (validationError != null) {
          Text(
            text = validationError.orEmpty(),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (title.trim().isEmpty()) {
            validationError = "Please enter a title."
          } else {
            onSave(title, summary)
          }
        },
        enabled = !isSaving,
        modifier = Modifier.testTag("save_note_button"),
      ) {
        Text(
          if (isSaving) {
            stringResource(R.string.saving_label)
          } else {
            stringResource(R.string.save_action)
          }
        )
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.cancel_action))
      }
    },
  )
}

private fun formatGb(mb: Long): String {
  if (mb <= 0L) return "—"
  return String.format(Locale.US, "%.1f GB", mb / 1024.0)
}

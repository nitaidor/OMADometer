package com.omadometer.app.ui.activity

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.omadometer.app.data.local.ActivityEntity
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.repository.ActivityRepository
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.DateFormatPreference
import com.omadometer.app.domain.model.TimeFormatPreference
import com.omadometer.app.ui.components.BurnAccent
import com.omadometer.app.ui.components.OmadDatePickerDialog
import com.omadometer.app.ui.components.OmadTimePickerDialog
import com.omadometer.app.util.DateTimeFormatters
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ActivityEditorUiState(
    val isLoading: Boolean = true,
    val isExisting: Boolean = false,
    val activityId: String = UUID.randomUUID().toString(),
    val title: String = "",
    val caloriesBurnedText: String = "",
    val notes: String = "",
    val date: LocalDate = LocalDate.now(),
    val minutesOfDay: Int = LocalTime.now().let { it.hour * 60 + it.minute },
    val dateFormat: DateFormatPreference = DateFormatPreference.MATCH_SYSTEM,
    val timeFormat: TimeFormatPreference = TimeFormatPreference.MATCH_SYSTEM,
    val isSaving: Boolean = false,
    val isDeleting: Boolean = false,
    val bannerMessage: String? = null,
    val completedAndExit: Boolean = false
)

class ActivityEditorViewModel(
    private val targetDateIso: String,
    private val existingActivityId: String?,
    private val activityRepository: ActivityRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ActivityEditorUiState(
            isExisting = !existingActivityId.isNullOrBlank(),
            activityId = existingActivityId ?: UUID.randomUUID().toString(),
            date = runCatching { LocalDate.parse(targetDateIso) }.getOrDefault(LocalDate.now())
        )
    )
    val uiState: StateFlow<ActivityEditorUiState> = _uiState.asStateFlow()

    private var existingTimestampEpochMs: Long? = null

    init {
        viewModelScope.launch {
            settingsRepository.settingsFlow.collect { settings ->
                _uiState.update {
                    it.copy(
                        dateFormat = settings.dateFormat,
                        timeFormat = settings.timeFormat
                    )
                }
            }
        }
        loadInitial()
    }

    private fun loadInitial() {
        viewModelScope.launch {
            if (existingActivityId.isNullOrBlank()) {
                _uiState.update { it.copy(isLoading = false) }
                return@launch
            }
            val existing = activityRepository.getActivity(existingActivityId)
            if (existing == null) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        bannerMessage = "Activity could not be found."
                    )
                }
                return@launch
            }
            existingTimestampEpochMs = existing.timestampEpochMs
            _uiState.update {
                it.copy(
                    isLoading = false,
                    isExisting = true,
                    activityId = existing.id,
                    title = existing.title,
                    caloriesBurnedText = PortionRatioEngine.formatPreciseNumber(existing.caloriesBurned, 1),
                    notes = existing.notes.orEmpty(),
                    date = runCatching { LocalDate.parse(existing.dateIso) }.getOrDefault(LocalDate.now()),
                    minutesOfDay = existing.minutesOfDay
                )
            }
        }
    }

    fun onTitleChanged(value: String) {
        val sanitized = value.replace("\n", "").replace("\r", "")
        _uiState.update { it.copy(title = sanitized) }
    }

    fun onCaloriesChanged(value: String) {
        _uiState.update { it.copy(caloriesBurnedText = value) }
    }

    fun onNotesChanged(value: String) {
        _uiState.update { it.copy(notes = value) }
    }

    fun onDateChanged(date: LocalDate) {
        val today = LocalDate.now()
        val clampedDate = if (date.isAfter(today)) today else date
        _uiState.update { state ->
            state.copy(
                date = clampedDate,
                minutesOfDay = UnitConverter.clampLogMinutes(clampedDate, state.minutesOfDay, today)
            )
        }
    }

    fun onMinutesOfDayChanged(minutes: Int) {
        val normalized = ((minutes % 1440) + 1440) % 1440
        _uiState.update { state ->
            state.copy(minutesOfDay = UnitConverter.clampLogMinutes(state.date, normalized))
        }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }

    fun saveActivity() {
        val state = _uiState.value
        if (state.isSaving || state.isDeleting) return

        val parsedBurned = state.caloriesBurnedText.replace(',', '.').trim().toDoubleOrNull()
        if (parsedBurned == null || !parsedBurned.isFinite() || parsedBurned <= 0.0) {
            _uiState.update {
                it.copy(bannerMessage = "Enter calories burned greater than 0.")
            }
            return
        }

        if (UnitConverter.isFutureLogDateTime(state.date, state.minutesOfDay)) {
            _uiState.update {
                it.copy(bannerMessage = "Cannot log an activity in the future.")
            }
            return
        }

        _uiState.update { it.copy(isSaving = true, bannerMessage = null) }
        viewModelScope.launch {
            try {
                val settings = settingsRepository.getCurrentSettings()
                val entity = ActivityEntity(
                    id = state.activityId,
                    dateIso = state.date.toString(),
                    timestampEpochMs = existingTimestampEpochMs ?: System.currentTimeMillis(),
                    minutesOfDay = state.minutesOfDay,
                    title = state.title.trim().ifEmpty { "Activity" },
                    caloriesBurned = parsedBurned,
                    notes = state.notes.trim().ifEmpty { null }
                )
                activityRepository.saveActivity(
                    activity = entity,
                    fallbackSchedule = settings.omadSchedule,
                    fallbackTargets = settings.targets
                )
                _uiState.update { it.copy(isSaving = false, completedAndExit = true) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        bannerMessage = e.localizedMessage ?: "Failed to save activity."
                    )
                }
            }
        }
    }

    fun deleteActivity() {
        val state = _uiState.value
        if (!state.isExisting || state.isDeleting || state.isSaving) return
        _uiState.update { it.copy(isDeleting = true) }
        viewModelScope.launch {
            try {
                activityRepository.deleteActivity(state.activityId)
                _uiState.update { it.copy(isDeleting = false, completedAndExit = true) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isDeleting = false,
                        bannerMessage = e.localizedMessage ?: "Failed to delete activity."
                    )
                }
            }
        }
    }

    class Factory(
        private val targetDateIso: String,
        private val activityId: String?,
        private val activityRepository: ActivityRepository,
        private val settingsRepository: SettingsRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ActivityEditorViewModel(
                targetDateIso = targetDateIso,
                existingActivityId = activityId,
                activityRepository = activityRepository,
                settingsRepository = settingsRepository
            ) as T
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityEditorScreen(
    viewModel: ActivityEditorViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val isSystem24Hour = DateFormat.is24HourFormat(context)
    val snackbarHostState = remember { SnackbarHostState() }

    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(state.completedAndExit) {
        if (state.completedAndExit) {
            onBack()
        }
    }

    LaunchedEffect(state.bannerMessage) {
        val msg = state.bannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissBanner()
        }
    }

    if (showDatePicker) {
        OmadDatePickerDialog(
            initialDate = state.date,
            maxDate = LocalDate.now(),
            onDismiss = { showDatePicker = false },
            onConfirm = { picked ->
                showDatePicker = false
                viewModel.onDateChanged(picked)
            }
        )
    }

    if (showTimePicker) {
        val today = LocalDate.now()
        OmadTimePickerDialog(
            initialMinutesOfDay = state.minutesOfDay,
            is24Hour = DateTimeFormatters.is24Hour(state.timeFormat, isSystem24Hour),
            title = "Activity Time",
            maxMinutesOfDay = if (state.date == today) UnitConverter.currentMinutesOfDay() else null,
            onDismiss = { showTimePicker = false },
            onConfirm = { pickedMinutes ->
                showTimePicker = false
                viewModel.onMinutesOfDayChanged(pickedMinutes)
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Activity?") },
            text = { Text("This will remove the activity and recalculate that day's burned & net calories.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.deleteActivity()
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(if (state.isExisting) "Edit Activity" else "Log Activity") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    if (state.isExisting && !state.isLoading) {
                        IconButton(
                            onClick = { showDeleteConfirm = true },
                            enabled = !state.isSaving && !state.isDeleting
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete Activity")
                        }
                    }
                    if (!state.isLoading) {
                        TextButton(
                            onClick = viewModel::saveActivity,
                            enabled = !state.isSaving && !state.isDeleting
                        ) {
                            if (state.isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text("Save", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (!state.isLoading) {
                Surface(tonalElevation = 3.dp) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .imePadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Button(
                            onClick = viewModel::saveActivity,
                            enabled = !state.isSaving && !state.isDeleting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(
                                if (state.isExisting) "Save Changes" else "Save Activity",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        val dateLabel = DateTimeFormatters.formatDate(state.date, state.dateFormat)
        val timeLabel = DateTimeFormatters.formatTime(
            minutesOfDay = state.minutesOfDay,
            preference = state.timeFormat,
            isSystem24Hour = isSystem24Hour
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isCompactHeight = maxHeight < 310.dp
            val scrollState = rememberScrollState()
            var isNotesFocused by remember { mutableStateOf(false) }

            LaunchedEffect(isCompactHeight, isNotesFocused) {
                if (isCompactHeight && isNotesFocused) {
                    scrollState.animateScrollTo(scrollState.maxValue)
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (isCompactHeight) Modifier.verticalScroll(scrollState) else Modifier)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = state.title,
                    onValueChange = viewModel::onTitleChanged,
                    label = { Text("Activity Name") },
                    placeholder = { Text("e.g. Running, Gym, Walking") },
                    minLines = 1,
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AssistChip(
                        onClick = { showDatePicker = true },
                        label = { Text(dateLabel) },
                        leadingIcon = {
                            Icon(
                                Icons.Default.CalendarToday,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                    AssistChip(
                        onClick = { showTimePicker = true },
                        label = { Text(timeLabel) },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Schedule,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }

                OutlinedTextField(
                    value = state.caloriesBurnedText,
                    onValueChange = viewModel::onCaloriesChanged,
                    label = { Text("Calories Burned (kcal)") },
                    placeholder = { Text("e.g. 350") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.LocalFireDepartment,
                            contentDescription = null,
                            tint = BurnAccent
                        )
                    },
                    suffix = { Text("kcal") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )

                OutlinedTextField(
                    value = state.notes,
                    onValueChange = viewModel::onNotesChanged,
                    label = { Text("Notes (optional)") },
                    placeholder = { Text("e.g. 45 min incline walk") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (isCompactHeight) {
                                Modifier.height(150.dp)
                            } else {
                                Modifier.weight(1f)
                            }
                        )
                        .onFocusChanged { isNotesFocused = it.isFocused },
                    shape = RoundedCornerShape(14.dp)
                )
            }
        }
    }
}
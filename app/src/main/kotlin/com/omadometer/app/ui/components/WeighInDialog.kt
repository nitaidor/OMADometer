package com.omadometer.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.omadometer.app.data.local.WeighInEntity
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.BiologicalSex
import com.omadometer.app.domain.model.DateFormatPreference
import com.omadometer.app.domain.model.TimeFormatPreference
import com.omadometer.app.domain.model.UserProfileConfig
import com.omadometer.app.util.DateTimeFormatters
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun WeighInDialog(
    existingProfile: UserProfileConfig,
    isImperial: Boolean,
    timeFormat: TimeFormatPreference,
    dateFormat: DateFormatPreference,
    isSystem24Hour: Boolean,
    onDismiss: () -> Unit,
    onSave: (weightKg: Double, date: LocalDate, minutesOfDay: Int, updatedProfile: UserProfileConfig) -> Unit,
    initialWeighIn: WeighInEntity? = null,
    initialDate: LocalDate = LocalDate.now(),
    initialMinutesOfDay: Int = LocalTime.now().let { it.hour * 60 + it.minute },
    onDelete: ((weighInId: String) -> Unit)? = null
) {
    val needsProfileSetup = existingProfile.heightCm == null ||
        existingProfile.birthDateIso == null ||
        existingProfile.sex == null

    var weightText by remember(initialWeighIn?.id, isImperial) {
        mutableStateOf(
            initialWeighIn?.let {
                UnitConverter.formatWeightValue(it.weightKg, isImperial, maxDecimals = 1)
            }.orEmpty()
        )
    }

    var selectedDate by remember(initialWeighIn?.id, initialDate) {
        mutableStateOf(
            initialWeighIn?.let { runCatching { LocalDate.parse(it.dateIso) }.getOrNull() }
                ?: initialDate
        )
    }
    var selectedMinutes by remember(initialWeighIn?.id, initialMinutesOfDay) {
        mutableStateOf(initialWeighIn?.minutesOfDay ?: initialMinutesOfDay)
    }

    var showProfileFields by remember { mutableStateOf(needsProfileSetup) }

    var heightCmText by remember(existingProfile.heightCm, isImperial) {
        mutableStateOf(
            if (!isImperial) {
                existingProfile.heightCm?.let { UnitConverter.formatDecimal(it, 1) }.orEmpty()
            } else {
                ""
            }
        )
    }
    var heightFeetText by remember(existingProfile.heightCm, isImperial) {
        mutableStateOf(
            if (isImperial && existingProfile.heightCm != null) {
                UnitConverter.cmToFeetAndInches(existingProfile.heightCm).first.toString()
            } else {
                ""
            }
        )
    }
    var heightInchesText by remember(existingProfile.heightCm, isImperial) {
        mutableStateOf(
            if (isImperial && existingProfile.heightCm != null) {
                UnitConverter.cmToFeetAndInches(existingProfile.heightCm).second.toString()
            } else {
                ""
            }
        )
    }
    var birthDateIso by remember(existingProfile.birthDateIso) {
        mutableStateOf(existingProfile.birthDateIso)
    }
    var selectedSex by remember(existingProfile.sex) {
        mutableStateOf(existingProfile.sex)
    }

    var showWeighInDatePicker by remember { mutableStateOf(false) }
    var showWeighInTimePicker by remember { mutableStateOf(false) }
    var showBirthDatePicker by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    if (showWeighInDatePicker) {
        OmadDatePickerDialog(
            initialDate = selectedDate,
            maxDate = LocalDate.now(),
            onDismiss = { showWeighInDatePicker = false },
            onConfirm = { picked ->
                selectedDate = picked
                selectedMinutes = UnitConverter.clampLogMinutes(picked, selectedMinutes)
                validationError = null
                showWeighInDatePicker = false
            }
        )
    }

    if (showWeighInTimePicker) {
        val today = LocalDate.now()
        OmadTimePickerDialog(
            initialMinutesOfDay = selectedMinutes,
            is24Hour = DateTimeFormatters.is24Hour(timeFormat, isSystem24Hour),
            title = "Weigh-In Time",
            maxMinutesOfDay = if (selectedDate == today) UnitConverter.currentMinutesOfDay() else null,
            onDismiss = { showWeighInTimePicker = false },
            onConfirm = { pickedMin ->
                selectedMinutes = pickedMin
                validationError = null
                showWeighInTimePicker = false
            }
        )
    }

    if (showBirthDatePicker) {
        val defaultDob = birthDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: LocalDate.now().minusYears(30)
        OmadDatePickerDialog(
            initialDate = defaultDob,
            maxDate = LocalDate.now(),
            onDismiss = { showBirthDatePicker = false },
            onConfirm = { picked ->
                birthDateIso = picked.toString()
                showBirthDatePicker = false
            }
        )
    }

    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val maxDialogHeight = (screenHeightDp * 0.65f).dp.coerceIn(280.dp, 520.dp)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(if (initialWeighIn != null) "Edit Weigh-In" else "Log Weigh-In")
                if (initialWeighIn != null && onDelete != null) {
                    IconButton(
                        onClick = { onDelete(initialWeighIn.id) },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Delete weigh-in",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxDialogHeight)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = weightText,
                    onValueChange = {
                        weightText = it
                        validationError = null
                    },
                    label = { Text("Weight (${UnitConverter.weightUnitLabel(isImperial)})") },
                    placeholder = { Text(if (isImperial) "e.g. 165.0" else "e.g. 75.0") },
                    suffix = { Text(UnitConverter.weightUnitLabel(isImperial)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AssistChip(
                        onClick = { showWeighInDatePicker = true },
                        label = {
                            Text(DateTimeFormatters.formatDate(selectedDate, dateFormat))
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Default.CalendarToday,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                    AssistChip(
                        onClick = { showWeighInTimePicker = true },
                        label = {
                            Text(
                                DateTimeFormatters.formatTime(
                                    selectedMinutes,
                                    timeFormat,
                                    isSystem24Hour
                                )
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Schedule,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))

                if (!showProfileFields) {
                    val summaryParts = buildList {
                        existingProfile.heightCm?.let { add(UnitConverter.formatHeight(it, isImperial)) }
                        UnitConverter.computeAgeYears(existingProfile.birthDateIso)?.let { add("${it}y") }
                        existingProfile.sex?.let { add(it.displayName) }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showProfileFields = true }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Body Profile",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = summaryParts.joinToString(" \u00B7 "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Edit profile",
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                } else {
                    Text(
                        text = if (needsProfileSetup) {
                            "Profile Info (used for Automatic AI Targets)"
                        } else {
                            "Edit Profile Info"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )

                    if (!isImperial) {
                        OutlinedTextField(
                            value = heightCmText,
                            onValueChange = { heightCmText = it },
                            label = { Text("Height (cm)") },
                            placeholder = { Text("e.g. 175") },
                            suffix = { Text("cm") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = heightFeetText,
                                onValueChange = { heightFeetText = it.filter(Char::isDigit) },
                                label = { Text("Height (ft)") },
                                placeholder = { Text("5") },
                                suffix = { Text("ft") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            OutlinedTextField(
                                value = heightInchesText,
                                onValueChange = { heightInchesText = it.filter(Char::isDigit) },
                                label = { Text("Inches") },
                                placeholder = { Text("9") },
                                suffix = { Text("in") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                    }

                    val dobDisplay = birthDateIso?.let {
                        val age = UnitConverter.computeAgeYears(it)
                        val formatted = DateTimeFormatters.formatDate(it, dateFormat)
                        if (age != null) "$formatted (${age}y)" else formatted
                    } ?: "Select Date of Birth"

                    OutlinedButton(
                        onClick = { showBirthDatePicker = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            Icons.Default.CalendarToday,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Date of Birth: $dobDisplay")
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Biological Sex",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val sexOptions = listOf(BiologicalSex.MALE, BiologicalSex.FEMALE)
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            sexOptions.forEachIndexed { idx, sex ->
                                SegmentedButton(
                                    selected = selectedSex == sex,
                                    onClick = { selectedSex = sex },
                                    icon = {},
                                    shape = SegmentedButtonDefaults.itemShape(idx, sexOptions.size)
                                ) {
                                    Text(sex.displayName, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }

                validationError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val parsedDisplayWeight = weightText.replace(',', '.').trim().toDoubleOrNull()
                    if (parsedDisplayWeight == null || !parsedDisplayWeight.isFinite() || parsedDisplayWeight <= 0.0) {
                        validationError = "Please enter a valid weight greater than 0."
                        return@TextButton
                    }

                    if (UnitConverter.isFutureLogDateTime(selectedDate, selectedMinutes)) {
                        validationError = "Weigh-in date and time cannot be in the future."
                        return@TextButton
                    }

                    val weightKg = UnitConverter.displayWeightToKg(parsedDisplayWeight, isImperial)

                    val resolvedHeightCm = if (showProfileFields) {
                        if (!isImperial) {
                            val parsedCm = heightCmText.replace(',', '.').trim().toDoubleOrNull()
                            if (heightCmText.isNotBlank() && (parsedCm == null || parsedCm <= 0.0)) {
                                validationError = "Please enter a valid height in cm."
                                return@TextButton
                            }
                            parsedCm ?: existingProfile.heightCm
                        } else {
                            val ft = heightFeetText.trim().toIntOrNull()
                            val inc = heightInchesText.trim().toIntOrNull() ?: 0
                            if ((heightFeetText.isNotBlank() || heightInchesText.isNotBlank()) &&
                                (ft == null || ft < 0 || inc < 0 || inc > 11 || (ft == 0 && inc == 0))
                            ) {
                                validationError = "Please enter valid feet and inches (0–11 in)."
                                return@TextButton
                            }
                            if (ft != null) UnitConverter.feetAndInchesToCm(ft, inc) else existingProfile.heightCm
                        }
                    } else {
                        existingProfile.heightCm
                    }

                    if (birthDateIso != null) {
                        val dobAge = UnitConverter.computeAgeYears(birthDateIso)
                        if (dobAge == null) {
                            validationError = "Date of birth cannot be in the future."
                            return@TextButton
                        }
                    }

                    val updatedProfile = existingProfile.copy(
                        heightCm = resolvedHeightCm,
                        birthDateIso = birthDateIso,
                        sex = selectedSex
                    )
                    onSave(weightKg, selectedDate, selectedMinutes, updatedProfile)
                }
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
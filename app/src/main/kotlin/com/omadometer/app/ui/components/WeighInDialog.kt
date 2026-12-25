package com.omadometer.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.omadometer.app.R
import com.omadometer.app.data.local.WeighInEntity
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.ActivityLevel
import com.omadometer.app.domain.model.BiologicalSex
import com.omadometer.app.domain.model.DateFormatPreference
import com.omadometer.app.domain.model.TimeFormatPreference
import com.omadometer.app.domain.model.UserProfileConfig
import com.omadometer.app.util.DateTimeFormatters
import java.time.LocalDate
import java.time.LocalTime

@OptIn(ExperimentalLayoutApi::class)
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
    val context = LocalContext.current
    val needsProfileSetup = existingProfile.heightCm == null ||
        existingProfile.birthDateIso == null ||
        existingProfile.sex == null ||
        existingProfile.activityLevel == null

    var weightText by remember(initialWeighIn?.id, isImperial) {
        mutableStateOf(
            initialWeighIn?.let {
                UnitConverter.formatWeightValue(it.weightKg, isImperial, maxDecimals = 2)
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
    var selectedActivityLevel by remember(existingProfile.activityLevel) {
        mutableStateOf(existingProfile.activityLevel)
    }

    var showWeighInDatePicker by remember { mutableStateOf(false) }
    var showWeighInTimePicker by remember { mutableStateOf(false) }
    var showBirthDatePicker by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    if (showWeighInDatePicker) {
        OmadDatePickerDialog(
            initialDate = selectedDate,
            maxDate = LocalDate.now(),
            title = stringResource(R.string.weighin_date_title),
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
            title = stringResource(R.string.weighin_time_title),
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
            title = stringResource(R.string.settings_dob_label),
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
                Text(
                    stringResource(
                        if (initialWeighIn != null) R.string.weighin_dialog_edit else R.string.weighin_dialog_log
                    )
                )
                if (initialWeighIn != null && onDelete != null) {
                    IconButton(
                        onClick = { onDelete(initialWeighIn.id) },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringResource(R.string.weighin_delete_desc),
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
                val weightUnit = UnitConverter.weightUnitLabel(context, isImperial)
                OutlinedTextField(
                    value = weightText,
                    onValueChange = {
                        weightText = it
                        validationError = null
                    },
                    label = { Text(stringResource(R.string.weighin_weight_label, weightUnit)) },
                    placeholder = {
                        Text(
                            stringResource(
                                if (isImperial) R.string.weighin_weight_placeholder_imperial
                                else R.string.weighin_weight_placeholder_metric
                            )
                        )
                    },
                    suffix = { Text(weightUnit) },
                    textStyle = ltrNumericTextStyle(),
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
                            Text(DateTimeFormatters.formatDate(selectedDate, dateFormat, context))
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
                                    isSystem24Hour,
                                    context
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
                        existingProfile.heightCm?.let { add(UnitConverter.formatHeight(context, it, isImperial)) }
                        UnitConverter.computeAgeYears(existingProfile.birthDateIso)?.let {
                            add(context.getString(R.string.unit_years_short, it))
                        }
                        existingProfile.sex?.let { sex ->
                            add(context.getString(if (sex == BiologicalSex.MALE) R.string.sex_male else R.string.sex_female))
                        }
                        existingProfile.activityLevel?.let { level ->
                            add(
                                context.getString(
                                    when (level) {
                                        ActivityLevel.SEDENTARY -> R.string.activity_level_sedentary
                                        ActivityLevel.LIGHTLY_ACTIVE -> R.string.activity_level_lightly_active
                                        ActivityLevel.MODERATELY_ACTIVE -> R.string.activity_level_moderately_active
                                        ActivityLevel.VERY_ACTIVE -> R.string.activity_level_very_active
                                    }
                                )
                            )
                        }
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
                                    text = stringResource(R.string.weighin_body_profile),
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
                                contentDescription = stringResource(R.string.weighin_edit_profile_desc),
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                } else {
                    Text(
                        text = stringResource(
                            if (needsProfileSetup) R.string.weighin_profile_setup_title
                            else R.string.weighin_profile_edit_title
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )

                    if (!isImperial) {
                        OutlinedTextField(
                            value = heightCmText,
                            onValueChange = { heightCmText = it },
                            label = { Text(stringResource(R.string.profile_height_cm_label)) },
                            placeholder = { Text(stringResource(R.string.profile_height_cm_placeholder)) },
                            suffix = { Text(stringResource(R.string.unit_cm)) },
                            textStyle = ltrNumericTextStyle(),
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
                                label = { Text(stringResource(R.string.profile_height_ft_label)) },
                                placeholder = { Text("5") },
                                suffix = { Text(stringResource(R.string.unit_ft)) },
                                textStyle = ltrNumericTextStyle(),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            OutlinedTextField(
                                value = heightInchesText,
                                onValueChange = { heightInchesText = it.filter(Char::isDigit) },
                                label = { Text(stringResource(R.string.profile_height_inches_label)) },
                                placeholder = { Text("9") },
                                suffix = { Text(stringResource(R.string.unit_in)) },
                                textStyle = ltrNumericTextStyle(),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            )
                        }
                    }

                    val dobDisplay = birthDateIso?.let {
                        val age = UnitConverter.computeAgeYears(it)
                        val formatted = DateTimeFormatters.formatDate(it, dateFormat, context)
                        if (age != null) "$formatted (${context.getString(R.string.unit_years_short, age)})" else formatted
                    } ?: stringResource(R.string.profile_select_dob)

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
                        Text(stringResource(R.string.profile_dob_button, dobDisplay))
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.profile_biological_sex),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val sexOptions = listOf(BiologicalSex.MALE, BiologicalSex.FEMALE)
                        key(LocalLayoutDirection.current) {
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                sexOptions.forEachIndexed { idx, sex ->
                                    SegmentedButton(
                                        selected = selectedSex == sex,
                                        onClick = { selectedSex = sex },
                                        icon = {},
                                        shape = SegmentedButtonDefaults.itemShape(idx, sexOptions.size)
                                    ) {
                                        Text(
                                            text = stringResource(if (sex == BiologicalSex.MALE) R.string.sex_male else R.string.sex_female),
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.profile_activity_level),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = stringResource(R.string.profile_activity_level_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        ActivityLevel.entries.forEach { level ->
                            val isSelected = selectedActivityLevel == level
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedActivityLevel = level }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(
                                                when (level) {
                                                    ActivityLevel.SEDENTARY -> R.string.activity_level_sedentary
                                                    ActivityLevel.LIGHTLY_ACTIVE -> R.string.activity_level_lightly_active
                                                    ActivityLevel.MODERATELY_ACTIVE -> R.string.activity_level_moderately_active
                                                    ActivityLevel.VERY_ACTIVE -> R.string.activity_level_very_active
                                                }
                                            ),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            }
                                        )
                                        Text(
                                            text = stringResource(
                                                when (level) {
                                                    ActivityLevel.SEDENTARY -> R.string.activity_level_sedentary_desc
                                                    ActivityLevel.LIGHTLY_ACTIVE -> R.string.activity_level_lightly_active_desc
                                                    ActivityLevel.MODERATELY_ACTIVE -> R.string.activity_level_moderately_active_desc
                                                    ActivityLevel.VERY_ACTIVE -> R.string.activity_level_very_active_desc
                                                }
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                    RadioButton(
                                        selected = isSelected,
                                        onClick = { selectedActivityLevel = level }
                                    )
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
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = {
                        val parsedDisplayWeight = weightText.replace(',', '.').trim().toDoubleOrNull()
                        if (parsedDisplayWeight == null || !parsedDisplayWeight.isFinite() || parsedDisplayWeight <= 0.0) {
                            validationError = context.getString(R.string.error_invalid_weight)
                            return@Button
                        }

                        if (UnitConverter.isFutureLogDateTime(selectedDate, selectedMinutes)) {
                            validationError = context.getString(R.string.error_future_weighin)
                            return@Button
                        }

                        val weightKg = UnitConverter.displayWeightToKg(parsedDisplayWeight, isImperial)

                        val resolvedHeightCm = if (showProfileFields) {
                            if (!isImperial) {
                                val parsedCm = heightCmText.replace(',', '.').trim().toDoubleOrNull()
                                if (heightCmText.isNotBlank() && (parsedCm == null || parsedCm <= 0.0)) {
                                    validationError = context.getString(R.string.error_invalid_height_cm)
                                    return@Button
                                }
                                parsedCm ?: existingProfile.heightCm
                            } else {
                                val ft = heightFeetText.trim().toIntOrNull()
                                val inc = heightInchesText.trim().toIntOrNull() ?: 0
                                if ((heightFeetText.isNotBlank() || heightInchesText.isNotBlank()) &&
                                    (ft == null || ft < 0 || inc < 0 || inc > 11 || (ft == 0 && inc == 0))
                                ) {
                                    validationError = context.getString(R.string.error_invalid_height_imperial)
                                    return@Button
                                }
                                if (ft != null) UnitConverter.feetAndInchesToCm(ft, inc) else existingProfile.heightCm
                            }
                        } else {
                            existingProfile.heightCm
                        }

                        if (birthDateIso != null) {
                            val dobAge = UnitConverter.computeAgeYears(birthDateIso)
                            if (dobAge == null) {
                                validationError = context.getString(R.string.error_future_dob)
                                return@Button
                            }
                        }

                        val updatedProfile = existingProfile.copy(
                            heightCm = resolvedHeightCm,
                            birthDateIso = birthDateIso,
                            sex = selectedSex,
                            activityLevel = selectedActivityLevel
                        )
                        onSave(weightKg, selectedDate, selectedMinutes, updatedProfile)
                    },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(stringResource(R.string.action_save), fontWeight = FontWeight.Bold)
                }
            }
        }
    )
}
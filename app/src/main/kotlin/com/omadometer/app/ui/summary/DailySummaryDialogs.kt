package com.omadometer.app.ui.summary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.omadometer.app.R

@Composable
fun DailySummaryEmptyDayDialog(
    dateLabel: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.daily_summary_title)) },
        text = { Text(stringResource(R.string.daily_summary_empty_message, dateLabel)) },
        confirmButton = {
            OutlinedButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(stringResource(R.string.action_ok))
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DailySummaryConfirmDialog(
    dateLabel: String,
    isRegenerate: Boolean,
    isBuiltInMode: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    hasFollowUps: Boolean = false
) {
    val titleRes = if (isRegenerate) {
        R.string.daily_summary_confirm_regenerate_title
    } else {
        R.string.daily_summary_confirm_generate_title
    }
    val bodyRes = when {
        isRegenerate && isBuiltInMode -> R.string.daily_summary_confirm_regenerate_builtin
        isRegenerate && !isBuiltInMode -> R.string.daily_summary_confirm_regenerate_byok
        !isRegenerate && isBuiltInMode -> R.string.daily_summary_confirm_generate_builtin
        else -> R.string.daily_summary_confirm_generate_byok
    }
    val baseBodyText = stringResource(bodyRes, dateLabel)
    val bodyText = if (isRegenerate && hasFollowUps) {
        "$baseBodyText\n\n${stringResource(R.string.daily_summary_confirm_regenerate_clear_followups)}"
    } else {
        baseBodyText
    }
    val confirmRes = if (isRegenerate) {
        R.string.daily_summary_action_regenerate
    } else {
        R.string.daily_summary_action_generate
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(titleRes)) },
        text = { Text(bodyText) },
        confirmButton = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = onConfirm,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(stringResource(confirmRes))
                }
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DailySummaryDeleteDialog(
    dateLabel: String,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.daily_summary_delete_title)) },
        text = { Text(stringResource(R.string.daily_summary_delete_message, dateLabel)) },
        confirmButton = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = onConfirmDelete,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            }
        }
    )
}

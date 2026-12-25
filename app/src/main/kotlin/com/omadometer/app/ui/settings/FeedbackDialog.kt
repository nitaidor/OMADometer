package com.omadometer.app.ui.settings

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import com.omadometer.app.BuildConfig
import com.omadometer.app.R
import com.omadometer.app.data.remote.FeedbackClient
import com.omadometer.app.data.remote.FeedbackResult
import com.omadometer.app.data.remote.FeedbackSubmission
import com.omadometer.app.data.remote.FeedbackType
import com.omadometer.app.util.ImageStorageHelper
import kotlinx.coroutines.launch

@Composable
fun FeedbackDialog(
    feedbackClient: FeedbackClient,
    imageStorageHelper: ImageStorageHelper,
    onDismiss: () -> Unit,
    onSentSuccess: (String) -> Unit
) {
    val config = LocalConfiguration.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedType by remember { mutableStateOf(FeedbackType.BUG) }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var contact by remember { mutableStateOf("") }
    var includeDeviceInfo by remember { mutableStateOf(true) }
    val selectedUris = remember { mutableStateListOf<Uri>() }

    var isSending by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val deviceInfoString = remember(config) {
        "OMADometer v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) \u00B7 " +
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) \u00B7 " +
            "${Build.MANUFACTURER} ${Build.MODEL} \u00B7 " +
            "${config.screenWidthDp}x${config.screenHeightDp}dp @${config.densityDpi}dpi"
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(3)
    ) { uris ->
        uris.forEach { uri ->
            if (selectedUris.size < 3 && uri !in selectedUris) {
                selectedUris.add(uri)
            }
        }
    }

    val maxDialogHeight = (config.screenHeightDp * 0.88f).dp

    Dialog(
        onDismissRequest = {
            if (!isSending) onDismiss()
        }
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxDialogHeight)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.feedback_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onDismiss,
                        enabled = !isSending,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_close))
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val types = FeedbackType.entries
                    key(LocalLayoutDirection.current) {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            types.forEachIndexed { idx, type ->
                                SegmentedButton(
                                    selected = selectedType == type,
                                    onClick = { selectedType = type },
                                    enabled = !isSending,
                                    icon = {},
                                    shape = SegmentedButtonDefaults.itemShape(idx, types.size)
                                ) {
                                    val typeLabel = when (type) {
                                        FeedbackType.BUG -> stringResource(R.string.feedback_type_bug)
                                        FeedbackType.FEATURE -> stringResource(R.string.feedback_type_feature)
                                    }
                                    Text(typeLabel, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it; errorMessage = null },
                        label = { Text(stringResource(R.string.feedback_summary_label)) },
                        placeholder = {
                            Text(
                                if (selectedType == FeedbackType.BUG) {
                                    stringResource(R.string.feedback_bug_summary_hint)
                                } else {
                                    stringResource(R.string.feedback_feature_summary_hint)
                                }
                            )
                        },
                        singleLine = true,
                        enabled = !isSending,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it; errorMessage = null },
                        label = { Text(stringResource(R.string.feedback_details_label)) },
                        placeholder = {
                            Text(
                                if (selectedType == FeedbackType.BUG) {
                                    stringResource(R.string.feedback_bug_details_hint)
                                } else {
                                    stringResource(R.string.feedback_feature_details_hint)
                                }
                            )
                        },
                        minLines = 3,
                        maxLines = 6,
                        enabled = !isSending,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            enabled = !isSending && selectedUris.size < 3,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Default.AddPhotoAlternate,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                if (selectedUris.isEmpty()) {
                                    stringResource(R.string.feedback_attach_screenshots)
                                } else {
                                    stringResource(R.string.feedback_add_screenshots_count, selectedUris.size)
                                }
                            )
                        }

                        if (selectedUris.isNotEmpty()) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                selectedUris.forEach { uri ->
                                    Box(modifier = Modifier.size(64.dp)) {
                                        AsyncImage(
                                            model = uri,
                                            contentDescription = stringResource(R.string.feedback_screenshot_desc),
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(RoundedCornerShape(10.dp))
                                        )
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(2.dp)
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                                                .clickable(enabled = !isSending) {
                                                    selectedUris.remove(uri)
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = stringResource(R.string.feedback_remove_screenshot_desc),
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = contact,
                        onValueChange = { contact = it },
                        label = { Text(stringResource(R.string.feedback_contact_label)) },
                        placeholder = { Text(stringResource(R.string.feedback_contact_hint)) },
                        singleLine = true,
                        enabled = !isSending,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !isSending) {
                                    includeDeviceInfo = !includeDeviceInfo
                                }
                        ) {
                            Checkbox(
                                checked = includeDeviceInfo,
                                onCheckedChange = { includeDeviceInfo = it },
                                enabled = !isSending
                            )
                            Text(
                                text = stringResource(R.string.feedback_include_tech_info),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        if (includeDeviceInfo) {
                            Text(
                                text = deviceInfoString,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 12.dp)
                            )
                        }
                    }
                }

                errorMessage?.let { msg ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !isSending,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (title.trim().isEmpty() || description.trim().isEmpty()) {
                                errorMessage = context.getString(R.string.feedback_error_empty)
                                return@Button
                            }
                            isSending = true
                            errorMessage = null
                            scope.launch {
                                val screenshots = runCatching {
                                    selectedUris.map { uri ->
                                        imageStorageHelper.encodeScreenshotForFeedback(uri)
                                    }
                                }.getOrElse { err ->
                                    isSending = false
                                    errorMessage = err.localizedMessage ?: context.getString(R.string.feedback_error_read_images)
                                    return@launch
                                }

                                val result = feedbackClient.submitFeedback(
                                    FeedbackSubmission(
                                        type = selectedType,
                                        title = title,
                                        description = description,
                                        contact = contact.ifBlank { null },
                                        deviceInfo = if (includeDeviceInfo) deviceInfoString else null,
                                        screenshotsBase64 = screenshots
                                    )
                                )
                                isSending = false
                                when (result) {
                                    FeedbackResult.Success -> {
                                        onSentSuccess(context.getString(R.string.feedback_sent_success))
                                    }
                                    is FeedbackResult.RateLimited -> {
                                        errorMessage = context.getString(R.string.feedback_error_rate_limited)
                                    }
                                    is FeedbackResult.Error -> {
                                        errorMessage = result.message
                                    }
                                }
                            }
                        },
                        enabled = !isSending && title.trim().isNotEmpty() && description.trim().isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        if (isSending) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.action_sending))
                        } else {
                            Text(stringResource(R.string.action_send))
                        }
                    }
                }
            }
        }
    }
}

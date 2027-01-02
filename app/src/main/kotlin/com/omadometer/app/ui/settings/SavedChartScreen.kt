package com.omadometer.app.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.omadometer.app.OmadApplication
import com.omadometer.app.R
import com.omadometer.app.data.local.SavedFoodConversionEntity
import com.omadometer.app.data.remote.SavedFoodScanMode
import com.omadometer.app.data.repository.FoodTranslationRepository
import com.omadometer.app.domain.logic.FoodNameNormalizer
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.domain.logic.SavedFoodMath
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.AiAccessMode
import com.omadometer.app.domain.model.AppLanguage
import com.omadometer.app.ui.components.NumericOutlinedTextField
import com.omadometer.app.util.AppLocaleHelper
import java.io.File
import java.util.UUID
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SavedChartScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenAiSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val app = context.applicationContext as OmadApplication
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val isImperial = UnitConverter.isImperial(state.settings.measurementUnit)
    val systemLocale = AppLocaleHelper.systemLocale()
    val effectiveLang = state.settings.languagePreference.resolveEffective(systemLocale)
    val activeLocale = state.settings.languagePreference.toJavaLocale(systemLocale)
    val translationsOrNull by app.container.foodTranslationRepository
        .observeTranslationsMap(state.settings.languagePreference)
        .collectAsStateWithLifecycle(initialValue = null)
    val translations = translationsOrNull.orEmpty()
    val translationsReady = effectiveLang == AppLanguage.EN || translationsOrNull != null

    var searchQuery by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(searchQuery) {
        listState.scrollToItem(0)
    }
    var showAddChooserSheet by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var itemToEdit by remember { mutableStateOf<SavedFoodConversionEntity?>(null) }
    var itemToDelete by remember { mutableStateOf<SavedFoodConversionEntity?>(null) }
    var photoUriToScan by remember { mutableStateOf<Uri?>(null) }
    var showTextScanDialog by remember { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var isSelectionMode by remember { mutableStateOf(false) }
    var showMassDeleteConfirm by remember { mutableStateOf(false) }
    val selectedNormalizedNames = remember { mutableStateListOf<String>() }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (success && uri != null) {
            photoUriToScan = uri
        }
    }

    fun launchCameraCapture() {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, "saved_food_${UUID.randomUUID()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        pendingCameraUri = uri
        takePictureLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraCapture()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar(
                    context.getString(R.string.saved_chart_camera_permission_needed)
                )
            }
        }
    }

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            photoUriToScan = uri
        }
    }

    BackHandler(enabled = isSelectionMode) {
        isSelectionMode = false
        selectedNormalizedNames.clear()
    }

    val filteredItems = remember(state.savedChartItems, searchQuery, translations, activeLocale) {
        val q = searchQuery.trim().lowercase()
        val matched = if (q.isEmpty()) {
            state.savedChartItems
        } else {
            state.savedChartItems.filter { item ->
                val locName = FoodTranslationRepository.localize(item.displayName, translations)
                val locUnit = FoodTranslationRepository.localize(item.friendlyUnit, translations)
                locName.lowercase().contains(q) ||
                    item.displayName.lowercase().contains(q) ||
                    locUnit.lowercase().contains(q) ||
                    item.friendlyUnit.lowercase().contains(q) ||
                    item.detailedUnit.lowercase().contains(q)
            }
        }
        FoodTranslationRepository.sortByLocalizedName(matched, translations, activeLocale)
    }

    if (showAddChooserSheet) {
        ModalBottomSheet(
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            onDismissRequest = { showAddChooserSheet = false }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.saved_chart_add_method_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    onClick = {
                        showAddChooserSheet = false
                        showAddDialog = true
                    },
                    shape = RoundedCornerShape(16.dp),
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.saved_chart_add_manual),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.saved_chart_add_manual_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Surface(
                    onClick = {
                        showAddChooserSheet = false
                        showTextScanDialog = true
                    },
                    shape = RoundedCornerShape(16.dp),
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.saved_chart_add_text),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.saved_chart_add_text_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Surface(
                    onClick = {
                        showAddChooserSheet = false
                        val hasCameraPerm = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.CAMERA
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasCameraPerm) {
                            launchCameraCapture()
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CameraAlt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.saved_chart_take_photo),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.saved_chart_scan_photo_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Surface(
                    onClick = {
                        showAddChooserSheet = false
                        galleryPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    shape = RoundedCornerShape(16.dp),
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PhotoLibrary,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.saved_chart_choose_gallery),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.saved_chart_scan_photo_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }

    photoUriToScan?.let { uri ->
        SavedFoodAiScanDialog(
            imageUri = uri,
            isImperial = isImperial,
            isNonEnglish = effectiveLang != AppLanguage.EN,
            isBuiltInMode = state.settings.aiAccessMode == AiAccessMode.BUILT_IN,
            existingItems = state.savedChartItems,
            translations = translations,
            onDismiss = { photoUriToScan = null },
            onOpenAiSettings = {
                photoUriToScan = null
                onOpenAiSettings()
            },
            onAnalyze = { mode, userNote ->
                val base64 = runCatching {
                    app.container.imageStorageHelper.encodePhotoForAi(uri)
                }.getOrElse { err ->
                    return@SavedFoodAiScanDialog SavedFoodPhotoScanOutcome.Error(
                        message = err.localizedMessage ?: context.getString(R.string.saved_chart_scan_empty_error)
                    )
                }
                viewModel.scanSavedFoodsFromPhoto(
                    jpegBase64 = base64,
                    mode = mode,
                    userNote = userNote
                )
            },
            onSaveSelected = { drafts ->
                viewModel.saveScannedSavedFoods(drafts)
            },
            onSavedSuccess = { count ->
                photoUriToScan = null
                scope.launch {
                    snackbarHostState.showSnackbar(
                        context.resources.getQuantityString(
                            R.plurals.saved_chart_saved_count_toast,
                            count,
                            count
                        )
                    )
                }
            }
        )
    }

    if (showTextScanDialog) {
        SavedFoodAiScanDialog(
            imageUri = null,
            isImperial = isImperial,
            isNonEnglish = effectiveLang != AppLanguage.EN,
            isBuiltInMode = state.settings.aiAccessMode == AiAccessMode.BUILT_IN,
            existingItems = state.savedChartItems,
            translations = translations,
            onDismiss = { showTextScanDialog = false },
            onOpenAiSettings = {
                showTextScanDialog = false
                onOpenAiSettings()
            },
            onAnalyze = { mode, text ->
                viewModel.scanSavedFoodsFromText(
                    rawFoodsText = text.orEmpty(),
                    mode = mode
                )
            },
            onSaveSelected = { drafts ->
                viewModel.saveScannedSavedFoods(drafts)
            },
            onSavedSuccess = { count ->
                showTextScanDialog = false
                scope.launch {
                    snackbarHostState.showSnackbar(
                        context.resources.getQuantityString(
                            R.plurals.saved_chart_saved_count_toast,
                            count,
                            count
                        )
                    )
                }
            }
        )
    }

    itemToDelete?.let { target ->
        val displayTargetName = FoodTranslationRepository.localize(target.displayName, translations)
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = { Text(stringResource(R.string.saved_chart_delete_single_title, displayTargetName)) },
            text = { Text(stringResource(R.string.saved_chart_delete_single_body)) },
            confirmButton = {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { itemToDelete = null },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    Button(
                        onClick = {
                            viewModel.deleteSavedFood(target.normalizedName)
                            itemToDelete = null
                        },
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

    if (showMassDeleteConfirm) {
        val count = selectedNormalizedNames.size
        AlertDialog(
            onDismissRequest = { showMassDeleteConfirm = false },
            title = {
                Text(pluralStringResource(R.plurals.entries_selected_delete_title, count, count))
            },
            text = { Text(stringResource(R.string.saved_chart_delete_mass_body)) },
            confirmButton = {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showMassDeleteConfirm = false },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    Button(
                        onClick = {
                            viewModel.deleteSavedFoods(selectedNormalizedNames.toList())
                            showMassDeleteConfirm = false
                            isSelectionMode = false
                            selectedNormalizedNames.clear()
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) {
                        Text(stringResource(R.string.saved_chart_delete_count_btn, count))
                    }
                }
            }
        )
    }

    if (showAddDialog || itemToEdit != null) {
        val target = itemToEdit
        SavedFoodEditorDialog(
            entity = target,
            translations = translations,
            isImperial = isImperial,
            isNonEnglish = effectiveLang != AppLanguage.EN,
            isBuiltInMode = state.settings.aiAccessMode == AiAccessMode.BUILT_IN,
            onDismiss = {
                showAddDialog = false
                itemToEdit = null
            },
            onOpenAiSettings = {
                showAddDialog = false
                itemToEdit = null
                onOpenAiSettings()
            },
            onSubmit = { name, friendlyUnit, detailedAmt, detailedUnit, calPerBasis, pPerBasis, cPerBasis, fPerBasis, onResult ->
                scope.launch {
                    val outcome = viewModel.saveManualOrEditedSavedFood(
                        existingEntity = target,
                        enteredName = name,
                        enteredFriendlyUnit = friendlyUnit,
                        detailedAmount = detailedAmt,
                        detailedUnit = detailedUnit,
                        calories = calPerBasis,
                        proteinGrams = pPerBasis,
                        carbsGrams = cPerBasis,
                        fatGrams = fPerBasis
                    )
                    onResult(outcome)
                }
            }
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (!isSelectionMode) {
                FloatingActionButton(
                    onClick = { showAddChooserSheet = true },
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.saved_chart_add_action)
                    )
                }
            }
        },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (isSelectionMode) {
                            stringResource(R.string.saved_chart_selected_count, selectedNormalizedNames.size)
                        } else {
                            stringResource(R.string.saved_chart_title)
                        }
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (isSelectionMode) {
                                isSelectionMode = false
                                selectedNormalizedNames.clear()
                            } else {
                                onBack()
                            }
                        }
                    ) {
                        Icon(
                            imageVector = if (isSelectionMode) {
                                Icons.Default.Close
                            } else {
                                Icons.AutoMirrored.Filled.ArrowBack
                            },
                            contentDescription = stringResource(
                                if (isSelectionMode) R.string.saved_chart_cancel_selection else R.string.action_back
                            )
                        )
                    }
                },
                actions = {
                    if (isSelectionMode) {
                        val filteredKeys = filteredItems.map { it.normalizedName }
                        val allFilteredSelected = filteredKeys.isNotEmpty() &&
                            filteredKeys.all { it in selectedNormalizedNames }
                        if (filteredKeys.isNotEmpty()) {
                            OutlinedButton(
                                onClick = {
                                    if (allFilteredSelected) {
                                        selectedNormalizedNames.removeAll(filteredKeys.toSet())
                                    } else {
                                        filteredKeys.forEach { key ->
                                            if (key !in selectedNormalizedNames) {
                                                selectedNormalizedNames.add(key)
                                            }
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.heightIn(min = 36.dp)
                            ) {
                                Text(
                                    text = stringResource(
                                        if (allFilteredSelected) R.string.action_deselect_all else R.string.action_select_all
                                    ),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        IconButton(
                            onClick = { showMassDeleteConfirm = true },
                            enabled = selectedNormalizedNames.isNotEmpty()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = stringResource(R.string.saved_chart_delete_selected),
                                tint = if (selectedNormalizedNames.isNotEmpty()) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                }
                            )
                        }
                    } else if (state.savedChartItems.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                isSelectionMode = true
                                selectedNormalizedNames.clear()
                            },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .heightIn(min = 36.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.action_select),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(stringResource(R.string.saved_chart_search_placeholder)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                shape = RoundedCornerShape(14.dp)
            )

            if (filteredItems.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Text(
                        text = if (state.savedChartItems.isEmpty()) {
                            stringResource(R.string.saved_chart_empty)
                        } else {
                            stringResource(R.string.saved_chart_no_match, searchQuery)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else if (translationsReady) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredItems, key = { it.normalizedName }) { item ->
                        val isSelected = item.normalizedName in selectedNormalizedNames
                        SavedConversionRow(
                            item = item,
                            translations = translations,
                            isImperial = isImperial,
                            isSelectionMode = isSelectionMode,
                            isSelected = isSelected,
                            onToggleSelect = {
                                if (isSelected) {
                                    selectedNormalizedNames.remove(item.normalizedName)
                                } else {
                                    selectedNormalizedNames.add(item.normalizedName)
                                }
                            },
                            onEdit = { itemToEdit = item },
                            onDelete = { itemToDelete = item }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedConversionRow(
    item: SavedFoodConversionEntity,
    translations: Map<String, String>,
    isImperial: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val perBasis = SavedFoodMath.toPerBasis(item, isImperial)
    val displayTitle = FoodTranslationRepository.localize(item.displayName, translations)
    val displayFriendlyUnit = FoodTranslationRepository.localize(item.friendlyUnit, translations)
    val localizedDetailedUnit = AppLocaleHelper.localizeDetailedUnit(context, perBasis.displayUnit)

    Surface(
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 1.dp,
        color = if (isSelectionMode && isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .then(
                if (isSelectionMode) {
                    Modifier.clickable(onClick = onToggleSelect)
                } else {
                    Modifier
                }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(
                        R.string.saved_chart_per_basis_row,
                        PortionRatioEngine.formatQuantity(perBasis.basisAmount),
                        localizedDetailedUnit,
                        displayFriendlyUnit,
                        PortionRatioEngine.formatQuantity(perBasis.amountPerFriendlyUnit),
                        localizedDetailedUnit
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = stringResource(
                        R.string.kcal_macros_line,
                        PortionRatioEngine.formatCalories(perBasis.caloriesPerBasis),
                        PortionRatioEngine.formatMacro(perBasis.proteinPerBasis),
                        PortionRatioEngine.formatMacro(perBasis.carbsPerBasis),
                        PortionRatioEngine.formatMacro(perBasis.fatPerBasis)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isSelectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect() }
                )
            } else {
                Row {
                    IconButton(onClick = onEdit) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = stringResource(R.string.saved_chart_edit_desc, item.displayName),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringResource(R.string.saved_chart_remove_desc, item.displayName),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SavedFoodAiScanDialog(
    imageUri: Uri?,
    isImperial: Boolean,
    isNonEnglish: Boolean,
    isBuiltInMode: Boolean,
    existingItems: List<SavedFoodConversionEntity>,
    translations: Map<String, String>,
    onDismiss: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onAnalyze: suspend (mode: SavedFoodScanMode, userNote: String?) -> SavedFoodPhotoScanOutcome,
    onSaveSelected: suspend (List<ScannedSavedFoodDraft>) -> SavedFoodBatchSaveOutcome,
    onSavedSuccess: (Int) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var scanMode by remember { mutableStateOf(SavedFoodScanMode.SEPARATE) }
    var userNote by remember { mutableStateOf("") }
    var isAnalyzing by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var errorNeedsAiSettings by remember { mutableStateOf(false) }
    var drafts by remember { mutableStateOf<List<ScannedSavedFoodDraft>?>(null) }
    var draftToEdit by remember { mutableStateOf<ScannedSavedFoodDraft?>(null) }

    val existingNormalizedNames = remember(existingItems) {
        existingItems.map { it.normalizedName }.toSet()
    }
    val existingLocalizedNames = remember(existingItems, translations) {
        existingItems.map {
            FoodTranslationRepository.localize(it.displayName, translations).trim().lowercase()
        }.toSet()
    }

    draftToEdit?.let { editing ->
        SavedFoodEditorDialog(
            entity = null,
            initialDraft = editing,
            translations = translations,
            isImperial = isImperial,
            isNonEnglish = false,
            isBuiltInMode = isBuiltInMode,
            onDismiss = { draftToEdit = null },
            onOpenAiSettings = onOpenAiSettings,
            onSubmit = { name, friendlyUnit, detailedAmt, detailedUnit, calPerBasis, pPerBasis, cPerBasis, fPerBasis, onResult ->
                val cleanName = FoodTranslationRepository.canonicalKey(name)
                val cleanUnit = FoodTranslationRepository.canonicalKey(friendlyUnit)
                if (cleanName.isEmpty()) {
                    onResult(SavedFoodSaveOutcome.Error(context.getString(R.string.saved_chart_name_required)))
                    return@SavedFoodEditorDialog
                }
                if (cleanUnit.isEmpty()) {
                    onResult(SavedFoodSaveOutcome.Error(context.getString(R.string.saved_chart_unit_required)))
                    return@SavedFoodEditorDialog
                }
                if (detailedAmt == null || !detailedAmt.isFinite() || detailedAmt <= 0.0) {
                    onResult(SavedFoodSaveOutcome.Error(context.getString(R.string.saved_chart_amount_invalid)))
                    return@SavedFoodEditorDialog
                }
                val nameChanged = cleanName != editing.localizedName
                val unitChanged = cleanUnit != editing.localizedFriendlyUnit
                val updatedEnName = if (!isNonEnglish) cleanName else editing.englishName
                val updatedEnUnit = if (!isNonEnglish) cleanUnit else editing.englishFriendlyUnit
                val updatedBaseline = SavedFoodMath.fromPerBasisToBaseline(
                    friendlyUnit = updatedEnUnit,
                    amountPerFriendlyUnit = detailedAmt,
                    displayUnit = detailedUnit,
                    caloriesPerBasis = (calPerBasis ?: 0.0).coerceAtLeast(0.0),
                    proteinPerBasis = (pPerBasis ?: 0.0).coerceAtLeast(0.0),
                    carbsPerBasis = (cPerBasis ?: 0.0).coerceAtLeast(0.0),
                    fatPerBasis = (fPerBasis ?: 0.0).coerceAtLeast(0.0)
                )
                val matchesExisting = FoodNameNormalizer.candidateKeys(cleanName).any { it in existingNormalizedNames } ||
                    cleanName.lowercase() in existingLocalizedNames
                val updatedDraft = editing.copy(
                    englishName = updatedEnName,
                    localizedName = cleanName,
                    englishFriendlyUnit = updatedEnUnit,
                    localizedFriendlyUnit = cleanUnit,
                    baseline = updatedBaseline,
                    isExistingDuplicate = matchesExisting,
                    selected = if (editing.isExistingDuplicate && !matchesExisting) true else editing.selected,
                    nameEdited = editing.nameEdited || nameChanged,
                    unitEdited = editing.unitEdited || unitChanged
                )
                drafts = drafts?.map { if (it.id == editing.id) updatedDraft else it }
                draftToEdit = null
                onResult(SavedFoodSaveOutcome.Success)
            }
        )
    }

    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val maxDialogHeight = (screenHeightDp * 0.65f).dp.coerceIn(300.dp, 540.dp)
    val currentDrafts = drafts

    AlertDialog(
        onDismissRequest = {
            if (!isAnalyzing && !isSaving) onDismiss()
        },
        title = {
            Text(
                stringResource(
                    when {
                        currentDrafts != null -> R.string.saved_chart_review_title
                        imageUri != null -> R.string.saved_chart_scan_photo
                        else -> R.string.saved_chart_add_text
                    }
                )
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxDialogHeight)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (currentDrafts == null) {
                    if (imageUri != null) {
                        AsyncImage(
                            model = imageUri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )
                    }

                    val modeOptions = listOf(
                        SavedFoodScanMode.SEPARATE to stringResource(R.string.saved_chart_scan_mode_separate),
                        SavedFoodScanMode.COMBINED to stringResource(R.string.saved_chart_scan_mode_combined)
                    )
                    key(LocalLayoutDirection.current) {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            modeOptions.forEachIndexed { idx, (mode, label) ->
                                SegmentedButton(
                                    selected = scanMode == mode,
                                    onClick = { if (!isAnalyzing) scanMode = mode },
                                    enabled = !isAnalyzing,
                                    icon = {},
                                    shape = SegmentedButtonDefaults.itemShape(idx, modeOptions.size)
                                ) {
                                    AutoFitSegmentedLabel(label)
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = userNote,
                        onValueChange = { userNote = it; errorMessage = null },
                        label = {
                            Text(
                                stringResource(
                                    if (imageUri != null) {
                                        R.string.saved_chart_scan_notes_label
                                    } else {
                                        R.string.saved_chart_text_input_label
                                    }
                                )
                            )
                        },
                        placeholder = {
                            Text(
                                stringResource(
                                    if (imageUri != null) {
                                        R.string.saved_chart_scan_notes_placeholder
                                    } else {
                                        R.string.saved_chart_text_input_placeholder
                                    }
                                )
                            )
                        },
                        minLines = if (imageUri != null) 2 else 3,
                        maxLines = if (imageUri != null) 4 else 6,
                        enabled = !isAnalyzing,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                } else {
                    currentDrafts.forEach { draft ->
                        val perBasis = SavedFoodMath.toPerBasis(draft.baseline, isImperial)
                        val localizedUnit = AppLocaleHelper.localizeDetailedUnit(context, perBasis.displayUnit)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            tonalElevation = 2.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = draft.selected,
                                    enabled = !isSaving,
                                    onCheckedChange = { checked ->
                                        drafts = currentDrafts.map {
                                            if (it.id == draft.id) it.copy(selected = checked) else it
                                        }
                                    }
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = draft.localizedName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (draft.isExistingDuplicate) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (draft.selected) {
                                                MaterialTheme.colorScheme.tertiaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                                            }
                                        ) {
                                            Text(
                                                text = stringResource(
                                                    if (draft.selected) {
                                                        R.string.saved_chart_will_update_existing
                                                    } else {
                                                        R.string.saved_chart_already_saved_badge
                                                    }
                                                ),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (draft.selected) {
                                                    MaterialTheme.colorScheme.onTertiaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onErrorContainer
                                                },
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = stringResource(
                                            R.string.saved_chart_per_basis_row,
                                            PortionRatioEngine.formatQuantity(perBasis.basisAmount),
                                            localizedUnit,
                                            draft.localizedFriendlyUnit,
                                            PortionRatioEngine.formatQuantity(perBasis.amountPerFriendlyUnit),
                                            localizedUnit
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.kcal_macros_line,
                                            PortionRatioEngine.formatCalories(perBasis.caloriesPerBasis),
                                            PortionRatioEngine.formatMacro(perBasis.proteinPerBasis),
                                            PortionRatioEngine.formatMacro(perBasis.carbsPerBasis),
                                            PortionRatioEngine.formatMacro(perBasis.fatPerBasis)
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { draftToEdit = draft },
                                    enabled = !isSaving
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = stringResource(R.string.saved_chart_edit_desc, draft.localizedName),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (errorMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            if (errorNeedsAiSettings) {
                                OutlinedButton(
                                    onClick = onOpenAiSettings,
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(stringResource(R.string.nav_settings))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        if (currentDrafts != null && !isSaving) {
                            drafts = null
                            errorMessage = null
                        } else {
                            onDismiss()
                        }
                    },
                    enabled = !isAnalyzing && !isSaving,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        stringResource(
                            if (currentDrafts != null) R.string.action_back else R.string.action_cancel
                        )
                    )
                }

                if (currentDrafts == null) {
                    Button(
                        onClick = {
                            isAnalyzing = true
                            errorMessage = null
                            errorNeedsAiSettings = false
                            scope.launch {
                                when (val outcome = onAnalyze(scanMode, userNote.ifBlank { null })) {
                                    is SavedFoodPhotoScanOutcome.Success -> {
                                        isAnalyzing = false
                                        drafts = outcome.drafts
                                    }
                                    is SavedFoodPhotoScanOutcome.Error -> {
                                        isAnalyzing = false
                                        errorMessage = outcome.message
                                        errorNeedsAiSettings = outcome.needsAiSettings
                                    }
                                }
                            }
                        },
                        enabled = !isAnalyzing && (imageUri != null || userNote.isNotBlank()),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (isAnalyzing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.saved_chart_analyzing_photo),
                                maxLines = 1,
                                softWrap = false
                            )
                        } else {
                            Text(
                                stringResource(
                                    if (imageUri != null) {
                                        R.string.saved_chart_analyze_photo
                                    } else {
                                        R.string.saved_chart_analyze_text
                                    }
                                )
                            )
                        }
                    }
                } else {
                    val selectedCount = currentDrafts.count { it.selected }
                    Button(
                        onClick = {
                            isSaving = true
                            errorMessage = null
                            errorNeedsAiSettings = false
                            scope.launch {
                                when (val outcome = onSaveSelected(currentDrafts)) {
                                    is SavedFoodBatchSaveOutcome.Success -> {
                                        isSaving = false
                                        onSavedSuccess(outcome.savedCount)
                                    }
                                    is SavedFoodBatchSaveOutcome.Error -> {
                                        isSaving = false
                                        errorMessage = outcome.message
                                        errorNeedsAiSettings = outcome.needsAiSettings
                                    }
                                }
                            }
                        },
                        enabled = !isSaving && selectedCount > 0,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.action_save))
                        } else {
                            Text(stringResource(R.string.saved_chart_save_selected_btn, selectedCount))
                        }
                    }
                }
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SavedFoodEditorDialog(
    entity: SavedFoodConversionEntity?,
    translations: Map<String, String>,
    isImperial: Boolean,
    isNonEnglish: Boolean,
    isBuiltInMode: Boolean,
    onDismiss: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onSubmit: (
        name: String,
        friendlyUnit: String,
        detailedAmount: Double?,
        detailedUnit: String,
        calories: Double?,
        proteinGrams: Double?,
        carbsGrams: Double?,
        fatGrams: Double?,
        onResult: (SavedFoodSaveOutcome) -> Unit
    ) -> Unit,
    initialDraft: ScannedSavedFoodDraft? = null
) {
    val context = LocalContext.current
    val isAddMode = entity == null && initialDraft == null
    val initialKey = entity?.normalizedName ?: initialDraft?.id
    val initialPerBasis = remember(initialKey, isImperial) {
        when {
            entity != null -> SavedFoodMath.toPerBasis(entity, isImperial)
            initialDraft != null -> SavedFoodMath.toPerBasis(initialDraft.baseline, isImperial)
            else -> null
        }
    }
    val initialLocalizedName = remember(initialKey, translations) {
        when {
            entity != null -> FoodTranslationRepository.localize(entity.displayName, translations)
            initialDraft != null -> initialDraft.localizedName
            else -> ""
        }
    }
    val initialLocalizedFriendlyUnit = remember(initialKey, translations) {
        when {
            entity != null -> FoodTranslationRepository.localize(entity.friendlyUnit, translations)
            initialDraft != null -> initialDraft.localizedFriendlyUnit
            else -> ""
        }
    }
    val defaultUnit = initialPerBasis?.displayUnit ?: if (isImperial) "oz" else "g"

    var foodName by remember(initialKey) { mutableStateOf(initialLocalizedName) }
    var friendlyUnit by remember(initialKey) { mutableStateOf(initialLocalizedFriendlyUnit) }
    var selectedDetailedUnit by remember(initialKey, isImperial) {
        mutableStateOf(defaultUnit)
    }
    var detailedAmount by remember(initialKey, isImperial) {
        mutableStateOf(
            initialPerBasis?.let {
                PortionRatioEngine.formatPreciseNumber(it.amountPerFriendlyUnit, maxDecimals = 3)
            } ?: ""
        )
    }
    var calories by remember(initialKey, isImperial) {
        mutableStateOf(
            initialPerBasis?.let {
                PortionRatioEngine.formatPreciseNumber(it.caloriesPerBasis, maxDecimals = 2)
            } ?: ""
        )
    }
    var protein by remember(initialKey, isImperial) {
        mutableStateOf(
            initialPerBasis?.let {
                PortionRatioEngine.formatPreciseNumber(it.proteinPerBasis, maxDecimals = 2)
            } ?: ""
        )
    }
    var carbs by remember(initialKey, isImperial) {
        mutableStateOf(
            initialPerBasis?.let {
                PortionRatioEngine.formatPreciseNumber(it.carbsPerBasis, maxDecimals = 2)
            } ?: ""
        )
    }
    var fat by remember(initialKey, isImperial) {
        mutableStateOf(
            initialPerBasis?.let {
                PortionRatioEngine.formatPreciseNumber(it.fatPerBasis, maxDecimals = 2)
            } ?: ""
        )
    }
    var linkMacrosToCalories by remember(initialKey) { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var saveErrorNeedsAiSettings by remember { mutableStateOf(false) }

    fun parseNum(raw: String): Double? = raw.trim().replace(',', '.').toDoubleOrNull()

    fun updateCaloriesFromMacros(pRaw: String, cRaw: String, fRaw: String) {
        if (!linkMacrosToCalories) return
        if (pRaw.isBlank() && cRaw.isBlank() && fRaw.isBlank()) return
        val pVal = parseNum(pRaw) ?: 0.0
        val cVal = parseNum(cRaw) ?: 0.0
        val fVal = parseNum(fRaw) ?: 0.0
        val linkedCal = SavedFoodMath.computeLinkedCalories(pVal, cVal, fVal)
        calories = PortionRatioEngine.formatPreciseNumber(linkedCal, maxDecimals = 1)
    }

    fun updateMacrosFromCalories(calRaw: String) {
        if (!linkMacrosToCalories) return
        val newCal = parseNum(calRaw) ?: return
        val pVal = parseNum(protein) ?: 0.0
        val cVal = parseNum(carbs) ?: 0.0
        val fVal = parseNum(fat) ?: 0.0
        if (SavedFoodMath.computeLinkedCalories(pVal, cVal, fVal) <= 0.0001) return
        val (newP, newC, newF) = SavedFoodMath.scaleMacrosForCalories(newCal, pVal, cVal, fVal)
        protein = PortionRatioEngine.formatPreciseNumber(newP, maxDecimals = 2)
        carbs = PortionRatioEngine.formatPreciseNumber(newC, maxDecimals = 2)
        fat = PortionRatioEngine.formatPreciseNumber(newF, maxDecimals = 2)
    }

    val baseUnitOptions = if (isImperial) listOf("oz", "fl oz", "mg") else listOf("g", "mg", "ml")
    val unitOptions = remember(baseUnitOptions, defaultUnit) {
        if (defaultUnit in baseUnitOptions) {
            baseUnitOptions
        } else {
            baseUnitOptions + defaultUnit
        }
    }
    val localizedDetailedUnit = AppLocaleHelper.localizeDetailedUnit(context, selectedDetailedUnit)
    val currentBasisAmount = SavedFoodMath.basisAmountForDisplayUnit(selectedDetailedUnit)
    val needsTranslationOnSave = isNonEnglish && (
        isAddMode ||
            FoodTranslationRepository.canonicalKey(foodName) !=
            FoodTranslationRepository.canonicalKey(initialLocalizedName) ||
            FoodTranslationRepository.canonicalKey(friendlyUnit) !=
            FoodTranslationRepository.canonicalKey(initialLocalizedFriendlyUnit)
        )

    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val maxDialogHeight = (screenHeightDp * 0.66f).dp.coerceIn(300.dp, 540.dp)
    val unitPreview = friendlyUnit.trim()
        .ifBlank { stringResource(R.string.saved_chart_default_unit) }

    AlertDialog(
        onDismissRequest = {
            if (!isSaving) onDismiss()
        },
        title = {
            Text(
                stringResource(
                    if (isAddMode) R.string.saved_chart_add_dialog_title else R.string.saved_chart_edit_dialog_title
                )
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxDialogHeight)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = foodName,
                    onValueChange = {
                        foodName = it
                        saveError = null
                        saveErrorNeedsAiSettings = false
                    },
                    label = {
                        Text(
                            text = stringResource(R.string.saved_chart_food_name_label),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    enabled = !isSaving,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = friendlyUnit,
                    onValueChange = {
                        friendlyUnit = it
                        saveError = null
                        saveErrorNeedsAiSettings = false
                    },
                    label = {
                        Text(
                            text = stringResource(R.string.saved_chart_unit_name_label),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    placeholder = {
                        Text(stringResource(R.string.saved_chart_unit_name_placeholder))
                    },
                    enabled = !isSaving,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = stringResource(R.string.saved_chart_detailed_unit_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    unitOptions.forEach { unit ->
                        FilterChip(
                            selected = selectedDetailedUnit == unit,
                            onClick = {
                                if (!isSaving) {
                                    selectedDetailedUnit = unit
                                }
                            },
                            label = { Text(AppLocaleHelper.localizeDetailedUnit(context, unit)) }
                        )
                    }
                }

                NumericOutlinedTextField(
                    value = detailedAmount,
                    onValueChange = {
                        detailedAmount = it
                        saveError = null
                    },
                    label = {
                        Text(
                            text = stringResource(
                                R.string.saved_chart_amount_per_unit_label,
                                unitPreview,
                                localizedDetailedUnit
                            ),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    suffix = { Text(localizedDetailedUnit) },
                    enabled = !isSaving,
                    keyboardType = KeyboardType.Decimal,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = stringResource(
                        R.string.saved_chart_nutrition_per_basis,
                        PortionRatioEngine.formatQuantity(currentBasisAmount),
                        localizedDetailedUnit
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !isSaving) {
                            linkMacrosToCalories = !linkMacrosToCalories
                        },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = linkMacrosToCalories,
                        enabled = !isSaving,
                        onCheckedChange = { linkMacrosToCalories = it }
                    )
                    Text(
                        text = stringResource(R.string.saved_chart_link_macros_label),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumericOutlinedTextField(
                        value = calories,
                        onValueChange = {
                            calories = it
                            updateMacrosFromCalories(it)
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.saved_chart_calories_label),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        enabled = !isSaving,
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.weight(1f)
                    )
                    NumericOutlinedTextField(
                        value = protein,
                        onValueChange = {
                            protein = it
                            updateCaloriesFromMacros(it, carbs, fat)
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.saved_chart_protein_label),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        enabled = !isSaving,
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumericOutlinedTextField(
                        value = carbs,
                        onValueChange = {
                            carbs = it
                            updateCaloriesFromMacros(protein, it, fat)
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.saved_chart_carbs_label),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        enabled = !isSaving,
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.weight(1f)
                    )
                    NumericOutlinedTextField(
                        value = fat,
                        onValueChange = {
                            fat = it
                            updateCaloriesFromMacros(protein, carbs, it)
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.saved_chart_fat_label),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        enabled = !isSaving,
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (needsTranslationOnSave) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .size(16.dp)
                            )
                            Text(
                                text = stringResource(
                                    if (isBuiltInMode) {
                                        R.string.saved_chart_translate_note_builtin
                                    } else {
                                        R.string.saved_chart_translate_note_byok
                                    }
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                if (saveError != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = saveError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            if (saveErrorNeedsAiSettings) {
                                OutlinedButton(
                                    onClick = onOpenAiSettings,
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(stringResource(R.string.nav_settings))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isSaving,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = {
                        isSaving = true
                        saveError = null
                        saveErrorNeedsAiSettings = false
                        val dAmt = detailedAmount.replace(',', '.').toDoubleOrNull()
                        val cal = if (calories.isBlank()) 0.0 else calories.replace(',', '.').toDoubleOrNull()
                        val p = if (protein.isBlank()) 0.0 else protein.replace(',', '.').toDoubleOrNull()
                        val c = if (carbs.isBlank()) 0.0 else carbs.replace(',', '.').toDoubleOrNull()
                        val f = if (fat.isBlank()) 0.0 else fat.replace(',', '.').toDoubleOrNull()

                        onSubmit(foodName, friendlyUnit, dAmt, selectedDetailedUnit, cal, p, c, f) { outcome ->
                            isSaving = false
                            when (outcome) {
                                is SavedFoodSaveOutcome.Success -> onDismiss()
                                is SavedFoodSaveOutcome.Error -> {
                                    saveError = outcome.message
                                    saveErrorNeedsAiSettings = outcome.needsAiSettings
                                }
                            }
                        }
                    },
                    enabled = !isSaving,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (needsTranslationOnSave) {
                                stringResource(R.string.saved_chart_translating_saving)
                            } else {
                                stringResource(R.string.action_save)
                            },
                            maxLines = 1,
                            softWrap = false
                        )
                    } else {
                        Text(stringResource(R.string.action_save))
                    }
                }
            }
        }
    )
}

package com.omadometer.app.ui.weight

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omadometer.app.R
import com.omadometer.app.data.preferences.AppSettings
import com.omadometer.app.domain.logic.BmiCategory
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.UserProfileConfig
import com.omadometer.app.ui.components.WeighInDialog
import java.time.LocalDate
import kotlin.math.min

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BmiOverviewScreen(
    weightKg: Double?,
    heightCm: Double?,
    settings: AppSettings,
    onBack: () -> Unit,
    onSaveWeighIn: (weightKg: Double, date: LocalDate, minutesOfDay: Int, updatedProfile: UserProfileConfig) -> Unit,
    statusMessage: String? = null,
    statusMessageId: Long = 0L,
    onDismissStatusMessage: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isSystem24Hour = DateFormat.is24HourFormat(context)
    val isImperial = UnitConverter.isImperial(settings.measurementUnit)
    var showWeighInDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusMessageId, statusMessage) {
        if (!statusMessage.isNullOrBlank()) {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(statusMessage, duration = SnackbarDuration.Long)
            onDismissStatusMessage()
        }
    }

    val bmiValue = remember(weightKg, heightCm) {
        if (weightKg != null) UnitConverter.computeBmi(weightKg, heightCm) else null
    }
    val activeCategory = remember(bmiValue) {
        bmiValue?.let(BmiCategory::fromBmi)
    }

    if (showWeighInDialog) {
        WeighInDialog(
            existingProfile = settings.userProfile,
            isImperial = isImperial,
            timeFormat = settings.timeFormat,
            dateFormat = settings.dateFormat,
            isSystem24Hour = isSystem24Hour,
            onDismiss = { showWeighInDialog = false },
            onSave = { newWeightKg, date, minutes, updatedProfile ->
                showWeighInDialog = false
                onSaveWeighIn(newWeightKg, date, minutes, updatedProfile)
            }
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.bmi_screen_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (weightKg != null && bmiValue != null && activeCategory != null) {
                        val bmiText = UnitConverter.formatBmi(context, weightKg, heightCm).orEmpty()
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = activeCategory.color.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, activeCategory.color.copy(alpha = 0.6f))
                        ) {
                            Text(
                                text = bmiText,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = activeCategory.color,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(380.dp)
                    ) {
                        BmiNestedSilhouetteCanvas(
                            activeCategory = activeCategory,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (activeCategory == null) {
                            Text(
                                text = "?",
                                fontSize = 56.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 108.dp)
                            )
                        }
                    }
                }
            }

            if (activeCategory != null) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = activeCategory.color.copy(alpha = 0.12f),
                    border = BorderStroke(1.5.dp, activeCategory.color.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(activeCategory.color)
                            )
                            Text(
                                text = stringResource(activeCategory.labelRes),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = activeCategory.color,
                                textAlign = TextAlign.Center
                            )
                        }

                        Text(
                            text = stringResource(activeCategory.rangeRes),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        BmiSpectrumBar(
                            activeCategory = activeCategory,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        )
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.bmi_missing_info),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        FilledTonalButton(
                            onClick = { showWeighInDialog = true },
                            modifier = Modifier.height(44.dp),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_weigh_in), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BmiSpectrumBar(
    activeCategory: BmiCategory?,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BmiCategory.entries.forEach { category ->
            val isActive = category == activeCategory
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(if (isActive) 12.dp else 8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(category.color.copy(alpha = if (isActive) 1f else 0.35f))
                    .then(
                        if (isActive) {
                            Modifier.border(
                                width = 1.5.dp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(6.dp)
                            )
                        } else {
                            Modifier
                        }
                    )
            )
        }
    }
}

/**
 * Draws 6 original, concentric human outline silhouettes using smooth symmetric
 * cubic Bezier curves. Outer tiers strictly enclose inner tiers so all 6 BMI
 * ranges remain visible behind and around the highlighted active category.
 */
@Composable
private fun BmiNestedSilhouetteCanvas(
    activeCategory: BmiCategory?,
    modifier: Modifier = Modifier
) {
    val neutralColor = MaterialTheme.colorScheme.onSurface
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val aspect = 0.78f
        val unitH = min(h * 0.96f, (w * 0.96f) / aspect)
        val cx = w / 2f
        val topY = (h - unitH) / 2f

        val paths = BmiCategory.entries.map { category ->
            category to buildHumanOutlinePath(cx = cx, topY = topY, s = unitH, tier = category.tierIndex)
        }

        // Pass 1: Draw all inactive silhouettes colorless and translucent from outermost to innermost
        val inactiveFillAlpha = if (activeCategory == null) 0.035f else 0.025f
        val inactiveStrokeAlpha = if (activeCategory == null) 0.22f else 0.15f
        for (i in paths.lastIndex downTo 0) {
            val (category, path) = paths[i]
            if (category == activeCategory) continue
            drawPath(
                path = path,
                color = neutralColor.copy(alpha = inactiveFillAlpha)
            )
            drawPath(
                path = path,
                color = neutralColor.copy(alpha = inactiveStrokeAlpha),
                style = Stroke(
                    width = 1.2.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }

        // Pass 2: Highlight the active BMI category on top with a soft glow and bold outline
        if (activeCategory != null) {
            val activePath = paths[activeCategory.tierIndex].second
            drawPath(
                path = activePath,
                color = activeCategory.color.copy(alpha = 0.36f),
                style = Stroke(
                    width = 8.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
            drawPath(
                path = activePath,
                color = activeCategory.color.copy(alpha = 0.48f)
            )
            drawPath(
                path = activePath,
                color = activeCategory.color,
                style = Stroke(
                    width = 3.6.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }
}

private fun buildHumanOutlinePath(
    cx: Float,
    topY: Float,
    s: Float,
    tier: Int
): Path {
    // Shift every tier one step thinner (-1..4) to add a slimmer Underweight outline and drop the widest tier
    val t = (tier - 1).toFloat()

    // Normalized landmarks shared across all 6 tiers (strictly nested as t increases -1 -> 4)
    val headTopY = 0.030f
    val headMidY = 0.090f
    val headRx = 0.062f + t * 0.002f
    val chinY = 0.148f
    val neckX = 0.029f + t * 0.006f
    val neckBaseY = 0.178f

    val shoulderX = 0.122f + t * 0.022f
    val shoulderY = 0.210f
    val deltoidX = 0.160f + t * 0.031f
    val deltoidY = 0.270f
    val elbowOutX = 0.184f + t * 0.029f
    val elbowY = 0.388f
    val wristOutX = 0.205f + t * 0.026f
    val wristY = 0.502f
    val handCenterX = 0.198f + t * 0.025f
    val handTipY = 0.562f
    val wristInX = 0.178f + t * 0.025f
    val forearmInX = 0.156f + t * 0.026f
    val armpitX = 0.102f + t * 0.024f
    val armpitY = 0.304f

    val waistX = 0.086f + t * 0.027f
    val waistY = 0.415f
    val hipX = 0.108f + t * 0.027f
    val hipY = 0.520f
    val thighOutX = 0.104f + t * 0.026f
    val thighY = 0.618f
    val kneeOutX = 0.082f + t * 0.017f
    val kneeY = 0.728f
    val calfOutX = 0.086f + t * 0.018f
    val calfY = 0.822f
    val ankleOutX = 0.062f + t * 0.009f
    val ankleY = 0.916f
    val footOutX = 0.094f + t * 0.010f
    val footSoleY = 0.966f
    val footInX = 0.034f - t * 0.003f
    val ankleInX = 0.032f - t * 0.003f
    val calfInX = 0.036f - t * 0.004f
    val kneeInX = 0.030f - t * 0.004f
    val thighInX = 0.016f - t * 0.002f
    val crotchY = 0.568f + t * 0.003f

    fun px(x: Float) = cx + x * s
    fun py(y: Float) = topY + y * s

    return Path().apply {
        // Start at top center of head
        moveTo(px(0f), py(headTopY))

        // Right side: head -> jaw -> neck
        cubicTo(
            px(headRx * 0.78f), py(headTopY),
            px(headRx), py(headTopY + 0.028f),
            px(headRx), py(headMidY)
        )
        cubicTo(
            px(headRx), py(headMidY + 0.038f),
            px(neckX * 1.35f), py(chinY),
            px(neckX), py(neckBaseY)
        )

        // Right shoulder -> outer arm -> hand
        cubicTo(
            px(shoulderX * 0.55f), py(neckBaseY + 0.012f),
            px(shoulderX * 0.95f), py(shoulderY - 0.010f),
            px(shoulderX), py(shoulderY)
        )
        cubicTo(
            px(shoulderX + 0.028f), py(shoulderY + 0.014f),
            px(deltoidX), py(deltoidY - 0.022f),
            px(deltoidX), py(deltoidY)
        )
        cubicTo(
            px(deltoidX + 0.008f), py(deltoidY + 0.045f),
            px(elbowOutX), py(elbowY - 0.035f),
            px(elbowOutX), py(elbowY)
        )
        cubicTo(
            px(elbowOutX + 0.010f), py(elbowY + 0.045f),
            px(wristOutX), py(wristY - 0.030f),
            px(wristOutX), py(wristY)
        )
        cubicTo(
            px(wristOutX + 0.010f), py(wristY + 0.030f),
            px(handCenterX + 0.018f), py(handTipY),
            px(handCenterX), py(handTipY)
        )

        // Right inner hand -> inner arm -> armpit
        cubicTo(
            px(handCenterX - 0.018f), py(handTipY),
            px(wristInX - 0.008f), py(wristY + 0.028f),
            px(wristInX), py(wristY)
        )
        cubicTo(
            px(wristInX - 0.008f), py(wristY - 0.038f),
            px(forearmInX), py(elbowY + 0.035f),
            px(forearmInX), py(elbowY)
        )
        cubicTo(
            px(forearmInX - 0.008f), py(elbowY - 0.042f),
            px(armpitX + 0.018f), py(armpitY + 0.020f),
            px(armpitX), py(armpitY)
        )

        // Right torso -> hip -> outer leg -> foot
        cubicTo(
            px(waistX + 0.006f), py(armpitY + 0.045f),
            px(waistX), py(waistY - 0.030f),
            px(waistX), py(waistY)
        )
        cubicTo(
            px(waistX), py(waistY + 0.045f),
            px(hipX), py(hipY - 0.042f),
            px(hipX), py(hipY)
        )
        cubicTo(
            px(hipX), py(hipY + 0.045f),
            px(thighOutX), py(thighY - 0.035f),
            px(thighOutX), py(thighY)
        )
        cubicTo(
            px(thighOutX - 0.006f), py(thighY + 0.052f),
            px(kneeOutX + 0.004f), py(kneeY - 0.036f),
            px(kneeOutX), py(kneeY)
        )
        cubicTo(
            px(kneeOutX + 0.004f), py(kneeY + 0.038f),
            px(calfOutX), py(calfY - 0.034f),
            px(calfOutX), py(calfY)
        )
        cubicTo(
            px(calfOutX - 0.004f), py(calfY + 0.042f),
            px(ankleOutX + 0.003f), py(ankleY - 0.025f),
            px(ankleOutX), py(ankleY)
        )
        cubicTo(
            px(ankleOutX + 0.008f), py(ankleY + 0.024f),
            px(footOutX), py(footSoleY - 0.022f),
            px(footOutX), py(footSoleY - 0.006f)
        )
        cubicTo(
            px(footOutX), py(footSoleY),
            px(footInX), py(footSoleY),
            px(footInX), py(footSoleY - 0.008f)
        )

        // Right inner leg -> crotch
        lineTo(px(ankleInX), py(ankleY))
        cubicTo(
            px(calfInX), py(calfY + 0.038f),
            px(calfInX), py(calfY - 0.036f),
            px(kneeInX), py(kneeY)
        )
        cubicTo(
            px(kneeInX), py(kneeY - 0.048f),
            px(thighInX + 0.006f), py(crotchY + 0.060f),
            px(0f), py(crotchY)
        )

        // Left side (exact horizontal mirror back to top center of head)
        cubicTo(
            px(-(thighInX + 0.006f)), py(crotchY + 0.060f),
            px(-kneeInX), py(kneeY - 0.048f),
            px(-kneeInX), py(kneeY)
        )
        cubicTo(
            px(-calfInX), py(calfY - 0.036f),
            px(-calfInX), py(calfY + 0.038f),
            px(-ankleInX), py(ankleY)
        )
        lineTo(px(-footInX), py(footSoleY - 0.008f))
        cubicTo(
            px(-footInX), py(footSoleY),
            px(-footOutX), py(footSoleY),
            px(-footOutX), py(footSoleY - 0.006f)
        )
        cubicTo(
            px(-footOutX), py(footSoleY - 0.022f),
            px(-(ankleOutX + 0.008f)), py(ankleY + 0.024f),
            px(-ankleOutX), py(ankleY)
        )
        cubicTo(
            px(-(ankleOutX + 0.003f)), py(ankleY - 0.025f),
            px(-(calfOutX - 0.004f)), py(calfY + 0.042f),
            px(-calfOutX), py(calfY)
        )
        cubicTo(
            px(-calfOutX), py(calfY - 0.034f),
            px(-(kneeOutX + 0.004f)), py(kneeY + 0.038f),
            px(-kneeOutX), py(kneeY)
        )
        cubicTo(
            px(-(kneeOutX + 0.004f)), py(kneeY - 0.036f),
            px(-(thighOutX - 0.006f)), py(thighY + 0.052f),
            px(-thighOutX), py(thighY)
        )
        cubicTo(
            px(-thighOutX), py(thighY - 0.035f),
            px(-hipX), py(hipY + 0.045f),
            px(-hipX), py(hipY)
        )
        cubicTo(
            px(-hipX), py(hipY - 0.042f),
            px(-waistX), py(waistY + 0.045f),
            px(-waistX), py(waistY)
        )
        cubicTo(
            px(-waistX), py(waistY - 0.030f),
            px(-(waistX + 0.006f)), py(armpitY + 0.045f),
            px(-armpitX), py(armpitY)
        )
        cubicTo(
            px(-(armpitX + 0.018f)), py(armpitY + 0.020f),
            px(-(forearmInX - 0.008f)), py(elbowY - 0.042f),
            px(-forearmInX), py(elbowY)
        )
        cubicTo(
            px(-forearmInX), py(elbowY + 0.035f),
            px(-(wristInX - 0.008f)), py(wristY - 0.038f),
            px(-wristInX), py(wristY)
        )
        cubicTo(
            px(-(wristInX - 0.008f)), py(wristY + 0.028f),
            px(-(handCenterX - 0.018f)), py(handTipY),
            px(-handCenterX), py(handTipY)
        )
        cubicTo(
            px(-(handCenterX + 0.018f)), py(handTipY),
            px(-(wristOutX + 0.010f)), py(wristY + 0.030f),
            px(-wristOutX), py(wristY)
        )
        cubicTo(
            px(-wristOutX), py(wristY - 0.030f),
            px(-(elbowOutX + 0.010f)), py(elbowY + 0.045f),
            px(-elbowOutX), py(elbowY)
        )
        cubicTo(
            px(-elbowOutX), py(elbowY - 0.035f),
            px(-(deltoidX + 0.008f)), py(deltoidY + 0.045f),
            px(-deltoidX), py(deltoidY)
        )
        cubicTo(
            px(-deltoidX), py(deltoidY - 0.022f),
            px(-(shoulderX + 0.028f)), py(shoulderY + 0.014f),
            px(-shoulderX), py(shoulderY)
        )
        cubicTo(
            px(-(shoulderX * 0.95f)), py(shoulderY - 0.010f),
            px(-(shoulderX * 0.55f)), py(neckBaseY + 0.012f),
            px(-neckX), py(neckBaseY)
        )
        cubicTo(
            px(-(neckX * 1.35f)), py(chinY),
            px(-headRx), py(headMidY + 0.038f),
            px(-headRx), py(headMidY)
        )
        cubicTo(
            px(-headRx), py(headTopY + 0.028f),
            px(-(headRx * 0.78f)), py(headTopY),
            px(0f), py(headTopY)
        )

        close()
    }
}

package com.omadometer.app.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.omadometer.app.BuildConfig
import com.omadometer.app.R

private data class HelpTopic(
    val title: String,
    val summary: String,
    val icon: ImageVector,
    val body: String
)

@Composable
private fun rememberHelpTopics(): List<HelpTopic> = listOf(
    HelpTopic(
        title = stringResource(R.string.help_topic1_title),
        summary = stringResource(
            if (BuildConfig.IS_PLAY_DISTRIBUTION) {
                R.string.help_topic1_summary_play
            } else {
                R.string.help_topic1_summary
            }
        ),
        icon = Icons.Default.Key,
        body = stringResource(
            if (BuildConfig.IS_PLAY_DISTRIBUTION) {
                R.string.help_topic1_body_play
            } else {
                R.string.help_topic1_body
            }
        )
    ),
    HelpTopic(
        title = stringResource(R.string.help_topic2_title),
        summary = stringResource(R.string.help_topic2_summary),
        icon = Icons.Default.Restaurant,
        body = stringResource(R.string.help_topic2_body)
    ),
    HelpTopic(
        title = stringResource(R.string.help_topic3_title),
        summary = stringResource(R.string.help_topic3_summary),
        icon = Icons.Default.Tune,
        body = stringResource(R.string.help_topic3_body)
    ),
    HelpTopic(
        title = stringResource(R.string.help_topic4_title),
        summary = stringResource(R.string.help_topic4_summary),
        icon = Icons.Default.TableChart,
        body = stringResource(R.string.help_topic4_body)
    ),
    HelpTopic(
        title = stringResource(R.string.help_topic5_title),
        summary = stringResource(R.string.help_topic5_summary),
        icon = Icons.Default.LocalFireDepartment,
        body = stringResource(R.string.help_topic5_body)
    ),
    HelpTopic(
        title = stringResource(R.string.help_topic6_title),
        summary = stringResource(R.string.help_topic6_summary),
        icon = Icons.Default.MonitorWeight,
        body = stringResource(R.string.help_topic6_body)
    ),
    HelpTopic(
        title = stringResource(R.string.help_topic7_title),
        summary = stringResource(R.string.help_topic7_summary),
        icon = Icons.Default.AutoAwesome,
        body = stringResource(R.string.help_topic7_body)
    ),
    HelpTopic(
        title = stringResource(R.string.help_topic8_title),
        summary = stringResource(R.string.help_topic8_summary),
        icon = Icons.Default.Schedule,
        body = stringResource(R.string.help_topic8_body)
    ),
    HelpTopic(
        title = stringResource(R.string.help_topic9_title),
        summary = stringResource(R.string.help_topic9_summary),
        icon = Icons.Default.CalendarMonth,
        body = stringResource(R.string.help_topic9_body)
    ),
    HelpTopic(
        title = stringResource(
            if (BuildConfig.IS_PLAY_DISTRIBUTION) {
                R.string.help_topic10_title_play
            } else {
                R.string.help_topic10_title
            }
        ),
        summary = stringResource(
            if (BuildConfig.IS_PLAY_DISTRIBUTION) {
                R.string.help_topic10_summary_play
            } else {
                R.string.help_topic10_summary
            }
        ),
        icon = Icons.Default.Settings,
        body = stringResource(
            if (BuildConfig.IS_PLAY_DISTRIBUTION) {
                R.string.help_topic10_body_play
            } else {
                R.string.help_topic10_body
            }
        )
    ),
    HelpTopic(
        title = stringResource(R.string.help_topic11_title),
        summary = stringResource(R.string.help_topic11_summary),
        icon = Icons.Default.AutoAwesome,
        body = stringResource(R.string.help_topic11_body)
    ),
    HelpTopic(
        title = stringResource(R.string.help_topic12_title),
        summary = stringResource(R.string.help_topic12_summary),
        icon = Icons.Default.Backup,
        body = stringResource(R.string.help_topic12_body)
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val helpTopics = rememberHelpTopics()
    val expandedStates = remember {
        mutableStateMapOf<Int, Boolean>().apply {
            put(0, true)
        }
    }
    val allExpanded = helpTopics.indices.all { expandedStates[it] == true }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.help_screen_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    OutlinedButton(
                        onClick = {
                            val target = !allExpanded
                            helpTopics.indices.forEach { idx ->
                                expandedStates[idx] = target
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Text(
                            text = stringResource(
                                if (allExpanded) R.string.help_collapse_all else R.string.help_expand_all
                            ),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    text = stringResource(R.string.help_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            itemsIndexed(helpTopics) { index, topic ->
                val isExpanded = expandedStates[index] == true
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expandedStates[index] = !isExpanded }
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = topic.icon,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = topic.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (!isExpanded) {
                                        Text(
                                            text = topic.summary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = stringResource(
                                    if (isExpanded) R.string.action_collapse else R.string.action_expand
                                ),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        AnimatedVisibility(visible = isExpanded) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                HorizontalDivider()
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = topic.body,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
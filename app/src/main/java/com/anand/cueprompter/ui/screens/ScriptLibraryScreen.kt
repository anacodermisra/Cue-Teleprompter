package com.anand.cueprompter.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anand.cueprompter.data.PrompterSettings
import com.anand.cueprompter.data.ScriptItem
import com.anand.cueprompter.data.ScrollMode
import com.anand.cueprompter.ui.theme.CueColors

@Composable
fun ScriptLibraryScreen(
    scripts: List<ScriptItem>,
    searchQuery: String,
    settings: PrompterSettings,
    onSearchChange: (String) -> Unit,
    onCreateNew: () -> Unit,
    onEditScript: (ScriptItem) -> Unit,
    onDeleteScript: (ScriptItem) -> Unit,
    onLaunchStudio: (ScriptItem) -> Unit,
    onLaunchOverlay: (ScriptItem) -> Unit,
    onToggleScrollMode: () -> Unit
) {
    Scaffold(
        containerColor = CueColors.Background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = onCreateNew,
                containerColor = CueColors.Accent,
                contentColor = Color.Black,
                shape = CircleShape
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "New Script", modifier = Modifier.size(28.dp))
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(innerPadding)
                .padding(horizontal = 18.dp)
        ) {
            Spacer(modifier = Modifier.height(14.dp))

            // Top Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "CUE",
                        style = MaterialTheme.typography.headlineMedium,
                        letterSpacing = 1.5.sp
                    )
                    Text(
                        text = "${scripts.size} scripts • Unlimited length",
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                // Quick Voice-Follow / Speed Mode Pill
                Surface(
                    onClick = onToggleScrollMode,
                    color = CueColors.SurfaceElevated,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(
                        1.dp,
                        if (settings.scrollMode == ScrollMode.VOICE_FOLLOW) CueColors.VoiceGreen else CueColors.Border
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = if (settings.scrollMode == ScrollMode.VOICE_FOLLOW) {
                                CueColors.VoiceGreen
                            } else {
                                CueColors.TextSecondary
                            },
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (settings.scrollMode == ScrollMode.VOICE_FOLLOW) "Voice-Follow" else "Auto Speed",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = CueColors.TextPrimary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Search Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search scripts...", color = CueColors.TextSecondary) },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = CueColors.TextSecondary)
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = CueColors.TextSecondary)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = CueColors.Surface,
                    unfocusedContainerColor = CueColors.Surface,
                    focusedBorderColor = CueColors.Accent,
                    unfocusedBorderColor = CueColors.Border,
                    focusedTextColor = CueColors.TextPrimary,
                    unfocusedTextColor = CueColors.TextPrimary
                )
            )

            Spacer(modifier = Modifier.height(16.dp))

            if (scripts.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "No scripts yet",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Tap + to paste any script with zero character limits.",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 96.dp)
                ) {
                    items(scripts, key = { it.id }) { script ->
                        ScriptCard(
                            script = script,
                            wpm = settings.wpm,
                            onEdit = { onEditScript(script) },
                            onDelete = { onDeleteScript(script) },
                            onLaunchStudio = { onLaunchStudio(script) },
                            onLaunchOverlay = { onLaunchOverlay(script) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScriptCard(
    script: ScriptItem,
    wpm: Int,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onLaunchStudio: () -> Unit,
    onLaunchOverlay: () -> Unit
) {
    val estSec = script.estimatedSeconds(wpm)
    val estFormatted = if (estSec >= 60) "${estSec / 60}m ${estSec % 60}s" else "${estSec}s"

    Surface(
        color = CueColors.Surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, CueColors.Border),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onEdit() }
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = script.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row {
                    IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                        Icon(
                            Icons.Rounded.Edit,
                            contentDescription = "Edit",
                            tint = CueColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete",
                            tint = CueColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = script.body.ifBlank { "Empty script — tap to write or paste" },
                style = MaterialTheme.typography.bodyMedium,
                color = CueColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${script.wordCount} words • ~$estFormatted",
                    style = MaterialTheme.typography.labelMedium
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Floating Overlay Button (like Suflyor)
                    Surface(
                        onClick = onLaunchOverlay,
                        color = CueColors.SurfaceElevated,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CueColors.Border)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Layers,
                                contentDescription = "Float",
                                tint = CueColors.TextPrimary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Float",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = CueColors.TextPrimary
                            )
                        }
                    }

                    // Built-in Camera Studio Button
                    Surface(
                        onClick = onLaunchStudio,
                        color = CueColors.Accent,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Videocam,
                                contentDescription = "Record",
                                tint = Color.Black,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Prompt",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.Black
                            )
                        }
                    }
                }
            }
        }
    }
}

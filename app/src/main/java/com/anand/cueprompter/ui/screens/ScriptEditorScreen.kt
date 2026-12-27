package com.anand.cueprompter.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anand.cueprompter.data.ScriptItem
import com.anand.cueprompter.ui.theme.CueColors

@Composable
fun ScriptEditorScreen(
    initialScript: ScriptItem?,
    wpm: Int,
    onBack: () -> Unit,
    onSave: (title: String, body: String) -> Unit,
    onSaveAndPrompt: (title: String, body: String) -> Unit
) {
    var title by remember(initialScript?.id) { mutableStateOf(initialScript?.title ?: "") }
    var body by remember(initialScript?.id) { mutableStateOf(initialScript?.body ?: "") }

    val wordCount = remember(body) {
        body.trim().split(Regex("\\s+")).count { it.isNotBlank() }
    }
    val estSec = remember(wordCount, wpm) {
        if (wordCount == 0) 0 else (wordCount * 60) / wpm.coerceAtLeast(60)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CueColors.Background)
            .statusBarsPadding()
            .imePadding()
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = CueColors.TextPrimary
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = { onSave(title, body) },
                    color = CueColors.SurfaceElevated,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, tint = CueColors.TextPrimary)
                        Text("Save", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = CueColors.TextPrimary)
                    }
                }

                Surface(
                    onClick = { onSaveAndPrompt(title, body) },
                    color = CueColors.Accent,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Rounded.Videocam, contentDescription = null, tint = Color.Black)
                        Text("Prompt", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                    }
                }
            }
        }

        HorizontalDivider(color = CueColors.Border)

        // Title Field
        BasicTextField(
            value = title,
            onValueChange = { title = it },
            singleLine = true,
            cursorBrush = SolidColor(CueColors.Accent),
            textStyle = TextStyle(
                color = CueColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            decorationBox = { inner ->
                if (title.isEmpty()) {
                    Text(
                        "Script Title...",
                        color = CueColors.TextSecondary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                inner()
            }
        )

        HorizontalDivider(color = CueColors.Border.copy(alpha = 0.5f), modifier = Modifier.padding(horizontal = 20.dp))

        // Stats Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "$wordCount words • ${body.length} chars (No limit)",
                style = MaterialTheme.typography.labelMedium
            )
            Text(
                text = "~${estSec}s @ $wpm WPM",
                style = MaterialTheme.typography.labelMedium,
                color = CueColors.Accent
            )
        }

        // Unlimited Body Editor
        BasicTextField(
            value = body,
            onValueChange = { body = it },
            cursorBrush = SolidColor(CueColors.Accent),
            textStyle = TextStyle(
                color = CueColors.TextPrimary,
                fontSize = 17.sp,
                lineHeight = 26.sp
            ),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            decorationBox = { inner ->
                if (body.isEmpty()) {
                    Text(
                        "Paste or type your script here...\nNo character limits. Voice-Follow will track every word as you speak.",
                        color = CueColors.TextSecondary,
                        fontSize = 17.sp,
                        lineHeight = 26.sp
                    )
                }
                inner()
            }
        )
    }
}

package com.screenrecorderstudio.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.screenrecorderstudio.app.capture.CaptureQualityPolicy

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ResolutionSelectorBottomSheet(
    selectedMode: String,
    frameRate: Int = 30,
    include480p: Boolean = false,
    canSelect4k: Boolean = true,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding()
                .padding(start = 22.dp, end = 22.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Recording resolution",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                if (CaptureQualityPolicy.requiresHighQualityReward(selectedMode, frameRate)) {
                    AccessBadge(rewarded = true)
                }
            }
            ResolutionOption("Auto", entitlementSubtitle("Adaptive HD · balanced detail and storage use", "auto", frameRate), "auto", selectedMode, CaptureQualityPolicy.requiresHighQualityReward("auto", frameRate), onSelect)
            if (include480p) {
                ResolutionOption("480p", entitlementSubtitle("Smaller files and lower storage use", "480", frameRate), "480", selectedMode, CaptureQualityPolicy.requiresHighQualityReward("480", frameRate), onSelect)
            }
            ResolutionOption("720p", entitlementSubtitle("HD · smaller files and lower storage use", "720", frameRate), "720", selectedMode, CaptureQualityPolicy.requiresHighQualityReward("720", frameRate), onSelect)
            androidx.compose.material3.HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )
            ResolutionOption("1080p", entitlementSubtitle("Full HD · 2.25× the pixel detail of 720p", "1080", frameRate), "1080", selectedMode, CaptureQualityPolicy.requiresHighQualityReward("1080", frameRate), onSelect)
            ResolutionOption("2K", entitlementSubtitle("QHD · 1.8× the pixels of Full HD · may upscale, so source detail is unchanged", "2k", frameRate), "2k", selectedMode, CaptureQualityPolicy.requiresHighQualityReward("2k", frameRate), onSelect)
            ResolutionOption("4K", if (canSelect4k) entitlementSubtitle("UHD · 2.25× the pixel count of QHD", "4k", frameRate) else "Unavailable: this device needs at least 8 GB RAM and sufficient thermal headroom", "4k", selectedMode, canSelect4k && CaptureQualityPolicy.requiresHighQualityReward("4k", frameRate), onSelect, enabled = canSelect4k)
            Spacer(Modifier.size(8.dp))
        }
    }
}

@Composable
private fun ResolutionOption(
    title: String,
    subtitle: String,
    mode: String,
    selectedMode: String,
    requiresReward: Boolean,
    onSelect: (String) -> Unit,
    enabled: Boolean = true
) {
    val selected = selectedMode == mode
    Row(
        modifier = Modifier.fillMaxWidth()
            .animateContentSize()
            .clickable(enabled = enabled) { onSelect(mode) }
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                if (enabled) AccessBadge(rewarded = requiresReward)
            }
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AnimatedContent(
            targetState = selected,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "resolutionEntitlementIcon"
        ) { isSelected ->
            when {
                isSelected -> Icon(
                    Icons.Filled.Check,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary
                )
                else -> Spacer(Modifier.size(24.dp))
            }
        }
    }
}


private fun entitlementSubtitle(base: String, mode: String, frameRate: Int): String {
    val normalizedFrameRate = CaptureQualityPolicy.normalizeFrameRate(frameRate)
    return if (CaptureQualityPolicy.requiresHighQualityReward(mode, normalizedFrameRate)) {
        "$base · Watch an optional ad to unlock for this recording session"
    } else {
        "$base · Free at ${normalizedFrameRate} fps"
    }
}

@Composable
private fun AccessBadge(rewarded: Boolean) {
    val backgroundColor = if (rewarded) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
    val contentColor = if (rewarded) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Text(
        text = if (rewarded) "AD UNLOCK" else "FREE",
        modifier = Modifier.clip(RoundedCornerShape(50)).background(backgroundColor).padding(horizontal = 8.dp, vertical = 4.dp),
        color = contentColor,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold
    )
}
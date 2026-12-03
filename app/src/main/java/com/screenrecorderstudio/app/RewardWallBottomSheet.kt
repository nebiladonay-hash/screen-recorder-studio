package com.screenrecorderstudio.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RewardWallBottomSheet(
    feature: RewardFeature,
    status: RewardWallStatus,
    canContinueWithoutAd: Boolean = false,
    onContinueWithoutAd: () -> Unit = {},
    onWatchAd: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val snackbarHostState = remember { SnackbarHostState() }
    val isQualityUnlock = feature == RewardFeature.HIGH_QUALITY_CAPTURE
    val isCleanExport = feature == RewardFeature.CLEAN_EXPORT
    LaunchedEffect(status) {
        if (status == RewardWallStatus.SKIPPED && !isCleanExport) {
            snackbarHostState.showSnackbar("Ad skipped. Feature remains locked.")
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 24.dp)
                .animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (isQualityUnlock) "Unlock Pro Quality" else feature.title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close")
                }
            }
            Text(
                if (isQualityUnlock) {
                    "Watch a short video to unlock 1080p60 or 4K for this recording session."
                } else {
                    feature.benefit
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (isQualityUnlock) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BenefitLine("Record at 1080p60")
                    BenefitLine("Capture in 4K on supported devices")
                    BenefitLine("Unlock applies to this recording session")
                }
            }
            when (status) {
                RewardWallStatus.UNAVAILABLE -> Text(
                    when {
                        isCleanExport -> "A rewarded video is unavailable. Exporting with the watermark is still free; removing it remains locked."
                        canContinueWithoutAd -> "A rewarded video is unavailable. You can continue creating this GIF without an ad."
                        else -> "A rewarded video is unavailable right now. Your feature remains locked; please try again later."
                    },
                    color = if (canContinueWithoutAd) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
                RewardWallStatus.SKIPPED -> if (isCleanExport) Text(
                    "The ad was skipped. Clean export remains locked, but you can still export a watermarked copy for free.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
                else -> Unit
            }
            SnackbarHost(hostState = snackbarHostState)
            if ((status == RewardWallStatus.UNAVAILABLE || (status == RewardWallStatus.SKIPPED && isCleanExport)) && canContinueWithoutAd) {
                androidx.compose.material3.TextButton(
                    onClick = onContinueWithoutAd,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (isCleanExport) "Export with watermark · Free" else "Continue without ad")
                }
            }
            Button(
                onClick = onWatchAd,
                enabled = status != RewardWallStatus.LOADING && status != RewardWallStatus.SHOWING,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                AnimatedContent(
                    targetState = status,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "rewardActionState"
                ) { current ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (current == RewardWallStatus.LOADING) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.size(10.dp))
                            Text("Loading video…")
                        } else {
                            Text(if (current == RewardWallStatus.SHOWING) "Video in progress…" else "Watch Ad to Unlock")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BenefitLine(label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("✓", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.size(10.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

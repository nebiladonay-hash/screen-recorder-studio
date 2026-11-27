package com.screenrecorderstudio.app.legal

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private data class LegalAccordion(val title: String, val body: String)

@Composable
fun LegalScreen(
    onBack: () -> Unit,
    diagnosticsAvailable: Boolean,
    diagnosticsEnabled: Boolean,
    onDiagnosticsChanged: (Boolean) -> Unit,
    privacyOptionsRequired: Boolean,
    onShowPrivacyOptions: () -> Unit,
    privacyPolicyUrl: String,
    termsOfUseUrl: String
) {
    val context = LocalContext.current
    fun openHostedLink(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            Toast.makeText(context, "No browser is available to open this link.", Toast.LENGTH_LONG).show()
        }
    }

    val sections = listOf(
        LegalAccordion(
            "Privacy",
            "Recordings are saved on this device in Movies/Screen Recorder Studio. The app does not upload recordings or require an account. Google Mobile Ads and UMP may process ad request, device and consent data when ads are available; only Google's test app and rewarded ad IDs are configured in this build. Optional Sentry crash and ANR diagnostics remain off unless you explicitly enable them."
        ),
        LegalAccordion(
            "Permissions",
            "Android asks for screen-capture approval each time you start. Microphone access is optional and requested only when enabled before recording. Floating controls use the separate Display over other apps setting and appear only during an active recording. Notifications show the ongoing recording and Stop control."
        ),
        LegalAccordion(
            "Copyright",
            "Respect copyright, confidentiality and other people's consent. Some places require every participant's consent before recording conversations. Protected apps and secure surfaces remain protected; this app does not bypass DRM or recording restrictions."
        ),
        LegalAccordion(
            "Terms of Use",
            "Use Screen Recorder Studio only for lawful, authorized recording. Do not use it to harass, stalk, violate confidentiality, or redistribute copyrighted material without permission. Do not attempt to bypass DRM, secure surfaces, or platform recording restrictions. You are responsible for obtaining consent and all rights required for captured content. The software is provided as-is to the extent permitted by law; mandatory consumer rights remain unaffected. We may restrict access to the app for abuse or unlawful use."
        ),
        LegalAccordion(
            "Data & liability",
            "Delete videos from the app library or Android media apps. App-private settings are removed on uninstall; saved videos remain in shared storage until deleted. You are responsible for what you record and share. The app is provided as-is to the extent permitted by law; mandatory consumer rights are not limited."
        )
    )

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 20.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Privacy & terms", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            TextButton(onClick = onBack) { Text("Done") }
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    tonalElevation = 1.dp
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("TL;DR", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        Text(
                            "Your recordings stay on this device. Ads and optional diagnostics may send limited technical data. Please respect local laws.",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
            items(sections.size) { index ->
                LegalAccordionCard(sections[index])
            }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Optional diagnostics", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (diagnosticsAvailable) {
                                "Crash and ANR reports are off by default. When enabled, technical diagnostics are sent to Sentry. No recordings or screenshots are attached."
                            } else {
                                "Not configured in this build. No diagnostics are sent."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Share crash reports", style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = diagnosticsEnabled,
                                onCheckedChange = onDiagnosticsChanged,
                                enabled = diagnosticsAvailable
                            )
                        }
                        if (privacyOptionsRequired) {
                            TextButton(onClick = onShowPrivacyOptions) {
                                Text("Ad privacy options")
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = { openHostedLink(privacyPolicyUrl) },
                                enabled = privacyPolicyUrl.startsWith("https://")
                            ) { Text("Privacy policy") }
                            TextButton(
                                onClick = { openHostedLink(termsOfUseUrl) },
                                enabled = termsOfUseUrl.startsWith("https://")
                            ) { Text("Terms of use") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LegalAccordionCard(section: LegalAccordion) {
    var expanded by remember(section.title) { mutableStateOf(false) }
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "accordionChevron"
    )
    Card(
        modifier = Modifier.fillMaxWidth().animateContentSize(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    section.title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        Icons.Filled.ExpandMore,
                        contentDescription = if (expanded) "Collapse section" else "Expand section",
                        modifier = Modifier.rotate(rotation)
                    )
                }
            }
            AnimatedVisibility(visible = expanded) {
                Text(
                    section.body,
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

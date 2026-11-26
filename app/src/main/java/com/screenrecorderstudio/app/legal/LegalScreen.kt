package com.screenrecorderstudio.app.legal

import android.content.Intent
import android.net.Uri
import android.widget.Toast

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private data class LegalSection(val heading: String, val body: String)

private val privacySections = listOf(
    LegalSection("Data handled on this device", "Screen Recorder Studio processes screen video locally. Recordings are saved to Movies/Screen Recorder Studio using Android MediaStore. The app does not require an account or provide cloud recording upload."),
    LegalSection("Permissions", "Screen capture requires Android's MediaProjection approval for each recording session. Notification permission is requested so Android can show the ongoing recording indicator. Microphone permission is requested only when you enable microphone audio. When enabled, your microphone is recorded locally and added to the saved MP4; it is not uploaded by the app. Internal playback audio capture is not available in this build. Camera permission is not used. Overlay permission is optional: when you enable Floating controls, Android allows the app to display a small draggable Pause, Marker, and Stop controller over other apps while a screen recording is active."),
    LegalSection("Your files", "You can open or delete exported recordings using Android's media apps. App-private settings are removed when the app is uninstalled. Videos exported to shared MediaStore storage remain until you delete them."),
    LegalSection("Protected content", "Android and individual apps can prevent capture of protected or secure content. This app does not bypass those restrictions. Some applications' audio may also be unavailable for playback capture."),
    LegalSection("Network and third parties", "This build does not include advertising, account, or cloud-upload features. Optional Sentry crash and ANR diagnostics are disabled by default and activate only after a separate affirmative opt-in. If enabled and a Sentry DSN is configured for this build, crash and ANR events are transmitted to Sentry without screenshots, view hierarchies, user identity, request data, or file paths. The privacy notice and Play Data Safety answers must match the final configured SDK behavior."),
    LegalSection("Contact and changes", "A public contact address and hosted privacy-policy URL must be added before Play Store release. This in-app summary is not a substitute for a jurisdiction-specific legal review.")
)

private val termsSections = listOf(
    LegalSection("Lawful use", "Use the app only where you have the legal right to capture, use, store, and distribute the content. Obtain all consent required by applicable law before recording people or conversations."),
    LegalSection("Privacy and consent", "Do not use the app for stalking, harassment, intimidation, covert surveillance, or recording people where you lack the required permission. Acknowledging this notice does not obtain consent from anyone else."),
    LegalSection("Copyright and protected content", "You are responsible for respecting copyright, confidentiality, contractual restrictions, and intellectual-property rights. Do not attempt to bypass DRM, secure surfaces, or technical recording restrictions."),
    LegalSection("Your responsibility", "You are responsible for the recordings you make, how you use them, and where you share them. Check local laws and platform rules before publishing."),
    LegalSection("Availability and liability", "The app is provided during development and may contain defects, fail to capture, or produce incomplete files. To the extent permitted by mandatory law, the developer disclaims warranties and liability for indirect loss. Nothing here limits rights that cannot legally be limited."),
    LegalSection("Data and updates", "Recordings are stored locally in this build. You can remove exported files through Android media tools and remove app-private settings by uninstalling the app. Features, permissions, and these terms may change in later versions."),
    LegalSection("Third-party services", "Android system components and media applications handle capture approval, notifications, storage, and playback. Their own terms and privacy practices apply.")
)

@Composable
fun LegalScreen(
    onBack: () -> Unit,
    diagnosticsAvailable: Boolean,
    diagnosticsEnabled: Boolean,
    onDiagnosticsChanged: (Boolean) -> Unit,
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
    Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Privacy & terms", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            TextButton(onClick = onBack) { Text("Back") }
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            item {
                Text("Privacy policy", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Current development-build behavior", style = MaterialTheme.typography.bodySmall)
                TextButton(
                    onClick = { openHostedLink(privacyPolicyUrl) },
                    enabled = privacyPolicyUrl.startsWith("https://")
                ) { Text("Open hosted privacy policy") }
                TextButton(
                    onClick = { openHostedLink(termsOfUseUrl) },
                    enabled = termsOfUseUrl.startsWith("https://")
                ) { Text("Open hosted terms of use") }
                if (!privacyPolicyUrl.startsWith("https://") || !termsOfUseUrl.startsWith("https://")) {
                    Text("Hosted privacy policy and terms links are not configured in this build.", style = MaterialTheme.typography.bodySmall)
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Optional crash and ANR reports", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (diagnosticsAvailable) {
                            "Off by default. Enable to send crash and app-not-responding diagnostics to Sentry. Screen recordings, screenshots, view hierarchies, account identifiers, request data, and file paths are not attached. You can turn this off here at any time."
                        } else {
                            "Not configured in this build. No diagnostics are sent."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Share crash and ANR reports", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = diagnosticsEnabled,
                            onCheckedChange = onDiagnosticsChanged,
                            enabled = diagnosticsAvailable
                        )
                    }
                }
            }
            items(privacySections) { section ->
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(section.heading, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(section.body, style = MaterialTheme.typography.bodyMedium)
                }
            }
            item {
                Text("Terms of use", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            items(termsSections) { section ->
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(section.heading, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(section.body, style = MaterialTheme.typography.bodyMedium)
                }
            }
            item {
                Text("Release requirement: publish a complete privacy policy, add a valid contact address and policy URL, and obtain legal review before production distribution.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

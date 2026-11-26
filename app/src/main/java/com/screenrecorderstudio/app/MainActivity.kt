package com.screenrecorderstudio.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Accent = Color(0xFFE34B43)
private val Ink = Color(0xFF202124)
private val Muted = Color(0xFF74777B)
private val Canvas = Color(0xFFF6F6F4)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(
                primary = Accent,
                onPrimary = Color.White,
                background = Canvas,
                surface = Color.White,
                onSurface = Ink
            )) {
                RecorderHome()
            }
        }
    }
}

@Composable
private fun RecorderHome() {
    Surface(modifier = Modifier.fillMaxSize(), color = Canvas) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Screen Recorder Studio", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                    Text("Capture. Compose. Share.", fontSize = 13.sp, color = Muted)
                }
                Spacer(Modifier.weight(1f))
                Text("Settings", color = Muted, fontSize = 13.sp)
            }
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier.size(184.dp).background(Accent, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier.size(58.dp).background(Color.White, RoundedCornerShape(16.dp))
                )
            }
            Spacer(Modifier.height(22.dp))
            Text("Ready when you are", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Spacer(Modifier.height(8.dp))
            Text(
                "Your recordings are processed on this device.",
                fontSize = 14.sp,
                color = Muted
            )
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(16.dp)).padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Recent recordings", fontWeight = FontWeight.SemiBold, color = Ink)
                    Text("Your videos will appear here", fontSize = 12.sp, color = Muted)
                }
                Text("0", color = Accent, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

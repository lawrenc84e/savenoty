package com.lawrencedepp.savenoty

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Charcoal = Color(0xFF171B20)
private val Panel = Color(0xFF242B32)
private val Turquoise = Color(0xFF35C6B0)
private val PrimaryText = Color(0xFFF1F4F5)
private val MutedText = Color(0xFFAAB4BC)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                SaveNotyHome(
                    onEnableNotifications = {
                        startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    }
                )
            }
        }
    }
}

@Composable
private fun SaveNotyHome(onEnableNotifications: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Charcoal
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Charcoal)
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.Top
        ) {
            Text(
                text = "SaveNoty",
                color = Turquoise,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "مساحة آمنة لإشعاراتك",
                color = PrimaryText,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(24.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Panel, RoundedCornerShape(20.dp))
                    .padding(20.dp),
                horizontalAlignment = Alignment.End
            ) {
                Text("ابدأ بربط خدمة الإشعارات", color = PrimaryText, fontSize = 17.sp)
                Spacer(Modifier.height(8.dp))
                Text(
                    "يحتاج التطبيق إلى إذنك للوصول إلى الإشعارات وحفظها على هذا الجهاز.",
                    color = MutedText,
                    fontSize = 14.sp
                )
                Spacer(Modifier.height(18.dp))
                Button(
                    onClick = onEnableNotifications,
                    colors = ButtonDefaults.buttonColors(containerColor = Turquoise),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("فتح إعدادات الإشعارات", color = Charcoal)
                }
            }
        }
    }
}

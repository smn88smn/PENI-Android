package com.smn88smn.peni

import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

class MainActivity : ComponentActivity() {
    private var assistantStatus by mutableStateOf("در حال بررسی وضعیت دستیار…")

    private val roleRequest = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshAssistantStatus()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        refreshAssistantStatus()

        setContent {
            PeniTheme {
                PeniHome(
                    assistantStatus = assistantStatus,
                    onSetDefaultAssistant = ::requestAssistantRole,
                    onRefresh = ::refreshAssistantStatus
                )
            }
        }
    }

    private fun refreshAssistantStatus() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            assistantStatus = "این نسخه اندروید از نقش دستیار پیش‌فرض پشتیبانی نمی‌کند."
            return
        }
        val manager = getSystemService(RoleManager::class.java)
        assistantStatus = when {
            manager == null -> "مدیریت نقش دستیار در این رام در دسترس نیست."
            !manager.isRoleAvailable(RoleManager.ROLE_ASSISTANT) ->
                "رام فعلاً نقش دستیار را در اختیار PENI قرار نداده است."
            manager.isRoleHeld(RoleManager.ROLE_ASSISTANT) ->
                "PENI دستیار پیش‌فرض این دستگاه است."
            else -> "PENI هنوز دستیار پیش‌فرض نیست."
        }
    }

    private fun requestAssistantRole() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val manager = getSystemService(RoleManager::class.java) ?: return
        if (!manager.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
            assistantStatus = "نقش دستیار در این رام قابل انتخاب نیست."
            return
        }
        roleRequest.launch(manager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT))
    }
}

@Composable
private fun PeniTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFF8B9CFF),
            secondary = Color(0xFF63D7D2),
            background = Color(0xFF070910),
            surface = Color(0xFF111827)
        ),
        content = content
    )
}

@Composable
private fun PeniHome(
    assistantStatus: String,
    onSetDefaultAssistant: () -> Unit,
    onRefresh: () -> Unit
) {
    val background = Brush.verticalGradient(
        listOf(Color(0xFF10182B), Color(0xFF080B13), Color(0xFF05060A))
    )

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF070910)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(background)
                .padding(
                    top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
                    start = 22.dp,
                    end = 22.dp,
                    bottom = 24.dp
                )
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("PENI", fontSize = 25.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text("LOCAL AI ASSISTANT", fontSize = 9.sp, letterSpacing = 2.sp, color = Color(0xFF8996B8))
                    }
                    Box(
                        modifier = Modifier
                            .border(1.dp, Color(0xFF34415D), RoundedCornerShape(50))
                            .background(Color(0x44202B43), RoundedCornerShape(50))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text("OFFLINE CORE", fontSize = 10.sp, color = Color(0xFF9DE5DF))
                    }
                }

                Spacer(Modifier.height(62.dp))

                Box(contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .size(224.dp)
                            .blur(36.dp)
                            .background(Color(0x553C67FF), CircleShape)
                    )
                    Box(
                        modifier = Modifier
                            .size(196.dp)
                            .border(1.dp, Color(0xFF5269A7), CircleShape)
                            .background(
                                Brush.radialGradient(
                                    listOf(Color(0xFF273B70), Color(0xFF10182E), Color(0xFF0B0F1B))
                                ),
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("P", fontSize = 76.sp, fontWeight = FontWeight.Light, color = Color.White)
                            Text("READY", fontSize = 10.sp, letterSpacing = 4.sp, color = Color(0xFF9DE5DF))
                        }
                    }
                }

                Spacer(Modifier.height(28.dp))
                Text("سلام، من PENI هستم", fontSize = 23.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                Spacer(Modifier.height(8.dp))
                Text(
                    "دستیار هوشمند محلی تو",
                    fontSize = 14.sp,
                    color = Color(0xFF9AA7C4)
                )

                Spacer(Modifier.height(34.dp))

                StatusCard(assistantStatus)

                Spacer(Modifier.height(14.dp))

                Button(
                    onClick = onSetDefaultAssistant,
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF667FF5))
                ) {
                    Text("انتخاب PENI به‌عنوان دستیار پیش‌فرض", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }

                Spacer(Modifier.height(10.dp))

                Button(
                    onClick = onRefresh,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF1B2438),
                        contentColor = Color(0xFFDCE5FF)
                    )
                ) {
                    Text("بررسی دوباره وضعیت", fontSize = 13.sp)
                }

                Spacer(Modifier.weight(1f))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    FeatureLabel("◉", "صوت", "در توسعه")
                    FeatureLabel("✧", "هوش محلی", "در توسعه")
                    FeatureLabel("⌘", "فرمان‌ها", "در توسعه")
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    "PENI V0.1.0  •  BUILT FOR ANDROID 15",
                    fontSize = 9.sp,
                    letterSpacing = 1.2.sp,
                    color = Color(0xFF59647D),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun StatusCard(status: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, Color(0xFF2A3650), RoundedCornerShape(18.dp))
            .background(Color(0xAA111827), RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .background(Color(0xFF63D7D2), CircleShape)
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text("وضعیت سیستم", fontSize = 11.sp, color = Color(0xFF8996B8))
            Spacer(Modifier.height(4.dp))
            Text(status, fontSize = 12.sp, color = Color.White, lineHeight = 19.sp)
        }
    }
}

@Composable
private fun FeatureLabel(symbol: String, title: String, subtitle: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(symbol, fontSize = 23.sp, color = Color(0xFF8B9CFF))
        Text(title, fontSize = 12.sp, color = Color(0xFFE3E9F8))
        Text(subtitle, fontSize = 9.sp, color = Color(0xFF78849E))
    }
}


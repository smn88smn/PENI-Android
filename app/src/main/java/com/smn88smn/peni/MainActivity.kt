package com.smn88smn.peni

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat

private enum class PeniScreen { HOME, VOICE, LOCAL_AI, COMMANDS }

class MainActivity : ComponentActivity() {
    private var screen by mutableStateOf(PeniScreen.HOME)
    private var assistantStatus by mutableStateOf("در حال بررسی وضعیت دستیار…")
    private var voiceStatus by mutableStateOf("برای شروع، دکمه شنیدن را بزن.")
    private var recognizedText by mutableStateOf("")
    private var modelName by mutableStateOf("هنوز مدلی انتخاب نشده است")
    private var modelStatus by mutableStateOf("موتور اجرای مدل در مرحله بعد اضافه می‌شود.")
    private var speechRecognizer: SpeechRecognizer? = null

    private val roleRequest = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { refreshAssistantStatus() }

    private val audioPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startOfflineRecognition()
        else voiceStatus = "مجوز میکروفون داده نشد."
    }

    private val modelPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) importModel(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        refreshAssistantStatus()
        val savedUri = getSharedPreferences("peni_settings", MODE_PRIVATE).getString("model_uri", null)
        if (savedUri != null) {
            modelName = getSharedPreferences("peni_settings", MODE_PRIVATE)
                .getString("model_name", "فایل مدل انتخاب شده") ?: "فایل مدل انتخاب شده"
            modelStatus = "فایل ثبت شده است؛ هنوز به موتور اجرا متصل نیست."
        }
        setContent {
            PeniTheme {
                PeniApp(
                    screen = screen,
                    assistantStatus = assistantStatus,
                    voiceStatus = voiceStatus,
                    recognizedText = recognizedText,
                    modelName = modelName,
                    modelStatus = modelStatus,
                    onNavigate = { screen = it },
                    onSetDefaultAssistant = ::requestAssistantRole,
                    onRefresh = ::refreshAssistantStatus,
                    onStartVoice = ::requestVoice,
                    onChooseModel = { modelPicker.launch(arrayOf("*/*")) },
                    onOpenSettings = { openSystemSettings() },
                    onOpenDialer = { openDialer() },
                    onOpenAppInfo = { openAppInfo() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshAssistantStatus()
    }

    private fun refreshAssistantStatus() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            assistantStatus = "این نسخه اندروید نقش دستیار پیش‌فرض را پشتیبانی نمی‌کند."
            return
        }
        val manager = getSystemService(RoleManager::class.java)
        assistantStatus = when {
            manager == null -> "مدیریت نقش دستیار در این رام در دسترس نیست."
            !manager.isRoleAvailable(RoleManager.ROLE_ASSISTANT) ->
                "رام فعلاً نقش دستیار را برای برنامه‌ها ارائه نمی‌کند."
            manager.isRoleHeld(RoleManager.ROLE_ASSISTANT) ->
                "PENI دستیار پیش‌فرض این دستگاه است."
            else -> "PENI هنوز دستیار پیش‌فرض نیست."
        }
    }

    private fun requestAssistantRole() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Toast.makeText(this, "نیاز به Android 10 یا بالاتر است.", Toast.LENGTH_LONG).show()
            return
        }
        val manager = getSystemService(RoleManager::class.java)
        if (manager == null || !manager.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
            assistantStatus = "این رام نقش دستیار را در اختیار PENI قرار نمی‌دهد."
            Toast.makeText(this, assistantStatus, Toast.LENGTH_LONG).show()
            return
        }
        if (manager.isRoleHeld(RoleManager.ROLE_ASSISTANT)) {
            Toast.makeText(this, "PENI از قبل دستیار پیش‌فرض است.", Toast.LENGTH_SHORT).show()
            return
        }
        roleRequest.launch(manager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT))
    }

    private fun requestVoice() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            voiceStatus = "تشخیص گفتار کاملاً آفلاین در این نسخه اندروید قابل درخواست نیست."
            return
        }
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            voiceStatus = "موتور تشخیص گفتار آفلاین فارسی روی دستگاه در دسترس نیست."
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) {
            audioPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        startOfflineRecognition()
    }

    private fun startOfflineRecognition() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            !SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            voiceStatus = "موتور تشخیص گفتار آفلاین در دسترس نیست."
            return
        }
        try {
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { voiceStatus = "گوش می‌دهم…"}
                override fun onBeginningOfSpeech() { voiceStatus = "صدای شما دریافت شد…"}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { voiceStatus = "در حال پردازش آفلاین…"}
                override fun onError(error: Int) {
                    voiceStatus = when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "مجوز میکروفون کافی نیست."
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "زبان فارسی برای موتور آفلاین نصب یا پشتیبانی نمی‌شود."
                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "بسته زبان فارسی آفلاین در دسترس نیست."
                        SpeechRecognizer.ERROR_NO_MATCH -> "گفتار واضحی تشخیص داده نشد؛ دوباره تلاش کن."
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "موتور گفتار مشغول است؛ چند لحظه بعد تلاش کن."
                        else -> "تشخیص گفتار انجام نشد. کد خطا: $error"
                    }
                }
                override fun onResults(results: Bundle?) {
                    recognizedText = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty()
                    voiceStatus = if (recognizedText.isBlank()) "گفتاری تشخیص داده نشد."
                        else "گفتار با موتور آفلاین دریافت شد."
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            }
            voiceStatus = "در حال آماده‌سازی میکروفون…"
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            voiceStatus = "راه‌اندازی موتور گفتار ناموفق بود: ${e.message ?: "خطای نامشخص"}"
        }
    }

    private fun importModel(uri: Uri) {
        val name = queryDisplayName(uri) ?: "فایل انتخاب‌شده"
        if (!name.lowercase().endsWith(".gguf")) {
            modelStatus = "فایل انتخاب شد، اما پسوند آن GGUF نیست. یک فایل .gguf انتخاب کن."
            return
        }
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {}
        getSharedPreferences("peni_settings", MODE_PRIVATE).edit()
            .putString("model_uri", uri.toString())
            .putString("model_name", name)
            .apply()
        modelName = name
        modelStatus = "فایل مدل ثبت شد؛ اجرای مدل محلی هنوز در این نسخه فعال نیست."
    }

    private fun queryDisplayName(uri: Uri): String? {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) return cursor.getString(index)
                }
            }
        return null
    }

    private fun openSystemSettings() {
        runCatching { startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) }
            .onFailure { Toast.makeText(this, "باز کردن تنظیمات ممکن نشد.", Toast.LENGTH_SHORT).show() }
    }

    private fun openDialer() {
        runCatching { startActivity(Intent(Intent.ACTION_DIAL)) }
            .onFailure { Toast.makeText(this, "باز کردن شماره‌گیر ممکن نشد.", Toast.LENGTH_SHORT).show() }
    }

    private fun openAppInfo() {
        runCatching {
            startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:$packageName")))
        }
    }

    override fun onDestroy() {
        speechRecognizer?.destroy()
        speechRecognizer = null
        super.onDestroy()
    }
}

@Composable
private fun PeniTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFF8798FF),
            secondary = Color(0xFF63D7D2),
            background = Color(0xFF070910),
            surface = Color(0xFF111827)
        ),
        content = content
    )
}

@Composable
private fun PeniApp(
    screen: PeniScreen,
    assistantStatus: String,
    voiceStatus: String,
    recognizedText: String,
    modelName: String,
    modelStatus: String,
    onNavigate: (PeniScreen) -> Unit,
    onSetDefaultAssistant: () -> Unit,
    onRefresh: () -> Unit,
    onStartVoice: () -> Unit,
    onChooseModel: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDialer: () -> Unit,
    onOpenAppInfo: () -> Unit
) {
    val title = when (screen) {
        PeniScreen.HOME -> "PENI"
        PeniScreen.VOICE -> "صوت و مکالمه"
        PeniScreen.LOCAL_AI -> "هوش محلی"
        PeniScreen.COMMANDS -> "فرمان‌های دستگاه"
    }
    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF070910)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF10182B), Color(0xFF070910), Color(0xFF05060A))))
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                Text("OFFLINE CORE", color = Color(0xFF9DE5DF), fontSize = 10.sp,
                    modifier = Modifier.border(1.dp, Color(0xFF34415D), CircleShape).padding(horizontal = 12.dp, vertical = 8.dp))
            }
            Spacer(Modifier.height(26.dp))
            when (screen) {
                PeniScreen.HOME -> {
                    Box(
                        Modifier.size(190.dp).border(1.dp, Color(0xFF5269A7), CircleShape)
                            .background(Brush.radialGradient(listOf(Color(0xFF273B70), Color(0xFF10182E), Color(0xFF0B0F1B))), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("P", color = Color.White, fontSize = 76.sp, fontWeight = FontWeight.Light)
                            Text("READY", color = Color(0xFF9DE5DF), letterSpacing = 4.sp, fontSize = 10.sp)
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                    Text("سلام، من PENI هستم", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
                    Text("دستیار هوشمند محلی تو", color = Color(0xFF9AA7C4), modifier = Modifier.padding(top = 8.dp))
                    Spacer(Modifier.height(24.dp))
                    InfoCard("وضعیت دستیار", assistantStatus)
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton("انتخاب PENI به‌عنوان دستیار پیش‌فرض", onSetDefaultAssistant)
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton("بررسی دوباره وضعیت", onRefresh)
                    Spacer(Modifier.height(22.dp))
                    Text("بخش‌های PENI", color = Color(0xFF9AA7C4), fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    NavButton("🎙  صوت و مکالمه", "تشخیص گفتار آفلاین دستگاه", PeniScreen.VOICE, onNavigate)
                    NavButton("✧  هوش محلی", "انتخاب فایل مدل GGUF", PeniScreen.LOCAL_AI, onNavigate)
                    NavButton("⌘  فرمان‌ها", "اجرای چند فرمان امن اندروید", PeniScreen.COMMANDS, onNavigate)
                    Spacer(Modifier.height(18.dp))
                    SecondaryButton("اطلاعات و مجوزهای PENI", onOpenAppInfo)
                    Text("PENI V0.2.0  •  ANDROID", color = Color(0xFF59647D), fontSize = 9.sp,
                        modifier = Modifier.padding(top = 20.dp))
                }
                PeniScreen.VOICE -> {
                    InfoCard("وضعیت موتور صوتی", voiceStatus)
                    Spacer(Modifier.height(14.dp))
                    PrimaryButton("شروع شنیدن آفلاین", onStartVoice)
                    Spacer(Modifier.height(12.dp))
                    InfoCard("متن تشخیص‌داده‌شده", if (recognizedText.isBlank()) "هنوز گفتاری ثبت نشده است." else recognizedText)
                    Spacer(Modifier.height(14.dp))
                    Text("این بخش فقط از موتور آفلاین خود اندروید استفاده می‌کند؛ اگر بسته فارسی آفلاین روی گوشی نصب نباشد، پیام خطا نمایش داده می‌شود و به اینترنت سوییچ نمی‌کند.",
                        color = Color(0xFF9AA7C4), fontSize = 12.sp, lineHeight = 20.sp)
                    Spacer(Modifier.height(20.dp))
                    SecondaryButton("بازگشت", { onNavigate(PeniScreen.HOME) })
                }
                PeniScreen.LOCAL_AI -> {
                    InfoCard("فایل مدل", modelName)
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton("انتخاب فایل مدل GGUF", onChooseModel)
                    Spacer(Modifier.height(12.dp))
                    InfoCard("وضعیت موتور هوش مصنوعی", modelStatus)
                    Spacer(Modifier.height(14.dp))
                    Text("در V0.2 فایل مدل فقط انتخاب و مجوز دسترسی آن ذخیره می‌شود. اجرای واقعی مدل و پاسخ‌گویی محلی هنوز فعال نیست.",
                        color = Color(0xFF9AA7C4), fontSize = 12.sp, lineHeight = 20.sp)
                    Spacer(Modifier.height(20.dp))
                    SecondaryButton("بازگشت", { onNavigate(PeniScreen.HOME) })
                }
                PeniScreen.COMMANDS -> {
                    Text("فرمان‌های قابل اجرا", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(12.dp))
                    NavButton("باز کردن تنظیمات اندروید", "اجرای صفحه تنظیمات سیستم", PeniScreen.COMMANDS) { onOpenSettings() }
                    NavButton("باز کردن شماره‌گیر", "فقط باز کردن شماره‌گیر؛ بدون تماس خودکار", PeniScreen.COMMANDS) { onOpenDialer() }
                    NavButton("اطلاعات برنامه PENI", "مدیریت مجوزها و توقف اجباری", PeniScreen.COMMANDS) { onOpenAppInfo() }
                    Spacer(Modifier.height(14.dp))
                    Text("این فرمان‌ها با Intent رسمی اندروید اجرا می‌شوند. فرمان‌های بیشتر بعد از اضافه‌شدن لایه امن اجرای فرمان توسعه می‌یابند.",
                        color = Color(0xFF9AA7C4), fontSize = 12.sp, lineHeight = 20.sp)
                    Spacer(Modifier.height(20.dp))
                    SecondaryButton("بازگشت", { onNavigate(PeniScreen.HOME) })
                }
            }
        }
    }
}

@Composable
private fun InfoCard(title: String, body: String) {
    Column(
        Modifier.fillMaxWidth().border(1.dp, Color(0xFF2A3650), RoundedCornerShape(18.dp))
            .background(Color(0xAA111827), RoundedCornerShape(18.dp)).padding(16.dp)
    ) {
        Text(title, color = Color(0xFF8996B8), fontSize = 11.sp)
        Spacer(Modifier.height(7.dp))
        Text(body, color = Color.White, fontSize = 13.sp, lineHeight = 21.sp)
    }
}

@Composable
private fun PrimaryButton(text: String, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
        shape = RoundedCornerShape(17.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF667FF5))) {
        Text(text, textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SecondaryButton(text: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(16.dp), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFDCE5FF))) {
        Text(text, textAlign = TextAlign.Center)
    }
}

@Composable
private fun NavButton(title: String, subtitle: String, target: PeniScreen, onNavigate: (PeniScreen) -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 5.dp).border(1.dp, Color(0xFF2A3650), RoundedCornerShape(15.dp))
            .background(Color(0xAA111827), RoundedCornerShape(15.dp))
            .clickable { onNavigate(target) }.padding(15.dp)
    ) {
        Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(subtitle, color = Color(0xFF8996B8), fontSize = 11.sp)
    }
}

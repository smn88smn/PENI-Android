package com.smn88smn.peni

import android.Manifest
import android.app.DownloadManager
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

private enum class PeniScreen { HOME, VOICE, LOCAL_AI, COMMANDS }

private const val MODEL_URL =
    "https://huggingface.co/ggml-org/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q4_K_M.gguf"
private const val MODEL_FILE = "Qwen3-1.7B-Q4_K_M.gguf"
private const val MODEL_SHA256 =
    "d2387ca2dbfee2ffabce7120d3770dadca0b293052bc2f0e138fdc940d9bc7b5"
private const val MODEL_SIZE = 1_280_000_000L

class MainActivity : ComponentActivity() {
    private var screen by mutableStateOf(PeniScreen.HOME)
    private var assistantStatus by mutableStateOf("در حال بررسی وضعیت دستیار…")
    private var assistantDetails by mutableStateOf("")
    private var voiceStatus by mutableStateOf("برای شروع، دکمه شنیدن را بزن.")
    private var recognizedText by mutableStateOf("")
    private var modelStatus by mutableStateOf("مدل هنوز دریافت نشده است.")
    private var modelProgress by mutableFloatStateOf(0f)
    private var modelProgressText by mutableStateOf("")
    private var modelReady by mutableStateOf(false)
    private var downloadId by mutableStateOf(0L)
    private var downloadManager: DownloadManager? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var showModelConfirm by mutableStateOf(false)

    private val audioPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startOfflineRecognition()
        else voiceStatus = "مجوز میکروفون داده نشد."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        downloadManager = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        downloadId = getSharedPreferences("peni_settings", MODE_PRIVATE)
            .getLong("model_download_id", 0L)
        refreshAssistantStatus()
        inspectModelFile()
        setContent {
            PeniTheme {
                PeniApp(
                    screen = screen,
                    assistantStatus = assistantStatus,
                    assistantDetails = assistantDetails,
                    voiceStatus = voiceStatus,
                    recognizedText = recognizedText,
                    modelStatus = modelStatus,
                    modelProgress = modelProgress,
                    modelProgressText = modelProgressText,
                    modelReady = modelReady,
                    showModelConfirm = showModelConfirm,
                    onNavigate = { screen = it },
                    onSetDefaultAssistant = ::requestAssistantRole,
                    onRefresh = ::refreshAssistantStatus,
                    onStartVoice = ::requestVoice,
                    onDownloadModel = { showModelConfirm = true },
                    onConfirmDownload = {
                        showModelConfirm = false
                        startModelDownload()
                    },
                    onDismissDownload = { showModelConfirm = false },
                    onCancelDownload = ::cancelModelDownload,
                    onOpenSettings = ::openSystemSettings,
                    onOpenDialer = ::openDialer,
                    onOpenAppInfo = ::openAppInfo
                )
            }
        }
        if (downloadId != 0L && !modelReady) monitorDownload(downloadId)
    }

    override fun onResume() {
        super.onResume()
        refreshAssistantStatus()
        inspectModelFile()
    }

    private fun refreshAssistantStatus() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            assistantStatus = "این نسخه اندروید نقش دستیار را پشتیبانی نمی‌کند."
            assistantDetails = "حداقل نسخه موردنیاز Android 10 است."
            return
        }
        val manager = getSystemService(RoleManager::class.java)
        if (manager == null) {
            assistantStatus = "مدیریت نقش دستیار در دسترس نیست."
            assistantDetails = "می‌توانیم صفحه تنظیمات ورودی صوتی اندروید را باز کنیم."
            return
        }
        assistantStatus = when {
            manager.isRoleHeld(RoleManager.ROLE_ASSISTANT) ->
                "PENI دستیار پیش‌فرض این دستگاه است."
            manager.isRoleAvailable(RoleManager.ROLE_ASSISTANT) ->
                "PENI هنوز دستیار پیش‌فرض نیست."
            else -> "HyperOS نقش دستیار را از مسیر استاندارد ارائه نکرده است."
        }
        assistantDetails = if (manager.isRoleHeld(RoleManager.ROLE_ASSISTANT)) {
            "نقش دستیار توسط سیستم تأیید شده است."
        } else {
            "اگر درخواست استاندارد در دسترس نباشد، تنظیمات ورودی صوتی را باز می‌کنیم."
        }
    }

    private fun requestAssistantRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val manager = getSystemService(RoleManager::class.java)
            if (manager != null && manager.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
                if (manager.isRoleHeld(RoleManager.ROLE_ASSISTANT)) {
                    refreshAssistantStatus()
                    Toast.makeText(this, "PENI از قبل دستیار پیش‌فرض است.", Toast.LENGTH_SHORT).show()
                    return
                }
                runCatching {
                    startActivityForResult(
                        manager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT), 301
                    )
                }.onFailure {
                    openAssistantSettingsFallback()
                }
                return
            }
        }
        openAssistantSettingsFallback()
    }

    private fun openAssistantSettingsFallback() {
        val intents = listOf(
            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in intents) {
            try {
                if (intent.resolveActivity(packageManager) != null) {
                    startActivity(intent)
                    assistantDetails = "تنظیمات سیستم باز شد. اگر PENI در فهرست بود، آن را انتخاب کن."
                    return
                }
            } catch (_: Exception) {}
        }
        assistantDetails = "این نسخه از HyperOS صفحه انتخاب دستیار را در اختیار برنامه نگذاشته است."
        Toast.makeText(this, assistantDetails, Toast.LENGTH_LONG).show()
    }

    @Deprecated("Used for compatibility with system role request result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 301) {
            refreshAssistantStatus()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val held = getSystemService(RoleManager::class.java)
                    ?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true
                assistantDetails = if (held) "انتخاب PENI توسط سیستم تأیید شد."
                else "انتخاب انجام نشد یا توسط سیستم لغو شد."
            }
        }
    }

    private fun requestVoice() {
        if (speechRecognizer != null) {
            runCatching { speechRecognizer?.cancel() }
            runCatching { speechRecognizer?.destroy() }
            speechRecognizer = null
            voiceStatus = "شنیدن متوقف شد."
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            voiceStatus = "تشخیص گفتار On-device به Android 12 یا بالاتر نیاز دارد."
            return
        }
        if (!SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            voiceStatus = "موتور تشخیص گفتار On-device روی گوشی فعال نیست."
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
            voiceStatus = "موتور تشخیص گفتار On-device در دسترس نیست."
            return
        }
        try {
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
            speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { voiceStatus = "گوش می‌دهم…" }
                override fun onBeginningOfSpeech() { voiceStatus = "صدای شما دریافت شد…" }
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { voiceStatus = "در حال پردازش آفلاین…" }
                override fun onError(error: Int) {
                    voiceStatus = when (error) {
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "موتور گفتار برای پاسخ‌گویی زمان تمام کرد؛ این خطا ممکن است از سرویس تشخیص دستگاه باشد."
                        SpeechRecognizer.ERROR_NETWORK -> "موتور تشخیص گفتار دستگاه خطای شبکه گزارش کرد؛ PENI خودش به اینترنت وصل نشده است."
                        SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "ارتباط با سرویس تشخیص گفتار اندروید قطع شد (خطای ۱۱). موتور گفتار دستگاه باید دوباره راه‌اندازی شود."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "مجوز میکروفون کافی نیست."
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "زبان فارسی توسط موتور گفتار دستگاه پشتیبانی نمی‌شود."
                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "بسته زبان فارسی آفلاین نصب یا آماده نیست."
                        SpeechRecognizer.ERROR_NO_MATCH -> "گفتار قابل تشخیصی دریافت نشد؛ دوباره تلاش کن."
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "موتور گفتار مشغول است؛ چند لحظه بعد تلاش کن."
                        SpeechRecognizer.ERROR_CLIENT -> "موتور گفتار درخواست را نپذیرفت؛ برنامه را یک‌بار ببند و باز کن."
                        else -> "تشخیص گفتار انجام نشد. کد خطای Android: $error"
                    }
                }
                override fun onResults(results: Bundle?) {
                    recognizedText = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty()
                    voiceStatus = if (recognizedText.isBlank()) "گفتاری تشخیص داده نشد."
                    else "گفتار دریافت شد؛ فعلاً به موتور گفت‌وگوی محلی وصل نیست."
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

    private fun modelFile(): File {
        val folder = File(getExternalFilesDir(null), "models")
        if (!folder.exists()) folder.mkdirs()
        return File(folder, MODEL_FILE)
    }

    private fun inspectModelFile() {
        val file = modelFile()
        if (file.exists() && file.length() > 1_200_000_000L) {
            modelReady = true
            modelStatus = "مدل دریافت شده است: $MODEL_FILE"
            modelProgress = 1f
            modelProgressText = "۱۰۰٪ • ${formatBytes(file.length())}"
        } else {
            modelReady = false
            if (downloadId == 0L) modelStatus = "مدل هنوز دریافت نشده است."
        }
    }

    private fun startModelDownload() {
        if (modelReady) {
            modelStatus = "مدل از قبل روی گوشی وجود دارد."
            return
        }
        val file = modelFile()
        if (file.exists()) file.delete()
        try {
            val request = DownloadManager.Request(Uri.parse(MODEL_URL))
                .setTitle("دریافت مدل هوش مصنوعی PENI")
                .setDescription("Qwen3 1.7B Q4_K_M • حدود ۱.۲۸ گیگابایت")
                .setMimeType("application/octet-stream")
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(false)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setDestinationInExternalFilesDir(this, "models", MODEL_FILE)
            downloadId = downloadManager!!.enqueue(request)
            getSharedPreferences("peni_settings", MODE_PRIVATE).edit()
                .putLong("model_download_id", downloadId).apply()
            modelStatus = "دریافت مدل شروع شد. می‌توانی از اعلان‌های اندروید هم پیشرفت را ببینی."
            modelProgress = 0f
            monitorDownload(downloadId)
        } catch (e: Exception) {
            modelStatus = "شروع دریافت ناموفق بود: ${e.message ?: "خطای نامشخص"}"
        }
    }

    private fun monitorDownload(id: Long) {
        lifecycleScope.launch {
            var keepGoing = true
            while (keepGoing && downloadId == id) {
                val query = DownloadManager.Query().setFilterById(id)
                val cursor: Cursor? = downloadManager?.query(query)
                if (cursor == null) {
                    modelStatus = "وضعیت دریافت قابل بررسی نیست."
                    break
                }
                cursor.use {
                    if (!it.moveToFirst()) {
                        modelStatus = "رکورد دریافت پیدا نشد."
                        keepGoing = false
                        return@use
                    }
                    val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                    val downloaded = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                    val total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                    if (total > 0) {
                        modelProgress = (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        modelProgressText = "${(modelProgress * 100).toInt()}٪ • ${formatBytes(downloaded)} از ${formatBytes(total)}"
                    } else {
                        modelProgressText = formatBytes(downloaded)
                    }
                    when (status) {
                        DownloadManager.STATUS_PENDING -> modelStatus = "در صف دریافت…"
                        DownloadManager.STATUS_RUNNING -> modelStatus = "در حال دریافت مدل…"
                        DownloadManager.STATUS_PAUSED -> modelStatus = "دریافت موقتاً متوقف شده؛ منتظر اتصال مناسب هستیم."
                        DownloadManager.STATUS_SUCCESSFUL -> {
                            modelStatus = "دریافت کامل شد؛ در حال بررسی صحت فایل…"
                            keepGoing = false
                            verifyModelFile()
                        }
                        DownloadManager.STATUS_FAILED -> {
                            val reason = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                            modelStatus = "دریافت ناموفق بود. کد خطای DownloadManager: $reason"
                            keepGoing = false
                            downloadId = 0L
                        }
                    }
                }
                if (keepGoing) delay(1000)
            }
        }
    }

    private fun verifyModelFile() {
        lifecycleScope.launch {
            val valid = withContext(Dispatchers.IO) {
                val file = modelFile()
                if (!file.exists() || file.length() < 1_200_000_000L) return@withContext false
                val digest = MessageDigest.getInstance("SHA-256")
                file.inputStream().buffered().use { input ->
                    val buffer = ByteArray(1024 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        digest.update(buffer, 0, read)
                    }
                }
                digest.digest().joinToString("") { "%02x".format(it) } == MODEL_SHA256
            }
            if (valid) {
                modelReady = true
                modelProgress = 1f
                modelProgressText = "۱۰۰٪ • فایل سالم است"
                modelStatus = "مدل با موفقیت دریافت و SHA-256 آن تأیید شد."
                getSharedPreferences("peni_settings", MODE_PRIVATE).edit()
                    .putLong("model_download_id", 0L).apply()
                downloadId = 0L
            } else {
                modelFile().delete()
                modelReady = false
                modelStatus = "فایل دریافت‌شده با نسخه معتبر مطابقت ندارد؛ حذف شد. دوباره دریافت کن."
                downloadId = 0L
            }
        }
    }

    private fun cancelModelDownload() {
        if (downloadId != 0L) downloadManager?.remove(downloadId)
        downloadId = 0L
        getSharedPreferences("peni_settings", MODE_PRIVATE).edit()
            .putLong("model_download_id", 0L).apply()
        modelStatus = "دریافت لغو شد."
        modelProgress = 0f
        modelProgressText = ""
    }

    private fun formatBytes(bytes: Long): String {
        val gb = bytes / (1024.0 * 1024.0 * 1024.0)
        return if (gb >= 1.0) String.format("%.2f GB", gb)
        else String.format("%.0f MB", bytes / (1024.0 * 1024.0))
    }

    private fun openSystemSettings() {
        runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }
    private fun openDialer() {
        runCatching { startActivity(Intent(Intent.ACTION_DIAL)) }
    }
    private fun openAppInfo() {
        runCatching {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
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
        ), content = content
    )
}

@Composable
private fun PeniApp(
    screen: PeniScreen, assistantStatus: String, assistantDetails: String,
    voiceStatus: String, recognizedText: String, modelStatus: String,
    modelProgress: Float, modelProgressText: String, modelReady: Boolean,
    showModelConfirm: Boolean, onNavigate: (PeniScreen) -> Unit,
    onSetDefaultAssistant: () -> Unit, onRefresh: () -> Unit,
    onStartVoice: () -> Unit, onDownloadModel: () -> Unit,
    onConfirmDownload: () -> Unit, onDismissDownload: () -> Unit,
    onCancelDownload: () -> Unit, onOpenSettings: () -> Unit,
    onOpenDialer: () -> Unit, onOpenAppInfo: () -> Unit
) {
    var voiceButtonOn by remember { mutableStateOf(false) }
    val pulse = rememberInfiniteTransition(label = "peniGlow")
    val glowAlpha by pulse.animateFloat(
        initialValue = 0.24f, targetValue = 0.72f,
        animationSpec = infiniteRepeatable(tween(1800), RepeatMode.Reverse),
        label = "glowAlpha"
    )
    if (showModelConfirm) {
        AlertDialog(
            onDismissRequest = onDismissDownload,
            title = { Text("دریافت مدل محلی") },
            text = { Text("حجم مدل حدود ۱.۲۸ گیگابایت است. فضای خالی کافی و اتصال پایدار لازم است. ادامه می‌دهی؟") },
            confirmButton = { TextButton(onClick = onConfirmDownload) { Text("شروع دریافت") } },
            dismissButton = { TextButton(onClick = onDismissDownload) { Text("انصراف") } }
        )
    }
    val pageTitle = when (screen) {
        PeniScreen.HOME -> "PENI"
        PeniScreen.VOICE -> "VOICE"
        PeniScreen.LOCAL_AI -> "LOCAL INTELLIGENCE"
        PeniScreen.COMMANDS -> "SYSTEM BRIDGE"
    }
    Box(Modifier.fillMaxSize().background(
        Brush.verticalGradient(listOf(Color(0xFF11152B), Color(0xFF070910), Color(0xFF03040A)))
    )) {
        Box(Modifier.align(Alignment.TopStart).size(260.dp)
            .background(Brush.radialGradient(listOf(Color(0x553C63FF), Color.Transparent))))
        Box(Modifier.align(Alignment.BottomEnd).size(300.dp)
            .background(Brush.radialGradient(listOf(Color(0x444DDBD1), Color.Transparent))))
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("P E N I", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("PERSONAL INTELLIGENCE", color = Color(0xFF8290B7), fontSize = 9.sp, letterSpacing = 2.sp)
                }
                Text("V0.4 PREVIEW", color = Color(0xFF8DE4DE), fontSize = 9.sp,
                    modifier = Modifier.border(1.dp, Color(0x665D91B8), CircleShape)
                        .padding(horizontal = 12.dp, vertical = 8.dp))
            }
            Spacer(Modifier.height(25.dp))
            when (screen) {
                PeniScreen.HOME -> {
                    Box(Modifier.size(218.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(214.dp).border(2.dp, Color(0x665F8CFF).copy(alpha = glowAlpha), CircleShape)
                            .background(Brush.radialGradient(listOf(Color(0x553D6BFF), Color.Transparent)), CircleShape))
                        Box(Modifier.size(178.dp).border(1.dp, Color(0x8879D9E9), CircleShape)
                            .background(Brush.radialGradient(listOf(Color(0xCC253C70), Color(0xFF10172B), Color(0xFF090D18)), CircleShape), CircleShape))
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("P", color = Color.White, fontSize = 82.sp, fontWeight = FontWeight.ExtraLight)
                            Text("READY TO ASSIST", color = Color(0xFF9DE5DF), fontSize = 9.sp, letterSpacing = 2.sp)
                        }
                    }
                    Spacer(Modifier.height(15.dp))
                    Text("سلام، من PENI هستم", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                    Text("دستیار شخصی با تمرکز بر حریم خصوصی", color = Color(0xFF9AA8C8), fontSize = 12.sp,
                        modifier = Modifier.padding(top = 8.dp), textAlign = TextAlign.Center)
                    Spacer(Modifier.height(22.dp))
                    GlassPanel("وضعیت دستیار", assistantStatus, assistantDetails)
                    Spacer(Modifier.height(10.dp))
                    GlowAction("تنظیم PENI به‌عنوان دستیار پیش‌فرض", onSetDefaultAssistant)
                    GlassAction("بررسی دوباره وضعیت", onRefresh)
                    Spacer(Modifier.height(20.dp))
                    GlassAction("◉   کنترل صوتی", { onNavigate(PeniScreen.VOICE) })
                    GlassAction("✧   هوش مصنوعی محلی", { onNavigate(PeniScreen.LOCAL_AI) })
                    GlassAction("⌘   اتصال به امکانات گوشی", { onNavigate(PeniScreen.COMMANDS) })
                    TextButton(onClick = onOpenAppInfo) { Text("مجوزها و اطلاعات برنامه", color = Color(0xFF8795B7)) }
                }
                PeniScreen.VOICE -> {
                    Spacer(Modifier.height(24.dp))
                    Text("VOICE CONTROL", color = Color(0xFF8EA0C8), fontSize = 10.sp, letterSpacing = 3.sp)
                    Spacer(Modifier.height(28.dp))
                    Box(Modifier.size(226.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(220.dp).border(2.dp, Color(0x665B83FF).copy(alpha = glowAlpha), CircleShape))
                        Box(Modifier.size(182.dp).border(1.dp, Color(0x6675DCD8), CircleShape)
                            .background(Brush.radialGradient(listOf(Color(0x553D66C9), Color(0xFF101629), Color(0xFF080B14)), CircleShape), CircleShape))
                        Button(onClick = {
                            voiceButtonOn = !voiceButtonOn
                            onStartVoice()
                        }, modifier = Modifier.size(112.dp), shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = if (voiceButtonOn) Color(0xFF9B5CFF) else Color(0xFF536FF0))) {
                            Text(if (voiceButtonOn) "■" else "●", color = Color.White, fontSize = 34.sp)
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                    Text(if (voiceButtonOn) "PENI IS LISTENING" else "TAP TO SPEAK",
                        color = Color.White, fontSize = 15.sp, letterSpacing = 2.sp)
                    Text(voiceStatus, color = Color(0xFF9AA8C8), fontSize = 12.sp,
                        textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
                    Spacer(Modifier.height(20.dp))
                    GlassPanel("گفتار شناسایی‌شده",
                        if (recognizedText.isBlank()) "هنوز متنی دریافت نشده است." else recognizedText,
                        "در این نسخه موتور گفتار اندروید استفاده می‌شود؛ Whisper هنوز متصل نشده است.")
                    Spacer(Modifier.height(20.dp))
                    GlassAction("بازگشت به خانه", { voiceButtonOn = false; onNavigate(PeniScreen.HOME) })
                }
                PeniScreen.LOCAL_AI -> {
                    Text("LOCAL MODEL", color = Color(0xFF8EA0C8), fontSize = 10.sp, letterSpacing = 3.sp)
                    Spacer(Modifier.height(18.dp))
                    GlassPanel("Qwen3 1.7B • Q4_K_M", "حجم تقریبی ۱.۲۸ گیگابایت",
                        "دانلود مدل فعال است؛ موتور اجرای GGUF هنوز به چت متصل نشده است.")
                    Spacer(Modifier.height(12.dp))
                    GlassPanel("وضعیت مدل", modelStatus, modelProgressText)
                    if (modelProgress > 0f || modelProgressText.isNotBlank()) {
                        Spacer(Modifier.height(14.dp))
                        LinearProgressIndicator(progress = { modelProgress }, modifier = Modifier.fillMaxWidth(),
                            color = Color(0xFF7B8EFF), trackColor = Color(0xFF28314A))
                    }
                    Spacer(Modifier.height(16.dp))
                    if (modelReady) GlowAction("مدل روی دستگاه موجود است", {})
                    else if (modelProgress > 0f && modelProgress < 1f) GlowAction("لغو دریافت مدل", onCancelDownload)
                    else GlowAction("دریافت مدل پیشنهادی", onDownloadModel)
                    Spacer(Modifier.height(20.dp))
                    GlassAction("بازگشت به خانه", { onNavigate(PeniScreen.HOME) })
                }
                PeniScreen.COMMANDS -> {
                    Text("SYSTEM BRIDGE", color = Color(0xFF8EA0C8), fontSize = 10.sp, letterSpacing = 3.sp)
                    Spacer(Modifier.height(18.dp))
                    GlassAction("باز کردن تنظیمات اندروید", onOpenSettings)
                    GlassAction("باز کردن شماره‌گیر", onOpenDialer)
                    GlassAction("اطلاعات و مجوزهای PENI", onOpenAppInfo)
                    Spacer(Modifier.height(20.dp))
                    GlassPanel("امنیت", "فرمان‌ها از مسیرهای رسمی اندروید اجرا می‌شوند.",
                        "PENI قفل صفحه یا محدودیت‌های امنیتی سیستم را دور نمی‌زند.")
                    Spacer(Modifier.height(20.dp))
                    GlassAction("بازگشت به خانه", { onNavigate(PeniScreen.HOME) })
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(pageTitle, color = Color(0xFF46516D), fontSize = 8.sp, letterSpacing = 3.sp)
        }
    }
}

@Composable
private fun GlassPanel(title: String, body: String, detail: String) {
    Column(Modifier.fillMaxWidth().border(1.dp, Color(0x665E75A8), RoundedCornerShape(22.dp))
        .background(Color(0x99131B2D), RoundedCornerShape(22.dp)).padding(17.dp)) {
        Text(title, color = Color(0xFF9BAAD0), fontSize = 11.sp)
        Spacer(Modifier.height(8.dp))
        Text(body, color = Color.White, fontSize = 14.sp, lineHeight = 22.sp)
        if (detail.isNotBlank()) {
            Spacer(Modifier.height(5.dp))
            Text(detail, color = Color(0xFF8998B8), fontSize = 11.sp, lineHeight = 18.sp)
        }
    }
}

@Composable
private fun GlowAction(text: String, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().padding(vertical = 5.dp).heightIn(min = 54.dp),
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF596FE8))) {
        Text(text, color = Color.White, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

@Composable
private fun GlassAction(text: String, onClick: () -> Unit) {
    OutlinedButton(onClick, Modifier.fillMaxWidth().padding(vertical = 5.dp).heightIn(min = 52.dp),
        shape = RoundedCornerShape(18.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x665C75A7)),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = Color(0x66141D30),
            contentColor = Color(0xFFE5ECFF))) {
        Text(text, textAlign = TextAlign.Center)
    }
}

@Composable
private fun InfoCard(title: String, body: String) {
    Column(Modifier.fillMaxWidth().border(1.dp, Color(0xFF2A3650), RoundedCornerShape(18.dp))
        .background(Color(0xAA111827), RoundedCornerShape(18.dp)).padding(16.dp)) {
        Text(title, color = Color(0xFF8996B8), fontSize = 11.sp)
        Spacer(Modifier.height(7.dp))
        Text(body, color = Color.White, fontSize = 13.sp, lineHeight = 21.sp)
    }
}
@Composable
private fun PrimaryButton(text: String, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 54.dp), shape = RoundedCornerShape(17.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF667FF5))) {
        Text(text, textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
    }
}
@Composable
private fun SecondaryButton(text: String, onClick: () -> Unit) {
    OutlinedButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFDCE5FF))) {
        Text(text, textAlign = TextAlign.Center)
    }
}
@Composable
private fun NavButton(title: String, subtitle: String, target: PeniScreen, onNavigate: (PeniScreen) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp).border(1.dp, Color(0xFF2A3650), RoundedCornerShape(15.dp))
        .background(Color(0xAA111827), RoundedCornerShape(15.dp)).clickable { onNavigate(target) }.padding(15.dp)) {
        Text(title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(subtitle, color = Color(0xFF8996B8), fontSize = 11.sp)
    }
}

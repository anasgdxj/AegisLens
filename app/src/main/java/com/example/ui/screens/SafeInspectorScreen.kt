package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceRequest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Scanner
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ai.AiStreamState
import com.example.domain.model.AegisSettings
import com.example.domain.model.AppLanguage
import com.example.domain.model.OverlayMode
import com.example.ui.components.AegisSectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.viewmodel.MediaInspectorUiState
import com.example.ui.viewmodel.SafeBrowserUiState
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SafeInspectorScreen(
    settings: AegisSettings,
    browserState: SafeBrowserUiState,
    mediaState: MediaInspectorUiState,
    videoAnalysisState: AiStreamState,
    selectedVideoName: String?,
    onUrlInputChange: (String) -> Unit,
    onNavigateBrowser: (String) -> Unit,
    onAllowBypass: () -> Unit,
    onInspectImageUri: (Uri) -> Unit,
    onInspectBitmap: (Bitmap, String) -> Unit,
    onSetCloudVisionAssist: (Boolean) -> Unit,
    onSelectOverlayMode: (OverlayMode) -> Unit,
    onToggleManualReveal: () -> Unit,
    onAnalyzeVideoUri: (Uri, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isArabic = settings.language == AppLanguage.ARABIC
    var modeIndex by remember { mutableIntStateOf(0) } // 0 = Safe Browser, 1 = Media & Video Inspector
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var videoPrompt by remember { mutableStateOf("") }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onInspectImageUri(uri)
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onAnalyzeVideoUri(uri, videoPrompt)
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val labels = if (isArabic) {
                        listOf("المتصفح الآمن", "فاحص الصور والفيديو")
                    } else {
                        listOf("Safe Browser", "Media & Video AI")
                    }
                    labels.forEachIndexed { idx, label ->
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = labels.size),
                            selected = modeIndex == idx,
                            onClick = { modeIndex = idx },
                            modifier = Modifier.testTag("inspector_mode_$idx")
                        ) {
                            Text(label)
                        }
                    }
                }
            }

            if (modeIndex == 0) {
                item {
                    SafeBrowserCard(
                        browserState = browserState,
                        isArabic = isArabic,
                        onUrlInputChange = onUrlInputChange,
                        onNavigateBrowser = onNavigateBrowser,
                        onAllowBypass = onAllowBypass,
                        onWebViewReady = { webViewRef = it },
                        onScanCurrentViewport = {
                            val wv = webViewRef
                            if (wv != null && wv.width > 0 && wv.height > 0) {
                                val bmp = Bitmap.createBitmap(
                                    wv.width.coerceAtMost(720),
                                    wv.height.coerceAtMost(720),
                                    Bitmap.Config.ARGB_8888
                                )
                                val canvas = Canvas(bmp)
                                wv.draw(canvas)
                                onInspectBitmap(bmp, "SafeBrowser Viewport")
                                modeIndex = 1
                            }
                        }
                    )
                }
            } else {
                item {
                    MediaClassifierCard(
                        settings = settings,
                        mediaState = mediaState,
                        isArabic = isArabic,
                        onPickImage = {
                            imagePicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onSetCloudVisionAssist = onSetCloudVisionAssist,
                        onSelectOverlayMode = onSelectOverlayMode,
                        onToggleManualReveal = onToggleManualReveal
                    )
                }

                item {
                    GeminiNeonVideoCard(
                        isArabic = isArabic,
                        videoPrompt = videoPrompt,
                        selectedVideoName = selectedVideoName,
                        videoState = videoAnalysisState,
                        onPromptChange = { videoPrompt = it },
                        onPickVideo = {
                            videoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                            )
                        }
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SafeBrowserCard(
    browserState: SafeBrowserUiState,
    isArabic: Boolean,
    onUrlInputChange: (String) -> Unit,
    onNavigateBrowser: (String) -> Unit,
    onAllowBypass: () -> Unit,
    onWebViewReady: (WebView) -> Unit,
    onScanCurrentViewport: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = browserState.urlInput,
                onValueChange = onUrlInputChange,
                label = { Text(if (isArabic) "عنوان الموقع" else "Safe URL") },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("browser_url_input")
            )
            IconButton(
                onClick = { onNavigateBrowser(browserState.urlInput) },
                modifier = Modifier.testTag("browser_go_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = if (isArabic) "انتقال" else "Go"
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { onNavigateBrowser("https://shorts.youtube.com") },
                modifier = Modifier.weight(1f)
            ) {
                Text(if (isArabic) "تجربة رابط محجوب" else "Test Blocked URL")
            }
            Button(
                onClick = onScanCurrentViewport,
                enabled = browserState.blockedDecision == null,
                modifier = Modifier
                    .weight(1f)
                    .testTag("scan_browser_frame_button")
            ) {
                Icon(Icons.Rounded.Scanner, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(6.dp))
                Text(if (isArabic) "فحص الإطار" else "Scan Frame")
            }
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(380.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            val blocked = browserState.blockedDecision
            if (blocked != null && blocked.isBlocked) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Block,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = if (isArabic) "تم حجب الصفحة بواسطة درع AegisLens" else "Navigation Intercepted by AegisLens",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = blocked.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    OutlinedButton(
                        onClick = onAllowBypass,
                        modifier = Modifier.testTag("browser_bypass_button")
                    ) {
                        Text(if (isArabic) "تجاوز مؤقت (إذا لم يكن مقفلاً)" else "Allow Temporary Access")
                    }
                }
            } else {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    if (request == null || !request.isForMainFrame) return false
                                    onNavigateBrowser(request.url.toString())
                                    return true
                                }

                                @Suppress("DEPRECATION")
                                override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                                    if (url.isNullOrBlank()) return false
                                    onNavigateBrowser(url)
                                    return true
                                }
                            }
                            loadUrl(browserState.activeUrl)
                            onWebViewReady(this)
                        }
                    },
                    update = { wv ->
                        if (wv.url != browserState.activeUrl) {
                            wv.loadUrl(browserState.activeUrl)
                        }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MediaClassifierCard(
    settings: AegisSettings,
    mediaState: MediaInspectorUiState,
    isArabic: Boolean,
    onPickImage: () -> Unit,
    onSetCloudVisionAssist: (Boolean) -> Unit,
    onSelectOverlayMode: (OverlayMode) -> Unit,
    onToggleManualReveal: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AegisSectionHeader(
                title = if (isArabic) "فاحص الوسائط المرن (ML + Overlay)" else "Pluggable Media Inspector",
                subtitle = if (isArabic) {
                    "مصنف محلي فوري افتراضياً دون رفع أي صور، مع خيار التعتيم أو الإخفاء."
                } else {
                    "Instant local heuristic classifier by default (zero upload), with configurable Blur/Hide overlay modes."
                }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isArabic) "تفعيل مساعد الرؤية السحابي (اختياري)" else "Opt-in Gemini Vision Assist",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = mediaState.useCloudVisionAssist,
                    onCheckedChange = onSetCloudVisionAssist,
                    modifier = Modifier.testTag("cloud_vision_switch")
                )
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OverlayMode.entries.forEach { mode ->
                    val label = when (mode) {
                        OverlayMode.BLUR -> if (isArabic) "تمويه (Blur)" else "Blur"
                        OverlayMode.HIDE -> if (isArabic) "إخفاء كامل" else "Hide"
                        OverlayMode.REVEAL_WARNING -> if (isArabic) "تنبيه فقط" else "Warn Only"
                    }
                    FilterChip(
                        selected = settings.overlayMode == mode,
                        onClick = { onSelectOverlayMode(mode) },
                        label = { Text(label) }
                    )
                }
            }

            Button(
                onClick = onPickImage,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pick_image_inspect_button")
            ) {
                Icon(Icons.Rounded.ImageSearch, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(8.dp))
                Text(if (isArabic) "اختيار صورة للفحص (Photo Picker)" else "Pick Image to Inspect (Zero-Permission)")
            }

            if (mediaState.isScanning) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(if (isArabic) "جارٍ التحليل..." else "Scanning visual frame...")
                }
            }

            mediaState.errorMessage?.let { err ->
                Text(
                    text = err,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            val bmp = mediaState.selectedBitmap
            val res = mediaState.result
            if (bmp != null) {
                val shouldMask = (res?.shouldShield == true) &&
                    settings.isMediaBlurEnabled &&
                    !mediaState.manualOverrideRevealed &&
                    settings.overlayMode != OverlayMode.REVEAL_WARNING

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    if (!(shouldMask && settings.overlayMode == OverlayMode.HIDE)) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = mediaState.selectedLabel,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (shouldMask && settings.overlayMode == OverlayMode.BLUR) {
                                        Modifier.blur(24.dp)
                                    } else {
                                        Modifier
                                    }
                                )
                        )
                    }

                    if (shouldMask) {
                        Surface(
                            color = Color(0xCC070D14),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VisibilityOff,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary
                                )
                                Text(
                                    text = if (isArabic) {
                                        "تم تغطية الوسيط (${((res?.confidence ?: 0f) * 100).roundToInt()}%)"
                                    } else {
                                        "Shielded Overlay (${((res?.confidence ?: 0f) * 100).roundToInt()}%)"
                                    },
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                OutlinedButton(onClick = onToggleManualReveal) {
                                    Text(if (isArabic) "إظهار مؤقت" else "Reveal Frame", color = Color.White)
                                }
                            }
                        }
                    } else if (res?.shouldShield == true) {
                        IconButton(
                            onClick = onToggleManualReveal,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Visibility,
                                contentDescription = if (isArabic) "إعادة التعتيم" else "Re-shield",
                                tint = Color.White
                            )
                        }
                    }
                }
            }

            if (res != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = res.label,
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            StatusPill(
                                label = "${(res.confidence * 100).roundToInt()}%",
                                containerColor = if (res.shouldShield) {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer
                                },
                                contentColor = if (res.shouldShield) {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                }
                            )
                        }
                        Text(
                            text = "${res.engineName} • ${res.latencyMs} ms",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = res.explanation,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GeminiNeonVideoCard(
    isArabic: Boolean,
    videoPrompt: String,
    selectedVideoName: String?,
    videoState: AiStreamState,
    onPromptChange: (String) -> Unit,
    onPickVideo: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AegisSectionHeader(
                title = if (isArabic) "فهم الفيديو بالذكاء الاصطناعي (Gemini 4 Neon)" else "Video Key-Info Analyzer (Gemini 4 Neon)",
                subtitle = if (isArabic) {
                    "يحلل مقاطع الفيديو التي تختارها لاستخراج المعلومات الأساسية وإشارات التشتيت عند الطلب فقط."
                } else {
                    "On-demand video understanding using gemini-4-neon for key takeaways & visual discipline checks."
                }
            )

            OutlinedTextField(
                value = videoPrompt,
                onValueChange = onPromptChange,
                label = {
                    Text(
                        if (isArabic) "سؤال أو تركيز التحليل (اختياري)" else "Analysis focus prompt (optional)"
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("video_prompt_input")
            )

            Button(
                onClick = onPickVideo,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pick_video_analyze_button")
            ) {
                Icon(Icons.Rounded.SmartDisplay, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    if (isArabic) "اختر فيديو للتحليل عبر Gemini 4 Neon" else "Pick Video & Analyze (Gemini 4 Neon)"
                )
            }

            if (!selectedVideoName.isNullOrBlank()) {
                Text(
                    text = "${if (isArabic) "الملف:" else "Clip:"} $selectedVideoName",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            when (videoState) {
                AiStreamState.Idle -> Unit
                AiStreamState.Loading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(if (isArabic) "جارٍ فهم الفيديو عبر Gemini 4 Neon..." else "Analyzing video with Gemini 4 Neon...")
                    }
                }
                is AiStreamState.Streaming -> {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = videoState.text,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                is AiStreamState.Success -> {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = videoState.text,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                is AiStreamState.Error -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = videoState.message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }
    }
}

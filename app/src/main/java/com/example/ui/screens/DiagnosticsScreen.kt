package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ai.AiStreamState
import com.example.domain.model.AegisSettings
import com.example.domain.model.AppLanguage
import com.example.domain.model.CapabilityDiagnostic
import com.example.domain.model.CapabilityState
import com.example.ui.components.AegisSectionHeader
import com.example.ui.components.StatusPill

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiagnosticsScreen(
    settings: AegisSettings,
    diagnostics: List<CapabilityDiagnostic>,
    advisorState: AiStreamState,
    onRefreshDiagnostics: () -> Unit,
    onAskDeepAdvisor: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isArabic = settings.language == AppLanguage.ARABIC
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val guardPrefs = remember(context) { context.getSharedPreferences(com.example.accessibility.AegisAppGuardService.PREFS, android.content.Context.MODE_PRIVATE) }
    var blockedPackages by remember { mutableStateOf(guardPrefs.getStringSet(com.example.accessibility.AegisAppGuardService.KEY_BLOCKED_PACKAGES, emptySet()).orEmpty().toSet()) }
    val launchableApps = remember(context) {
        context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == context.packageName) null else pkg to info.loadLabel(context.packageManager).toString()
            }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        onRefreshDiagnostics()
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AegisSectionHeader(
                        title = if (isArabic) "تشخيص الأذونات وحدود النظام" else "Permission & OS Boundary Diagnostics",
                        subtitle = if (isArabic) {
                            "قراءة حقيقية لحالة أندرويد وتوضيح القيود دون ادعاءات مضللة"
                        } else {
                            "Live Android capability checks with transparent OS sandboxing disclosures"
                        },
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onRefreshDiagnostics,
                        modifier = Modifier.testTag("refresh_diagnostics_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = if (isArabic) "تحديث" else "Refresh"
                        )
                    }
                }
            }

            items(diagnostics, key = { it.id }) { item ->
                DiagnosticCard(
                    item = item,
                    isArabic = isArabic,
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onOpenSettings = { action ->
                        val intent = when (action) {
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS -> Intent(
                                action,
                                Uri.fromParts("package", context.packageName, null)
                            )
                            Settings.ACTION_APP_NOTIFICATION_SETTINGS -> Intent(action).apply {
                                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            }
                            else -> Intent(action)
                        }
                        runCatching { context.startActivity(intent) }
                            .onFailure {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.fromParts("package", context.packageName, null)
                                        )
                                    )
                                }
                            }
                    }
                )
            }

            item {
                Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AegisSectionHeader(
                            title = if (isArabic) "حماية التطبيقات الخارجية" else "External App Guard",
                            subtitle = if (isArabic) "اختر التطبيقات التي تريد حجب فتحها. الخدمة لا تقرأ محتوى الشاشة." else "Select apps to block. The service does not read screen content."
                        )
                        OutlinedButton(onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } }) {
                            Text(if (isArabic) "فتح إعدادات إمكانية الوصول" else "Open Accessibility Settings")
                        }
                        launchableApps.forEach { app ->
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = app.first in blockedPackages, onCheckedChange = { checked ->
                                    val next = if (checked) blockedPackages + app.first else blockedPackages - app.first
                                    blockedPackages = next
                                    guardPrefs.edit().putStringSet(com.example.accessibility.AegisAppGuardService.KEY_BLOCKED_PACKAGES, next).apply()
                                })
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(app.second)
                                    Text(app.first, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        Text(if (isArabic) "قد تمنع قيود DRM ظهور شاشة الحجب. يمكن إيقاف الخدمة من إعدادات Android." else "DRM restrictions may prevent the guard from covering protected content. Android settings can disable this service.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AegisSectionHeader(
                            title = if (isArabic) {
                                "مستشار التفكير العميق (Gemini 4 Carbon)"
                            } else {
                                "Deep Architecture & Discipline Advisor (Gemini 4 Carbon)"
                            },
                            subtitle = if (isArabic) {
                                "يستخدم وضع التفكير العالي (ThinkingLevel.HIGH) للإجابة عن الاستفسارات المعقدة."
                            } else {
                                "Powered by gemini-4-carbon with ThinkingLevel.HIGH for complex OS & digital-discipline queries."
                            }
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val presets = if (isArabic) {
                                listOf(
                                    "كيف تتجاوز التطبيقات تصفية DNS المحلية؟",
                                    "صمّم خطة انضباط رقمي واقعية لمدة 7 أيام."
                                )
                            } else {
                                listOf(
                                    "How does Encrypted DNS (DoH) affect local VPN filtering?",
                                    "Design a realistic 7-day digital discipline routine."
                                )
                            }
                            presets.forEach { preset ->
                                AssistChip(
                                    onClick = {
                                        query = preset
                                        onAskDeepAdvisor(preset)
                                    },
                                    label = { Text(preset) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            label = {
                                Text(
                                    if (isArabic) "اطرح سؤالاً تقنياً أو سلوكياً معقداً..." else "Ask a complex technical or discipline question..."
                                )
                            },
                            minLines = 2,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("high_thinking_query_input")
                        )

                        Button(
                            onClick = { onAskDeepAdvisor(query) },
                            enabled = query.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ask_high_thinking_button")
                        ) {
                            Icon(Icons.Rounded.Psychology, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(if (isArabic) "تحليل عميق (Thinking HIGH)" else "Run High-Thinking Analysis")
                        }

                        when (advisorState) {
                            AiStreamState.Idle -> Unit
                            AiStreamState.Loading -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                    Text(if (isArabic) "جارٍ التفكير العميق عبر Gemini 4 Carbon..." else "Deep reasoning with Gemini 4 Carbon...")
                                }
                            }
                            is AiStreamState.Streaming -> {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = advisorState.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }
                            is AiStreamState.Success -> {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = advisorState.text,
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
                                        text = advisorState.message,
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
        }
    }
}

@Composable
private fun DiagnosticCard(
    item: CapabilityDiagnostic,
    isArabic: Boolean,
    onOpenSettings: (String) -> Unit,
    onRequestNotificationPermission: () -> Unit
) {
    val (pillLabel, pillBg, pillFg) = when (item.state) {
        CapabilityState.ACTIVE -> Triple(
            if (isArabic) "نشط" else "Active",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        CapabilityState.READY -> Triple(
            if (isArabic) "جاهز" else "Ready",
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        CapabilityState.READY_NEEDS_CONSENT -> Triple(
            if (isArabic) "يحتاج إذن" else "Consent Needed",
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer
        )
        CapabilityState.INTENTIONALLY_DISABLED -> Triple(
            if (isArabic) "معطّل للخصوصية" else "Privacy-Off",
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        CapabilityState.RESTRICTED_BY_OS -> Triple(
            if (isArabic) "مقيّد من النظام" else "OS Boundary",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isArabic) item.titleAr else item.titleEn,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                StatusPill(
                    label = pillLabel,
                    containerColor = pillBg,
                    contentColor = pillFg
                )
            }
            Text(
                text = if (isArabic) item.summaryAr else item.summaryEn,
                style = MaterialTheme.typography.bodyMedium
            )
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isArabic) item.osLimitationNoteAr else item.osLimitationNoteEn,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(10.dp)
                )
            }
            if (item.id == "notifications" &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                item.state != CapabilityState.ACTIVE
            ) {
                Button(
                    onClick = onRequestNotificationPermission,
                    modifier = Modifier.testTag("request_notifications_permission")
                ) {
                    Text(if (isArabic) "منح إذن الإشعارات" else "Grant Notification Permission")
                }
            }
            if (!item.settingsAction.isNullOrBlank()) {
                OutlinedButton(
                    onClick = { onOpenSettings(item.settingsAction) },
                    modifier = Modifier.testTag("open_settings_${item.id}")
                ) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(if (isArabic) "فتح إعدادات النظام" else "Open System Settings")
                }
            }
        }
    }
}

package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.AegisSettings
import com.example.domain.model.AppLanguage
import com.example.domain.model.AuditEvent
import com.example.domain.model.AuditReason
import com.example.ui.components.AegisSectionHeader
import com.example.ui.components.CommitmentLockBanner
import com.example.ui.components.StatusPill
import com.example.ui.viewmodel.FocusTimerUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusAuditScreen(
    settings: AegisSettings,
    nowTickMs: Long,
    timerState: FocusTimerUiState,
    auditEvents: List<AuditEvent>,
    onSelectDuration: (Int) -> Unit,
    onToggleTimer: () -> Unit,
    onCompleteNow: () -> Unit,
    onSetCooldownMinutes: (Int) -> Unit,
    onActivateCommitmentLock: () -> Unit,
    onClearAuditLog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isArabic = settings.language == AppLanguage.ARABIC
    var selectedReason by remember { mutableStateOf<AuditReason?>(null) }
    var searchFilter by remember { mutableStateOf("") }

    val filteredEvents = remember(auditEvents, selectedReason, searchFilter) {
        auditEvents.filter { ev ->
            (selectedReason == null || ev.reason == selectedReason) &&
                (searchFilter.isBlank() ||
                    ev.sourceApp.contains(searchFilter, ignoreCase = true) ||
                    ev.targetDomainOrLabel.contains(searchFilter, ignoreCase = true) ||
                    ev.details.contains(searchFilter, ignoreCase = true))
        }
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
                FocusTimerCard(
                    timerState = timerState,
                    isArabic = isArabic,
                    onSelectDuration = onSelectDuration,
                    onToggleTimer = onToggleTimer,
                    onCompleteNow = onCompleteNow
                )
            }

            item {
                CommitmentLockCard(
                    settings = settings,
                    nowTickMs = nowTickMs,
                    isArabic = isArabic,
                    onSetCooldownMinutes = onSetCooldownMinutes,
                    onActivateCommitmentLock = onActivateCommitmentLock
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AegisSectionHeader(
                        title = if (isArabic) "سجل التدقيق المحلي (خصوصية تامة)" else "Privacy-First Local Audit Log",
                        subtitle = if (isArabic) "لا يتم رفع أي وسائط خام افتراضياً" else "Zero raw media stored or uploaded",
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onClearAuditLog,
                        enabled = auditEvents.isNotEmpty(),
                        modifier = Modifier.testTag("clear_audit_log_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = if (isArabic) "مسح السجل" else "Clear Audit Log"
                        )
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchFilter,
                    onValueChange = { searchFilter = it },
                    label = {
                        Text(
                            if (isArabic) "تصفية حسب التطبيق أو النطاق..." else "Filter by app, domain, or detail..."
                        )
                    },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("audit_search_input")
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = selectedReason == null,
                        onClick = { selectedReason = null },
                        label = { Text(if (isArabic) "الكل" else "All") }
                    )
                    AuditReason.entries.forEach { reason ->
                        FilterChip(
                            selected = selectedReason == reason,
                            onClick = { selectedReason = if (selectedReason == reason) null else reason },
                            label = { Text(reasonLabel(reason, isArabic)) },
                            modifier = Modifier.testTag("audit_filter_${reason.name.lowercase()}")
                        )
                    }
                }
            }

            if (filteredEvents.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_empty_audit),
                                contentDescription = if (isArabic) "سجل التدقيق فارغ" else "Empty audit log artwork",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth(0.7f)
                                    .height(140.dp)
                                    .clip(MaterialTheme.shapes.medium)
                            )
                            Text(
                                text = if (isArabic) {
                                    "لا توجد أحداث مسجلة حالياً"
                                } else {
                                    "No audit events recorded yet"
                                },
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (isArabic) {
                                    "عند فحص صورة أو فيديو أو حجب نطاق أو تفعيل قفل الالتزام، سيظهر السجل المحلي هنا."
                                } else {
                                    "Events from Safe Browser blocks, media scans, video checks, and commitment locks appear locally here."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(filteredEvents, key = { it.id }) { event ->
                    AuditEventCard(event = event, isArabic = isArabic)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FocusTimerCard(
    timerState: FocusTimerUiState,
    isArabic: Boolean,
    onSelectDuration: (Int) -> Unit,
    onToggleTimer: () -> Unit,
    onCompleteNow: () -> Unit
) {
    val totalSec = (timerState.selectedDurationMinutes * 60).coerceAtLeast(1)
    val progress = 1f - (timerState.remainingSeconds.toFloat() / totalSec.toFloat())
    val mins = timerState.remainingSeconds / 60
    val secs = timerState.remainingSeconds % 60
    val ringColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.outlineVariant

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AegisSectionHeader(
                title = if (isArabic) "مؤقت التركيز السياقي" else "Contextual Focus Timer",
                subtitle = if (isArabic) "سجّل جلسات الانضباط لتحديث مخطط الأسبوع" else "Log discipline sprints directly to your weekly summary"
            )

            Box(
                modifier = Modifier.size(164.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val stroke = Stroke(width = 14f, cap = StrokeCap.Round)
                    drawArc(
                        color = trackColor,
                        startAngle = -90f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = stroke
                    )
                    drawArc(
                        color = ringColor,
                        startAngle = -90f,
                        sweepAngle = 360f * progress.coerceIn(0f, 1f),
                        useCenter = false,
                        style = stroke
                    )
                }
                Text(
                    text = "%02d:%02d".format(mins, secs),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold
                )
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 25, 45, 60).forEach { m ->
                    FilterChip(
                        selected = timerState.selectedDurationMinutes == m,
                        onClick = { onSelectDuration(m) },
                        enabled = !timerState.isRunning,
                        label = { Text(if (isArabic) "$m د" else "${m}m") }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onToggleTimer,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("focus_timer_toggle_button")
                ) {
                    Icon(
                        imageVector = if (timerState.isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(
                        if (timerState.isRunning) {
                            if (isArabic) "إيقاف مؤقت" else "Pause"
                        } else {
                            if (isArabic) "بدء الجلسة" else "Start Sprint"
                        }
                    )
                }
                OutlinedButton(
                    onClick = onCompleteNow,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("focus_timer_log_now_button")
                ) {
                    Text(if (isArabic) "تسجيل مكتملة" else "Log Complete")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommitmentLockCard(
    settings: AegisSettings,
    nowTickMs: Long,
    isArabic: Boolean,
    onSetCooldownMinutes: (Int) -> Unit,
    onActivateCommitmentLock: () -> Unit
) {
    val locked = settings.isCommitmentLocked(nowTickMs)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AegisSectionHeader(
                title = if (isArabic) "قفل الالتزام ومهلة التهدئة" else "Commitment Lock & Cooldown",
                subtitle = if (isArabic) {
                    "يمنع تخفيف القواعد أو خفض الحساسية حتى انتهاء المهلة."
                } else {
                    "Prevents lowering strictness or disabling blocklists until cooldown expires."
                }
            )
            if (locked) {
                CommitmentLockBanner(
                    remainingSeconds = settings.remainingLockSeconds(nowTickMs),
                    isArabic = isArabic
                )
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 15, 30, 60).forEach { mins ->
                        FilterChip(
                            selected = settings.cooldownMinutes == mins,
                            onClick = { onSetCooldownMinutes(mins) },
                            label = { Text(if (isArabic) "$mins دقيقة" else "${mins}m") }
                        )
                    }
                }
                Button(
                    onClick = onActivateCommitmentLock,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("activate_commitment_lock_button")
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        if (isArabic) {
                            "تفعيل قفل الالتزام (${settings.cooldownMinutes} د)"
                        } else {
                            "Activate Commitment Lock (${settings.cooldownMinutes}m)"
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AuditEventCard(event: AuditEvent, isArabic: Boolean) {
    val formatter = remember { SimpleDateFormat("HH:mm:ss • dd MMM", Locale.getDefault()) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${event.sourceApp} → ${event.targetDomainOrLabel}",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                StatusPill(
                    label = reasonLabel(event.reason, isArabic),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    leadingDot = false
                )
            }
            Text(
                text = event.actionTaken,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = event.details,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = formatter.format(Date(event.timestampMs)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun reasonLabel(reason: AuditReason, isArabic: Boolean): String = when (reason) {
    AuditReason.DNS_BLOCK -> if (isArabic) "حجب DNS" else "DNS Block"
    AuditReason.MEDIA_BLUR -> if (isArabic) "فحص وسائط" else "Media Scan"
    AuditReason.BROWSER_GUARD -> if (isArabic) "حارس المتصفح" else "Browser Guard"
    AuditReason.FOCUS_LOCK -> if (isArabic) "قفل الالتزام" else "Focus Lock"
    AuditReason.VIDEO_SCAN -> if (isArabic) "فحص فيديو" else "Video AI"
}

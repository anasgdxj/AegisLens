package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.model.AegisSettings
import com.example.domain.model.AppLanguage
import com.example.domain.model.DailyDisciplinePoint
import com.example.domain.model.ProtectionProfile
import com.example.ui.components.AegisSectionHeader
import com.example.ui.components.CommitmentLockBanner
import com.example.ui.components.OsBoundaryDisclaimerCard
import com.example.ui.components.StatusPill
import com.example.ui.components.WeeklyDisciplineChart
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    settings: AegisSettings,
    nowTickMs: Long,
    isVpnRunning: Boolean,
    activeRuleCount: Int,
    weeklySummary: List<DailyDisciplinePoint>,
    onToggleShield: (Boolean) -> Unit,
    onToggleDns: (Boolean) -> Unit,
    onToggleMediaBlur: (Boolean) -> Unit,
    onSensitivityChange: (Float) -> Unit,
    onSelectProfile: (ProtectionProfile) -> Unit,
    onNavigateToInspector: () -> Unit,
    onNavigateToDiagnostics: () -> Unit,
    onActivateCommitmentLock: () -> Unit,
    isVisualShieldRunning: Boolean,
    onStartVisualShield: () -> Unit,
    onStopVisualShield: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isArabic = settings.language == AppLanguage.ARABIC
    val isLocked = settings.isCommitmentLocked(nowTickMs)

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                ShieldHeroStatusCard(
                    settings = settings,
                    isLocked = isLocked,
                    isVpnRunning = isVpnRunning,
                    activeRuleCount = activeRuleCount,
                    isArabic = isArabic,
                    onToggleShield = onToggleShield
                )
            }

            item {
                AnimatedVisibility(visible = isLocked) {
                    CommitmentLockBanner(
                        remainingSeconds = settings.remainingLockSeconds(nowTickMs),
                        isArabic = isArabic
                    )
                }
            }

            item {
                AegisSectionHeader(
                    title = if (isArabic) "أوضاع الحماية السريعة" else "Protection Profiles",
                    subtitle = if (isArabic) {
                        "تبديل فوري لمستوى التصفية وحساسية المصنّف"
                    } else {
                        "Instant presets for DNS filtering & visual classifier thresholds"
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProtectionProfile.entries.forEach { profile ->
                        val label = when (profile) {
                            ProtectionProfile.BALANCED -> if (isArabic) "متوازن" else "Balanced"
                            ProtectionProfile.STRICT -> if (isArabic) "صارم" else "Strict"
                            ProtectionProfile.DEEP_FOCUS -> if (isArabic) "تركيز عميق" else "Deep Focus"
                            ProtectionProfile.CUSTOM -> if (isArabic) "مخصّص" else "Custom"
                        }
                        FilterChip(
                            selected = settings.activeProfile == profile,
                            onClick = { onSelectProfile(profile) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("profile_chip_${profile.name.lowercase()}")
                        )
                    }
                }
            }

            item {
                QuickControlsCard(
                    settings = settings,
                    isArabic = isArabic,
                    onToggleDns = onToggleDns,
                    onToggleMediaBlur = onToggleMediaBlur,
                    onSensitivityChange = onSensitivityChange,
                    onActivateCommitmentLock = onActivateCommitmentLock,
                    isVisualShieldRunning = isVisualShieldRunning,
                    onStartVisualShield = onStartVisualShield,
                    onStopVisualShield = onStopVisualShield
                )
            }

            item {
                WeeklyDisciplineChart(
                    points = weeklySummary,
                    isArabic = isArabic
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = onNavigateToInspector,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dashboard_open_inspector")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(if (isArabic) "فحص الوسائط والفيديو" else "Safe Browser & Scan")
                    }
                    OutlinedButton(
                        onClick = onNavigateToDiagnostics,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("dashboard_open_advisor")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Psychology,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(if (isArabic) "المستشار والتشخيص" else "Diagnostics & AI")
                    }
                }
            }

            item {
                OsBoundaryDisclaimerCard(
                    text = if (isArabic) {
                        "حدود النظام: يعمل AegisLens على مستوى المتصفح الآمن، ملفات الوسائط المختارة، وقواعد DNS المحلية. لا تدّعي الواجهة حجب البكسلات داخل التطبيقات المشفرة أو المحمية بـ DRM."
                    } else {
                        "OS Boundary: AegisLens inspects inside its Safe Browser & user-selected media and manages local DNS rules. Android sandboxing prevents guaranteed pixel blocking inside encrypted/DRM third-party apps."
                    }
                )
            }
        }
    }
}

@Composable
private fun ShieldHeroStatusCard(
    settings: AegisSettings,
    isLocked: Boolean,
    isVpnRunning: Boolean,
    activeRuleCount: Int,
    isArabic: Boolean,
    onToggleShield: (Boolean) -> Unit
) {
    val statusColor = when {
        !settings.isShieldActive -> MaterialTheme.colorScheme.surfaceContainerHighest
        isLocked -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val statusTextColor = when {
        !settings.isShieldActive -> MaterialTheme.colorScheme.onSurfaceVariant
        isLocked -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }
    val statusLabel = when {
        !settings.isShieldActive -> if (isArabic) "وضع الاستعداد" else "Standby"
        isLocked -> if (isArabic) "محمي + قفل التزام" else "Shield + Lock Active"
        else -> if (isArabic) "الدرع نشط" else "Shield Active"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(
            1.dp,
            if (settings.isShieldActive) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        )
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_shield_hero),
                contentDescription = if (isArabic) "خلفية درع AegisLens" else "AegisLens shield banner",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .clip(MaterialTheme.shapes.large)
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xCC070D14),
                                Color(0xEB070D14)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        label = statusLabel,
                        containerColor = statusColor,
                        contentColor = statusTextColor
                    )
                    Switch(
                        checked = settings.isShieldActive,
                        onCheckedChange = onToggleShield,
                        modifier = Modifier.testTag("master_shield_switch")
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (isArabic) "غلاف بصري وانضباط رقمي" else "Visual Shield & Digital Discipline",
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isArabic) {
                            "قواعد DNS النشطة: $activeRuleCount • نفق VPN: ${if (isVpnRunning) "متصل" else "جاهز"}"
                        } else {
                            "Active DNS rules: $activeRuleCount • Local VPN: ${if (isVpnRunning) "Running" else "Standby"}"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFCBD5E1)
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AssistChip(
                        onClick = {},
                        enabled = false,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Security,
                                contentDescription = null,
                                tint = Color(0xFF34D399),
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = {
                            Text(
                                text = if (isArabic) "محلي أولاً" else "Local-First",
                                color = Color.White
                            )
                        }
                    )
                    AssistChip(
                        onClick = {},
                        enabled = false,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = Color(0xFF22D3EE),
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = {
                            Text(
                                text = "${(settings.sensitivityThreshold * 100).roundToInt()}%",
                                color = Color.White
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickControlsCard(
    settings: AegisSettings,
    isArabic: Boolean,
    onToggleDns: (Boolean) -> Unit,
    onToggleMediaBlur: (Boolean) -> Unit,
    onSensitivityChange: (Float) -> Unit,
    onActivateCommitmentLock: () -> Unit,
    isVisualShieldRunning: Boolean,
    onStartVisualShield: () -> Unit,
    onStopVisualShield: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Dns,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = if (isArabic) "حارس قواعد DNS والمتصفح" else "DNS & Safe-Browser Guard",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = if (isArabic) "تطبيق قوائم الحجب والسماح" else "Enforce blocklists & allowlists",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = settings.isDnsFilterEnabled,
                    onCheckedChange = onToggleDns,
                    modifier = Modifier.testTag("quick_dns_switch")
                )
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BlurOn,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = if (isArabic) "تمويه الأشخاص على الشاشة" else "Screen-wide person pixelation",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    Text(
                        text = if (isArabic) {
                            "يكشف الأشخاص محلياً ويموّه مناطقهم. يتطلب موافقة التقاط الشاشة وتفعيل خدمة إمكانية الوصول؛ لا يرفع الإطارات إلى السحابة."
                        } else {
                            "Detects people locally and pixelates their regions. Requires screen-capture consent and the Accessibility overlay service; frames are not uploaded."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = if (isVisualShieldRunning) onStopVisualShield else onStartVisualShield,
                        modifier = Modifier.fillMaxWidth().testTag("visual_shield_toggle")
                    ) {
                        Text(
                            when {
                                isVisualShieldRunning && isArabic -> "إيقاف التمويه"
                                isVisualShieldRunning -> "Stop visual protection"
                                isArabic -> "بدء تمويه الأشخاص"
                                else -> "Start visual protection"
                            }
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (isArabic) "عتبة حساسية المصنّف (أقل = تشدد أعلى)" else "Classifier Trigger Threshold (Lower = Stricter)",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = "${(settings.sensitivityThreshold * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = settings.sensitivityThreshold,
                    onValueChange = onSensitivityChange,
                    valueRange = 0.25f..0.95f,
                    modifier = Modifier.testTag("sensitivity_slider")
                )
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (isArabic) {
                                "تفعيل قفل التزام (${settings.cooldownMinutes} د)"
                            } else {
                                "Lock strictness for ${settings.cooldownMinutes}m"
                            },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    OutlinedButton(
                        onClick = onActivateCommitmentLock,
                        modifier = Modifier.testTag("dashboard_lock_button")
                    ) {
                        Text(if (isArabic) "قفل الآن" else "Engage Lock")
                    }
                }
            }
        }
    }
}

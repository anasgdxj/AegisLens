package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.model.AegisSettings
import com.example.domain.model.AppLanguage
import com.example.domain.model.DnsRule
import com.example.domain.model.RuleCategory
import com.example.domain.model.RuleListType
import com.example.ui.components.AegisSectionHeader
import com.example.ui.components.StatusPill

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DnsRulesScreen(
    settings: AegisSettings,
    rules: List<DnsRule>,
    isVpnRunning: Boolean,
    prepareVpnIntent: () -> Intent?,
    onStartVpn: () -> Unit,
    onStopVpn: () -> Unit,
    onToggleCategory: (RuleCategory, Boolean) -> Unit,
    onAddRule: (String, RuleListType, RuleCategory) -> Unit,
    onToggleRule: (DnsRule, Boolean) -> Unit,
    onDeleteRule: (DnsRule) -> Unit,
    modifier: Modifier = Modifier
) {
    val isArabic = settings.language == AppLanguage.ARABIC
    var selectedTab by remember { mutableStateOf(RuleListType.BLOCKLIST) }
    var searchQuery by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            onStartVpn()
        }
    }

    val filteredRules = remember(rules, selectedTab, searchQuery) {
        rules.filter { rule ->
            rule.listType == selectedTab &&
                (searchQuery.isBlank() || rule.domain.contains(searchQuery.trim(), ignoreCase = true))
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
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VpnKey,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = if (isArabic) "نفق DNS المحلي (بدون روت)" else "Local DNS VPN Tunnel",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            StatusPill(
                                label = if (isVpnRunning) {
                                    if (isArabic) "نشط" else "Active"
                                } else {
                                    if (isArabic) "متوقف" else "Idle"
                                },
                                containerColor = if (isVpnRunning) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                                contentColor = if (isVpnRunning) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        Text(
                            text = if (isArabic) {
                                "يعمل محلياً لتصفية النطاقات القياسية. ملاحظة: التطبيقات التي تفرض DNS مشفر (DoH) قد تتجاوز النفق المحلي."
                            } else {
                                "Routes standard DNS locally against your rulelists. Note: apps enforcing Encrypted DNS (DoH/DoT) can bypass local DNS tunnels."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (!isVpnRunning) {
                                Button(
                                    onClick = {
                                        val consentIntent = prepareVpnIntent()
                                        if (consentIntent != null) {
                                            vpnPermissionLauncher.launch(consentIntent)
                                        } else {
                                            onStartVpn()
                                        }
                                    },
                                    modifier = Modifier.testTag("start_local_vpn_button")
                                ) {
                                    Text(if (isArabic) "تشغيل نفق DNS" else "Start Local VPN")
                                }
                            } else {
                                OutlinedButton(
                                    onClick = onStopVpn,
                                    modifier = Modifier.testTag("stop_local_vpn_button")
                                ) {
                                    Text(if (isArabic) "إيقاف النفق" else "Stop Tunnel")
                                }
                            }
                        }
                    }
                }
            }

            item {
                AegisSectionHeader(
                    title = if (isArabic) "فئات الحجب" else "Category Shields",
                    subtitle = if (isArabic) "اختر الفئات النشطة لملفك الحالي" else "Toggle category rules applied by DNS & Safe Browser"
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RuleCategory.entries.filter { it != RuleCategory.CUSTOM }.forEach { category ->
                        val active = category in settings.enabledCategories
                        FilterChip(
                            selected = active,
                            onClick = { onToggleCategory(category, !active) },
                            label = { Text(categoryLabel(category, isArabic)) },
                            modifier = Modifier.testTag("category_chip_${category.name.lowercase()}")
                        )
                    }
                }
            }

            item {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    RuleListType.entries.forEachIndexed { index, listType ->
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = RuleListType.entries.size
                            ),
                            selected = selectedTab == listType,
                            onClick = { selectedTab = listType },
                            modifier = Modifier.testTag("rule_tab_${listType.name.lowercase()}")
                        ) {
                            Text(
                                when (listType) {
                                    RuleListType.BLOCKLIST -> if (isArabic) "قائمة الحجب" else "Blocklist"
                                    RuleListType.ALLOWLIST -> if (isArabic) "قائمة السماح" else "Allowlist"
                                }
                            )
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text(if (isArabic) "ابحث عن نطاق..." else "Search domain...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dns_search_input")
                )
            }

            if (filteredRules.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Text(
                            text = if (isArabic) {
                                "لا توجد قواعد مطابقة. اضغط + لإضافة نطاق."
                            } else {
                                "No matching domain rules. Tap + to add a custom rule."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }
            } else {
                items(filteredRules, key = { it.id }) { rule ->
                    RuleRowCard(
                        rule = rule,
                        isArabic = isArabic,
                        onToggle = { enabled -> onToggleRule(rule, enabled) },
                        onDelete = { onDeleteRule(rule) }
                    )
                }
            }
        }

        FloatingActionButton(
            onClick = { showAddDialog = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("add_dns_rule_fab")
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = if (isArabic) "إضافة قاعدة نطاق" else "Add DNS Rule"
            )
        }
    }

    if (showAddDialog) {
        AddDnsRuleDialog(
            initialListType = selectedTab,
            isArabic = isArabic,
            onDismiss = { showAddDialog = false },
            onConfirm = { domain, listType, category ->
                onAddRule(domain, listType, category)
                showAddDialog = false
            }
        )
    }
}

@Composable
private fun RuleRowCard(
    rule: DnsRule,
    isArabic: Boolean,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = rule.domain,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${categoryLabel(rule.category, isArabic)} • ${if (isArabic) "مرات التطابق:" else "Hits:"} ${rule.hitCount}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = rule.isEnabled,
                onCheckedChange = onToggle,
                modifier = Modifier.testTag("toggle_rule_${rule.id}")
            )
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_rule_${rule.id}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = if (isArabic) "حذف القاعدة" else "Delete rule",
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddDnsRuleDialog(
    initialListType: RuleListType,
    isArabic: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, RuleListType, RuleCategory) -> Unit
) {
    var domain by remember { mutableStateOf("") }
    var listType by remember { mutableStateOf(initialListType) }
    var category by remember { mutableStateOf(RuleCategory.CUSTOM) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isArabic) "إضافة قاعدة نطاق" else "Add Domain Rule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = domain,
                    onValueChange = { domain = it },
                    label = { Text(if (isArabic) "النطاق (مثال: shorts.youtube.com)" else "Domain (e.g. shorts.youtube.com)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_domain_input")
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RuleListType.entries.forEach { type ->
                        FilterChip(
                            selected = listType == type,
                            onClick = { listType = type },
                            label = {
                                Text(
                                    if (type == RuleListType.BLOCKLIST) {
                                        if (isArabic) "حجب" else "Blocklist"
                                    } else {
                                        if (isArabic) "سماح" else "Allowlist"
                                    }
                                )
                            }
                        )
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RuleCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(categoryLabel(cat, isArabic)) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(domain, listType, category) },
                enabled = domain.isNotBlank(),
                modifier = Modifier.testTag("dialog_save_rule_button")
            ) {
                Text(if (isArabic) "حفظ" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isArabic) "إلغاء" else "Cancel")
            }
        }
    )
}

fun categoryLabel(category: RuleCategory, isArabic: Boolean): String = when (category) {
    RuleCategory.ADULT_EXPLICIT -> if (isArabic) "محتوى حساس" else "Explicit"
    RuleCategory.TRACKERS -> if (isArabic) "تتبع وإعلانات" else "Trackers"
    RuleCategory.SHORT_FORM_FEEDS -> if (isArabic) "مقاطع قصيرة" else "Short-Form"
    RuleCategory.SOCIAL_DISTRACTIONS -> if (isArabic) "تشتيت اجتماعي" else "Social"
    RuleCategory.GAMBLING_IMPULSE -> if (isArabic) "مقامرة وإنفاق" else "Gambling"
    RuleCategory.CUSTOM -> if (isArabic) "مخصّص" else "Custom"
}

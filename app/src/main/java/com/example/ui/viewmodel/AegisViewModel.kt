package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AegisAiEngine
import com.example.ai.AiStreamState
import com.example.data.remote.AegisFirestoreRepository
import com.example.data.remote.CloudDnsRule
import com.example.data.remote.CloudFocusSession
import com.example.data.remote.CloudShieldProfile
import com.example.data.remote.CloudSyncRepository
import com.example.data.repository.AuditRepository
import com.example.data.repository.DomainDecision
import com.example.data.repository.PreferencesRepository
import com.example.data.repository.RoomRuleRepository
import com.example.data.repository.RuleRepository
import com.example.diagnostics.CapabilityDiagnosticsInspector
import com.example.domain.model.AegisSettings
import com.example.domain.model.AppLanguage
import com.example.domain.model.AuditEvent
import com.example.domain.model.AuditReason
import com.example.domain.model.CapabilityDiagnostic
import com.example.domain.model.DailyDisciplinePoint
import com.example.domain.model.DnsRule
import com.example.domain.model.FocusSessionRecord
import com.example.domain.model.OverlayMode
import com.example.domain.model.ProtectionProfile
import com.example.domain.model.RuleCategory
import com.example.domain.model.RuleListType
import com.example.ml.GeminiVisionMediaClassifier
import com.example.ml.MediaClassificationResult
import com.example.ml.MediaClassifier
import com.example.ml.OnDeviceHeuristicClassifier
import com.example.vpn.AegisDnsVpnService
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

data class FocusTimerUiState(
    val selectedDurationMinutes: Int = 25,
    val remainingSeconds: Int = 25 * 60,
    val isRunning: Boolean = false
)

data class MediaInspectorUiState(
    val selectedBitmap: Bitmap? = null,
    val selectedLabel: String = "",
    val isScanning: Boolean = false,
    val useCloudVisionAssist: Boolean = false,
    val result: MediaClassificationResult? = null,
    val manualOverrideRevealed: Boolean = false,
    val errorMessage: String? = null
)

data class SafeBrowserUiState(
    val urlInput: String = "https://developer.android.com",
    val activeUrl: String = "https://developer.android.com",
    val blockedDecision: DomainDecision? = null,
    val reloadNonce: Int = 0
)

sealed interface CloudUiState<out T> {
    data object Loading : CloudUiState<Nothing>
    data class Success<T>(val data: T) : CloudUiState<T>
    data class Error(val message: String) : CloudUiState<Nothing>
}

class AegisViewModel(
    private val appContext: Application,
    private val currentUserId: String,
    private val ruleRepository: RuleRepository,
    private val auditRepository: AuditRepository,
    private val preferencesRepository: PreferencesRepository,
    private val cloudSyncRepository: CloudSyncRepository,
    private val localClassifier: MediaClassifier = OnDeviceHeuristicClassifier(),
    private val cloudVisionClassifier: MediaClassifier = GeminiVisionMediaClassifier(localClassifier),
    private val aiEngine: AegisAiEngine = AegisAiEngine(),
    private val diagnosticsInspector: CapabilityDiagnosticsInspector = CapabilityDiagnosticsInspector(appContext)
) : ViewModel() {

    val settings: StateFlow<AegisSettings> = preferencesRepository.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AegisSettings()
    )

    val rules: StateFlow<List<DnsRule>> = ruleRepository.rules.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val auditEvents: StateFlow<List<AuditEvent>> = auditRepository.auditEvents.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val focusSessions: StateFlow<List<FocusSessionRecord>> = auditRepository.focusSessions.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val cloudRulesState: StateFlow<CloudUiState<List<CloudDnsRule>>> =
        cloudSyncRepository.observeCloudRules(currentUserId)
            .map<List<CloudDnsRule>, CloudUiState<List<CloudDnsRule>>> { CloudUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing cloud DNS rules", rootError)
                emit(CloudUiState.Error(rootError.message ?: "Failed to sync cloud DNS rules"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = CloudUiState.Loading
            )

    val cloudSessionsState: StateFlow<CloudUiState<List<CloudFocusSession>>> =
        cloudSyncRepository.observeCloudFocusSessions(currentUserId)
            .map<List<CloudFocusSession>, CloudUiState<List<CloudFocusSession>>> { CloudUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing cloud focus sessions", rootError)
                emit(CloudUiState.Error(rootError.message ?: "Failed to sync focus sessions"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = CloudUiState.Loading
            )

    val cloudProfileState: StateFlow<CloudUiState<CloudShieldProfile?>> =
        cloudSyncRepository.observeCloudShieldProfile(currentUserId)
            .map<CloudShieldProfile?, CloudUiState<CloudShieldProfile?>> { CloudUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing cloud shield profile", rootError)
                emit(CloudUiState.Error(rootError.message ?: "Failed to sync shield profile"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = CloudUiState.Loading
            )

    val weeklySummary: StateFlow<List<DailyDisciplinePoint>> = combine(
        auditEvents,
        focusSessions
    ) { events, sessions ->
        buildWeeklySummary(events, sessions)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val isVpnRunning: StateFlow<Boolean> = AegisDnsVpnService.isTunnelActive

    private val _nowTickMs = MutableStateFlow(System.currentTimeMillis())
    val nowTickMs: StateFlow<Long> = _nowTickMs.asStateFlow()

    private val _focusTimer = MutableStateFlow(FocusTimerUiState())
    val focusTimer: StateFlow<FocusTimerUiState> = _focusTimer.asStateFlow()

    private val _mediaInspector = MutableStateFlow(MediaInspectorUiState())
    val mediaInspector: StateFlow<MediaInspectorUiState> = _mediaInspector.asStateFlow()

    private val _safeBrowser = MutableStateFlow(SafeBrowserUiState())
    val safeBrowser: StateFlow<SafeBrowserUiState> = _safeBrowser.asStateFlow()

    private val _videoAnalysisState = MutableStateFlow<AiStreamState>(AiStreamState.Idle)
    val videoAnalysisState: StateFlow<AiStreamState> = _videoAnalysisState.asStateFlow()

    private val _selectedVideoName = MutableStateFlow<String?>(null)
    val selectedVideoName: StateFlow<String?> = _selectedVideoName.asStateFlow()

    private val _advisorState = MutableStateFlow<AiStreamState>(AiStreamState.Idle)
    val advisorState: StateFlow<AiStreamState> = _advisorState.asStateFlow()

    private val _diagnostics = MutableStateFlow<List<CapabilityDiagnostic>>(emptyList())
    val diagnostics: StateFlow<List<CapabilityDiagnostic>> = _diagnostics.asStateFlow()

    private val _transientNotice = MutableStateFlow<String?>(null)
    val transientNotice: StateFlow<String?> = _transientNotice.asStateFlow()

    private var timerJob: Job? = null
    private var isCompletingFocusSession = false
    private var videoJob: Job? = null
    private var advisorJob: Job? = null

    init {
        viewModelScope.launch {
            ruleRepository.ensureDefaultRulesSeeded()
            refreshDiagnostics()
        }
        viewModelScope.launch {
            while (true) {
                _nowTickMs.value = System.currentTimeMillis()
                delay(1_000L)
            }
        }
        viewModelScope.launch {
            settings.collect { persisted ->
                if (_focusTimer.value.isRunning || isCompletingFocusSession) return@collect

                val duration = persisted.focusTimerDurationMinutes.coerceIn(1, 240)
                val endAt = persisted.focusTimerEndAtMs
                if (endAt > 0L) {
                    val remaining = ((endAt - System.currentTimeMillis() + 999L) / 1_000L)
                        .coerceAtLeast(0L)
                        .toInt()
                    _focusTimer.value = FocusTimerUiState(
                        selectedDurationMinutes = duration,
                        remainingSeconds = remaining,
                        isRunning = remaining > 0
                    )
                    if (remaining > 0) {
                        startFocusTimer(endAt)
                    } else {
                        finishFocusSession()
                    }
                } else {
                    _focusTimer.value = FocusTimerUiState(
                        selectedDurationMinutes = duration,
                        remainingSeconds = persisted.focusTimerRemainingSeconds.coerceAtLeast(0),
                        isRunning = false
                    )
                }
            }
        }
    }

    fun consumeNotice() {
        _transientNotice.value = null
    }

    fun refreshDiagnostics() {
        _diagnostics.value = diagnosticsInspector.inspectAll()
    }

    fun toggleLanguage() {
        viewModelScope.launch {
            preferencesRepository.updateSettings { current ->
                current.copy(
                    language = if (current.language == AppLanguage.ENGLISH) {
                        AppLanguage.ARABIC
                    } else {
                        AppLanguage.ENGLISH
                    }
                )
            }
        }
    }

    fun toggleDarkTheme(isCurrentlyDark: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updateSettings { current ->
                current.copy(darkThemeOverride = !isCurrentlyDark)
            }
        }
    }

    fun setShieldActive(active: Boolean) {
        val current = settings.value
        if (!active && current.isCommitmentLocked()) {
            _transientNotice.value = lockNoticeMessage(current)
            return
        }
        viewModelScope.launch {
            preferencesRepository.updateSettings { it.copy(isShieldActive = active) }
        }
    }

    fun setDnsFilterEnabled(enabled: Boolean) {
        val current = settings.value
        if (!enabled && current.isCommitmentLocked()) {
            _transientNotice.value = lockNoticeMessage(current)
            return
        }
        viewModelScope.launch {
            preferencesRepository.updateSettings { it.copy(isDnsFilterEnabled = enabled) }
        }
    }

    fun setMediaBlurEnabled(enabled: Boolean) {
        val current = settings.value
        if (!enabled && current.isCommitmentLocked()) {
            _transientNotice.value = lockNoticeMessage(current)
            return
        }
        viewModelScope.launch {
            preferencesRepository.updateSettings { it.copy(isMediaBlurEnabled = enabled) }
        }
    }

    fun setSensitivityThreshold(threshold: Float) {
        val current = settings.value
        if (threshold > current.sensitivityThreshold && current.isCommitmentLocked()) {
            _transientNotice.value = lockNoticeMessage(current)
            return
        }
        val clamped = threshold.coerceIn(0.25f, 0.95f)
        viewModelScope.launch {
            preferencesRepository.updateSettings {
                it.copy(sensitivityThreshold = clamped)
            }
            val updated = settings.value
            cloudSyncRepository.saveCloudShieldProfile(
                activeProfile = updated.activeProfile,
                sensitivityThreshold = clamped,
                overlayMode = updated.overlayMode,
                cooldownMinutes = updated.cooldownMinutes
            )
        }
    }

    fun setOverlayMode(mode: OverlayMode) {
        viewModelScope.launch {
            preferencesRepository.updateSettings { it.copy(overlayMode = mode) }
            val updated = settings.value
            cloudSyncRepository.saveCloudShieldProfile(
                activeProfile = updated.activeProfile,
                sensitivityThreshold = updated.sensitivityThreshold,
                overlayMode = mode,
                cooldownMinutes = updated.cooldownMinutes
            )
        }
    }

    fun applyProfile(profile: ProtectionProfile) {
        val current = settings.value
        val currentRank = profileStrictnessRank(current.activeProfile)
        val targetRank = profileStrictnessRank(profile)
        if (targetRank < currentRank && current.isCommitmentLocked()) {
            _transientNotice.value = lockNoticeMessage(current)
            return
        }
        viewModelScope.launch {
            var nextThreshold = current.sensitivityThreshold
            preferencesRepository.updateSettings { prev ->
                when (profile) {
                    ProtectionProfile.BALANCED -> {
                        nextThreshold = 0.65f
                        prev.copy(
                            activeProfile = profile,
                            sensitivityThreshold = 0.65f,
                            enabledCategories = setOf(
                                RuleCategory.ADULT_EXPLICIT,
                                RuleCategory.TRACKERS,
                                RuleCategory.GAMBLING_IMPULSE
                            )
                        )
                    }
                    ProtectionProfile.STRICT -> {
                        nextThreshold = 0.45f
                        prev.copy(
                            activeProfile = profile,
                            isShieldActive = true,
                            isDnsFilterEnabled = true,
                            isMediaBlurEnabled = true,
                            sensitivityThreshold = 0.45f,
                            enabledCategories = setOf(
                                RuleCategory.ADULT_EXPLICIT,
                                RuleCategory.TRACKERS,
                                RuleCategory.GAMBLING_IMPULSE,
                                RuleCategory.SHORT_FORM_FEEDS
                            )
                        )
                    }
                    ProtectionProfile.DEEP_FOCUS -> {
                        nextThreshold = 0.40f
                        prev.copy(
                            activeProfile = profile,
                            isShieldActive = true,
                            isDnsFilterEnabled = true,
                            isMediaBlurEnabled = true,
                            sensitivityThreshold = 0.40f,
                            enabledCategories = RuleCategory.entries.toSet()
                        )
                    }
                    ProtectionProfile.CUSTOM -> prev.copy(activeProfile = profile)
                }
            }
            cloudSyncRepository.saveCloudShieldProfile(
                activeProfile = profile,
                sensitivityThreshold = nextThreshold,
                overlayMode = current.overlayMode,
                cooldownMinutes = current.cooldownMinutes
            ).onFailure { err ->
                _transientNotice.value = err.localizedMessage
            }
        }
    }

    fun toggleCategory(category: RuleCategory, enabled: Boolean) {
        val current = settings.value
        if (!enabled && current.isCommitmentLocked()) {
            _transientNotice.value = lockNoticeMessage(current)
            return
        }
        viewModelScope.launch {
            preferencesRepository.updateSettings { prev ->
                val next = if (enabled) prev.enabledCategories + category else prev.enabledCategories - category
                prev.copy(
                    activeProfile = ProtectionProfile.CUSTOM,
                    enabledCategories = next
                )
            }
        }
    }

    fun addDnsRule(domain: String, listType: RuleListType, category: RuleCategory) {
        viewModelScope.launch {
            val normalized = RoomRuleRepository.normalizeHost(domain)
            if (normalized.length < 3) {
                _transientNotice.value = "Domain must be at least 3 characters."
                return@launch
            }
            ruleRepository.addRule(normalized, listType, category)
            cloudSyncRepository.addCloudRule(normalized, listType, category)
                .onFailure { err -> _transientNotice.value = err.localizedMessage }
        }
    }

    fun toggleDnsRule(rule: DnsRule, enabled: Boolean) {
        val current = settings.value
        if (!enabled && rule.listType == RuleListType.BLOCKLIST && current.isCommitmentLocked()) {
            _transientNotice.value = lockNoticeMessage(current)
            return
        }
        viewModelScope.launch {
            ruleRepository.toggleRule(rule.id, enabled)
            val docId = AegisFirestoreRepository.safeRuleDocumentId(rule.domain, rule.listType)
            cloudSyncRepository.updateCloudRule(docId, enabled)
        }
    }

    fun deleteDnsRule(rule: DnsRule) {
        val current = settings.value
        if (rule.listType == RuleListType.BLOCKLIST && current.isCommitmentLocked()) {
            _transientNotice.value = lockNoticeMessage(current)
            return
        }
        viewModelScope.launch {
            ruleRepository.deleteRule(rule.id)
            val docId = AegisFirestoreRepository.safeRuleDocumentId(rule.domain, rule.listType)
            cloudSyncRepository.deleteCloudRule(docId)
        }
    }

    fun prepareVpnIntent(): Intent? = runCatching { VpnService.prepare(appContext) }.getOrNull()

    fun startLocalVpnService() {
        val intent = Intent(appContext, AegisDnsVpnService::class.java).apply {
            action = AegisDnsVpnService.ACTION_START
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appContext.startForegroundService(intent)
            } else {
                appContext.startService(intent)
            }
            refreshDiagnostics()
        } catch (error: Exception) {
            Log.e(TAG, "Unable to start the local DNS VPN service", error)
            _transientNotice.value = error.localizedMessage ?: "Unable to start the DNS VPN service."
        }
    }

    fun stopLocalVpnService() {
        val current = settings.value
        if (current.isCommitmentLocked()) {
            _transientNotice.value = lockNoticeMessage(current)
            return
        }
        val intent = Intent(appContext, AegisDnsVpnService::class.java).apply {
            action = AegisDnsVpnService.ACTION_STOP
        }
        appContext.startService(intent)
        refreshDiagnostics()
    }

    fun updateBrowserInput(input: String) {
        _safeBrowser.value = _safeBrowser.value.copy(urlInput = input)
    }

    fun navigateSafeBrowser(rawUrl: String) {
        val formatted = normalizeUrlInput(rawUrl)
        viewModelScope.launch {
            val currentSettings = settings.value
            val currentRules = rules.value
            val decision = if (currentSettings.isShieldActive && currentSettings.isDnsFilterEnabled) {
                ruleRepository.evaluateDomain(
                    host = formatted,
                    enabledCategories = currentSettings.enabledCategories,
                    rulesSnapshot = currentRules
                )
            } else {
                DomainDecision(isBlocked = false, reason = "Shield paused")
            }

            if (decision.isBlocked) {
                auditRepository.logEvent(
                    AuditEvent(
                        sourceApp = "SafeBrowser",
                        targetDomainOrLabel = RoomRuleRepository.normalizeHost(formatted),
                        reason = AuditReason.BROWSER_GUARD,
                        actionTaken = "Blocked Navigation",
                        details = decision.reason
                    )
                )
                _safeBrowser.value = _safeBrowser.value.copy(
                    urlInput = formatted,
                    blockedDecision = decision
                )
            } else {
                _safeBrowser.value = _safeBrowser.value.copy(
                    urlInput = formatted,
                    activeUrl = formatted,
                    blockedDecision = null,
                    reloadNonce = _safeBrowser.value.reloadNonce + 1
                )
            }
        }
    }

    fun allowTemporaryBypass() {
        val current = settings.value
        if (current.isCommitmentLocked()) {
            _transientNotice.value = lockNoticeMessage(current)
            return
        }
        val target = _safeBrowser.value.urlInput
        _safeBrowser.value = _safeBrowser.value.copy(
            activeUrl = target,
            blockedDecision = null,
            reloadNonce = _safeBrowser.value.reloadNonce + 1
        )
    }

    fun setUseCloudVisionAssist(enabled: Boolean) {
        _mediaInspector.value = _mediaInspector.value.copy(useCloudVisionAssist = enabled)
    }

    fun toggleManualReveal() {
        val current = _mediaInspector.value
        _mediaInspector.value = current.copy(manualOverrideRevealed = !current.manualOverrideRevealed)
    }

    fun inspectPickedImageUri(uri: Uri) {
        viewModelScope.launch {
            _mediaInspector.value = _mediaInspector.value.copy(
                isScanning = true,
                errorMessage = null,
                manualOverrideRevealed = false
            )
            try {
                val bitmap = withContext(Dispatchers.IO) {
                    appContext.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream)
                    }
                }
                if (bitmap == null) {
                    _mediaInspector.value = _mediaInspector.value.copy(
                        isScanning = false,
                        errorMessage = "Unable to decode selected image."
                    )
                    return@launch
                }
                inspectBitmap(bitmap, label = uri.lastPathSegment ?: "Picked Image")
            } catch (e: Exception) {
                _mediaInspector.value = _mediaInspector.value.copy(
                    isScanning = false,
                    errorMessage = e.localizedMessage ?: "Failed to inspect image."
                )
            }
        }
    }

    fun inspectBitmap(bitmap: Bitmap, label: String) {
        viewModelScope.launch {
            val currentSettings = settings.value
            _mediaInspector.value = _mediaInspector.value.copy(
                selectedBitmap = bitmap,
                selectedLabel = label,
                isScanning = true,
                errorMessage = null,
                manualOverrideRevealed = false
            )
            val classifier = if (_mediaInspector.value.useCloudVisionAssist) {
                cloudVisionClassifier
            } else {
                localClassifier
            }
            try {
                val result = classifier.classifyBitmap(bitmap, currentSettings.sensitivityThreshold)
                _mediaInspector.value = _mediaInspector.value.copy(
                    isScanning = false,
                    result = result,
                    errorMessage = null
                )
                auditRepository.logEvent(
                    AuditEvent(
                        sourceApp = "MediaInspector",
                        targetDomainOrLabel = label,
                        reason = AuditReason.MEDIA_BLUR,
                        confidence = result.confidence,
                        actionTaken = if (result.shouldShield && currentSettings.isMediaBlurEnabled) {
                            "Shielded (${currentSettings.overlayMode.name})"
                        } else {
                            "Passed (${(result.confidence * 100).toInt()}%)"
                        },
                        details = "${result.engineName}: ${result.label}"
                    )
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(TAG, "Media classification failed", error)
                _mediaInspector.value = _mediaInspector.value.copy(
                    isScanning = false,
                    result = null,
                    errorMessage = error.localizedMessage ?: "Local and cloud classification are unavailable."
                )
            }
        }
    }

    fun analyzePickedVideo(uri: Uri, customPrompt: String) {
        videoJob?.cancel()
        videoJob = viewModelScope.launch {
            try {
                val mimeType = appContext.contentResolver.getType(uri) ?: "video/mp4"
                _selectedVideoName.value = uri.lastPathSegment ?: "Selected Video"
                val bytes = withContext(Dispatchers.IO) {
                    appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }
                if (bytes == null || bytes.isEmpty()) {
                    _videoAnalysisState.value = AiStreamState.Error("Could not read video stream from Photo Picker.")
                    return@launch
                }
                val promptText = customPrompt.ifBlank {
                    "Analyze this video for key information, main topics, visual safety triggers, and actionable digital discipline notes."
                }
                aiEngine.analyzeVideoStream(bytes, mimeType, promptText).collect { state ->
                    _videoAnalysisState.value = state
                    if (state is AiStreamState.Success) {
                        auditRepository.logEvent(
                            AuditEvent(
                                sourceApp = "VideoInspector",
                                targetDomainOrLabel = _selectedVideoName.value ?: "Video",
                                reason = AuditReason.VIDEO_SCAN,
                                actionTaken = "Gemini 4 Neon Analyzed",
                                details = "Key-info scan completed (${bytes.size / 1024} KB)"
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                _videoAnalysisState.value = AiStreamState.Error(e.localizedMessage ?: "Failed to load video.")
            }
        }
    }

    fun askDeepAdvisor(query: String) {
        if (query.isBlank()) return
        advisorJob?.cancel()
        advisorJob = viewModelScope.launch {
            aiEngine.askHighThinkingAdvisorStream(query).collect { state ->
                _advisorState.value = state
            }
        }
    }

    fun selectFocusDuration(minutes: Int) {
        if (_focusTimer.value.isRunning || isCompletingFocusSession) return
        val bounded = minutes.coerceIn(1, 240)
        _focusTimer.value = FocusTimerUiState(
            selectedDurationMinutes = bounded,
            remainingSeconds = bounded * 60,
            isRunning = false
        )
        viewModelScope.launch {
            preferencesRepository.updateSettings {
                it.copy(
                    focusTimerEndAtMs = 0L,
                    focusTimerDurationMinutes = bounded,
                    focusTimerRemainingSeconds = bounded * 60
                )
            }
        }
    }

    fun toggleFocusTimer() {
        val current = _focusTimer.value
        if (isCompletingFocusSession) return

        if (current.isRunning) {
            timerJob?.cancel()
            _focusTimer.value = current.copy(isRunning = false)
            viewModelScope.launch {
                preferencesRepository.updateSettings {
                    it.copy(
                        focusTimerEndAtMs = 0L,
                        focusTimerDurationMinutes = current.selectedDurationMinutes,
                        focusTimerRemainingSeconds = current.remainingSeconds
                    )
                }
            }
        } else {
            val remaining = current.remainingSeconds.coerceAtLeast(0)
            if (remaining == 0) return
            val endAt = System.currentTimeMillis() + remaining * 1_000L
            _focusTimer.value = current.copy(isRunning = true)
            viewModelScope.launch {
                preferencesRepository.updateSettings {
                    it.copy(
                        focusTimerEndAtMs = endAt,
                        focusTimerDurationMinutes = current.selectedDurationMinutes,
                        focusTimerRemainingSeconds = remaining
                    )
                }
            }
            startFocusTimer(endAt)
        }
    }

    private fun startFocusTimer(endAtMs: Long) {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (_focusTimer.value.isRunning && !isCompletingFocusSession) {
                val remainingMs = (endAtMs - System.currentTimeMillis()).coerceAtLeast(0L)
                val remainingSeconds = ((remainingMs + 999L) / 1_000L).toInt()
                if (remainingSeconds <= 0) {
                    finishFocusSession()
                    break
                }
                _focusTimer.value = _focusTimer.value.copy(
                    remainingSeconds = remainingSeconds,
                    isRunning = true
                )
                delay(minOf(1_000L, remainingMs))
            }
        }
    }

    fun completeFocusSessionNow() {
        timerJob?.cancel()
        viewModelScope.launch {
            finishFocusSession()
        }
    }

    private suspend fun finishFocusSession() {
        if (isCompletingFocusSession) return
        isCompletingFocusSession = true
        val minutes = _focusTimer.value.selectedDurationMinutes
        val profile = settings.value.activeProfile

        try {
            _focusTimer.value = _focusTimer.value.copy(isRunning = false)
            preferencesRepository.updateSettings {
                it.copy(
                    focusTimerEndAtMs = 0L,
                    focusTimerDurationMinutes = minutes,
                    focusTimerRemainingSeconds = minutes * 60
                )
            }
            auditRepository.logFocusSession(minutes, profile)
            val cloudResult = cloudSyncRepository.logCloudFocusSession(minutes, profile)
            _focusTimer.value = FocusTimerUiState(
                selectedDurationMinutes = minutes,
                remainingSeconds = minutes * 60,
                isRunning = false
            )
            _transientNotice.value = if (cloudResult.isSuccess) {
                "Focus session synced ($minutes min)"
            } else if (settings.value.language == AppLanguage.ARABIC) {
                "حُفظت جلسة التركيز محلياً؛ المزامنة السحابية غير متاحة."
            } else {
                "Focus session saved locally; cloud sync is unavailable."
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.e(TAG, "Unable to complete focus session", error)
            _transientNotice.value = error.localizedMessage ?: "Unable to save focus session."
        } finally {
            isCompletingFocusSession = false
        }
    }


    fun setCooldownDuration(minutes: Int) {
        val bounded = minutes.coerceIn(5, 120)
        viewModelScope.launch {
            preferencesRepository.updateSettings { it.copy(cooldownMinutes = bounded) }
            val current = settings.value
            cloudSyncRepository.saveCloudShieldProfile(
                activeProfile = current.activeProfile,
                sensitivityThreshold = current.sensitivityThreshold,
                overlayMode = current.overlayMode,
                cooldownMinutes = bounded
            )
        }
    }

    fun activateCommitmentLock() {
        val current = settings.value
        val lockUntil = System.currentTimeMillis() + current.cooldownMinutes * 60_000L
        viewModelScope.launch {
            preferencesRepository.updateSettings {
                it.copy(
                    isShieldActive = true,
                    commitmentLockUntilMs = lockUntil
                )
            }
            auditRepository.logEvent(
                AuditEvent(
                    sourceApp = "FocusEngine",
                    targetDomainOrLabel = "${current.cooldownMinutes}m Cooldown",
                    reason = AuditReason.FOCUS_LOCK,
                    actionTaken = "Commitment Lock Enabled",
                    details = "Strictness reductions locked for ${current.cooldownMinutes} minutes."
                )
            )
        }
    }

    fun clearAuditLogs() {
        viewModelScope.launch {
            auditRepository.clearAuditLog()
        }
    }

    private fun profileStrictnessRank(profile: ProtectionProfile): Int = when (profile) {
        ProtectionProfile.BALANCED -> 1
        ProtectionProfile.CUSTOM -> 1
        ProtectionProfile.STRICT -> 2
        ProtectionProfile.DEEP_FOCUS -> 3
    }

    private fun lockNoticeMessage(current: AegisSettings): String {
        val remMin = ((current.remainingLockSeconds() + 59) / 60).coerceAtLeast(1)
        return if (current.language == AppLanguage.ARABIC) {
            "قفل الالتزام نشط: لا يمكن تقليل الحماية قبل انتهاء المهلة (${remMin} د)."
        } else {
            "Commitment Lock active: strictness cannot be lowered for $remMin min."
        }
    }

    companion object {
        private const val TAG = "AegisViewModel"

        fun normalizeUrlInput(raw: String): String {
            val trimmed = raw.trim()
            return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "https://$trimmed"
            }
        }

        fun buildWeeklySummary(
            events: List<AuditEvent>,
            sessions: List<FocusSessionRecord>,
            nowMs: Long = System.currentTimeMillis()
        ): List<DailyDisciplinePoint> {
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMs
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val dayMs = 86_400_000L
            val todayStart = cal.timeInMillis
            return (6 downTo 0).map { daysAgo ->
                val start = todayStart - daysAgo * dayMs
                val end = start + dayMs
                val dayCal = Calendar.getInstance().apply { timeInMillis = start }
                val dayIndex = (dayCal.get(Calendar.DAY_OF_WEEK) + 5) % 7
                val mins = sessions.filter { it.completedAtMs in start until end }.sumOf { it.durationMinutes }
                val blocks = events.count { it.timestampMs in start until end }
                DailyDisciplinePoint(
                    dayIndexFromMonday = dayIndex,
                    focusMinutes = mins,
                    blockedEvents = blocks
                )
            }
        }
    }
}

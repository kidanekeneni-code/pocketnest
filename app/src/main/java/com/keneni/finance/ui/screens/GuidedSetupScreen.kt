package com.keneni.finance.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.keneni.finance.security.AppLockSession
import com.keneni.finance.sms.GuidedSetupDeviceState
import com.keneni.finance.sms.GuidedSetupStateMachine
import com.keneni.finance.sms.GuidedSetupStep
import com.keneni.finance.sms.SmsPermissionHelper
import com.keneni.finance.sms.SmsPermissionStatus
import com.keneni.finance.ui.components.FinanceCard
import com.keneni.finance.ui.components.PaynoBackground
import com.keneni.finance.ui.components.PermissionMockType
import com.keneni.finance.ui.components.PermissionPhoneMock
import com.keneni.finance.ui.components.TapBadge
import com.keneni.finance.ui.theme.LocalFinanceColors
import com.keneni.finance.ui.util.LocalV123Strings

/**
 * PocketNest v1.2.4 Visual Permission Guide (used both for First-Open Setup and when reopened
 * from Settings > Permission guide).
 *
 * Features:
 * - Visual Compose-drawn phone-mock illustration per permission card
 * - Numbered 1-2-3 tap steps + simple human "Why" (EN / AM / Wellega OM)
 * - Big buttons opening the exact Android Settings screen (with safe App info fallback)
 * - Auto-detection on ON_RESUME + prominent "I did it — check again" button
 * - Auto-shown, prominent Restricted Settings card after ANY SMS denial (retryable or permanent)
 * - Honest optional messaging for Overlay & Full-screen intent with equally clear Skip
 * - Reopen mode from Settings that never mutates onboarding completion state
 */
@Composable
fun GuidedSetupScreen(
    savedStepIndex: Int,
    savedSkippedStepNames: Set<String>,
    hasPromptedSmsBefore: Boolean,
    onMarkSmsPrompted: () -> Unit,
    onUpdateStepIndex: (Int) -> Unit,
    onSkipStep: (String, Int) -> Unit,
    onCompleteSetup: () -> Unit,
    onSmsPermissionGranted: () -> Unit = {},
    isReopenFromSettings: Boolean = false,
    onCloseGuide: () -> Unit = onCompleteSetup
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val v123 = LocalV123Strings.current
    val financeColors = LocalFinanceColors.current
    val sdkInt = Build.VERSION.SDK_INT

    if (isReopenFromSettings) {
        BackHandler { onCloseGuide() }
    }

    val skippedSteps = remember(savedSkippedStepNames) {
        savedSkippedStepNames.mapNotNull { raw ->
            GuidedSetupStep.entries.firstOrNull { it.name == raw }
        }.toSet()
    }

    var hasReadSms by remember { mutableStateOf(SmsPermissionHelper.hasReadSmsPermission(context)) }
    var hasReceiveSms by remember { mutableStateOf(SmsPermissionHelper.hasReceiveSmsPermission(context)) }
    var smsRationale by remember { mutableStateOf(SmsPermissionHelper.shouldShowReadSmsRationale(context)) }
    var hasNotif by remember { mutableStateOf(SmsPermissionHelper.hasNotificationPermission(context)) }
    var canOverlay by remember { mutableStateOf(SmsPermissionHelper.canDrawOverlays(context)) }
    var canFullScreen by remember { mutableStateOf(SmsPermissionHelper.canUseFullScreenIntent(context)) }
    var hasPromptedSmsLocal by remember(hasPromptedSmsBefore) { mutableStateOf(hasPromptedSmsBefore) }
    var hasPromptedNotifLocal by remember { mutableStateOf(false) }
    var showRestrictedHelpManual by remember { mutableStateOf(false) }
    var triggeredGrantedScan by remember { mutableStateOf(false) }
    var checkAgainFeedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    val activeSteps = remember(sdkInt) { GuidedSetupStateMachine.applicableSteps(sdkInt) }

    // Local step index for Settings > Permission guide reopen mode so we never mutate persisted onboarding state
    var settingsSelectedIndex by rememberSaveable {
        val initialDevice = GuidedSetupDeviceState(
            sdkInt = sdkInt,
            hasReadSms = hasReadSms,
            hasReceiveSms = hasReceiveSms,
            hasNotificationPermission = hasNotif,
            canDrawOverlays = canOverlay,
            canUseFullScreenIntent = canFullScreen,
            hasPromptedSms = hasPromptedSmsLocal,
            smsShouldShowRationale = smsRationale,
            hasPromptedNotification = hasPromptedNotifLocal,
            skippedSteps = emptySet(),
            showRestrictedSettingsHelp = false
        )
        val firstMissing = activeSteps.indexOfFirst { !GuidedSetupStateMachine.isStepSatisfied(it, initialDevice) }
        mutableIntStateOf(if (firstMissing >= 0) firstMissing else 0)
    }

    val effectiveStepIndex = if (isReopenFromSettings) settingsSelectedIndex else savedStepIndex

    fun refreshDeviceState(): GuidedSetupDeviceState {
        hasReadSms = SmsPermissionHelper.hasReadSmsPermission(context)
        hasReceiveSms = SmsPermissionHelper.hasReceiveSmsPermission(context)
        smsRationale = SmsPermissionHelper.shouldShowReadSmsRationale(context)
        hasNotif = SmsPermissionHelper.hasNotificationPermission(context)
        canOverlay = SmsPermissionHelper.canDrawOverlays(context)
        canFullScreen = SmsPermissionHelper.canUseFullScreenIntent(context)
        return GuidedSetupDeviceState(
            sdkInt = sdkInt,
            hasReadSms = hasReadSms,
            hasReceiveSms = hasReceiveSms,
            hasNotificationPermission = hasNotif,
            canDrawOverlays = canOverlay,
            canUseFullScreenIntent = canFullScreen,
            hasPromptedSms = hasPromptedSmsLocal,
            smsShouldShowRationale = smsRationale,
            hasPromptedNotification = hasPromptedNotifLocal,
            skippedSteps = if (isReopenFromSettings) emptySet() else skippedSteps,
            showRestrictedSettingsHelp = showRestrictedHelpManual
        )
    }

    val deviceState = GuidedSetupDeviceState(
        sdkInt = sdkInt,
        hasReadSms = hasReadSms,
        hasReceiveSms = hasReceiveSms,
        hasNotificationPermission = hasNotif,
        canDrawOverlays = canOverlay,
        canUseFullScreenIntent = canFullScreen,
        hasPromptedSms = hasPromptedSmsLocal,
        smsShouldShowRationale = smsRationale,
        hasPromptedNotification = hasPromptedNotifLocal,
        skippedSteps = if (isReopenFromSettings) emptySet() else skippedSteps,
        showRestrictedSettingsHelp = showRestrictedHelpManual
    )

    val snapshot = remember(deviceState, effectiveStepIndex, isReopenFromSettings) {
        GuidedSetupStateMachine.resolveSnapshot(
            state = deviceState,
            savedStepIndex = effectiveStepIndex,
            autoAdvancePastCurrent = !isReopenFromSettings
        )
    }

    val doneCount = remember(deviceState) {
        GuidedSetupStateMachine.completedStepCount(deviceState)
    }

    fun persistOrSelectStepIndex(nextIdx: Int) {
        if (isReopenFromSettings) {
            settingsSelectedIndex = nextIdx.coerceIn(0, (activeSteps.size - 1).coerceAtLeast(0))
        } else {
            onUpdateStepIndex(nextIdx)
        }
    }

    // Refresh permissions whenever returning from a system dialog or Android Settings screen
    DisposableEffect(lifecycleOwner, effectiveStepIndex, skippedSteps, hasPromptedSmsLocal, isReopenFromSettings) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val updated = refreshDeviceState()
                if (updated.hasReadSms && !triggeredGrantedScan) {
                    triggeredGrantedScan = true
                    onSmsPermissionGranted()
                }
                if (!isReopenFromSettings) {
                    val resumedIdx = GuidedSetupStateMachine.resolveOnResume(updated, effectiveStepIndex)
                    if (resumedIdx != effectiveStepIndex) {
                        checkAgainFeedback = null
                        onUpdateStepIndex(resumedIdx)
                    }
                } else {
                    val currentStep = activeSteps.getOrNull(effectiveStepIndex)
                    if (currentStep != null && GuidedSetupStateMachine.isStepSatisfied(currentStep, updated)) {
                        checkAgainFeedback = true to v123.setupCheckAgainGrantedNote
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(snapshot.isComplete) {
        if (!isReopenFromSettings && snapshot.isComplete && savedStepIndex == 0 &&
            GuidedSetupStateMachine.isStepSatisfied(GuidedSetupStep.SMS, deviceState)
        ) {
            if (!triggeredGrantedScan) {
                triggeredGrantedScan = true
                onSmsPermissionGranted()
            }
        }
    }

    val smsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        hasPromptedSmsLocal = true
        onMarkSmsPrompted()
        val updated = refreshDeviceState()
        if (updated.hasReadSms && !triggeredGrantedScan) {
            triggeredGrantedScan = true
            onSmsPermissionGranted()
        }
        val nextIdx = GuidedSetupStateMachine.resolveAfterPermissionResult(
            step = GuidedSetupStep.SMS,
            state = updated,
            currentSavedIndex = effectiveStepIndex
        )
        if (!updated.hasReadSms) {
            // Auto-show prominent Restricted Settings help on ANY SMS denial (retryable or permanent)
            showRestrictedHelpManual = true
            checkAgainFeedback = false to v123.setupCheckAgainStillOffNote
        } else {
            checkAgainFeedback = true to v123.setupCheckAgainGrantedNote
        }
        if (!isReopenFromSettings) {
            onUpdateStepIndex(nextIdx)
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        hasPromptedNotifLocal = true
        val updated = refreshDeviceState()
        val nextIdx = GuidedSetupStateMachine.resolveAfterPermissionResult(
            step = GuidedSetupStep.NOTIFICATIONS,
            state = updated,
            currentSavedIndex = effectiveStepIndex
        )
        checkAgainFeedback = if (updated.hasNotificationPermission) {
            true to v123.setupCheckAgainGrantedNote
        } else {
            false to v123.setupCheckAgainStillOffNote
        }
        if (!isReopenFromSettings) {
            onUpdateStepIndex(nextIdx)
        }
    }

    fun safeLaunchIntent(intent: Intent) {
        AppLockSession.beginExternalFlow()
        runCatching { context.startActivity(intent) }.onFailure {
            runCatching { context.startActivity(SmsPermissionHelper.createAppDetailsSettingsIntent(context)) }
        }
    }

    fun handleCheckAgain(step: GuidedSetupStep) {
        val updated = refreshDeviceState()
        if (updated.hasReadSms && !triggeredGrantedScan) {
            triggeredGrantedScan = true
            onSmsPermissionGranted()
        }
        val result = GuidedSetupStateMachine.resolveCheckAgain(
            step = step,
            state = updated,
            currentSavedIndex = effectiveStepIndex
        )
        checkAgainFeedback = if (result.isGrantedNow) {
            true to v123.setupCheckAgainGrantedNote
        } else {
            false to v123.setupCheckAgainStillOffNote
        }
        if (!isReopenFromSettings && result.nextStepIndex != effectiveStepIndex) {
            onUpdateStepIndex(result.nextStepIndex)
        }
    }

    PaynoBackground {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .testTag("guided_setup_screen"),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 580.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header + Step Counter + Back button (in Settings reopen mode)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (isReopenFromSettings) {
                                IconButton(
                                    onClick = onCloseGuide,
                                    modifier = Modifier.testTag("guided_setup_back_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = v123.setupBackToSettingsButton,
                                        tint = MaterialTheme.colorScheme.onBackground
                                    )
                                }
                            }
                            Text(
                                text = v123.setupTitle,
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = if (isReopenFromSettings) {
                                    v123.setupChecklistDoneCountFormat(doneCount, snapshot.totalSteps)
                                } else {
                                    v123.setupStepCounter(snapshot.stepNumber, snapshot.totalSteps)
                                },
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                    .testTag("guided_setup_step_counter")
                            )
                        }
                    }

                    Text(
                        text = if (isReopenFromSettings) {
                            v123.settingsPermissionGuideReopenSubtitle
                        } else {
                            v123.setupSubtitle
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // Visual progress dots + bar
                    val progressFraction = if (isReopenFromSettings) {
                        (doneCount.toFloat() / snapshot.totalSteps.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                    } else {
                        GuidedSetupStateMachine.progressFraction(snapshot)
                    }
                    LinearProgressIndicator(
                        progress = { progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        strokeCap = StrokeCap.Round
                    )

                    // Step indicator pills with checkmarks (tappable in Settings reopen mode)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        snapshot.activeSteps.forEachIndexed { idx, step ->
                            val satisfied = GuidedSetupStateMachine.isStepSatisfied(step, deviceState)
                            val isCurrent = !snapshot.isComplete && step == snapshot.currentStep
                            val pillColor = when {
                                satisfied -> MaterialTheme.colorScheme.primary
                                isCurrent -> MaterialTheme.colorScheme.onSurface
                                else -> MaterialTheme.colorScheme.outlineVariant
                            }
                            Surface(
                                shape = CircleShape,
                                color = when {
                                    satisfied -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    isCurrent -> MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                },
                                border = BorderStroke(if (isCurrent) 2.dp else 1.dp, pillColor),
                                modifier = if (isReopenFromSettings) {
                                    Modifier
                                        .size(48.dp)
                                        .clickable {
                                            checkAgainFeedback = null
                                            settingsSelectedIndex = idx
                                        }
                                        .testTag("guided_setup_dot_${step.name.lowercase()}")
                                } else {
                                    Modifier.size(32.dp)
                                }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (satisfied) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = v123.setupGrantedBadge,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    } else {
                                        Text(
                                            text = "${idx + 1}",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Inline feedback after tapping "I did it — check again" or returning
                checkAgainFeedback?.let { (isPositive, message) ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isPositive) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isPositive) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                            else MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("guided_setup_check_again_feedback")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (isPositive) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
                                contentDescription = null,
                                tint = if (isPositive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // Active visual step card
                AnimatedContent(
                    targetState = snapshot.currentStep,
                    label = "guided_setup_step_content"
                ) { step ->
                    when (step) {
                        GuidedSetupStep.SMS -> SetupStepCard(
                            icon = Icons.Rounded.Sms,
                            mockType = PermissionMockType.SMS_DIALOG,
                            badgeText = if (hasReadSms) v123.setupGrantedBadge else v123.setupRequiredBadge,
                            badgeIsPositive = hasReadSms,
                            badgeIsOptional = false,
                            title = v123.setupSmsTitle,
                            whyText = v123.setupSmsWhy,
                            numberedSteps = listOf(
                                v123.setupSmsStep1,
                                v123.setupSmsStep2,
                                v123.setupSmsStep3
                            ),
                            helperNote = when {
                                snapshot.smsStatus == SmsPermissionStatus.PARTIAL_READ_ONLY -> v123.setupSmsPartialGrantedNote
                                else -> v123.setupSmsAllowHint
                            },
                            primaryLabel = v123.setupAllowButton,
                            primaryTag = "guided_setup_sms_allow_button",
                            onPrimaryClick = {
                                checkAgainFeedback = null
                                hasPromptedSmsLocal = true
                                onMarkSmsPrompted()
                                AppLockSession.beginExternalFlow()
                                runCatching {
                                    smsLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.READ_SMS,
                                            Manifest.permission.RECEIVE_SMS
                                        )
                                    )
                                }.onFailure {
                                    showRestrictedHelpManual = true
                                    checkAgainFeedback = false to v123.setupCheckAgainStillOffNote
                                }
                            },
                            checkAgainTag = "guided_setup_sms_check_again_button",
                            onCheckAgainClick = { handleCheckAgain(GuidedSetupStep.SMS) },
                            secondaryLabel = if (snapshot.smsStatus == SmsPermissionStatus.PARTIAL_READ_ONLY && !isReopenFromSettings) {
                                v123.setupContinueButton
                            } else {
                                null
                            },
                            secondaryTag = "guided_setup_sms_continue_button",
                            onSecondaryClick = {
                                val nextIdx = GuidedSetupStateMachine.nextStepIndexAfter(GuidedSetupStep.SMS, sdkInt)
                                persistOrSelectStepIndex(nextIdx)
                            },
                            extraContent = {
                                val showRestricted = showRestrictedHelpManual || snapshot.showRestrictedSettingsGuide
                                if (!showRestricted) {
                                    TextButton(
                                        onClick = { showRestrictedHelpManual = true },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("guided_setup_restricted_help_link")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Security,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = v123.setupRestrictedLink,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.tertiary
                                        )
                                    }
                                }
                                if (showRestricted) {
                                    RestrictedSettingsProminentCard(
                                        onOpenAppInfo = {
                                            safeLaunchIntent(SmsPermissionHelper.createAppDetailsSettingsIntent(context))
                                        }
                                    )
                                }
                            }
                        )

                        GuidedSetupStep.NOTIFICATIONS -> SetupStepCard(
                            icon = Icons.Rounded.NotificationsActive,
                            mockType = PermissionMockType.NOTIFICATIONS_DIALOG,
                            badgeText = if (hasNotif) v123.setupGrantedBadge else v123.setupRequiredBadge,
                            badgeIsPositive = hasNotif,
                            badgeIsOptional = false,
                            title = v123.setupNotifTitle,
                            whyText = v123.setupNotifWhy,
                            numberedSteps = listOf(
                                v123.setupNotifStep1,
                                v123.setupNotifStep2,
                                v123.setupNotifStep3
                            ),
                            helperNote = if (hasPromptedNotifLocal && !hasNotif) v123.setupNotifDeniedNote else null,
                            primaryLabel = if (hasPromptedNotifLocal && !hasNotif) {
                                v123.setupOpenSettingsButton
                            } else {
                                v123.setupAllowButton
                            },
                            primaryIcon = if (hasPromptedNotifLocal && !hasNotif) Icons.AutoMirrored.Rounded.OpenInNew else null,
                            primaryTag = "guided_setup_notif_allow_button",
                            onPrimaryClick = {
                                checkAgainFeedback = null
                                if (hasPromptedNotifLocal && !hasNotif) {
                                    safeLaunchIntent(SmsPermissionHelper.createAppNotificationSettingsIntent(context))
                                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    hasPromptedNotifLocal = true
                                    AppLockSession.beginExternalFlow()
                                    runCatching {
                                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }.onFailure {
                                        safeLaunchIntent(SmsPermissionHelper.createAppNotificationSettingsIntent(context))
                                    }
                                } else if (!isReopenFromSettings) {
                                    onUpdateStepIndex(GuidedSetupStateMachine.nextStepIndexAfter(GuidedSetupStep.NOTIFICATIONS, sdkInt))
                                }
                            },
                            checkAgainTag = "guided_setup_notif_check_again_button",
                            onCheckAgainClick = { handleCheckAgain(GuidedSetupStep.NOTIFICATIONS) },
                            secondaryLabel = if (!isReopenFromSettings) {
                                if (hasPromptedNotifLocal && !hasNotif) v123.setupSkipButton else v123.setupOpenSettingsButton
                            } else {
                                null
                            },
                            secondaryTag = "guided_setup_notif_secondary_button",
                            onSecondaryClick = {
                                if (hasPromptedNotifLocal && !hasNotif) {
                                    val nextIdx = GuidedSetupStateMachine.nextStepIndexAfter(GuidedSetupStep.NOTIFICATIONS, sdkInt)
                                    onSkipStep(GuidedSetupStep.NOTIFICATIONS.name, nextIdx)
                                } else {
                                    safeLaunchIntent(SmsPermissionHelper.createAppNotificationSettingsIntent(context))
                                }
                            }
                        )

                        GuidedSetupStep.OVERLAY -> SetupStepCard(
                            icon = Icons.Rounded.Layers,
                            mockType = PermissionMockType.OVERLAY_TOGGLE,
                            badgeText = if (canOverlay) v123.setupGrantedBadge else v123.setupOptionalBestPopupBadge,
                            badgeIsPositive = canOverlay,
                            badgeIsOptional = !canOverlay,
                            showOptionalPopupBanner = GuidedSetupStateMachine.isPopupOptionalNoticeNeeded(step) && !canOverlay,
                            title = v123.setupOverlayTitle,
                            whyText = v123.setupOverlayWhy,
                            numberedSteps = listOf(
                                v123.setupOverlayStep1,
                                v123.setupOverlayStep2,
                                v123.setupOverlayStep3
                            ),
                            helperNote = v123.setupOverlayHonestNote,
                            primaryLabel = v123.setupOpenSettingsButton,
                            primaryIcon = Icons.AutoMirrored.Rounded.OpenInNew,
                            primaryTag = "guided_setup_overlay_settings_button",
                            onPrimaryClick = {
                                checkAgainFeedback = null
                                safeLaunchIntent(SmsPermissionHelper.createOverlaySettingsIntent(context))
                            },
                            checkAgainTag = "guided_setup_overlay_check_again_button",
                            onCheckAgainClick = { handleCheckAgain(GuidedSetupStep.OVERLAY) },
                            secondaryLabel = if (!isReopenFromSettings) v123.setupSkipButton else null,
                            secondaryTag = "guided_setup_overlay_skip_button",
                            onSecondaryClick = {
                                checkAgainFeedback = null
                                val nextIdx = GuidedSetupStateMachine.nextStepIndexAfter(GuidedSetupStep.OVERLAY, sdkInt)
                                onSkipStep(GuidedSetupStep.OVERLAY.name, nextIdx)
                            }
                        )

                        GuidedSetupStep.FULL_SCREEN_INTENT -> SetupStepCard(
                            icon = Icons.Rounded.Smartphone,
                            mockType = PermissionMockType.FULL_SCREEN_TOGGLE,
                            badgeText = if (canFullScreen) v123.setupGrantedBadge else v123.setupOptionalBestPopupBadge,
                            badgeIsPositive = canFullScreen,
                            badgeIsOptional = !canFullScreen,
                            showOptionalPopupBanner = GuidedSetupStateMachine.isPopupOptionalNoticeNeeded(step) && !canFullScreen,
                            title = v123.setupFullScreenTitle,
                            whyText = v123.setupFullScreenWhy,
                            numberedSteps = listOf(
                                v123.setupFullScreenStep1,
                                v123.setupFullScreenStep2,
                                v123.setupFullScreenStep3
                            ),
                            helperNote = v123.setupFullScreenHonestNote,
                            primaryLabel = v123.setupOpenSettingsButton,
                            primaryIcon = Icons.AutoMirrored.Rounded.OpenInNew,
                            primaryTag = "guided_setup_fullscreen_settings_button",
                            onPrimaryClick = {
                                checkAgainFeedback = null
                                safeLaunchIntent(SmsPermissionHelper.createFullScreenIntentSettingsIntent(context))
                            },
                            checkAgainTag = "guided_setup_fullscreen_check_again_button",
                            onCheckAgainClick = { handleCheckAgain(GuidedSetupStep.FULL_SCREEN_INTENT) },
                            secondaryLabel = if (!isReopenFromSettings) v123.setupSkipButton else null,
                            secondaryTag = "guided_setup_fullscreen_skip_button",
                            onSecondaryClick = {
                                checkAgainFeedback = null
                                val nextIdx = GuidedSetupStateMachine.nextStepIndexAfter(GuidedSetupStep.FULL_SCREEN_INTENT, sdkInt)
                                onSkipStep(GuidedSetupStep.FULL_SCREEN_INTENT.name, nextIdx)
                            }
                        )

                        GuidedSetupStep.DONE -> FinanceCard(contentPadding = 22.dp) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = v123.setupDoneTitle,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                                Text(
                                    text = v123.setupDoneTitle,
                                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = v123.setupDoneBody,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (skippedSteps.isNotEmpty()) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                        border = BorderStroke(1.dp, financeColors.cardBorder)
                                    ) {
                                        Text(
                                            text = v123.setupOptionalSkippedFallbackNote,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                }
                                Button(
                                    onClick = if (isReopenFromSettings) onCloseGuide else onCompleteSetup,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp)
                                        .testTag("guided_setup_finish_button")
                                ) {
                                    Text(
                                        text = if (isReopenFromSettings) v123.setupBackToSettingsButton else v123.setupFinishButton,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                    )
                                }
                            }
                        }
                    }
                }

                // Live checklist below active card (tappable in Settings reopen mode to inspect any step)
                val checklistEntries = remember(deviceState) {
                    GuidedSetupStateMachine.resolveForSettingsReopen(deviceState)
                }
                FinanceCard(contentPadding = 14.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        checklistEntries.forEachIndexed { idx, entry ->
                            val isCurrent = !snapshot.isComplete && entry.step == snapshot.currentStep
                            val label = when (entry.step) {
                                GuidedSetupStep.SMS -> v123.setupSmsTitle
                                GuidedSetupStep.NOTIFICATIONS -> v123.setupNotifTitle
                                GuidedSetupStep.OVERLAY -> v123.setupOverlayTitle
                                GuidedSetupStep.FULL_SCREEN_INTENT -> v123.setupFullScreenTitle
                                GuidedSetupStep.DONE -> v123.setupDoneTitle
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                                        else MaterialTheme.colorScheme.surface
                                    )
                                    .then(
                                        if (isReopenFromSettings) {
                                            Modifier
                                                .clickable {
                                                    checkAgainFeedback = null
                                                    settingsSelectedIndex = idx
                                                }
                                                .testTag("guided_setup_checklist_${entry.step.name.lowercase()}")
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .heightIn(min = 48.dp)
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = if (entry.isGranted) v123.setupGrantedBadge else label,
                                    tint = when {
                                        entry.isGranted -> MaterialTheme.colorScheme.primary
                                        isCurrent -> MaterialTheme.colorScheme.onSurface
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                    },
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "${idx + 1}. $label",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = if (isCurrent || entry.isGranted) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = when {
                                        entry.isGranted -> v123.setupGrantedBadge
                                        entry.isSkipped -> v123.setupSkipButton
                                        entry.isOptional -> v123.setupOptionalBestPopupBadge
                                        else -> v123.setupRequiredBadge
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = when {
                                        entry.isGranted -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }

                // Bottom escape hatch (First-Open Setup) or Back to Settings button (Reopen mode)
                if (isReopenFromSettings) {
                    OutlinedButton(
                        onClick = onCloseGuide,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("guided_setup_bottom_back_button")
                    ) {
                        Text(v123.setupBackToSettingsButton)
                    }
                } else if (!snapshot.isComplete) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        TextButton(
                            onClick = onCompleteSetup,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("guided_setup_finish_later_button")
                        ) {
                            Text(
                                text = v123.setupFinishLaterButton,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RestrictedSettingsProminentCard(
    onOpenAppInfo: () -> Unit
) {
    val v123 = LocalV123Strings.current
    val accent = MaterialTheme.colorScheme.tertiary
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = accent.copy(alpha = 0.11f),
        border = BorderStroke(1.8.dp, accent.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("guided_setup_restricted_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = accent.copy(alpha = 0.22f)
                ) {
                    Text(
                        text = v123.setupRestrictedAutoShownBadge,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = accent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = v123.setupRestrictedTitle,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                text = v123.setupRestrictedWhyNote,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // 3-panel Compose-drawn phone mock showing App info -> ⋮ -> Allow restricted settings -> Allow
            PermissionPhoneMock(type = PermissionMockType.RESTRICTED_SETTINGS)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                NumberedStepRow("1", v123.setupRestrictedStep1, accent)
                NumberedStepRow("2", v123.setupRestrictedStep2, accent)
                NumberedStepRow("3", v123.setupRestrictedStep3, MaterialTheme.colorScheme.primary)
            }

            Button(
                onClick = onOpenAppInfo,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent,
                    contentColor = MaterialTheme.colorScheme.onTertiary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag("guided_setup_open_app_info_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = v123.setupOpenAppInfoButton,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }
    }
}

@Composable
private fun NumberedStepRow(
    number: String,
    text: String,
    badgeColor: androidx.compose.ui.graphics.Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        TapBadge(
            number = number,
            color = badgeColor,
            modifier = Modifier.padding(top = 2.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun SetupStepCard(
    icon: ImageVector,
    mockType: PermissionMockType,
    badgeText: String,
    badgeIsPositive: Boolean,
    badgeIsOptional: Boolean,
    title: String,
    whyText: String,
    numberedSteps: List<String>,
    showOptionalPopupBanner: Boolean = false,
    helperNote: String? = null,
    primaryLabel: String,
    primaryIcon: ImageVector? = null,
    primaryTag: String,
    onPrimaryClick: () -> Unit,
    checkAgainTag: String,
    onCheckAgainClick: () -> Unit,
    secondaryLabel: String? = null,
    secondaryTag: String = "",
    onSecondaryClick: (() -> Unit)? = null,
    extraContent: (@Composable () -> Unit)? = null
) {
    val v123 = LocalV123Strings.current
    val financeColors = LocalFinanceColors.current
    FinanceCard(contentPadding = 18.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // Card header: icon + Required/Optional/Allowed pill + title
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = when {
                            badgeIsPositive -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            badgeIsOptional -> MaterialTheme.colorScheme.surfaceVariant
                            else -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f)
                        }
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = when {
                                badgeIsPositive -> MaterialTheme.colorScheme.primary
                                badgeIsOptional -> MaterialTheme.colorScheme.onSurfaceVariant
                                else -> MaterialTheme.colorScheme.tertiary
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            // Honest optional popup banner
            if (showOptionalPopupBanner) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, financeColors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("guided_setup_optional_popup_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp).padding(top = 1.dp)
                        )
                        Text(
                            text = v123.setupPopupOptionalBanner,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Compose-drawn mini phone-mock illustration
            PermissionPhoneMock(type = mockType)

            // Short human "Why"
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = v123.setupWhyLabel,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = whyText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // Numbered 1-2-3 tap list
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, financeColors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = v123.setupHowToAllowLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    numberedSteps.forEachIndexed { index, stepText ->
                        NumberedStepRow(
                            number = "${index + 1}",
                            text = stepText,
                            badgeColor = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (!helperNote.isNullOrBlank()) {
                Text(
                    text = helperNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Primary action button (Allow now / Open exact Settings)
            Button(
                onClick = onPrimaryClick,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .testTag(primaryTag)
            ) {
                if (primaryIcon != null) {
                    Icon(
                        imageVector = primaryIcon,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = primaryLabel,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                )
            }

            // Big "I did it — check again" immediate re-check button
            OutlinedButton(
                onClick = onCheckAgainClick,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag(checkAgainTag)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = v123.setupCheckAgainButton,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                )
            }

            // Optional Skip for now / secondary action
            if (secondaryLabel != null && onSecondaryClick != null) {
                TextButton(
                    onClick = onSecondaryClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag(secondaryTag)
                ) {
                    Text(
                        text = secondaryLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            extraContent?.invoke()
        }
    }
}

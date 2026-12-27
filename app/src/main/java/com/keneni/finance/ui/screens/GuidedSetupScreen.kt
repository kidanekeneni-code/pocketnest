package com.keneni.finance.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.keneni.finance.sms.GuidedSetupDeviceState
import com.keneni.finance.sms.GuidedSetupStateMachine
import com.keneni.finance.sms.GuidedSetupStep
import com.keneni.finance.sms.SmsPermissionHelper
import com.keneni.finance.sms.SmsPermissionStatus
import com.keneni.finance.ui.components.FinanceCard
import com.keneni.finance.ui.components.PaynoBackground
import com.keneni.finance.ui.theme.LocalFinanceColors
import com.keneni.finance.ui.util.LocalV123Strings

/**
 * First-open Guided Setup flow for PocketNest v1.2.3.
 * Guides new users smoothly through SMS, Notifications (Android 13+),
 * Overlay ("best popup"), and Full-screen intent (Android 14+) with big Allow buttons,
 * auto-advance on ON_RESUME / grant, honest Android Settings instructions,
 * restricted-settings helper, and zero loops or exits on Deny.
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
    onSmsPermissionGranted: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val v123 = LocalV123Strings.current
    val financeColors = LocalFinanceColors.current
    val sdkInt = Build.VERSION.SDK_INT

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
    var showRestrictedHelp by remember { mutableStateOf(false) }
    var triggeredGrantedScan by remember { mutableStateOf(false) }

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
            skippedSteps = skippedSteps,
            showRestrictedSettingsHelp = showRestrictedHelp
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
        skippedSteps = skippedSteps,
        showRestrictedSettingsHelp = showRestrictedHelp
    )

    val snapshot = remember(deviceState, savedStepIndex) {
        GuidedSetupStateMachine.resolveSnapshot(
            state = deviceState,
            savedStepIndex = savedStepIndex,
            autoAdvancePastCurrent = true
        )
    }

    // Refresh permissions whenever returning from a system dialog or Android Settings screen
    DisposableEffect(lifecycleOwner, savedStepIndex, skippedSteps, hasPromptedSmsLocal) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val updated = refreshDeviceState()
                if (updated.hasReadSms && !triggeredGrantedScan) {
                    triggeredGrantedScan = true
                    onSmsPermissionGranted()
                }
                val resumedIdx = GuidedSetupStateMachine.resolveOnResume(updated, savedStepIndex)
                if (resumedIdx != savedStepIndex) {
                    onUpdateStepIndex(resumedIdx)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Persist auto-advanced index gently if step is already satisfied (e.g. upgrading or partial state)
    LaunchedEffect(snapshot.isComplete) {
        if (snapshot.isComplete && savedStepIndex == 0 && GuidedSetupStateMachine.isStepSatisfied(GuidedSetupStep.SMS, deviceState)) {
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
            currentSavedIndex = savedStepIndex
        )
        if (!updated.hasReadSms) {
            val smsStatus = SmsPermissionHelper.resolveSmsPermissionStatus(
                hasReadSms = updated.hasReadSms,
                hasReceiveSms = updated.hasReceiveSms,
                hasPromptedBefore = true,
                shouldShowRationale = updated.smsShouldShowRationale
            )
            if (smsStatus == SmsPermissionStatus.PERMANENTLY_DENIED_OR_RESTRICTED) {
                showRestrictedHelp = true
            }
        }
        onUpdateStepIndex(nextIdx)
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        hasPromptedNotifLocal = true
        val updated = refreshDeviceState()
        val nextIdx = GuidedSetupStateMachine.resolveAfterPermissionResult(
            step = GuidedSetupStep.NOTIFICATIONS,
            state = updated,
            currentSavedIndex = savedStepIndex
        )
        onUpdateStepIndex(nextIdx)
    }

    fun safeLaunchIntent(intent: android.content.Intent) {
        runCatching { context.startActivity(intent) }.onFailure {
            runCatching { context.startActivity(SmsPermissionHelper.createAppDetailsSettingsIntent(context)) }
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
                    .widthIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Header + Step Counter
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = v123.setupTitle,
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = v123.setupStepCounter(snapshot.stepNumber, snapshot.totalSteps),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                    .testTag("guided_setup_step_counter")
                            )
                        }
                    }
                    Text(
                        text = v123.setupSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    val progressFraction = if (snapshot.isComplete) {
                        1f
                    } else {
                        ((snapshot.stepNumber - 1).toFloat() / snapshot.totalSteps.coerceAtLeast(1)).coerceIn(0.08f, 1f)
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
                }

                // Active step card
                AnimatedContent(
                    targetState = snapshot.currentStep,
                    label = "guided_setup_step_content"
                ) { step ->
                    when (step) {
                        GuidedSetupStep.SMS -> SetupStepCard(
                            icon = Icons.Rounded.Sms,
                            badgeText = if (hasReadSms) v123.setupGrantedBadge else v123.setupRequiredBadge,
                            badgeIsPositive = hasReadSms,
                            badgeIsOptional = false,
                            title = v123.setupSmsTitle,
                            body = v123.setupSmsBody,
                            helperNote = when {
                                snapshot.smsStatus == SmsPermissionStatus.PARTIAL_READ_ONLY -> v123.setupSmsPartialGrantedNote
                                else -> v123.setupSmsAllowHint
                            },
                            primaryLabel = v123.setupAllowButton,
                            primaryTag = "guided_setup_sms_allow_button",
                            onPrimaryClick = {
                                hasPromptedSmsLocal = true
                                onMarkSmsPrompted()
                                smsLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.READ_SMS,
                                        Manifest.permission.RECEIVE_SMS
                                    )
                                )
                            },
                            secondaryLabel = if (snapshot.smsStatus == SmsPermissionStatus.PARTIAL_READ_ONLY) {
                                v123.setupContinueButton
                            } else {
                                null
                            },
                            secondaryTag = "guided_setup_sms_continue_button",
                            onSecondaryClick = {
                                val nextIdx = GuidedSetupStateMachine.nextStepIndexAfter(GuidedSetupStep.SMS, sdkInt)
                                onUpdateStepIndex(nextIdx)
                            },
                            extraContent = {
                                // Always offer "Allow is greyed out?" helper + auto-expand when restricted
                                TextButton(
                                    onClick = { showRestrictedHelp = !showRestrictedHelp },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("guided_setup_restricted_help_link")
                                ) {
                                    Text(
                                        text = v123.setupRestrictedLink,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                if (showRestrictedHelp || snapshot.showRestrictedSettingsGuide) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.10f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("guided_setup_restricted_card")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = v123.setupRestrictedTitle,
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = v123.setupRestrictedSteps,
                                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            OutlinedButton(
                                                onClick = { safeLaunchIntent(SmsPermissionHelper.createAppDetailsSettingsIntent(context)) },
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .testTag("guided_setup_open_app_info_button")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Settings,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(v123.setupOpenAppInfoButton)
                                            }
                                        }
                                    }
                                }
                            }
                        )

                        GuidedSetupStep.NOTIFICATIONS -> SetupStepCard(
                            icon = Icons.Rounded.NotificationsActive,
                            badgeText = if (hasNotif) v123.setupGrantedBadge else v123.setupRequiredBadge,
                            badgeIsPositive = hasNotif,
                            badgeIsOptional = false,
                            title = v123.setupNotifTitle,
                            body = v123.setupNotifBody,
                            helperNote = if (hasPromptedNotifLocal && !hasNotif) v123.setupNotifDeniedNote else null,
                            primaryLabel = v123.setupAllowButton,
                            primaryTag = "guided_setup_notif_allow_button",
                            onPrimaryClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    hasPromptedNotifLocal = true
                                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    onUpdateStepIndex(GuidedSetupStateMachine.nextStepIndexAfter(GuidedSetupStep.NOTIFICATIONS, sdkInt))
                                }
                            },
                            secondaryLabel = if (hasPromptedNotifLocal && !hasNotif) v123.setupOpenSettingsButton else v123.setupSkipButton,
                            secondaryTag = "guided_setup_notif_secondary_button",
                            onSecondaryClick = {
                                if (hasPromptedNotifLocal && !hasNotif) {
                                    safeLaunchIntent(SmsPermissionHelper.createAppNotificationSettingsIntent(context))
                                } else {
                                    val nextIdx = GuidedSetupStateMachine.nextStepIndexAfter(GuidedSetupStep.NOTIFICATIONS, sdkInt)
                                    onSkipStep(GuidedSetupStep.NOTIFICATIONS.name, nextIdx)
                                }
                            }
                        )

                        GuidedSetupStep.OVERLAY -> SetupStepCard(
                            icon = Icons.Rounded.Layers,
                            badgeText = if (canOverlay) v123.setupGrantedBadge else v123.setupOptionalBestPopupBadge,
                            badgeIsPositive = canOverlay,
                            badgeIsOptional = !canOverlay,
                            title = v123.setupOverlayTitle,
                            body = v123.setupOverlayBody,
                            numberedGuide = v123.setupOverlaySteps,
                            helperNote = v123.setupOverlayHonestNote,
                            primaryLabel = v123.setupOpenSettingsButton,
                            primaryIcon = Icons.Rounded.OpenInNew,
                            primaryTag = "guided_setup_overlay_settings_button",
                            onPrimaryClick = {
                                safeLaunchIntent(SmsPermissionHelper.createOverlaySettingsIntent(context))
                            },
                            secondaryLabel = v123.setupSkipButton,
                            secondaryTag = "guided_setup_overlay_skip_button",
                            onSecondaryClick = {
                                val nextIdx = GuidedSetupStateMachine.nextStepIndexAfter(GuidedSetupStep.OVERLAY, sdkInt)
                                onSkipStep(GuidedSetupStep.OVERLAY.name, nextIdx)
                            }
                        )

                        GuidedSetupStep.FULL_SCREEN_INTENT -> SetupStepCard(
                            icon = Icons.Rounded.Smartphone,
                            badgeText = if (canFullScreen) v123.setupGrantedBadge else v123.setupOptionalBestPopupBadge,
                            badgeIsPositive = canFullScreen,
                            badgeIsOptional = !canFullScreen,
                            title = v123.setupFullScreenTitle,
                            body = v123.setupFullScreenBody,
                            numberedGuide = v123.setupFullScreenSteps,
                            helperNote = v123.setupFullScreenHonestNote,
                            primaryLabel = v123.setupOpenSettingsButton,
                            primaryIcon = Icons.Rounded.OpenInNew,
                            primaryTag = "guided_setup_fullscreen_settings_button",
                            onPrimaryClick = {
                                safeLaunchIntent(SmsPermissionHelper.createFullScreenIntentSettingsIntent(context))
                            },
                            secondaryLabel = v123.setupSkipButton,
                            secondaryTag = "guided_setup_fullscreen_skip_button",
                            onSecondaryClick = {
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
                                    onClick = onCompleteSetup,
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
                                        text = v123.setupFinishButton,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                    )
                                }
                            }
                        }
                    }
                }

                // Compact checklist summary below active card so users always see what's left
                FinanceCard(contentPadding = 14.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        snapshot.activeSteps.forEachIndexed { idx, step ->
                            val satisfied = GuidedSetupStateMachine.isStepSatisfied(step, deviceState)
                            val skipped = step in skippedSteps
                            val isCurrent = step == snapshot.currentStep
                            val label = when (step) {
                                GuidedSetupStep.SMS -> v123.setupSmsTitle
                                GuidedSetupStep.NOTIFICATIONS -> v123.setupNotifTitle
                                GuidedSetupStep.OVERLAY -> v123.setupOverlayTitle
                                GuidedSetupStep.FULL_SCREEN_INTENT -> v123.setupFullScreenTitle
                                GuidedSetupStep.DONE -> v123.setupDoneTitle
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = if (satisfied) v123.setupGrantedBadge else label,
                                    tint = when {
                                        satisfied -> MaterialTheme.colorScheme.primary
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
                                    color = if (isCurrent || satisfied) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = when {
                                        satisfied -> v123.setupGrantedBadge
                                        skipped -> v123.setupSkipButton
                                        step.isOptional -> v123.setupOptionalBestPopupBadge
                                        else -> v123.setupRequiredBadge
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = when {
                                        satisfied -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }

                // Bottom escape hatch so user is never trapped on any device
                if (!snapshot.isComplete) {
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
                                text = v123.setupSkipButton,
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
private fun SetupStepCard(
    icon: ImageVector,
    badgeText: String,
    badgeIsPositive: Boolean,
    badgeIsOptional: Boolean,
    title: String,
    body: String,
    numberedGuide: String? = null,
    helperNote: String? = null,
    primaryLabel: String,
    primaryIcon: ImageVector? = null,
    primaryTag: String,
    onPrimaryClick: () -> Unit,
    secondaryLabel: String? = null,
    secondaryTag: String = "",
    onSecondaryClick: (() -> Unit)? = null,
    extraContent: (@Composable () -> Unit)? = null
) {
    val financeColors = LocalFinanceColors.current
    FinanceCard(contentPadding = 20.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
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

            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!numberedGuide.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, financeColors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = numberedGuide,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            if (!helperNote.isNullOrBlank()) {
                Text(
                    text = helperNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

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

            if (secondaryLabel != null && onSecondaryClick != null) {
                OutlinedButton(
                    onClick = onSecondaryClick,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag(secondaryTag)
                ) {
                    Text(
                        text = secondaryLabel,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            extraContent?.invoke()
        }
    }
}

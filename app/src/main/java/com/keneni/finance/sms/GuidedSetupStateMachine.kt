package com.keneni.finance.sms

import android.os.Build

/**
 * Pure, testable state machine for PocketNest v1.2.3 first-open Guided Setup.
 *
 * Order:
 * 1. SMS (Required — READ_SMS + RECEIVE_SMS runtime dialog)
 * 2. Notifications (Required on Android 13+ / API 33+; auto-skipped on older Android)
 * 3. Overlay / Display over other apps (Optional — "best popup", Android Settings)
 * 4. Full-screen notifications (Optional — "best popup", Android 14+ / API 34+ Settings)
 * 5. Done
 */
enum class GuidedSetupStep(val isOptional: Boolean) {
    SMS(isOptional = false),
    NOTIFICATIONS(isOptional = false),
    OVERLAY(isOptional = true),
    FULL_SCREEN_INTENT(isOptional = true),
    DONE(isOptional = false);

    companion object {
        val orderedSteps: List<GuidedSetupStep> = listOf(
            SMS,
            NOTIFICATIONS,
            OVERLAY,
            FULL_SCREEN_INTENT
        )

        fun fromIndex(index: Int): GuidedSetupStep =
            orderedSteps.getOrNull(index) ?: if (index >= orderedSteps.size) DONE else SMS
    }
}

data class GuidedSetupDeviceState(
    val sdkInt: Int,
    val hasReadSms: Boolean,
    val hasReceiveSms: Boolean,
    val hasNotificationPermission: Boolean,
    val canDrawOverlays: Boolean,
    val canUseFullScreenIntent: Boolean,
    val hasPromptedSms: Boolean,
    val smsShouldShowRationale: Boolean,
    val hasPromptedNotification: Boolean = false,
    val skippedSteps: Set<GuidedSetupStep> = emptySet(),
    val showRestrictedSettingsHelp: Boolean = false
) {
    val hasFullSms: Boolean get() = hasReadSms && hasReceiveSms
    val hasUsableSms: Boolean get() = hasReadSms
    val needsNotificationRuntimePermission: Boolean get() = sdkInt >= Build.VERSION_CODES.TIRAMISU
    val needsFullScreenIntentSetting: Boolean get() = sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
}

data class GuidedSetupSnapshot(
    val currentStep: GuidedSetupStep,
    val activeSteps: List<GuidedSetupStep>,
    val stepNumber: Int,
    val totalSteps: Int,
    val isStepGranted: Boolean,
    val isStepSkipped: Boolean,
    val showRestrictedSettingsGuide: Boolean,
    val smsStatus: SmsPermissionStatus,
    val canSkipCurrentStep: Boolean,
    val isComplete: Boolean
)

/**
 * Result of pressing "I did it — check again" inside the permission guide.
 */
data class CheckAgainResult(
    val step: GuidedSetupStep,
    val nextStepIndex: Int,
    val isGrantedNow: Boolean
)

/**
 * Status row for reopening the visual permission guide from Settings > Permission guide.
 */
data class PermissionChecklistEntry(
    val step: GuidedSetupStep,
    val isGranted: Boolean,
    val isSkipped: Boolean,
    val isOptional: Boolean
)

object GuidedSetupStateMachine {

    /**
     * Returns only the steps applicable to this Android version so users are never shown
     * irrelevant OS settings (e.g. POST_NOTIFICATIONS on Android < 13, or full-screen intent
     * toggle on Android < 14).
     */
    fun applicableSteps(sdkInt: Int): List<GuidedSetupStep> = buildList {
        add(GuidedSetupStep.SMS)
        if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            add(GuidedSetupStep.NOTIFICATIONS)
        }
        add(GuidedSetupStep.OVERLAY)
        if (sdkInt >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            add(GuidedSetupStep.FULL_SCREEN_INTENT)
        }
    }

    fun isStepSatisfied(step: GuidedSetupStep, state: GuidedSetupDeviceState): Boolean = when (step) {
        GuidedSetupStep.SMS -> state.hasUsableSms
        GuidedSetupStep.NOTIFICATIONS -> !state.needsNotificationRuntimePermission || state.hasNotificationPermission
        GuidedSetupStep.OVERLAY -> state.canDrawOverlays
        GuidedSetupStep.FULL_SCREEN_INTENT -> !state.needsFullScreenIntentSetting || state.canUseFullScreenIntent
        GuidedSetupStep.DONE -> true
    }

    fun isPopupOptionalNoticeNeeded(step: GuidedSetupStep): Boolean =
        step == GuidedSetupStep.OVERLAY || step == GuidedSetupStep.FULL_SCREEN_INTENT

    fun completedStepCount(state: GuidedSetupDeviceState): Int =
        applicableSteps(state.sdkInt).count { isStepSatisfied(it, state) }

    fun progressFraction(snapshot: GuidedSetupSnapshot): Float {
        if (snapshot.isComplete) return 1f
        val total = snapshot.totalSteps.coerceAtLeast(1)
        return ((snapshot.stepNumber - 1).toFloat() / total.toFloat()).coerceIn(0.08f, 1f)
    }

    /**
     * Existing upgraded users who already granted SMS permission (or have completed setup previously)
     * must NOT be forced through first-open Guided Setup.
     */
    fun shouldShowGuidedSetup(
        isPreferencesLoaded: Boolean,
        hasCompletedOnboardingFlow: Boolean,
        hasCompletedGuidedSetup: Boolean,
        hasReadSms: Boolean,
        lastHandledVersionCode: Int
    ): Boolean {
        if (!isPreferencesLoaded || !hasCompletedOnboardingFlow) return false
        if (hasCompletedGuidedSetup) return false
        // Upgrading user who already has SMS granted or came from an earlier version with SMS granted
        if (hasReadSms) return false
        if (lastHandledVersionCode in 1 until 25 && hasReadSms) return false
        return true
    }

    /**
     * Computes the snapshot for the Guided Setup screen.
     * Supports resuming from [savedStepIndex], auto-advancing past granted/auto-skipped steps,
     * and never looping or closing when a user denies a permission.
     *
     * v1.2.4: Automatically shows the prominent Restricted Settings guide after ANY SMS denial
     * (retryable OR permanent/greyed-out) as well as when the user opens the help manually.
     */
    fun resolveSnapshot(
        state: GuidedSetupDeviceState,
        savedStepIndex: Int,
        autoAdvancePastCurrent: Boolean = true
    ): GuidedSetupSnapshot {
        val activeSteps = applicableSteps(state.sdkInt)
        val smsStatus = SmsPermissionHelper.resolveSmsPermissionStatus(
            hasReadSms = state.hasReadSms,
            hasReceiveSms = state.hasReceiveSms,
            hasPromptedBefore = state.hasPromptedSms,
            shouldShowRationale = state.smsShouldShowRationale
        )

        val clampedStart = savedStepIndex.coerceIn(0, activeSteps.size)
        val resolvedStep: GuidedSetupStep = if (!autoAdvancePastCurrent && clampedStart < activeSteps.size) {
            activeSteps[clampedStart]
        } else {
            var found: GuidedSetupStep? = null
            for (idx in clampedStart until activeSteps.size) {
                val candidate = activeSteps[idx]
                val done = isStepSatisfied(candidate, state) || candidate in state.skippedSteps
                if (!done) {
                    found = candidate
                    break
                }
            }
            found ?: GuidedSetupStep.DONE
        }

        val stepIdx = activeSteps.indexOf(resolvedStep)
        val isComplete = resolvedStep == GuidedSetupStep.DONE
        val stepNumber = if (isComplete) activeSteps.size else (stepIdx + 1).coerceAtLeast(1)
        val smsDeniedAfterPrompt = state.hasPromptedSms && !state.hasReadSms
        val showRestricted = resolvedStep == GuidedSetupStep.SMS && (
            state.showRestrictedSettingsHelp ||
                smsDeniedAfterPrompt ||
                smsStatus == SmsPermissionStatus.PERMANENTLY_DENIED_OR_RESTRICTED
            )

        return GuidedSetupSnapshot(
            currentStep = resolvedStep,
            activeSteps = activeSteps,
            stepNumber = stepNumber,
            totalSteps = activeSteps.size,
            isStepGranted = isStepSatisfied(resolvedStep, state),
            isStepSkipped = resolvedStep in state.skippedSteps,
            showRestrictedSettingsGuide = showRestricted,
            smsStatus = smsStatus,
            canSkipCurrentStep = resolvedStep.isOptional,
            isComplete = isComplete
        )
    }

    /**
     * Returns the full list of applicable permissions and their live status for reopening
     * the visual guide from Settings > Permission guide (without mutating onboarding flags).
     */
    fun resolveForSettingsReopen(state: GuidedSetupDeviceState): List<PermissionChecklistEntry> =
        applicableSteps(state.sdkInt).map { step ->
            PermissionChecklistEntry(
                step = step,
                isGranted = isStepSatisfied(step, state),
                isSkipped = step in state.skippedSteps,
                isOptional = step.isOptional
            )
        }

    /**
     * Returns the next step index to persist after the user presses Skip or Continue on [step].
     * Never loops backward and never throws on invalid index.
     */
    fun nextStepIndexAfter(step: GuidedSetupStep, sdkInt: Int): Int {
        val activeSteps = applicableSteps(sdkInt)
        val idx = activeSteps.indexOf(step)
        return if (idx < 0) activeSteps.size else (idx + 1).coerceAtMost(activeSteps.size)
    }

    /**
     * Handles the callback of a runtime permission request without looping or exiting.
     * - If the step is now granted, advances to the next unsatisfied step.
     * - If denied, stays on the same step so the user sees honest guidance / retry button.
     */
    fun resolveAfterPermissionResult(
        step: GuidedSetupStep,
        state: GuidedSetupDeviceState,
        currentSavedIndex: Int
    ): Int {
        return if (isStepSatisfied(step, state)) {
            val activeSteps = applicableSteps(state.sdkInt)
            var next = nextStepIndexAfter(step, state.sdkInt)
            while (next < activeSteps.size) {
                val candidate = activeSteps[next]
                if (isStepSatisfied(candidate, state) || candidate in state.skippedSteps) {
                    next++
                } else {
                    break
                }
            }
            next
        } else {
            val activeSteps = applicableSteps(state.sdkInt)
            val idx = activeSteps.indexOf(step)
            if (idx >= 0) idx else currentSavedIndex.coerceIn(0, activeSteps.size)
        }
    }

    /**
     * Immediately re-checks OS permission status when the user taps "I did it — check again".
     * - If granted now, advances cleanly past any already-satisfied/skipped steps.
     * - If still off, remains on the exact same step without looping or exiting.
     */
    fun resolveCheckAgain(
        step: GuidedSetupStep,
        state: GuidedSetupDeviceState,
        currentSavedIndex: Int
    ): CheckAgainResult {
        val grantedNow = isStepSatisfied(step, state)
        val nextIndex = resolveAfterPermissionResult(
            step = step,
            state = state,
            currentSavedIndex = currentSavedIndex
        )
        return CheckAgainResult(
            step = step,
            nextStepIndex = nextIndex,
            isGrantedNow = grantedNow
        )
    }

    /**
     * Returns the step index to store when returning from Android Settings (ON_RESUME).
     * Auto-advances when the user enabled the permission; otherwise stays calmly on the same step.
     */
    fun resolveOnResume(
        state: GuidedSetupDeviceState,
        currentSavedIndex: Int
    ): Int {
        val activeSteps = applicableSteps(state.sdkInt)
        var idx = currentSavedIndex.coerceIn(0, activeSteps.size)
        while (idx < activeSteps.size) {
            val step = activeSteps[idx]
            if (isStepSatisfied(step, state) || step in state.skippedSteps) {
                idx++
            } else {
                break
            }
        }
        return idx
    }
}


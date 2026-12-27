package com.keneni.finance

import android.os.Build
import com.keneni.finance.sms.GuidedSetupDeviceState
import com.keneni.finance.sms.GuidedSetupStateMachine
import com.keneni.finance.sms.GuidedSetupStep
import com.keneni.finance.ui.util.StartupPromptGate
import com.keneni.finance.ui.util.V123Localization
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PocketNest v1.2.4 Permission Guide verification suite:
 * - Allow advances cleanly across SMS -> Notifications -> Overlay -> Full-screen -> Done
 * - SMS Deny (both retryable AND permanent/greyed-out) auto-shows Restricted Settings guide
 *   and never loops or exits
 * - Skip optional steps advances and finishes honestly
 * - Return from Settings (ON_RESUME) auto-detects newly granted & still-denied states
 * - "I did it — check again" immediate re-check result helper
 * - Resume persisted progress without restarting setup
 * - Existing/upgraded users are not forced into first-open setup, and Settings reopen lists all steps
 * - Optional popup honesty wording & full EN / AM / Wellega OM localization completeness
 * - Progress calculation & API 30 / 33 / 34 gating
 * - Release version v1.2.4 / versionCode 25
 */
class V124PermissionGuideTest {

    private fun baseState(
        sdkInt: Int = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
        hasReadSms: Boolean = false,
        hasReceiveSms: Boolean = false,
        hasNotificationPermission: Boolean = false,
        canDrawOverlays: Boolean = false,
        canUseFullScreenIntent: Boolean = false,
        hasPromptedSms: Boolean = false,
        smsShouldShowRationale: Boolean = false,
        hasPromptedNotification: Boolean = false,
        skippedSteps: Set<GuidedSetupStep> = emptySet(),
        showRestrictedSettingsHelp: Boolean = false
    ) = GuidedSetupDeviceState(
        sdkInt = sdkInt,
        hasReadSms = hasReadSms,
        hasReceiveSms = hasReceiveSms,
        hasNotificationPermission = hasNotificationPermission,
        canDrawOverlays = canDrawOverlays,
        canUseFullScreenIntent = canUseFullScreenIntent,
        hasPromptedSms = hasPromptedSms,
        smsShouldShowRationale = smsShouldShowRationale,
        hasPromptedNotification = hasPromptedNotification,
        skippedSteps = skippedSteps,
        showRestrictedSettingsHelp = showRestrictedSettingsHelp
    )

    @Test
    fun versionIs124AndVersionCode25() {
        assertEquals("1.2.4", BuildConfig.VERSION_NAME)
        assertEquals(25, BuildConfig.VERSION_CODE)
        assertEquals(25, FinanceApplication.CURRENT_APP_VERSION_CODE)
    }

    @Test
    fun allowAdvancesThroughAllStepsWithoutLooping() {
        val step0 = baseState()
        assertEquals(GuidedSetupStep.SMS, GuidedSetupStateMachine.resolveSnapshot(step0, 0).currentStep)

        // Allow SMS (partial READ_SMS alone still counts as usable and advances)
        val afterSms = step0.copy(hasReadSms = true, hasReceiveSms = true, hasPromptedSms = true)
        val idx1 = GuidedSetupStateMachine.resolveAfterPermissionResult(GuidedSetupStep.SMS, afterSms, 0)
        assertEquals(1, idx1)
        assertEquals(GuidedSetupStep.NOTIFICATIONS, GuidedSetupStateMachine.resolveSnapshot(afterSms, idx1).currentStep)

        // Allow Notifications
        val afterNotif = afterSms.copy(hasNotificationPermission = true, hasPromptedNotification = true)
        val idx2 = GuidedSetupStateMachine.resolveAfterPermissionResult(GuidedSetupStep.NOTIFICATIONS, afterNotif, idx1)
        assertEquals(2, idx2)
        assertEquals(GuidedSetupStep.OVERLAY, GuidedSetupStateMachine.resolveSnapshot(afterNotif, idx2).currentStep)

        // Enable Overlay
        val afterOverlay = afterNotif.copy(canDrawOverlays = true)
        val idx3 = GuidedSetupStateMachine.resolveAfterPermissionResult(GuidedSetupStep.OVERLAY, afterOverlay, idx2)
        assertEquals(3, idx3)
        assertEquals(GuidedSetupStep.FULL_SCREEN_INTENT, GuidedSetupStateMachine.resolveSnapshot(afterOverlay, idx3).currentStep)

        // Enable Full-screen intent -> DONE
        val afterAll = afterOverlay.copy(canUseFullScreenIntent = true)
        val idxDone = GuidedSetupStateMachine.resolveAfterPermissionResult(GuidedSetupStep.FULL_SCREEN_INTENT, afterAll, idx3)
        assertEquals(4, idxDone)
        val finalSnap = GuidedSetupStateMachine.resolveSnapshot(afterAll, idxDone)
        assertEquals(GuidedSetupStep.DONE, finalSnap.currentStep)
        assertTrue(finalSnap.isComplete)
        assertEquals(1f, GuidedSetupStateMachine.progressFraction(finalSnap), 0.001f)
    }

    @Test
    fun smsDeny_autoShowsRestrictedSettingsGuide_onBothRetryableAndPermanentDenial() {
        // Before any prompt -> guide is collapsed by default
        val fresh = baseState(hasPromptedSms = false, hasReadSms = false)
        assertFalse(GuidedSetupStateMachine.resolveSnapshot(fresh, 0).showRestrictedSettingsGuide)

        // Retryable denial (shouldShowRationale = true) -> MUST auto-show Restricted Settings card & stay on SMS
        val retryableDenied = baseState(hasPromptedSms = true, smsShouldShowRationale = true, hasReadSms = false)
        val retryIdx = GuidedSetupStateMachine.resolveAfterPermissionResult(GuidedSetupStep.SMS, retryableDenied, 0)
        assertEquals(0, retryIdx)
        val retrySnap = GuidedSetupStateMachine.resolveSnapshot(retryableDenied, retryIdx)
        assertEquals(GuidedSetupStep.SMS, retrySnap.currentStep)
        assertFalse(retrySnap.isComplete)
        assertTrue(retrySnap.showRestrictedSettingsGuide)

        // Permanent / greyed-out denial (shouldShowRationale = false) -> MUST auto-show Restricted Settings card & stay on SMS
        val permanentDenied = baseState(hasPromptedSms = true, smsShouldShowRationale = false, hasReadSms = false)
        val permIdx = GuidedSetupStateMachine.resolveAfterPermissionResult(GuidedSetupStep.SMS, permanentDenied, 0)
        assertEquals(0, permIdx)
        val permSnap = GuidedSetupStateMachine.resolveSnapshot(permanentDenied, permIdx)
        assertEquals(GuidedSetupStep.SMS, permSnap.currentStep)
        assertFalse(permSnap.isComplete)
        assertTrue(permSnap.showRestrictedSettingsGuide)

        // Manual "Allow is greyed out?" toggle before prompting -> shows guide immediately
        val manualHelp = baseState(hasPromptedSms = false, showRestrictedSettingsHelp = true)
        assertTrue(GuidedSetupStateMachine.resolveSnapshot(manualHelp, 0).showRestrictedSettingsGuide)
    }

    @Test
    fun skipOptionalSteps_advancesAndReachesDone() {
        val withRequired = baseState(
            hasReadSms = true,
            hasReceiveSms = true,
            hasNotificationPermission = true,
            hasPromptedSms = true,
            hasPromptedNotification = true
        )
        val overlaySnap = GuidedSetupStateMachine.resolveSnapshot(withRequired, 2)
        assertEquals(GuidedSetupStep.OVERLAY, overlaySnap.currentStep)
        assertTrue(overlaySnap.canSkipCurrentStep)
        assertTrue(GuidedSetupStateMachine.isPopupOptionalNoticeNeeded(overlaySnap.currentStep))

        val afterSkipOverlay = withRequired.copy(skippedSteps = setOf(GuidedSetupStep.OVERLAY))
        val nextAfterOverlay = GuidedSetupStateMachine.nextStepIndexAfter(GuidedSetupStep.OVERLAY, 34)
        val fsSnap = GuidedSetupStateMachine.resolveSnapshot(afterSkipOverlay, nextAfterOverlay)
        assertEquals(GuidedSetupStep.FULL_SCREEN_INTENT, fsSnap.currentStep)
        assertTrue(fsSnap.canSkipCurrentStep)
        assertTrue(GuidedSetupStateMachine.isPopupOptionalNoticeNeeded(fsSnap.currentStep))

        val afterSkipBoth = afterSkipOverlay.copy(
            skippedSteps = setOf(GuidedSetupStep.OVERLAY, GuidedSetupStep.FULL_SCREEN_INTENT)
        )
        val nextAfterFs = GuidedSetupStateMachine.nextStepIndexAfter(GuidedSetupStep.FULL_SCREEN_INTENT, 34)
        assertTrue(GuidedSetupStateMachine.resolveSnapshot(afterSkipBoth, nextAfterFs).isComplete)
        assertFalse(GuidedSetupStateMachine.isPopupOptionalNoticeNeeded(GuidedSetupStep.SMS))
        assertFalse(GuidedSetupStateMachine.isPopupOptionalNoticeNeeded(GuidedSetupStep.NOTIFICATIONS))
    }

    @Test
    fun onResume_autoDetectsGranted_andStaysOnSameStepWhenStillDenied() {
        // User opened Overlay Settings from step 2 and returned WITHOUT turning it on
        val stillOff = baseState(hasReadSms = true, hasReceiveSms = true, hasNotificationPermission = true, canDrawOverlays = false)
        assertEquals(2, GuidedSetupStateMachine.resolveOnResume(stillOff, currentSavedIndex = 2))

        // User turned Overlay ON in Settings and returned -> advances to step 3 (FULL_SCREEN_INTENT)
        val turnedOn = stillOff.copy(canDrawOverlays = true)
        assertEquals(3, GuidedSetupStateMachine.resolveOnResume(turnedOn, currentSavedIndex = 2))

        // Resuming interrupted setup at step 2 does NOT restart from step 0
        assertEquals(GuidedSetupStep.OVERLAY, GuidedSetupStateMachine.resolveSnapshot(stillOff, 2).currentStep)
    }

    @Test
    fun checkAgainButton_reportsImmediateStatusAndNeverLoops() {
        val deniedOverlay = baseState(hasReadSms = true, hasNotificationPermission = true, canDrawOverlays = false)
        val resOff = GuidedSetupStateMachine.resolveCheckAgain(GuidedSetupStep.OVERLAY, deniedOverlay, currentSavedIndex = 2)
        assertFalse(resOff.isGrantedNow)
        assertEquals(2, resOff.nextStepIndex)

        val grantedOverlay = deniedOverlay.copy(canDrawOverlays = true)
        val resOn = GuidedSetupStateMachine.resolveCheckAgain(GuidedSetupStep.OVERLAY, grantedOverlay, currentSavedIndex = 2)
        assertTrue(resOn.isGrantedNow)
        assertEquals(3, resOn.nextStepIndex)
    }

    @Test
    fun existingUserNotForcedIntoSetup_andSettingsReopenListsAllApplicableSteps() {
        // Existing upgraded user with READ_SMS already granted is NEVER forced into first-open setup
        assertFalse(
            StartupPromptGate.shouldShowGuidedSetup(
                isPreferencesLoaded = true,
                hasCompletedHowToUseGuide = true,
                hasCompletedGuidedSetup = false,
                hasReadSms = true,
                lastHandledVersionCode = 24
            )
        )
        assertFalse(
            GuidedSetupStateMachine.shouldShowGuidedSetup(
                isPreferencesLoaded = true,
                hasCompletedOnboardingFlow = true,
                hasCompletedGuidedSetup = false,
                hasReadSms = true,
                lastHandledVersionCode = 24
            )
        )

        // Settings > Permission guide reopen returns accurate per-step checklist on API 34, 33, 30
        val api34State = baseState(sdkInt = 34, hasReadSms = true, hasNotificationPermission = false, canDrawOverlays = true, canUseFullScreenIntent = false)
        val entries34 = GuidedSetupStateMachine.resolveForSettingsReopen(api34State)
        assertEquals(4, entries34.size)
        assertEquals(2, GuidedSetupStateMachine.completedStepCount(api34State))
        assertTrue(entries34[0].isGranted)
        assertFalse(entries34[1].isGranted)
        assertTrue(entries34[2].isGranted)
        assertTrue(entries34[2].isOptional)
        assertFalse(entries34[3].isGranted)
        assertTrue(entries34[3].isOptional)

        val entries33 = GuidedSetupStateMachine.resolveForSettingsReopen(api34State.copy(sdkInt = 33))
        assertEquals(3, entries33.size)
        val entries30 = GuidedSetupStateMachine.resolveForSettingsReopen(api34State.copy(sdkInt = 30))
        assertEquals(2, entries30.size)
    }

    @Test
    fun progressFraction_scalesMonotonicallyAcrossSteps() {
        val fresh = baseState(sdkInt = 34)
        val p0 = GuidedSetupStateMachine.progressFraction(GuidedSetupStateMachine.resolveSnapshot(fresh, 0))
        val p1 = GuidedSetupStateMachine.progressFraction(GuidedSetupStateMachine.resolveSnapshot(fresh.copy(hasReadSms = true), 1))
        val p2 = GuidedSetupStateMachine.progressFraction(GuidedSetupStateMachine.resolveSnapshot(fresh.copy(hasReadSms = true, hasNotificationPermission = true), 2))
        val p3 = GuidedSetupStateMachine.progressFraction(GuidedSetupStateMachine.resolveSnapshot(fresh.copy(hasReadSms = true, hasNotificationPermission = true, canDrawOverlays = true), 3))
        val pDone = GuidedSetupStateMachine.progressFraction(GuidedSetupStateMachine.resolveSnapshot(fresh.copy(hasReadSms = true, hasNotificationPermission = true, canDrawOverlays = true, canUseFullScreenIntent = true), 4))

        assertTrue(p0 in 0.01f..0.3f)
        assertTrue(p1 > p0)
        assertTrue(p2 > p1)
        assertTrue(p3 > p2)
        assertEquals(1f, pDone, 0.001f)
    }

    @Test
    fun allGuideStringsAreLocalizedInEnglishAmharicAndOromo() {
        listOf("en", "am", "om").forEach { code ->
            val s = V123Localization.get(code)
            assertTrue("title empty for $code", s.setupTitle.isNotBlank())
            assertTrue("checkAgain empty for $code", s.setupCheckAgainButton.isNotBlank())
            assertTrue("checkAgainStillOff empty for $code", s.setupCheckAgainStillOffNote.isNotBlank())
            assertTrue("checkAgainGranted empty for $code", s.setupCheckAgainGrantedNote.isNotBlank())
            assertTrue("whyLabel empty for $code", s.setupWhyLabel.isNotBlank())
            assertTrue("howToAllowLabel empty for $code", s.setupHowToAllowLabel.isNotBlank())
            assertTrue("smsWhy empty for $code", s.setupSmsWhy.isNotBlank())
            assertTrue("smsSteps empty for $code", s.setupSmsStep1.isNotBlank() && s.setupSmsStep2.isNotBlank() && s.setupSmsStep3.isNotBlank())
            assertTrue("restrictedSteps empty for $code", s.setupRestrictedStep1.isNotBlank() && s.setupRestrictedStep2.isNotBlank() && s.setupRestrictedStep3.isNotBlank())
            assertTrue("notifWhy empty for $code", s.setupNotifWhy.isNotBlank())
            assertTrue("overlayWhy empty for $code", s.setupOverlayWhy.isNotBlank())
            assertTrue("fullScreenWhy empty for $code", s.setupFullScreenWhy.isNotBlank())
            assertTrue("popupOptionalBanner empty for $code", s.setupPopupOptionalBanner.isNotBlank())
            assertTrue("settingsGuideTitle empty for $code", s.settingsPermissionGuideTitle.isNotBlank())
            assertTrue("settingsGuideStatus empty for $code", s.settingsPermissionGuideStatusFormat(2, 4).contains("2"))
            assertTrue("backToSettings empty for $code", s.setupBackToSettingsButton.isNotBlank())
            assertTrue("mockLabels empty for $code", s.setupMockAppInfoLabel.isNotBlank() && s.setupMockAllowRestrictedLabel.isNotBlank() && s.setupMockToggleOnLabel.isNotBlank())
        }

        // Verify AM and OM are actually translated (not copied from EN)
        assertTrue(V123Localization.amharic.setupCheckAgainButton != V123Localization.english.setupCheckAgainButton)
        assertTrue(V123Localization.oromo.setupCheckAgainButton != V123Localization.english.setupCheckAgainButton)
        assertTrue(V123Localization.amharic.setupPopupOptionalBanner != V123Localization.english.setupPopupOptionalBanner)
        assertTrue(V123Localization.oromo.setupPopupOptionalBanner != V123Localization.english.setupPopupOptionalBanner)
        assertTrue(V123Localization.amharic.settingsPermissionGuideTitle != V123Localization.english.settingsPermissionGuideTitle)
        assertTrue(V123Localization.oromo.settingsPermissionGuideTitle != V123Localization.english.settingsPermissionGuideTitle)
        assertTrue(V123Localization.amharic.setupRestrictedStep1 != V123Localization.english.setupRestrictedStep1)
        assertTrue(V123Localization.oromo.setupRestrictedStep1 != V123Localization.english.setupRestrictedStep1)
    }
}

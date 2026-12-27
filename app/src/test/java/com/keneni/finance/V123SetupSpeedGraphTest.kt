package com.keneni.finance

import android.content.Context
import android.os.Build
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.keneni.finance.data.local.FinanceDatabase
import com.keneni.finance.data.local.entity.SimProfileEntity
import com.keneni.finance.data.local.entity.TransactionEntity
import com.keneni.finance.data.local.entity.TransactionSource
import com.keneni.finance.data.local.entity.TransactionType
import com.keneni.finance.data.local.entity.TransactionWithCategory
import com.keneni.finance.data.local.entity.CategoryEntity
import com.keneni.finance.data.repository.FinanceRepository
import com.keneni.finance.sms.AccountBalancePoint
import com.keneni.finance.sms.DetectedAccountBalance
import com.keneni.finance.sms.GuidedSetupDeviceState
import com.keneni.finance.sms.GuidedSetupStateMachine
import com.keneni.finance.sms.GuidedSetupStep
import com.keneni.finance.sms.RawSmsMessage
import com.keneni.finance.sms.SmsBankSender
import com.keneni.finance.sms.SmsInboxScanner
import com.keneni.finance.ui.util.AccountBalanceHistoryBuilder
import com.keneni.finance.ui.util.StartupPromptGate
import com.keneni.finance.ui.util.V123Localization
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * PocketNest v1.2.3 verification suite:
 * 1. GuidedSetupStateMachine (order, API 33/34 gating, optional skip, deny never loops/exits,
 *    auto-advance on grant/resume, resume index, restricted-settings guide, upgrade skip).
 * 2. Room MIGRATION_15_16 zero-loss composite indices creation.
 * 3. Synthetic 5,000 SMS scan/import benchmark + O(1) dedupe + incremental watermark.
 * 4. AccountBalanceHistoryBuilder (empty, single-point, persisted reportedBalance + tx deltas).
 * 5. v1.2.3 / versionCode 24 & EN/AM/OM strings.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class V123SetupSpeedGraphTest {

    private lateinit var context: Context
    private lateinit var database: FinanceDatabase
    private lateinit var repository: FinanceRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, FinanceDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = FinanceRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun guidedSetup_applicableStepsGateByAndroidVersion() {
        val api30 = GuidedSetupStateMachine.applicableSteps(Build.VERSION_CODES.R)
        assertEquals(listOf(GuidedSetupStep.SMS, GuidedSetupStep.OVERLAY), api30)

        val api33 = GuidedSetupStateMachine.applicableSteps(Build.VERSION_CODES.TIRAMISU)
        assertEquals(
            listOf(GuidedSetupStep.SMS, GuidedSetupStep.NOTIFICATIONS, GuidedSetupStep.OVERLAY),
            api33
        )

        val api34 = GuidedSetupStateMachine.applicableSteps(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        assertEquals(
            listOf(
                GuidedSetupStep.SMS,
                GuidedSetupStep.NOTIFICATIONS,
                GuidedSetupStep.OVERLAY,
                GuidedSetupStep.FULL_SCREEN_INTENT
            ),
            api34
        )
    }

    @Test
    fun guidedSetup_denyNeverLoopsOrExits_andRestrictedHelpShowsOnPermanentDenial() {
        val deniedRetry = GuidedSetupDeviceState(
            sdkInt = 34,
            hasReadSms = false,
            hasReceiveSms = false,
            hasNotificationPermission = false,
            canDrawOverlays = false,
            canUseFullScreenIntent = false,
            hasPromptedSms = true,
            smsShouldShowRationale = true
        )
        val afterDenyIdx = GuidedSetupStateMachine.resolveAfterPermissionResult(
            step = GuidedSetupStep.SMS,
            state = deniedRetry,
            currentSavedIndex = 0
        )
        assertEquals(0, afterDenyIdx)
        val retrySnap = GuidedSetupStateMachine.resolveSnapshot(deniedRetry, afterDenyIdx)
        assertEquals(GuidedSetupStep.SMS, retrySnap.currentStep)
        assertFalse(retrySnap.isComplete)
        // v1.2.4: Restricted Settings guide now auto-shows after ANY SMS denial (retryable or permanent)
        assertTrue(retrySnap.showRestrictedSettingsGuide)

        val permanentlyDenied = deniedRetry.copy(smsShouldShowRationale = false)
        val restrictedSnap = GuidedSetupStateMachine.resolveSnapshot(permanentlyDenied, 0)
        assertEquals(GuidedSetupStep.SMS, restrictedSnap.currentStep)
        assertTrue(restrictedSnap.showRestrictedSettingsGuide)
    }

    @Test
    fun guidedSetup_autoAdvancesOnGrant_skipsOptional_andResumesProperly() {
        val base = GuidedSetupDeviceState(
            sdkInt = 34,
            hasReadSms = true,
            hasReceiveSms = true,
            hasNotificationPermission = false,
            canDrawOverlays = false,
            canUseFullScreenIntent = false,
            hasPromptedSms = true,
            smsShouldShowRationale = false
        )
        // Auto-advances from step 0 (SMS) straight to step 1 (NOTIFICATIONS)
        val resumedAfterSms = GuidedSetupStateMachine.resolveOnResume(base, 0)
        assertEquals(1, resumedAfterSms)
        val snap1 = GuidedSetupStateMachine.resolveSnapshot(base, resumedAfterSms)
        assertEquals(GuidedSetupStep.NOTIFICATIONS, snap1.currentStep)
        assertEquals(2, snap1.stepNumber)
        assertEquals(4, snap1.totalSteps)

        // Grant notifications -> jumps to OVERLAY (optional)
        val withNotif = base.copy(hasNotificationPermission = true)
        val resumedAfterNotif = GuidedSetupStateMachine.resolveOnResume(withNotif, resumedAfterSms)
        assertEquals(2, resumedAfterNotif)
        assertTrue(GuidedSetupStateMachine.resolveSnapshot(withNotif, resumedAfterNotif).canSkipCurrentStep)

        // Skip both optional steps -> reaches DONE
        val skippedBoth = withNotif.copy(
            skippedSteps = setOf(GuidedSetupStep.OVERLAY, GuidedSetupStep.FULL_SCREEN_INTENT)
        )
        val finalSnap = GuidedSetupStateMachine.resolveSnapshot(skippedBoth, resumedAfterNotif)
        assertEquals(GuidedSetupStep.DONE, finalSnap.currentStep)
        assertTrue(finalSnap.isComplete)

        // Upgrade skip rule: existing users who already have READ_SMS are never forced into Setup
        assertFalse(
            StartupPromptGate.shouldShowGuidedSetup(
                isPreferencesLoaded = true,
                hasCompletedHowToUseGuide = true,
                hasCompletedGuidedSetup = false,
                hasReadSms = true,
                lastHandledVersionCode = 23
            )
        )
        assertTrue(
            StartupPromptGate.shouldShowGuidedSetup(
                isPreferencesLoaded = true,
                hasCompletedHowToUseGuide = true,
                hasCompletedGuidedSetup = false,
                hasReadSms = false,
                lastHandledVersionCode = 0
            )
        )
    }

    @Test
    fun migration15To16_createsCompositeTransactionIndicesWithoutDataLoss() {
        val dbName = "test_mig_15_16.db"
        context.deleteDatabase(dbName)
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbName)
            .callback(object : SupportSQLiteOpenHelper.Callback(15) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `transactions` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `title` TEXT NOT NULL,
                            `amount` REAL NOT NULL,
                            `type` TEXT NOT NULL,
                            `categoryId` INTEGER NOT NULL,
                            `dateEpochMillis` INTEGER NOT NULL,
                            `note` TEXT NOT NULL DEFAULT '',
                            `paymentMethod` TEXT NOT NULL DEFAULT 'Cash',
                            `source` TEXT NOT NULL DEFAULT 'MANUAL',
                            `isApproved` INTEGER NOT NULL DEFAULT 1,
                            `createdAt` INTEGER NOT NULL DEFAULT 0,
                            `counterpartyAccountMasked` TEXT,
                            `simProfileId` INTEGER NOT NULL DEFAULT 1,
                            `smsSubscriptionId` INTEGER,
                            `isNoteUserEdited` INTEGER NOT NULL DEFAULT 0,
                            `isCategoryPinned` INTEGER NOT NULL DEFAULT 0,
                            `reasonSource` TEXT NOT NULL DEFAULT 'NONE',
                            `reasonParserVersion` INTEGER NOT NULL DEFAULT 1,
                            `reasonConfidence` TEXT NOT NULL DEFAULT 'NONE',
                            `counterpartyBank` TEXT,
                            `simAttributionStatus` TEXT NOT NULL DEFAULT 'CONFIRMED',
                            `excludeFromRunway` INTEGER NOT NULL DEFAULT 0,
                            `accountKey` TEXT,
                            `reportedBalance` REAL,
                            `savingsPromptStatus` TEXT NOT NULL DEFAULT 'NONE'
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        "INSERT INTO `transactions` (`title`,`amount`,`type`,`categoryId`,`dateEpochMillis`,`paymentMethod`,`source`,`isApproved`,`simProfileId`,`accountKey`,`reportedBalance`) VALUES ('Coffee',50.0,'EXPENSE',1,1700000000000,'CBE','SMS',1,1,'CBE',5000.0)"
                    )
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val db = helper.writableDatabase
        FinanceDatabase.MIGRATION_15_16.migrate(db)

        val indexNames = mutableSetOf<String>()
        db.query("PRAGMA index_list('transactions')").use { c ->
            while (c.moveToNext()) {
                indexNames.add(c.getString(1))
            }
        }
        assertTrue(indexNames.contains("index_transactions_simProfileId_accountKey_dateEpochMillis"))
        assertTrue(indexNames.contains("index_transactions_source_simProfileId"))

        db.query("SELECT COUNT(*), title FROM `transactions`").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1, c.getInt(0))
            assertEquals("Coffee", c.getString(1))
        }
        db.close()
        helper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun scan5000SyntheticSms_benchmarkDedupeAndIncrementalWatermark() = runBlocking {
        val baseTime = 1_710_000_000_000L
        val messages = ArrayList<RawSmsMessage>(5000)
        // Mix of realistic CBE debit/credit alerts, Telebirr transfers, OTPs, and personal texts
        for (i in 0 until 5000) {
            val ts = baseTime + i * 60_000L
            val msg = when {
                i % 25 == 0 -> {
                    val bal = 20_000.0 + (i % 500) * 10.0
                    val amt = 50.0 + (i % 200)
                    RawSmsMessage(
                        address = "CBE",
                        body = "Dear Customer, your Account 1000*****4321 has been debited with ETB $amt. Your current balance is ETB $bal. Ref: FT2400$i.",
                        dateEpochMillis = ts,
                        subscriptionId = 1,
                        simSlotIndex = 0
                    )
                }
                i % 25 == 5 -> {
                    val bal = 12_000.0 + (i % 300) * 5.0
                    val amt = 250.0 + (i % 150)
                    RawSmsMessage(
                        address = "127",
                        body = "Dear Customer You have received ETB $amt from Abebe. Your current E-Money Account balance is ETB $bal. Transaction number is TBR$i.",
                        dateEpochMillis = ts,
                        subscriptionId = 1,
                        simSlotIndex = 0
                    )
                }
                i % 5 == 0 -> RawSmsMessage(
                    address = "AUTH",
                    body = "Your OTP verification code is ${100000 + i}. Do not share.",
                    dateEpochMillis = ts
                )
                else -> RawSmsMessage(
                    address = "+251911000000",
                    body = "Hey let's meet for coffee around 4pm #$i",
                    dateEpochMillis = ts
                )
            }
            messages.add(msg)
        }

        val progressEvents = mutableListOf<Pair<Int, Int>>()
        val startNs = System.nanoTime()
        val firstResult = repository.scanAndImportInbox(
            messages = messages,
            isUserTriggered = true,
            isAuthoritativeFullScan = true,
            onProgress = { processed, total -> progressEvents.add(processed to total) }
        )
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        println("V123_BENCHMARK_5000_SMS: firstScan=${elapsedMs}ms imported=${firstResult.importedCount} progressChunks=${progressEvents.size}")

        assertTrue("Expected progress events for chunked scan", progressEvents.size >= 10)
        assertEquals(5000, progressEvents.last().first)
        assertEquals(5000, progressEvents.last().second)
        assertTrue("Expected bank SMS imported", firstResult.importedCount > 0)
        // Generous upper bound for cloud CI / Robolectric JVM so test is never flaky
        assertTrue("5,000 SMS scan took unexpectedly long: ${elapsedMs}ms", elapsedMs < 30_000L)

        // Second full scan with exact same messages -> O(1) dedupe imports 0 duplicates
        val dedupeStartNs = System.nanoTime()
        val secondResult = repository.scanAndImportInbox(
            messages = messages,
            isUserTriggered = false,
            isAuthoritativeFullScan = false
        )
        val dedupeMs = (System.nanoTime() - dedupeStartNs) / 1_000_000L
        println("V123_BENCHMARK_5000_SMS: rescanDedupe=${dedupeMs}ms imported=${secondResult.importedCount}")
        assertEquals(0, secondResult.importedCount)

        // Incremental watermark filter -> processes only messages after cutoff
        val lastScan = baseTime + 4999 * 60_000L
        val newMsg = RawSmsMessage(
            address = "CBE",
            body = "Dear Customer, your Account 1000*****4321 has been debited with ETB 75.00. Your current balance is ETB 24925.00. Ref: FTNEW9999.",
            dateEpochMillis = lastScan + 120_000L,
            subscriptionId = 1,
            simSlotIndex = 0
        )
        val filtered = SmsInboxScanner.filterForIncrementalScan(messages + newMsg, lastScan)
        assertTrue("Incremental filter should shrink 5,001 msgs down to tiny overlap window", filtered.size <= 10)
        assertTrue(filtered.any { it.dateEpochMillis == newMsg.dateEpochMillis })
    }

    @Test
    fun accountBalanceHistoryBuilder_handlesEmptySinglePointAndPersistedHistory() {
        // 1. Empty state -> honest empty list
        val empty = AccountBalanceHistoryBuilder.build(
            sender = SmsBankSender.CBE,
            accountKey = "CBE",
            accountDisplayName = "CBE",
            accountBalance = null,
            liveHistoryPoints = emptyList(),
            allTransactions = emptyList(),
            activeSimProfileId = SimProfileEntity.MAIN_SIM_ID
        )
        assertTrue(empty.isEmpty())

        // 2. Single balance anchor -> honest single point (no fake slope)
        val singleAnchor = DetectedAccountBalance(
            sender = SmsBankSender.CBE,
            balance = 4200.0,
            dateEpochMillis = 1_710_000_000_000L,
            balanceMessageDateMillis = 1_710_000_000_000L
        )
        val single = AccountBalanceHistoryBuilder.build(
            sender = SmsBankSender.CBE,
            accountKey = "CBE",
            accountDisplayName = "CBE",
            accountBalance = singleAnchor,
            liveHistoryPoints = emptyList(),
            allTransactions = emptyList(),
            activeSimProfileId = SimProfileEntity.MAIN_SIM_ID
        )
        assertEquals(1, single.size)
        assertEquals(4200.0, single.first().balance, 0.001)

        // 3. Reconstructed from persisted Room transactions after restart (liveHistoryPoints EMPTY!)
        val cat = CategoryEntity(id = 1L, name = "Food", type = TransactionType.EXPENSE, iconKey = "food", colorHex = 0xFF00AA00)
        val t1 = TransactionWithCategory(
            transaction = TransactionEntity(
                id = 1L, title = "Salary", amount = 5000.0, type = TransactionType.INCOME,
                categoryId = 1L, dateEpochMillis = 1_710_000_000_000L, paymentMethod = "CBE",
                source = TransactionSource.SMS, isApproved = true, simProfileId = 1L,
                accountKey = "CBE", reportedBalance = 6000.0
            ),
            category = cat
        )
        val t2 = TransactionWithCategory(
            transaction = TransactionEntity(
                id = 2L, title = "Groceries", amount = 800.0, type = TransactionType.EXPENSE,
                categoryId = 1L, dateEpochMillis = 1_710_086_400_000L, paymentMethod = "CBE",
                source = TransactionSource.SMS, isApproved = true, simProfileId = 1L,
                accountKey = "CBE", reportedBalance = 5200.0
            ),
            category = cat
        )
        val t3 = TransactionWithCategory(
            transaction = TransactionEntity(
                id = 3L, title = "Coffee", amount = 200.0, type = TransactionType.EXPENSE,
                categoryId = 1L, dateEpochMillis = 1_710_172_800_000L, paymentMethod = "CBE",
                source = TransactionSource.SMS, isApproved = true, simProfileId = 1L,
                accountKey = "CBE", reportedBalance = null
            ),
            category = cat
        )

        val restored = AccountBalanceHistoryBuilder.build(
            sender = SmsBankSender.CBE,
            accountKey = "CBE",
            accountDisplayName = "CBE",
            accountBalance = singleAnchor.copy(balance = 5000.0, dateEpochMillis = 1_710_172_800_000L, balanceMessageDateMillis = 1_710_172_800_000L),
            liveHistoryPoints = emptyList(),
            allTransactions = listOf(t1, t2, t3),
            activeSimProfileId = 1L
        )
        assertEquals(3, restored.size)
        assertEquals(6000.0, restored[0].balance, 0.001)
        assertEquals(true, restored[0].isIncoming)
        assertEquals(5200.0, restored[1].balance, 0.001)
        assertEquals(false, restored[1].isIncoming)
        assertEquals(5000.0, restored[2].balance, 0.001)
        assertNotNull(restored[2].deltaAmount)
    }

    @Test
    fun version123AndAllThreeLanguagesExist() {
        assertEquals("com.keneni.finance", BuildConfig.APPLICATION_ID)
        assertEquals("1.2.4", BuildConfig.VERSION_NAME)
        assertEquals(25, BuildConfig.VERSION_CODE)
        assertEquals(25, FinanceApplication.CURRENT_APP_VERSION_CODE)
        assertEquals(5000, SmsInboxScanner.DEFAULT_MAX_MESSAGES_TO_INSPECT)

        listOf("en", "am", "om").forEach { lang ->
            val loc = V123Localization.get(lang)
            assertTrue(loc.setupTitle.isNotBlank())
            assertTrue(loc.setupRestrictedSteps.isNotBlank())
            assertTrue(loc.setupStepCounter(1, 4).contains("1"))
            assertTrue(loc.scanProgressFormat(42, 1250, 3000).contains("42%"))
        }
    }
}

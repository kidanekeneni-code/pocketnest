package com.keneni.finance.ui.util

import com.keneni.finance.data.local.entity.TransactionType
import com.keneni.finance.data.local.entity.TransactionWithCategory
import com.keneni.finance.sms.AccountBalancePoint
import com.keneni.finance.sms.DetectedAccountBalance
import com.keneni.finance.sms.SmsBankSender
import kotlin.math.abs

/**
 * Rich point model for the Account Detail balance history graph, combining persisted
 * `reportedBalance` snapshots, reconstructed transaction-delta running balances, and
 * in-memory live SMS history points so the chart never disappears after app restart.
 */
data class AccountGraphPoint(
    val balance: Double,
    val dateEpochMillis: Long,
    val deltaAmount: Double? = null,
    val isIncoming: Boolean? = null,
    val isExplicitSnapshot: Boolean = false
) {
    fun toBalancePoint(
        sender: SmsBankSender,
        accountKey: String,
        displayName: String
    ): AccountBalancePoint = AccountBalancePoint(
        sender = sender,
        balance = balance,
        dateEpochMillis = dateEpochMillis,
        customAccountKey = if (accountKey.startsWith("CUSTOM_", ignoreCase = true)) accountKey else null,
        customDisplayName = if (accountKey.startsWith("CUSTOM_", ignoreCase = true)) displayName else null
    )
}

object AccountBalanceHistoryBuilder {

    /**
     * Derives chronological balance history points strictly from real persisted data:
     * 1. Explicit `reportedBalance` values saved on matching account transactions in Room.
     * 2. Reconstructed balance series anchored to the latest real bank balance (either explicit
     *    `accountBalance` or the latest `reportedBalance` snapshot), walking backwards across
     *    persisted account transactions for honest historical movement.
     * 3. Any live in-memory `historyPoints` from the current session's scan.
     *
     * Honest edge cases:
     * - Returns empty list when there are no real snapshots/balances/transactions.
     * - Returns a single point when only one real balance point exists (no fake slope).
     */
    fun build(
        sender: SmsBankSender,
        accountKey: String,
        accountDisplayName: String,
        accountBalance: DetectedAccountBalance?,
        liveHistoryPoints: List<AccountBalancePoint>,
        allTransactions: List<TransactionWithCategory>,
        activeSimProfileId: Long? = null
    ): List<AccountGraphPoint> {
        val isCustom = accountKey.startsWith("CUSTOM_", ignoreCase = true)
        val matchingTxs = allTransactions
            .map { it.transaction }
            .filter { tx ->
                tx.isApproved &&
                    (activeSimProfileId == null || tx.simProfileId == activeSimProfileId) &&
                    matchesAccount(
                        txAccountKey = tx.accountKey,
                        txPaymentMethod = tx.paymentMethod,
                        sender = sender,
                        accountKey = accountKey,
                        accountDisplayName = accountDisplayName,
                        isCustom = isCustom
                    )
            }
            .sortedBy { it.dateEpochMillis }

        val pointsByKey = linkedMapOf<Long, AccountGraphPoint>()

        // 1. Add explicit live SMS history points if present in this session
        for (pt in liveHistoryPoints) {
            if (pt.balance.isFinite() && pt.balance >= 0.0) {
                val bucket = pt.dateEpochMillis / 1000L
                pointsByKey[bucket] = AccountGraphPoint(
                    balance = pt.balance,
                    dateEpochMillis = pt.dateEpochMillis,
                    isExplicitSnapshot = true
                )
            }
        }

        // 2. Add persisted reportedBalance snapshots directly from Room transactions
        for (tx in matchingTxs) {
            val repBal = tx.reportedBalance
            if (repBal != null && repBal.isFinite() && repBal >= 0.0) {
                val bucket = tx.dateEpochMillis / 1000L
                val isInc = tx.type == TransactionType.INCOME
                val delta = if (isInc) tx.amount else -tx.amount
                pointsByKey[bucket] = AccountGraphPoint(
                    balance = repBal,
                    dateEpochMillis = tx.dateEpochMillis,
                    deltaAmount = delta,
                    isIncoming = isInc,
                    isExplicitSnapshot = true
                )
            }
        }

        // 3. Reconstruct balance trajectory across persisted transactions anchored to the true latest balance
        val anchorBalance = accountBalance?.balance?.takeIf { it.isFinite() && it >= 0.0 }
        val anchorDate = accountBalance?.balanceMessageDateMillis?.takeIf { it > 0L }
            ?: accountBalance?.dateEpochMillis?.takeIf { it > 0L }

        if (matchingTxs.isNotEmpty() && anchorBalance != null) {
            val anchorBalVal: Double = anchorBalance
            val latestTxDate = matchingTxs.last().dateEpochMillis
            val resolvedAnchorDate = anchorDate ?: latestTxDate
            // Add current anchor balance point
            val anchorBucket = resolvedAnchorDate / 1000L
            if (anchorBucket !in pointsByKey) {
                pointsByKey[anchorBucket] = AccountGraphPoint(
                    balance = anchorBalVal,
                    dateEpochMillis = resolvedAnchorDate,
                    isExplicitSnapshot = true
                )
            }

            // Walk backward from the anchor through transactions that occurred at/before anchor
            var runningBalance: Double = anchorBalVal
            val beforeOrAtAnchor = matchingTxs.filter { it.dateEpochMillis <= resolvedAnchorDate }.asReversed()
            for (tx in beforeOrAtAnchor) {
                val bucket = tx.dateEpochMillis / 1000L
                val isInc = tx.type == TransactionType.INCOME
                val delta = if (isInc) tx.amount else -tx.amount
                val existing = pointsByKey[bucket]
                if (existing != null && existing.isExplicitSnapshot) {
                    // Re-anchor running balance to the bank's explicit snapshot for higher accuracy
                    runningBalance = existing.balance
                    if (existing.deltaAmount == null) {
                        pointsByKey[bucket] = existing.copy(deltaAmount = delta, isIncoming = isInc)
                    }
                } else if (runningBalance.isFinite() && runningBalance >= 0.0) {
                    pointsByKey[bucket] = AccountGraphPoint(
                        balance = runningBalance,
                        dateEpochMillis = tx.dateEpochMillis,
                        deltaAmount = delta,
                        isIncoming = isInc,
                        isExplicitSnapshot = false
                    )
                }
                runningBalance = (runningBalance - delta).coerceAtLeast(0.0)
            }
        } else if (pointsByKey.isEmpty() && anchorBalance != null && anchorDate != null) {
            // Honest single-point state: only 1 real balance recorded, zero fake slope
            pointsByKey[anchorDate / 1000L] = AccountGraphPoint(
                balance = anchorBalance,
                dateEpochMillis = anchorDate,
                isExplicitSnapshot = true
            )
        }

        // Collapse duplicate consecutive points only if exact same timestamp, keep chronological order
        return pointsByKey.values
            .sortedBy { it.dateEpochMillis }
            .fold(mutableListOf<AccountGraphPoint>()) { acc, pt ->
                val last = acc.lastOrNull()
                if (last != null && abs(last.dateEpochMillis - pt.dateEpochMillis) < 1_000L) {
                    if (pt.isExplicitSnapshot || !last.isExplicitSnapshot) {
                        acc[acc.lastIndex] = pt
                    }
                } else {
                    acc.add(pt)
                }
                acc
            }
    }

    private fun matchesAccount(
        txAccountKey: String?,
        txPaymentMethod: String,
        sender: SmsBankSender,
        accountKey: String,
        accountDisplayName: String,
        isCustom: Boolean
    ): Boolean {
        if (!txAccountKey.isNullOrBlank() && txAccountKey.equals(accountKey, ignoreCase = true)) {
            return true
        }
        val pm = txPaymentMethod.trim()
        if (pm.isEmpty()) return false
        if (pm.equals(accountDisplayName, ignoreCase = true) || pm.equals(accountKey, ignoreCase = true)) {
            return true
        }
        return if (!isCustom) {
            pm.equals(sender.displayName, ignoreCase = true) ||
                pm.equals(sender.name, ignoreCase = true) ||
                pm.contains(sender.displayName, ignoreCase = true)
        } else {
            false
        }
    }
}

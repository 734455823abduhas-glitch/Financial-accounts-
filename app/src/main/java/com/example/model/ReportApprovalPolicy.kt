package com.example.model

import java.security.MessageDigest

enum class ReportApprovalStatus {
    COMPLETE_AND_BALANCED,
    UNBALANCED,
    UNMAPPED_ACCOUNTS,
    REVIEW_REQUIRED
}

/** Explicit approval is tied to the exact report data and settings. */
object ReportApprovalPolicy {

    fun evaluate(summary: FinancialSummary): ReportApprovalStatus {
        if (!summary.isTrialBalanced || !summary.isBalanceSheetBalanced) return ReportApprovalStatus.UNBALANCED
        if (summary.unmappedCount > 0) return ReportApprovalStatus.UNMAPPED_ACCOUNTS
        if (summary.alerts.any { it.severity == AlertSeverity.ERROR || it.severity == AlertSeverity.WARNING }) {
            return ReportApprovalStatus.REVIEW_REQUIRED
        }
        return ReportApprovalStatus.COMPLETE_AND_BALANCED
    }

    fun canApprove(summary: FinancialSummary): Boolean =
        evaluate(summary) == ReportApprovalStatus.COMPLETE_AND_BALANCED

    fun fingerprint(rows: List<TrialBalanceRow>, settings: ReportSettings): String {
        val source = buildString {
            appendField(settings.companyName)
            appendField(settings.reportTitle)
            appendField(settings.reportDate)
            appendField(settings.currencyLabel)
            appendField(settings.brandColorHex.toString())
            appendField(settings.isDarkMode?.toString().orEmpty())
            appendField(settings.language.name)
            appendField(settings.numeralSystem.name)
            appendField(settings.logoUri.orEmpty())
            rows.forEachIndexed { index, row ->
                appendField(index.toString())
                appendField(row.id)
                appendField(row.code.trim())
                appendField(row.name)
                appendField(row.debit.toString())
                appendField(row.credit.toString())
                appendField(row.prevDebit.toString())
                appendField(row.prevCredit.toString())
                appendField(row.hasPrevious.toString())
                appendField(row.category.name)
                appendField(row.isCashAccount.toString())
                appendField(row.isManuallyClassified.toString())
            }
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(source.toByteArray(Charsets.UTF_8))
        return digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
    }

    private fun StringBuilder.appendField(value: String) {
        append(value.length).append(':').append(value).append('|')
    }
}

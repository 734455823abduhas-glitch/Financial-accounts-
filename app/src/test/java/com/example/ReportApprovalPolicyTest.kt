package com.example

import com.example.data.AccountingEngine
import com.example.data.SampleTrialBalance
import com.example.model.AlertSeverity
import com.example.model.ReportApprovalPolicy
import com.example.model.ReportApprovalStatus
import com.example.model.ReportSettings
import com.example.model.SmartAlert
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportApprovalPolicyTest {

    @Test
    fun balancedCompleteDataCanBeApproved() {
        val summary = AccountingEngine.analyze(SampleTrialBalance.loadBalancedSample())
        assertEquals(ReportApprovalStatus.COMPLETE_AND_BALANCED, ReportApprovalPolicy.evaluate(summary))
        assertTrue(ReportApprovalPolicy.canApprove(summary))
    }

    @Test
    fun trialBalanceOrBalanceSheetDifferenceBlocksApproval() {
        val balanced = AccountingEngine.analyze(SampleTrialBalance.loadBalancedSample())
        val unbalanced = balanced.copy(isTrialBalanced = false)
        assertEquals(ReportApprovalStatus.UNBALANCED, ReportApprovalPolicy.evaluate(unbalanced))
        assertFalse(ReportApprovalPolicy.canApprove(unbalanced))
    }

    @Test
    fun unmappedAccountsHaveTheirOwnApprovalState() {
        val summary = AccountingEngine.analyze(SampleTrialBalance.loadBalancedSample()).copy(unmappedCount = 2)
        assertEquals(ReportApprovalStatus.UNMAPPED_ACCOUNTS, ReportApprovalPolicy.evaluate(summary))
    }

    @Test
    fun warningAlertsRequireReviewButInformationalDisclosureDoesNot() {
        val base = AccountingEngine.analyze(SampleTrialBalance.loadBalancedSample())
        val warning = SmartAlert(
            id = "review_test",
            severity = AlertSeverity.WARNING,
            titleAr = "مراجعة",
            titleEn = "Review",
            messageAr = "راجع الحساب",
            messageEn = "Review account"
        )
        assertEquals(ReportApprovalStatus.REVIEW_REQUIRED, ReportApprovalPolicy.evaluate(base.copy(alerts = base.alerts + warning)))
        assertEquals(ReportApprovalStatus.COMPLETE_AND_BALANCED, ReportApprovalPolicy.evaluate(base.copy(alerts = base.alerts.filter { it.severity == AlertSeverity.INFO })))
    }

    @Test
    fun fingerprintChangesWhenRowsOrReportSettingsChange() {
        val rows = SampleTrialBalance.loadBalancedSample()
        val settings = ReportSettings()
        val original = ReportApprovalPolicy.fingerprint(rows, settings)
        assertEquals(original, ReportApprovalPolicy.fingerprint(rows, settings))
        assertNotEquals(original, ReportApprovalPolicy.fingerprint(rows.dropLast(1), settings))
        assertNotEquals(original, ReportApprovalPolicy.fingerprint(rows, settings.copy(reportTitle = "تقرير معدل")))
    }
}

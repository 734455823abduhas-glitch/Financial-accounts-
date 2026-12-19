package com.example

import android.content.Context
import android.os.ParcelFileDescriptor
import android.graphics.pdf.PdfRenderer
import androidx.test.core.app.ApplicationProvider
import com.example.data.AccountingEngine
import com.example.data.SampleTrialBalance
import com.example.export.PdfReportExporter
import com.example.export.PptxReportExporter
import com.example.model.AlertSeverity
import com.example.model.AppLanguage
import com.example.model.FinancialSummary
import com.example.model.ReportSettings
import com.example.model.SmartAlert
import java.util.zip.ZipFile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReportExporterTest {

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    private fun summaryWithManyAlerts(): FinancialSummary {
        val base = AccountingEngine.analyze(SampleTrialBalance.loadBalancedSample())
        val extraAlerts = (1..14).map { index ->
            SmartAlert(
                id = "export_alert_$index",
                severity = when {
                    index % 3 == 0 -> AlertSeverity.ERROR
                    index % 3 == 1 -> AlertSeverity.WARNING
                    else -> AlertSeverity.INFO
                },
                titleAr = "تنبيه اختبار رقم $index",
                titleEn = "Test alert $index",
                messageAr = "هذه رسالة اختبار طويلة نسبياً للتأكد من أن ارتفاع النص الفعلي يحسب قبل توزيع التنبيهات على صفحات التقرير وعدم إسقاط أي صف عند امتلاء المساحة.",
                messageEn = "This is a deliberately longer test message that verifies measured text pagination and confirms that no alert row is silently discarded when the current page runs out of vertical space."
            )
        }
        return base.copy(alerts = base.alerts + extraAlerts)
    }

    @Test
    fun pdfExporterCreatesAllPagesForLongAlertListsAndDoesNotFail() {
        val file = PdfReportExporter.export(
            context(),
            summaryWithManyAlerts(),
            ReportSettings(language = AppLanguage.AR),
            isApproved = false
        )
        try {
            assertTrue(file.isFile)
            assertTrue(file.length() > 1000L)
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    assertTrue("PDF must contain cover, statement, and overflow alert/variance pages", renderer.pageCount >= 3)
                }
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun pptxExporterPreservesRtlFontsAndAddsDraftWatermarkAndAlertOverflowCount() {
        val file = PptxReportExporter.export(
            context(),
            summaryWithManyAlerts(),
            ReportSettings(language = AppLanguage.AR),
            isApproved = false
        )
        try {
            assertTrue(file.isFile)
            assertTrue(file.length() > 1000L)
            ZipFile(file).use { zip ->
                val slideEntries = zip.entries().asSequence()
                    .filter { it.name.matches(Regex("ppt/slides/slide[0-9]+\\.xml")) }
                    .toList()
                assertTrue(slideEntries.isNotEmpty())
                val allSlides = slideEntries.joinToString("\n") { entry ->
                    zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                }
                assertTrue(allSlides.contains("مسودة – غير معتمد"))
                assertTrue(allSlides.contains("rtl=\"1\""))
                assertTrue(allSlides.contains("<a:cs typeface=\"Arial\"/>"))
                assertTrue(allSlides.contains("لم يتم عرض"))
                assertTrue(allSlides.contains("تنبيه إضافي"))
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun approvedPptxDoesNotContainDraftWatermark() {
        val summary = AccountingEngine.analyze(SampleTrialBalance.loadBalancedSample())
        val settings = ReportSettings(language = AppLanguage.AR)
        val file = PptxReportExporter.export(context(), summary, settings, isApproved = true)
        try {
            ZipFile(file).use { zip ->
                val content = zip.entries().asSequence()
                    .filter { it.name.matches(Regex("ppt/slides/slide[0-9]+\\.xml")) }
                    .joinToString("\n") { entry ->
                        zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                    }
                assertFalse(content.contains("مسودة – غير معتمد"))
            }
        } finally {
            file.delete()
        }
    }
}

package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.data.local.DateUtils
import com.example.data.local.DoctorOrderEntity
import com.example.data.local.MedicalVisitEntity
import com.example.data.local.MedicationEntity
import com.example.data.local.QuantityFormatter
import com.example.data.local.VitalRecordEntity
import com.example.ui.AdherenceSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object PdfReportExporter {
  /**
   * 使用原生 Android PdfDocument 生成复诊依从性报告 PDF，写入 cacheDir/reports/ 并通过 FileProvider 分享。
   */
  suspend fun exportAndBuildShareIntent(
    context: Context,
    summary: AdherenceSummary,
    medications: List<MedicationEntity>,
    visits: List<MedicalVisitEntity>,
    orders: List<DoctorOrderEntity>,
    bpVitals: List<VitalRecordEntity>,
    glucoseVitals: List<VitalRecordEntity>,
  ): Result<Intent> =
    withContext(Dispatchers.IO) {
      runCatching {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        // 清理旧的临时 PDF，控制缓存体积
        dir.listFiles()?.forEach { old -> if (old.name.endsWith(".pdf")) old.delete() }
        val file = File(dir, "MedTrace_复诊报告_${DateUtils.todayIso()}.pdf")

        val doc = PdfDocument()
        val pageWidth = 595 // A4 @ 72dpi
        val pageHeight = 842
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas

        val titlePaint =
          Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111827")
            textSize = 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
          }
        val accentPaint =
          Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D9383A")
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
          }
        val sectionPaint =
          Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111827")
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
          }
        val bodyPaint =
          Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#374151")
            textSize = 11.5f
          }
        val mutedPaint =
          Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#6B7280")
            textSize = 10f
          }
        val linePaint =
          Paint().apply {
            color = Color.parseColor("#E5E7EB")
            strokeWidth = 1f
          }
        val cardPaint =
          Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F8FAFC")
          }

        var y = 48f
        canvas.drawText("私人医生（MedTrace）· 复诊依从性报告", 40f, y, titlePaint)
        y += 20f
        canvas.drawText(
          "统计区间：${summary.rangeLabel}   生成时间：${DateUtils.formatFullDateTime(System.currentTimeMillis())}",
          40f,
          y,
          mutedPaint,
        )
        y += 14f
        canvas.drawLine(40f, y, pageWidth - 40f, y, linePaint)
        y += 22f

        // KPI Box
        canvas.drawRoundRect(40f, y, pageWidth - 40f, y + 76f, 12f, 12f, cardPaint)
        canvas.drawText(summary.formattedRate, 56f, y + 40f, accentPaint)
        canvas.drawText("按时服药率", 56f, y + 60f, mutedPaint)
        canvas.drawText("计划总数：${summary.totalPlanned} 次", 200f, y + 32f, bodyPaint)
        canvas.drawText("按时服药：${summary.takenCount} 次", 200f, y + 52f, bodyPaint)
        canvas.drawText("推迟：${summary.delayedCount} 次   跳过：${summary.skippedCount} 次   漏服：${summary.missedCount} 次", 320f, y + 52f, bodyPaint)
        y += 102f

        // Active medications
        canvas.drawText("一、当前在服药品与库存余量", 40f, y, sectionPaint)
        y += 18f
        if (medications.isEmpty()) {
          canvas.drawText("暂无在服药品记录。", 48f, y, bodyPaint)
          y += 18f
        } else {
          medications.take(10).forEach { med ->
            val lowTag = if (med.remainingCount <= med.lowStockThreshold) " [余量不足]" else ""
            canvas.drawText(
              "• ${med.name} ${med.specification}｜日用 ${QuantityFormatter.formatWithUnit(med.dailyDosage, med.unit)}｜当前剩余 ${QuantityFormatter.formatWithUnit(med.remainingCount, med.unit)}$lowTag",
              48f,
              y,
              bodyPaint,
            )
            y += 17f
          }
        }
        y += 12f

        // Vitals summary
        canvas.drawText("二、伴随体征趋势摘要", 40f, y, sectionPaint)
        y += 18f
        if (bpVitals.isNotEmpty()) {
          val avgSys = bpVitals.map { it.primaryValue }.average().toInt()
          val avgDia = bpVitals.mapNotNull { it.secondaryValue }.average().toInt()
          val latest = bpVitals.last()
          canvas.drawText(
            "• 血压（近 ${bpVitals.size} 次）：平均 $avgSys/$avgDia mmHg，最新 ${latest.primaryValue.toInt()}/${latest.secondaryValue?.toInt() ?: 0} mmHg",
            48f,
            y,
            bodyPaint,
          )
          y += 17f
        }
        if (glucoseVitals.isNotEmpty()) {
          val avgGlu = glucoseVitals.map { it.primaryValue }.average()
          val latest = glucoseVitals.last()
          canvas.drawText(
            "• 血糖（近 ${glucoseVitals.size} 次）：平均 ${"%.1f".format(avgGlu)} mmol/L，最新 ${"%.1f".format(latest.primaryValue)} mmol/L",
            48f,
            y,
            bodyPaint,
          )
          y += 17f
        }
        if (bpVitals.isEmpty() && glucoseVitals.isEmpty()) {
          canvas.drawText("暂无血压/血糖记录。", 48f, y, bodyPaint)
          y += 17f
        }
        y += 12f

        // Recent visits
        canvas.drawText("三、近期就诊记录", 40f, y, sectionPaint)
        y += 18f
        if (visits.isEmpty()) {
          canvas.drawText("暂无就诊记录。", 48f, y, bodyPaint)
          y += 17f
        } else {
          visits.take(6).forEach { visit ->
            if (y > pageHeight - 100f) return@forEach
            canvas.drawText(
              "• [${DateUtils.formatIsoDate(visit.visitTime)}] ${visit.hospital} · ${visit.department}：${visit.diagnosis}",
              48f,
              y,
              bodyPaint,
            )
            y += 16f
            if (visit.doctorAdvice.isNotBlank()) {
              canvas.drawText("   医嘱：${visit.doctorAdvice.take(56)}", 48f, y, mutedPaint)
              y += 16f
            }
          }
        }
        y += 12f

        // Doctor order notes
        if (orders.isNotEmpty() && y < pageHeight - 110f) {
          canvas.drawText("四、医嘱与问诊记录摘录", 40f, y, sectionPaint)
          y += 18f
          orders.take(5).forEach { order ->
            if (y > pageHeight - 70f) return@forEach
            val audioMark = if (order.audioLocalPath != null) " [附录音]" else ""
            canvas.drawText(
              "• [${DateUtils.formatIsoDate(order.recordedAt)}] ${order.title}$audioMark",
              48f,
              y,
              bodyPaint,
            )
            y += 16f
          }
        }

        // Disclaimer footer
        canvas.drawLine(40f, pageHeight - 48f, pageWidth - 40f, pageHeight - 48f, linePaint)
        canvas.drawText(
          "注：本报告由患者本人日常记录自动汇总，供复诊时辅助医生了解病程参考，不替代医疗诊断。",
          40f,
          pageHeight - 30f,
          mutedPaint,
        )

        doc.finishPage(page)
        FileOutputStream(file).use { out -> doc.writeTo(out) }
        doc.close()

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent =
          Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "MedTrace 复诊依从性报告（${summary.rangeLabel}）")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          }
        Intent.createChooser(shareIntent, "导出并分享复诊 PDF")
      }
    }
}

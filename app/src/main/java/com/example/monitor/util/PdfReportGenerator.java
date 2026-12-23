package com.example.monitor.util;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.os.Environment;

import com.example.monitor.core.ConfigManager;
import com.example.monitor.core.VitalCalculator;
import com.example.monitor.model.Measurement;
import com.example.monitor.model.Patient;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * 报告生成：把某病人的统计概览与明细排成 A4 PDF。
 *
 * <p>字体用系统默认（支持中文）。后续接打印机只需把文件交给 Android 打印服务。
 */
public class PdfReportGenerator {

    private static final int PAGE_W = 595;   // A4 @72dpi
    private static final int PAGE_H = 842;

    public interface Callback {
        void onSuccess(File file);

        void onFailure(String message);
    }

    public static void generate(Context context, Patient patient, List<Measurement> records, long fromTs,
                                long toTs, Callback callback) {
        ConfigManager cfg = ConfigManager.get(context);
        PdfDocument doc = new PdfDocument();
        PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create();
        PdfDocument.Page page = doc.startPage(info);
        Canvas canvas = page.getCanvas();

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.BLACK);

        int y = 50;
        p.setTextSize(20);
        p.setFakeBoldText(true);
        canvas.drawText("监护数据报告", 40, y, p);

        p.setFakeBoldText(false);
        p.setTextSize(11);
        y += 26;
        canvas.drawText("病人：" + patient.name + "（" + patient.gender + " / " + patient.age + " 岁）   床位："
                + patient.bedNo + "   住院号：" + patient.admissionNo, 40, y, p);

        y += 18;
        String period = "统计区间：" + (fromTs > 0 ? Fmt.full(fromTs) : "不限") + " ~ "
                + (toTs > 0 ? Fmt.full(toTs) : "现在");
        canvas.drawText(period, 40, y, p);

        // ===== 统计概览 =====
        y += 30;
        p.setTextSize(13);
        p.setFakeBoldText(true);
        canvas.drawText("一、统计概览", 40, y, p);
        p.setFakeBoldText(false);
        p.setTextSize(11);

        y += 20;
        canvas.drawText(String.format(Locale.CHINA, "测量次数：%d 次    超阈值次数：%d 次",
                records.size(), VitalCalculator.overThresholdCount(records, cfg)), 40, y, p);

        y += 18;
        canvas.drawText(String.format(Locale.CHINA, "体温：均值 %.1f℃，最高 %.1f℃，最低 %.1f℃",
                VitalCalculator.meanTemperature(records),
                VitalCalculator.maxTemperature(records),
                VitalCalculator.minTemperature(records)), 40, y, p);

        y += 18;
        canvas.drawText(String.format(Locale.CHINA, "收缩压：均值 %d，最高 %d，最低 %d mmHg",
                VitalCalculator.meanSbp(records),
                VitalCalculator.maxSbp(records),
                VitalCalculator.minSbp(records)), 40, y, p);

        y += 18;
        canvas.drawText(String.format(Locale.CHINA, "舒张压：均值 %d mmHg", VitalCalculator.meanDbp(records)), 40, y, p);

        // ===== 明细 =====
        y += 30;
        p.setTextSize(13);
        p.setFakeBoldText(true);
        canvas.drawText("二、测量明细", 40, y, p);
        p.setFakeBoldText(false);
        p.setTextSize(9);

        y += 16;
        canvas.drawText("时间", 40, y, p);
        canvas.drawText("体温", 150, y, p);
        canvas.drawText("血压", 205, y, p);
        canvas.drawText("脉搏", 285, y, p);
        canvas.drawText("判读", 335, y, p);
        canvas.drawLine(40, y + 4, 555, y + 4, p);

        y += 16;
        int count = 0;
        for (Measurement m : records) {
            if (y > PAGE_H - 60 || count >= 30) {
                break;
            }
            canvas.drawText(Fmt.dateTime(m.ts), 40, y, p);
            canvas.drawText(m.hasTemperature() ? String.format(Locale.CHINA, "%.1f", m.temperature) : "-", 150, y, p);
            canvas.drawText(m.hasBloodPressure() ? m.sbp + "/" + m.dbp : "-", 205, y, p);
            canvas.drawText(m.pulse > 0 ? String.valueOf(m.pulse) : "-", 285, y, p);
            canvas.drawText(m.tempLevel + " " + m.bpLevel, 335, y, p);
            y += 15;
            count++;
        }

        p.setTextSize(9);
        canvas.drawText("说明：判读结论基于应用内配置阈值，仅供临床参考。", 40, PAGE_H - 40, p);

        doc.finishPage(page);

        File dir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS);
        if (dir == null) {
            dir = context.getFilesDir();
        }
        File out = new File(dir, "report_" + patient.name + "_" + System.currentTimeMillis() + ".pdf");
        try {
            FileOutputStream fos = new FileOutputStream(out);
            doc.writeTo(fos);
            fos.close();
            callback.onSuccess(out);
        } catch (IOException e) {
            callback.onFailure("写入失败：" + e.getMessage());
        } finally {
            doc.close();
        }
    }
}

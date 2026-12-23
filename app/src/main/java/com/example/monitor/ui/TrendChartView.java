package com.example.monitor.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

import com.example.monitor.model.Measurement;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 趋势曲线：上半区体温，下半区收缩压 / 舒张压。
 *
 * <p>不依赖第三方图表库，直接 Canvas 绘制，保证工程零新增依赖。
 */
public class TrendChartView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Measurement> data = new ArrayList<>();

    private int tempHighColor = Color.parseColor("#E53935");
    private int sbpColor = Color.parseColor("#1E88E5");
    private int dbpColor = Color.parseColor("#43A047");

    public TrendChartView(Context context) {
        super(context);
        init();
    }

    public TrendChartView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        textPaint.setColor(Color.parseColor("#888888"));
        textPaint.setTextSize(22f);
        paint.setStrokeWidth(4f);
        paint.setStyle(Paint.Style.STROKE);
    }

    /** 传入按时间正序的测量列表，自动重绘。 */
    public void setData(List<Measurement> list) {
        data.clear();
        if (list != null) {
            data.addAll(list);
            Collections.reverse(data);   // 仓储按时间倒序返回，这里翻成正序
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        int padLeft = 60;
        int padRight = 20;
        int padTop = 20;
        int padBottom = 30;
        int plotW = w - padLeft - padRight;
        int half = (h - padTop - padBottom) / 2;

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f);
        paint.setColor(Color.parseColor("#E0E0E0"));
        canvas.drawLine(padLeft, padTop, w - padRight, padTop, paint);
        canvas.drawLine(padLeft, padTop + half, w - padRight, padTop + half, paint);
        canvas.drawLine(padLeft, padTop + half * 2, w - padRight, padTop + half * 2, paint);

        textPaint.setTextSize(22f);
        canvas.drawText("体温℃", 6, padTop + half / 2f, textPaint);
        canvas.drawText("血压", 6, padTop + half * 1.5f, textPaint);

        if (data.size() < 2) {
            textPaint.setTextSize(28f);
            canvas.drawText("暂无足够数据绘制趋势", padLeft + 40, padTop + half, textPaint);
            return;
        }

        // ===== 上半区：体温 35~40℃ =====
        Path tempPath = new Path();
        boolean started = false;
        for (int i = 0; i < data.size(); i++) {
            Measurement m = data.get(i);
            if (!m.hasTemperature()) {
                continue;
            }
            float x = padLeft + plotW * i / (float) (data.size() - 1);
            float ratio = (float) ((m.temperature - 35.0) / 5.0);
            ratio = Math.max(0f, Math.min(1f, ratio));
            float y = padTop + half - ratio * half;
            if (!started) {
                tempPath.moveTo(x, y);
                started = true;
            } else {
                tempPath.lineTo(x, y);
            }
        }
        paint.setColor(tempHighColor);
        paint.setStrokeWidth(5f);
        canvas.drawPath(tempPath, paint);

        // ===== 下半区：血压 40~200 mmHg =====
        Path sbpPath = new Path();
        Path dbpPath = new Path();
        boolean s1 = false;
        boolean s2 = false;
        for (int i = 0; i < data.size(); i++) {
            Measurement m = data.get(i);
            if (!m.hasBloodPressure()) {
                continue;
            }
            float x = padLeft + plotW * i / (float) (data.size() - 1);
            float yTop = padTop + half;
            float ySbp = yTop + half - clamp((m.sbp - 40) / 160f) * half;
            float yDbp = yTop + half - clamp((m.dbp - 40) / 160f) * half;
            if (!s1) {
                sbpPath.moveTo(x, ySbp);
                dbpPath.moveTo(x, yDbp);
                s1 = true;
                s2 = true;
            } else {
                sbpPath.lineTo(x, ySbp);
                dbpPath.lineTo(x, yDbp);
            }
        }
        paint.setColor(sbpColor);
        paint.setStrokeWidth(5f);
        canvas.drawPath(sbpPath, paint);
        paint.setColor(dbpColor);
        canvas.drawPath(dbpPath, paint);

        // 横轴首尾时间
        textPaint.setTextSize(20f);
        canvas.drawText(com.example.monitor.util.Fmt.time(data.get(0).ts), padLeft, h - 8, textPaint);
        canvas.drawText(com.example.monitor.util.Fmt.time(data.get(data.size() - 1).ts),
                w - padRight - 110, h - 8, textPaint);
    }

    private static float clamp(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}

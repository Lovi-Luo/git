package com.example.monitor.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * 体温实时波形，外观对齐原厂 NIBPMonitor 的监护仪面板：
 * 纯黑底、白色亮线、左上角小标签、右上角大号数值、左侧标尺短刻度。
 *
 * <p>窗口 2 分钟，右端为「现在」持续左移；每来一帧体温推进一个采样点。
 */
public class TempWaveView extends View {

    private static final long WINDOW_MS = 120_000L;
    private static final long FRAME_MS = 50L;

    private static final int COLOR_BG = 0xFF000000;
    private static final int COLOR_GRID = 0xFF1C2A1C;
    private static final int COLOR_RULER = 0xFF3A5C3A;
    private static final int COLOR_LINE = 0xFFF7F8F8;
    private static final int COLOR_LABEL = 0xFFF7F8F8;
    private static final int COLOR_DIM = 0xFF4A5A4A;

    private static class Sample {
        final long ts;
        final float temp;

        Sample(long ts, float temp) {
            this.ts = ts;
            this.temp = temp;
        }
    }

    private final List<Sample> samples = new ArrayList<>();

    private final Paint bgPaint = new Paint();
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rulerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path linePath = new Path();

    private float tempLow = 36.0f;
    private float tempHigh = 37.3f;
    private float tempCritical = 39.0f;

    private float dp;
    private boolean running;

    public TempWaveView(Context context) {
        this(context, null);
    }

    public TempWaveView(Context context, AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;

        bgPaint.setColor(COLOR_BG);

        gridPaint.setColor(COLOR_GRID);
        gridPaint.setStrokeWidth(dp * 0.8f);

        rulerPaint.setColor(COLOR_RULER);
        rulerPaint.setStrokeWidth(dp);

        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(dp * 1.8f);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        linePaint.setStrokeJoin(Paint.Join.ROUND);
        linePaint.setColor(COLOR_LINE);

        labelPaint.setColor(COLOR_LABEL);
        labelPaint.setTextSize(dp * 12);

        valuePaint.setColor(COLOR_LINE);
        valuePaint.setTextSize(dp * 26);
        valuePaint.setFakeBoldText(true);
        valuePaint.setTextAlign(Paint.Align.RIGHT);

        dimPaint.setColor(COLOR_DIM);
        dimPaint.setTextSize(dp * 9);

        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(COLOR_LINE);
    }

    /** 阈值来自配置中心，仅用于右端当前值的光点配色。 */
    public void setThresholds(float low, float high, float critical) {
        this.tempLow = low;
        this.tempHigh = high;
        this.tempCritical = critical;
        invalidate();
    }

    public void addSample(float temp, long ts) {
        if (temp <= 0) {
            return;
        }
        samples.add(new Sample(ts, temp));
        trim(ts);
        invalidate();
    }

    public void addSample(float temp) {
        addSample(temp, System.currentTimeMillis());
    }

    public void clear() {
        samples.clear();
        invalidate();
    }

    public boolean isEmpty() {
        return samples.isEmpty();
    }

    private void trim(long now) {
        long limit = now - WINDOW_MS - 5_000L;
        while (!samples.isEmpty() && samples.get(0).ts < limit) {
            samples.remove(0);
        }
    }

    // ==================== 帧循环 ====================

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!running) {
                return;
            }
            trim(System.currentTimeMillis());
            invalidate();
            postDelayed(this, FRAME_MS);
        }
    };

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        running = true;
        postDelayed(ticker, FRAME_MS);
    }

    @Override
    protected void onDetachedFromWindow() {
        running = false;
        removeCallbacks(ticker);
        super.onDetachedFromWindow();
    }

    // ==================== 绘制 ====================

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawRect(0, 0, getWidth(), getHeight(), bgPaint);

        long now = System.currentTimeMillis();
        float left = dp * 34;
        float right = getWidth() - dp * 12;
        float top = dp * 40;
        float bottom = getHeight() - dp * 14;
        if (right <= left || bottom <= top) {
            return;
        }

        float yMin = 34f;
        float yMax = 41f;
        for (Sample s : samples) {
            if (s.temp < yMin) {
                yMin = (float) Math.floor(s.temp);
            }
            if (s.temp > yMax) {
                yMax = (float) Math.ceil(s.temp);
            }
        }

        canvas.drawText("TEMP   ℃", dp * 12, dp * 22, labelPaint);
        drawGrid(canvas, left, top, right, bottom, yMin, yMax);
        drawRuler(canvas, left, top, bottom, yMin, yMax);

        if (samples.size() < 2) {
            dimPaint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("等待体温数据…", (left + right) / 2, (top + bottom) / 2 + dp * 4,
                    dimPaint);
            return;
        }

        buildPath(left, right, top, bottom, yMin, yMax, now);
        canvas.drawPath(linePath, linePaint);

        float temp = samples.get(samples.size() - 1).temp;
        canvas.drawText(String.format("%.1f", temp), right, dp * 26, valuePaint);

        float y = yOf(temp, top, bottom, yMin, yMax);
        dotPaint.setColor(levelColor(temp));
        canvas.drawCircle(right, y, dp * 3f, dotPaint);
        dotPaint.setAlpha(70);
        canvas.drawCircle(right, y, dp * 6f, dotPaint);
        dotPaint.setAlpha(255);
    }

    /** 暗色网格 + 左端显示刻度值。 */
    private void drawGrid(Canvas canvas, float left, float top, float right, float bottom,
                          float yMin, float yMax) {
        dimPaint.setTextAlign(Paint.Align.RIGHT);
        for (float t = yMin; t <= yMax + 0.01f; t += 1f) {
            float y = yOf(t, top, bottom, yMin, yMax);
            canvas.drawLine(left, y, right, y, gridPaint);
            canvas.drawText(String.valueOf((int) t), left - dp * 6, y + dp * 3, dimPaint);
        }

        for (int s = 0; s <= WINDOW_MS / 1000; s += 30) {
            float x = right - (float) s / (WINDOW_MS / 1000f) * (right - left);
            canvas.drawLine(x, top, x, bottom, gridPaint);
        }
        dimPaint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText("-2min", left, bottom + dp * 11, dimPaint);
        dimPaint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText("现在", right, bottom + dp * 11, dimPaint);
    }

    /** 左侧标尺：原厂 paintRuler 的 T 形短刻度。 */
    private void drawRuler(Canvas canvas, float left, float top, float bottom,
                           float yMin, float yMax) {
        canvas.drawLine(left, top, left, bottom, rulerPaint);
        for (float t = yMin; t <= yMax + 0.01f; t += 1f) {
            float y = yOf(t, top, bottom, yMin, yMax);
            canvas.drawLine(left - dp * 5, y, left, y, rulerPaint);
        }
    }

    private void buildPath(float left, float right, float top, float bottom,
                           float yMin, float yMax, long now) {
        linePath.reset();
        boolean started = false;
        int size = samples.size();
        for (int i = 0; i < size; i++) {
            Sample s = samples.get(i);
            float x = right - (now - s.ts) / (float) WINDOW_MS * (right - left);
            if (x < left) {
                continue;
            }
            if (x > right) {
                x = right;
            }
            float y = yOf(s.temp, top, bottom, yMin, yMax);

            if (!started) {
                linePath.moveTo(x, y);
                started = true;
            } else if (i < size - 1) {
                Sample next = samples.get(i + 1);
                float nx = right - (now - next.ts) / (float) WINDOW_MS * (right - left);
                float ny = yOf(next.temp, top, bottom, yMin, yMax);
                linePath.quadTo(x, y, (x + nx) / 2f, (y + ny) / 2f);
            } else {
                linePath.lineTo(x, y);
            }
        }
    }

    private float yOf(float temp, float top, float bottom, float yMin, float yMax) {
        float ratio = (yMax - temp) / (yMax - yMin);
        if (ratio < 0) {
            ratio = 0;
        }
        if (ratio > 1) {
            ratio = 1;
        }
        return top + ratio * (bottom - top);
    }

    /** 当前值光点配色：正常白、偏低蓝、偏高黄、危重红（原厂色板）。 */
    private int levelColor(float temp) {
        if (temp < tempLow) {
            return Color.parseColor("#36C7D1");
        }
        if (temp >= tempCritical) {
            return Color.parseColor("#DC143C");
        }
        if (temp > tempHigh) {
            return Color.parseColor("#FFFF00");
        }
        return COLOR_LINE;
    }
}

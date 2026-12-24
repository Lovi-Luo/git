package com.example.monitor.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * 血压模块的实时波形：画袖带压曲线，外观对齐原厂 NIBPMonitor（黑底、紫色荧光）。
 *
 * <p>一次测量 = 一条曲线：点「测血压」后从左往右推进，
 * 充气到峰值再随放气回落；测量结束后用虚线标出收缩压 / 舒张压位置。
 */
public class CuffWaveView extends View {

    /** 一条曲线的时间窗：90 秒足够走完一次充放气 */
    private static final long WINDOW_MS = 90_000L;
    private static final long FRAME_MS = 50L;

    private static final int COLOR_BG = 0xFF000000;
    private static final int COLOR_GRID = 0xFF2A1C2A;
    private static final int COLOR_RULER = 0xFF5C3A5C;
    private static final int COLOR_LINE = 0xFFFF00FF;
    private static final int COLOR_DIM = 0xFF5A4A5A;

    private static class Sample {
        final long ts;
        final int pressure;

        Sample(long ts, int pressure) {
            this.ts = ts;
            this.pressure = pressure;
        }
    }

    private final List<Sample> samples = new ArrayList<>();

    private final Paint bgPaint = new Paint();
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rulerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint markerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path linePath = new Path();

    private long startTs;
    private long lastTs;
    private boolean measuring;
    private boolean done;
    private int lastCuff;
    private int sys;
    private int dia;
    private int map;
    private int pulse;

    private float dp;
    private boolean running;

    public CuffWaveView(Context context) {
        this(context, null);
    }

    public CuffWaveView(Context context, AttributeSet attrs) {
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

        markerPaint.setStyle(Paint.Style.STROKE);
        markerPaint.setStrokeWidth(dp);
        markerPaint.setColor(COLOR_LINE);
        markerPaint.setPathEffect(new DashPathEffect(new float[]{dp * 5, dp * 4}, 0));

        labelPaint.setColor(COLOR_LINE);
        labelPaint.setTextSize(dp * 12);

        valuePaint.setColor(COLOR_LINE);
        valuePaint.setTextSize(dp * 24);
        valuePaint.setFakeBoldText(true);
        valuePaint.setTextAlign(Paint.Align.RIGHT);

        dimPaint.setColor(COLOR_DIM);
        dimPaint.setTextSize(dp * 9);
    }

    /** 开始一次新测量：清空曲线，从当前位置往右画。 */
    public void begin() {
        samples.clear();
        startTs = System.currentTimeMillis();
        lastTs = startTs;
        measuring = true;
        done = false;
        lastCuff = 0;
        sys = 0;
        dia = 0;
        map = 0;
        pulse = 0;
        invalidate();
    }

    /** 收到一帧袖带压。 */
    public void addSample(int pressure) {
        long now = System.currentTimeMillis();
        // 直接在实验箱上按测量键时，也能自动开出一条新曲线；
        // 测量结束后 5 秒内的余压帧不重开，避免把刚画好的曲线冲掉。
        if (!measuring && (samples.isEmpty() || now - lastTs > 5_000L)) {
            samples.clear();
            startTs = now;
            measuring = true;
            done = false;
            sys = 0;
            dia = 0;
            map = 0;
            pulse = 0;
        }
        if (pressure < 0) {
            pressure = 0;
        }
        samples.add(new Sample(now, pressure));
        lastTs = now;
        lastCuff = pressure;
        invalidate();
    }

    /** 测量结束：记下结果并停止推进。 */
    public void finish(int sys, int dia, int map, int pulse) {
        this.sys = sys;
        this.dia = dia;
        this.map = map;
        this.pulse = pulse;
        measuring = false;
        done = true;
        invalidate();
    }

    /** 中途停止测量。 */
    public void stop() {
        measuring = false;
        invalidate();
    }

    public boolean isEmpty() {
        return samples.isEmpty();
    }

    // ==================== 帧循环（时间轴推进） ====================

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!running) {
                return;
            }
            if (measuring) {
                invalidate();
            }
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

        float left = dp * 34;
        float right = getWidth() - dp * 12;
        float top = dp * 40;
        float bottom = getHeight() - dp * 16;
        if (right <= left || bottom <= top) {
            return;
        }

        final float yMax = 300f;

        canvas.drawText("NIBP   mmHg", dp * 12, dp * 22, labelPaint);
        if (lastCuff > 0) {
            canvas.drawText(String.valueOf(lastCuff), right, dp * 26, valuePaint);
        }

        drawGrid(canvas, left, top, right, bottom, yMax);

        if (samples.size() < 2) {
            dimPaint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(measuring ? "正在充气，等待袖带压…" : "待测量（点「测血压」开始）",
                    (left + right) / 2, (top + bottom) / 2 + dp * 4, dimPaint);
            dimPaint.setTextAlign(Paint.Align.LEFT);
            return;
        }

        buildPath(left, right, top, bottom, yMax);
        canvas.drawPath(linePath, linePaint);

        if (done && sys > 0 && dia > 0) {
            drawMarker(canvas, left, right, top, bottom, yMax, sys, "SYS");
            drawMarker(canvas, left, right, top, bottom, yMax, dia, "DIA");

            dimPaint.setColor(COLOR_LINE);
            dimPaint.setTextSize(dp * 11);
            String text = "SYS " + sys + "    DIA " + dia + "    MAP " + map + "    PR " + pulse;
            canvas.drawText(text, left, bottom + dp * 13, dimPaint);
            dimPaint.setColor(COLOR_DIM);
            dimPaint.setTextSize(dp * 9);
        }
    }

    private void drawGrid(Canvas canvas, float left, float top, float right, float bottom,
                          float yMax) {
        dimPaint.setTextAlign(Paint.Align.RIGHT);
        for (float p = 0; p <= yMax + 0.1f; p += 50f) {
            float y = yOf(p, top, bottom, yMax);
            canvas.drawLine(left, y, right, y, gridPaint);
            canvas.drawText(String.valueOf((int) p), left - dp * 6, y + dp * 3, dimPaint);
        }
        for (int s = 0; s <= WINDOW_MS / 1000; s += 15) {
            float x = left + (float) s / (WINDOW_MS / 1000f) * (right - left);
            canvas.drawLine(x, top, x, bottom, gridPaint);
        }
        // 左侧标尺（原厂 paintRuler 的竖线 + 短刻度）
        canvas.drawLine(left, top, left, bottom, rulerPaint);
        for (float p = 0; p <= yMax + 0.1f; p += 50f) {
            float y = yOf(p, top, bottom, yMax);
            canvas.drawLine(left - dp * 5, y, left, y, rulerPaint);
        }
        dimPaint.setTextAlign(Paint.Align.LEFT);
    }

    private void buildPath(float left, float right, float top, float bottom, float yMax) {
        linePath.reset();
        boolean started = false;
        for (Sample s : samples) {
            float x = left + (s.ts - startTs) / (float) WINDOW_MS * (right - left);
            if (x > right) {
                x = right;
            }
            float y = yOf(s.pressure, top, bottom, yMax);
            if (!started) {
                linePath.moveTo(x, y);
                started = true;
            } else {
                linePath.lineTo(x, y);
            }
        }
    }

    private void drawMarker(Canvas canvas, float left, float right, float top, float bottom,
                            float yMax, int pressure, String label) {
        float y = yOf(pressure, top, bottom, yMax);
        canvas.drawLine(left, y, right - dp * 42, y, markerPaint);
        dimPaint.setColor(COLOR_LINE);
        dimPaint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(label, right - dp * 2, y + dp * 3, dimPaint);
        dimPaint.setColor(COLOR_DIM);
        dimPaint.setTextAlign(Paint.Align.LEFT);
    }

    private float yOf(float pressure, float top, float bottom, float yMax) {
        float ratio = 1f - pressure / yMax;
        if (ratio < 0) {
            ratio = 0;
        }
        if (ratio > 1) {
            ratio = 1;
        }
        return top + ratio * (bottom - top);
    }
}

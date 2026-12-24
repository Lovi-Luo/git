package com.example.monitor.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * 体温实时波形：右端为「现在」，向左滚动显示最近 {@link #WINDOW_MS} 的数据。
 *
 * <p>与 {@link TrendChartView} 的区别：那张图一条测量一个点（稀疏、台阶感强）；
 * 这张图吃掉实验箱每一帧体温，连续推进，像监护仪上的波形。
 *
 * <p>配色按配置阈值分段：低于低限蓝、正常绿、偏高橙、危重红。
 */
public class TempWaveView extends View {

    /** 显示窗口：2 分钟 */
    private static final long WINDOW_MS = 120_000L;
    /** 刷新间隔，约 20fps */
    private static final long FRAME_MS = 50L;

    private static class Sample {
        final long ts;
        final float temp;

        Sample(long ts, float temp) {
            this.ts = ts;
            this.temp = temp;
        }
    }

    private final List<Sample> samples = new ArrayList<>();

    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint hintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Path linePath = new Path();
    private final Path fillPath = new Path();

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

        gridPaint.setColor(Color.parseColor("#E6E9EE"));
        gridPaint.setStrokeWidth(dp * 0.7f);

        axisPaint.setColor(Color.parseColor("#8A9099"));
        axisPaint.setTextSize(dp * 9);
        axisPaint.setAntiAlias(true);

        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(dp * 2.2f);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        linePaint.setStrokeJoin(Paint.Join.ROUND);
        linePaint.setColor(Color.parseColor("#2E7D32"));

        fillPaint.setStyle(Paint.Style.FILL);

        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(Color.parseColor("#2E7D32"));

        valuePaint.setTextSize(dp * 18);
        valuePaint.setFakeBoldText(true);
        valuePaint.setColor(Color.parseColor("#2E7D32"));
        valuePaint.setTextAlign(Paint.Align.RIGHT);

        hintPaint.setColor(Color.parseColor("#9AA0A6"));
        hintPaint.setTextSize(dp * 12);
        hintPaint.setTextAlign(Paint.Align.CENTER);
    }

    /** 阈值来自配置中心：低限 / 高限 / 危重线。 */
    public void setThresholds(float low, float high, float critical) {
        this.tempLow = low;
        this.tempHigh = high;
        this.tempCritical = critical;
        invalidate();
    }

    /** 追加一帧体温，同时丢弃窗口外的旧点。 */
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

    /** 换病人 / 重新连接时清空波形。 */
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

    // ==================== 生命周期：只在可见时跑帧循环 ====================

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!running) {
                return;
            }
            long now = System.currentTimeMillis();
            trim(now);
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

        long now = System.currentTimeMillis();
        float left = dp * 34;
        float right = getWidth() - dp * 10;
        float top = dp * 12;
        float bottom = getHeight() - dp * 18;
        if (right <= left || bottom <= top) {
            return;
        }

        // 纵轴范围：默认 34~41，样本越界时自动扩展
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

        drawGrid(canvas, left, top, right, bottom, yMin, yMax);

        if (samples.size() < 2) {
            hintPaint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("等待体温数据…", (left + right) / 2, (top + bottom) / 2, hintPaint);
            return;
        }

        buildPath(left, right, top, bottom, yMin, yMax, now);
        drawCurve(canvas);
        drawLatest(canvas, right, top, bottom, yMin, yMax);
    }

    private void drawGrid(Canvas canvas, float left, float top, float right, float bottom,
                          float yMin, float yMax) {
        // 横向刻度：每 1℃
        for (float t = yMin; t <= yMax + 0.01f; t += 1f) {
            float y = yOf(t, top, bottom, yMin, yMax);
            canvas.drawLine(left, y, right, y, gridPaint);
            axisPaint.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText(String.valueOf((int) t), left - dp * 6, y + dp * 3.5f, axisPaint);
        }
        // 纵向刻度：每 30 秒
        axisPaint.setTextAlign(Paint.Align.CENTER);
        for (int s = 0; s <= WINDOW_MS / 1000; s += 30) {
            float x = right - (float) s / (WINDOW_MS / 1000f) * (right - left);
            canvas.drawLine(x, top, x, bottom, gridPaint);
            String label = s == 0 ? "现在" : "-" + s + "s";
            canvas.drawText(label, x, getHeight() - dp * 5, axisPaint);
        }
    }

    /** 用二次贝塞尔把相邻点平滑连接，避免一格一格的折线感。 */
    private void buildPath(float left, float right, float top, float bottom,
                           float yMin, float yMax, long now) {
        linePath.reset();

        float firstX = left;
        float lastX = left;
        boolean started = false;

        int size = samples.size();
        for (int i = 0; i < size; i++) {
            Sample s = samples.get(i);
            float x = right - (now - s.ts) / (float) WINDOW_MS * (right - left);
            if (x < left - dp) {
                continue;
            }
            if (x > right) {
                x = right;
            }
            float y = yOf(s.temp, top, bottom, yMin, yMax);

            if (!started) {
                linePath.moveTo(x, y);
                firstX = x;
                started = true;
            } else if (i < size - 1) {
                Sample next = samples.get(i + 1);
                float nx = right - (now - next.ts) / (float) WINDOW_MS * (right - left);
                float ny = yOf(next.temp, top, bottom, yMin, yMax);
                linePath.quadTo(x, y, (x + nx) / 2f, (y + ny) / 2f);
            } else {
                linePath.lineTo(x, y);
            }
            lastX = x;
        }

        // 面积填充：沿曲线再回落到基线闭合
        fillPath.reset();
        fillPath.addPath(linePath);
        fillPath.lineTo(lastX, bottom);
        fillPath.lineTo(firstX, bottom);
        fillPath.close();

        int color = colorOf(latestTemp());
        linePaint.setColor(color);
        dotPaint.setColor(color);
        valuePaint.setColor(color);
        fillPaint.setShader(new LinearGradient(0, top, 0, bottom,
                withAlpha(color, 60), withAlpha(color, 0), Shader.TileMode.CLAMP));
    }

    private void drawCurve(Canvas canvas) {
        canvas.drawPath(fillPath, fillPaint);
        canvas.drawPath(linePath, linePaint);
    }

    private void drawLatest(Canvas canvas, float right, float top, float bottom,
                            float yMin, float yMax) {
        float temp = latestTemp();
        if (temp <= 0) {
            return;
        }
        // 数值放右上角，压在网格之上
        canvas.drawText(String.format("%.1f℃", temp), right, top + dp * 4, valuePaint);

        // 右端当前值圆点 + 光晕
        float y = yOf(temp, top, bottom, yMin, yMax);
        canvas.drawCircle(right, y, dp * 3.2f, dotPaint);
        dotPaint.setAlpha(70);
        canvas.drawCircle(right, y, dp * 6.5f, dotPaint);
        dotPaint.setAlpha(255);
    }

    private float latestTemp() {
        int size = samples.size();
        return size == 0 ? 0 : samples.get(size - 1).temp;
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

    private int colorOf(float temp) {
        if (temp <= 0) {
            return Color.parseColor("#2E7D32");
        }
        if (temp < tempLow) {
            return Color.parseColor("#1E88E5");
        }
        if (temp >= tempCritical) {
            return Color.parseColor("#E53935");
        }
        if (temp > tempHigh) {
            return Color.parseColor("#FB8C00");
        }
        return Color.parseColor("#2E7D32");
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }
}

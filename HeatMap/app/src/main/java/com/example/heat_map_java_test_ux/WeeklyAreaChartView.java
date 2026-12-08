package com.example.heat_map_java_test_ux;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class WeeklyAreaChartView extends View {

    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint currentLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint previousLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pointPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pointHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint xLabelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint yLabelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint peakLabelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint peakBackgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint emptyPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final List<Float> currentValues = new ArrayList<>();
    private final List<Float> previousValues = new ArrayList<>();
    private final List<String> labels = new ArrayList<>();

    private int lineColor = Color.parseColor("#FF5A1F");
    private float animationProgress = 1f;

    public WeeklyAreaChartView(Context context) {
        super(context);
        init();
    }

    public WeeklyAreaChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public WeeklyAreaChartView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        gridPaint.setColor(Color.parseColor("#263746"));
        gridPaint.setStrokeWidth(dp(1f));
        gridPaint.setStyle(Paint.Style.STROKE);

        currentLinePaint.setStyle(Paint.Style.STROKE);
        currentLinePaint.setStrokeWidth(dp(3f));
        currentLinePaint.setStrokeCap(Paint.Cap.ROUND);
        currentLinePaint.setStrokeJoin(Paint.Join.ROUND);

        previousLinePaint.setColor(Color.parseColor("#657080"));
        previousLinePaint.setStyle(Paint.Style.STROKE);
        previousLinePaint.setStrokeWidth(dp(1.8f));
        previousLinePaint.setStrokeCap(Paint.Cap.ROUND);
        previousLinePaint.setPathEffect(
                new DashPathEffect(new float[]{dp(5f), dp(5f)}, 0));

        fillPaint.setStyle(Paint.Style.FILL);

        pointPaint.setStyle(Paint.Style.FILL);
        pointHaloPaint.setStyle(Paint.Style.FILL);
        pointHaloPaint.setColor(Color.WHITE);

        xLabelPaint.setColor(Color.parseColor("#A0AAB8"));
        xLabelPaint.setTextSize(sp(10f));
        xLabelPaint.setTextAlign(Paint.Align.CENTER);

        yLabelPaint.setColor(Color.parseColor("#8491A2"));
        yLabelPaint.setTextSize(sp(9f));
        yLabelPaint.setTextAlign(Paint.Align.RIGHT);

        peakLabelPaint.setColor(Color.WHITE);
        peakLabelPaint.setTextSize(sp(10f));
        peakLabelPaint.setTextAlign(Paint.Align.CENTER);
        peakLabelPaint.setFakeBoldText(true);

        peakBackgroundPaint.setColor(Color.parseColor("#263746"));
        peakBackgroundPaint.setStyle(Paint.Style.FILL);

        emptyPaint.setColor(Color.parseColor("#A0AAB8"));
        emptyPaint.setTextSize(sp(13f));
        emptyPaint.setTextAlign(Paint.Align.CENTER);
    }

    // Keep this method signature unchanged so existing Firebase/statistics code still works.
    public void setChartData(List<Float> current, List<Float> previous,
                             List<String> labels, int color) {
        currentValues.clear();
        previousValues.clear();
        this.labels.clear();

        if (current != null) currentValues.addAll(current);
        if (previous != null) previousValues.addAll(previous);
        if (labels != null) this.labels.addAll(labels);

        lineColor = color;
        currentLinePaint.setColor(lineColor);
        pointPaint.setColor(lineColor);
        animationProgress = 0f;

        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(650);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(a -> {
            animationProgress = (float) a.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        if (currentValues.isEmpty()) {
            canvas.drawText(getContext().getString(R.string.mes_stats_no_data),
                    getWidth() / 2f, getHeight() / 2f, emptyPaint);
            return;
        }

        // Reserve space on the left for values and at the bottom for week labels.
        float left = dp(48f);
        float top = dp(22f);
        float right = getWidth() - dp(14f);
        float bottom = getHeight() - dp(30f);

        float chartWidth = Math.max(1f, right - left);
        float chartHeight = Math.max(1f, bottom - top);

        float maxValue = 0f;
        for (Float value : currentValues) {
            if (value != null && Float.isFinite(value)) {
                maxValue = Math.max(maxValue, value);
            }
        }
        for (Float value : previousValues) {
            if (value != null && Float.isFinite(value)) {
                maxValue = Math.max(maxValue, value);
            }
        }

        float axisMax = niceAxisMaximum(Math.max(1f, maxValue));

        // Four evenly spaced horizontal guides make the scale easier to read.
        for (int i = 0; i <= 3; i++) {
            float fraction = i / 3f;
            float y = top + chartHeight * fraction;
            float axisValue = axisMax * (1f - fraction);

            canvas.drawLine(left, y, right, y, gridPaint);
            canvas.drawText(formatAxisValue(axisValue),
                    left - dp(8f), y + dp(3f), yLabelPaint);
        }

        if (previousValues.size() > 1) {
            Path previousPath = buildSmoothPath(previousValues, left, top,
                    chartWidth, chartHeight, axisMax, 1f);
            canvas.drawPath(previousPath, previousLinePaint);
        }

        Path currentPath = buildSmoothPath(currentValues, left, top,
                chartWidth, chartHeight, axisMax, animationProgress);

        // Fill beneath the line with a soft fade instead of a solid block.
        Path fillPath = new Path(currentPath);
        fillPath.lineTo(pointX(currentValues.size() - 1, currentValues.size(), left, chartWidth), bottom);
        fillPath.lineTo(pointX(0, currentValues.size(), left, chartWidth), bottom);
        fillPath.close();

        int fillStart = Color.argb(85, Color.red(lineColor),
                Color.green(lineColor), Color.blue(lineColor));
        int fillEnd = Color.argb(0, Color.red(lineColor),
                Color.green(lineColor), Color.blue(lineColor));

        fillPaint.setShader(new LinearGradient(0, top, 0, bottom,
                fillStart, fillEnd, Shader.TileMode.CLAMP));

        canvas.drawPath(fillPath, fillPaint);
        canvas.drawPath(currentPath, currentLinePaint);

        // Draw small markers for each data point and emphasize the highest week.
        int peakIndex = 0;
        float peakValue = -1f;

        for (int i = 0; i < currentValues.size(); i++) {
            float value = safeValue(currentValues.get(i));
            if (value > peakValue) {
                peakValue = value;
                peakIndex = i;
            }

            float x = pointX(i, currentValues.size(), left, chartWidth);
            float y = pointY(value * animationProgress, top, chartHeight, axisMax);

            canvas.drawCircle(x, y, dp(3.2f), pointHaloPaint);
            canvas.drawCircle(x, y, dp(2f), pointPaint);
        }

        float peakX = pointX(peakIndex, currentValues.size(), left, chartWidth);
        float peakY = pointY(peakValue * animationProgress, top, chartHeight, axisMax);

        canvas.drawCircle(peakX, peakY, dp(5f), pointHaloPaint);
        canvas.drawCircle(peakX, peakY, dp(3f), pointPaint);

        String peakText = formatSurface(peakValue);
        float labelWidth = peakLabelPaint.measureText(peakText) + dp(16f);
        float labelHeight = dp(23f);
        float labelCenterY = peakY < top + dp(34f)
                ? peakY + dp(27f) : peakY - dp(17f);

        float labelLeft = Math.max(left, Math.min(right - labelWidth, peakX - labelWidth / 2f));
        RectF labelRect = new RectF(labelLeft, labelCenterY - labelHeight / 2f,
                labelLeft + labelWidth, labelCenterY + labelHeight / 2f);

        canvas.drawRoundRect(labelRect, dp(8f), dp(8f), peakBackgroundPaint);
        canvas.drawText(peakText, labelRect.centerX(),
                labelRect.centerY() + dp(3.5f), peakLabelPaint);

        drawXLabels(canvas, left, bottom, chartWidth);
    }

    // Use cubic curves between points for a smoother trend line.
    private Path buildSmoothPath(List<Float> values, float left, float top,
                                 float chartWidth, float chartHeight,
                                 float maxValue, float progress) {
        Path path = new Path();
        int count = values.size();
        if (count == 0) return path;

        float firstX = pointX(0, count, left, chartWidth);
        float firstY = pointY(safeValue(values.get(0)) * progress,
                top, chartHeight, maxValue);
        path.moveTo(firstX, firstY);

        for (int i = 1; i < count; i++) {
            float previousX = pointX(i - 1, count, left, chartWidth);
            float previousY = pointY(safeValue(values.get(i - 1)) * progress,
                    top, chartHeight, maxValue);
            float currentX = pointX(i, count, left, chartWidth);
            float currentY = pointY(safeValue(values.get(i)) * progress,
                    top, chartHeight, maxValue);

            float controlX = (previousX + currentX) / 2f;
            path.cubicTo(controlX, previousY, controlX, currentY,
                    currentX, currentY);
        }
        return path;
    }

    private void drawXLabels(Canvas canvas, float left, float bottom, float chartWidth) {
        int count = Math.min(labels.size(), currentValues.size());
        if (count == 0) return;

        // Limit labels on longer periods to prevent text from overlapping.
        int maximumLabels = 6;
        int step = Math.max(1, (int) Math.ceil((double) count / maximumLabels));

        for (int i = 0; i < count; i += step) {
            float x = pointX(i, count, left, chartWidth);
            canvas.drawText(labels.get(i), x, bottom + dp(19f), xLabelPaint);
        }

        if ((count - 1) % step != 0 && count > 1) {
            canvas.drawText(labels.get(count - 1),
                    pointX(count - 1, count, left, chartWidth),
                    bottom + dp(19f), xLabelPaint);
        }
    }

    private float niceAxisMaximum(float value) {
        if (value <= 0f) return 1f;

        double exponent = Math.floor(Math.log10(value));
        float magnitude = (float) Math.pow(10d, exponent);
        float normalized = value / magnitude;

        float nice;
        if (normalized <= 1f) nice = 1f;
        else if (normalized <= 2f) nice = 2f;
        else if (normalized <= 5f) nice = 5f;
        else nice = 10f;

        return nice * magnitude;
    }

    private String formatAxisValue(float value) {
        if (value >= 1_000_000f) {
            return String.format(Locale.US, "%.1f", value / 1_000_000f);
        }
        if (value >= 1_000f) {
            return String.format(Locale.US, "%.0fk", value / 1_000f);
        }
        return String.format(Locale.US, "%.0f", value);
    }

    private String formatSurface(float value) {
        if (value >= 1_000_000f) {
            return String.format(Locale.US, "%.1f km2", value / 1_000_000f);
        }
        return String.format(Locale.US, "%.0f m2", value);
    }

    private float safeValue(Float value) {
        return value == null || !Float.isFinite(value) ? 0f : Math.max(0f, value);
    }

    private float pointX(int index, int count, float left, float chartWidth) {
        if (count <= 1) return left + chartWidth / 2f;
        return left + chartWidth * index / (count - 1f);
    }

    private float pointY(float value, float top, float chartHeight, float maxValue) {
        float ratio = Math.max(0f, Math.min(1f, value / Math.max(1f, maxValue)));
        return top + chartHeight - chartHeight * ratio;
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return value * getResources().getDisplayMetrics().scaledDensity;
    }
}

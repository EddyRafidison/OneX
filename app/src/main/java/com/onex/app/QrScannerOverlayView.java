package com.onex.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

/** Dimmed camera preview with a clear, rounded QR target frame. */
public final class QrScannerOverlayView extends View {
    private final Paint dimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint framePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint cornerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF frame = new RectF();
    private final float density;

    public QrScannerOverlayView(Context context) {
        this(context, null);
    }

    public QrScannerOverlayView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public QrScannerOverlayView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        density = getResources().getDisplayMetrics().density;
        dimPaint.setColor(0x99000000);
        dimPaint.setStyle(Paint.Style.FILL);
        framePaint.setColor(resolvePrimaryColor());
        framePaint.setStyle(Paint.Style.STROKE);
        framePaint.setStrokeWidth(dp(2.2f));
        cornerPaint.setColor(0xFFFFFFFF);
        cornerPaint.setStyle(Paint.Style.STROKE);
        cornerPaint.setStrokeCap(Paint.Cap.ROUND);
        cornerPaint.setStrokeWidth(dp(4f));
        setWillNotDraw(false);
    }

    private int resolvePrimaryColor() {
        // The resource has a values-night counterpart, so this follows the app theme
        // without depending on Material's generated R.attr API.
        return ContextCompat.getColor(getContext(), R.color.onex_primary);
    }

    private float dp(float value) {
        return value * density;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float width = getWidth();
        float height = getHeight();
        float size = Math.min(Math.min(width * 0.78f, dp(292f)), height * 0.48f);
        float centerY = height * 0.46f;
        float left = (width - size) / 2f;
        float top = centerY - size / 2f;
        frame.set(left, top, left + size, top + size);

        canvas.drawRect(0, 0, width, frame.top, dimPaint);
        canvas.drawRect(0, frame.top, frame.left, frame.bottom, dimPaint);
        canvas.drawRect(frame.right, frame.top, width, frame.bottom, dimPaint);
        canvas.drawRect(0, frame.bottom, width, height, dimPaint);
        canvas.drawRoundRect(frame, dp(20f), dp(20f), framePaint);

        float cornerLength = Math.min(dp(32f), size * 0.18f);
        drawCorner(canvas, frame.left, frame.top, cornerLength, 1, 1);
        drawCorner(canvas, frame.right, frame.top, cornerLength, -1, 1);
        drawCorner(canvas, frame.left, frame.bottom, cornerLength, 1, -1);
        drawCorner(canvas, frame.right, frame.bottom, cornerLength, -1, -1);
    }

    private void drawCorner(Canvas canvas, float x, float y, float length, int dx, int dy) {
        canvas.drawLine(x, y, x + dx * length, y, cornerPaint);
        canvas.drawLine(x, y, x, y + dy * length, cornerPaint);
    }
}

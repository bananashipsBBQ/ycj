package com.example.ycj;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PointF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

public class MapView extends View {

    private Bitmap mapBitmap;
    private Paint pathPaint;
    private Paint pointPaint;
    private Paint destinationFillPaint;
    private Paint destinationRingPaint;
    private Paint destinationCenterPaint;
    private List<PointF> currentPath = new ArrayList<>();
    private float userX = -1f; // User X (0.0 - 1.0)
    private float userY = -1f; // User Y (0.0 - 1.0)
    private android.graphics.RectF drawRect = new android.graphics.RectF();
    private OnMapClickListener onMapClickListener;

    public interface OnMapClickListener {
        void onMapClick(float x, float y);
    }

    public void setOnMapClickListener(OnMapClickListener listener) {
        this.onMapClickListener = listener;
    }

    public MapView(Context context) {
        super(context);
        init();
    }

    public MapView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public void setUserLocation(float x, float y) {
        this.userX = x;
        this.userY = y;
        invalidate();
    }

    private void init() {
        // 默认加载一层平面图
        mapBitmap = BitmapFactory.decodeResource(getResources(), R.drawable.floor_1);

        pathPaint = new Paint();
        pathPaint.setColor(Color.RED);
        pathPaint.setStrokeWidth(10f);
        pathPaint.setStyle(Paint.Style.STROKE);
        pathPaint.setAntiAlias(true);

        pointPaint = new Paint();
        pointPaint.setColor(Color.BLUE);
        pointPaint.setStrokeWidth(20f);
        pointPaint.setStrokeCap(Paint.Cap.ROUND);

        destinationFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        destinationFillPaint.setColor(Color.rgb(46, 204, 113));
        destinationFillPaint.setStyle(Paint.Style.FILL);

        destinationRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        destinationRingPaint.setColor(Color.WHITE);
        destinationRingPaint.setStyle(Paint.Style.STROKE);
        destinationRingPaint.setStrokeWidth(5f);

        destinationCenterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        destinationCenterPaint.setColor(Color.rgb(22, 160, 133));
        destinationCenterPaint.setStyle(Paint.Style.FILL);
    }

    public void setFloor(int floor) {
        if (floor == 1) {
            mapBitmap = BitmapFactory.decodeResource(getResources(), R.drawable.floor_1);
        } else if (floor == 2) {
            mapBitmap = BitmapFactory.decodeResource(getResources(), R.drawable.floor_2);
        }
        invalidate();
    }

    public void setPath(List<PointF> path) {
        this.currentPath = path;
        invalidate(); // 重绘
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        int w = getWidth();
        int h = getHeight();

        if (mapBitmap != null) {
            // Calculate destination rectangle to fit Center/Inside
            float bitmapRatio = (float) mapBitmap.getWidth() / mapBitmap.getHeight();
            float viewRatio = (float) w / h;

            float drawWidth, drawHeight;
            float offsetX, offsetY;

            if (bitmapRatio > viewRatio) {
                // Fit width
                drawWidth = w;
                drawHeight = w / bitmapRatio;
                offsetX = 0;
                offsetY = (h - drawHeight) / 2f;
            } else {
                // Fit height
                drawHeight = h;
                drawWidth = h * bitmapRatio;
                offsetY = 0;
                offsetX = (w - drawWidth) / 2f;
            }

            drawRect.set(offsetX, offsetY, offsetX + drawWidth, offsetY + drawHeight);
            canvas.drawBitmap(mapBitmap, null, drawRect, null);

            // 绘制路径 (Scale normalized coords to drawRect)
            if (currentPath != null && currentPath.size() > 1) {
                for (int i = 0; i < currentPath.size() - 1; i++) {
                    PointF start = currentPath.get(i);
                    PointF end = currentPath.get(i + 1);
                    float sx = drawRect.left + start.x * drawRect.width();
                    float sy = drawRect.top + start.y * drawRect.height();
                    float ex = drawRect.left + end.x * drawRect.width();
                    float ey = drawRect.top + end.y * drawRect.height();
                    canvas.drawLine(sx, sy, ex, ey, pathPaint);
                }

                PointF destination = currentPath.get(currentPath.size() - 1);
                float dx = drawRect.left + destination.x * drawRect.width();
                float dy = drawRect.top + destination.y * drawRect.height();
                drawDestinationMarker(canvas, dx, dy);
            }

            // 绘制当前位置 (Scale normalized coords to drawRect)
            if (userX >= 0 && userY >= 0) {
                float px = drawRect.left + userX * drawRect.width();
                float py = drawRect.top + userY * drawRect.height();
                canvas.drawPoint(px, py, pointPaint);
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_UP) {
            if (mapBitmap != null && drawRect.width() > 0 && drawRect.height() > 0) {
                float touchX = event.getX();
                float touchY = event.getY();

                // Check if touch is within the map bounds
                if (drawRect.contains(touchX, touchY)) {
                    // Convert to normalized coordinates (0.0 - 1.0)
                    float normalizedX = (touchX - drawRect.left) / drawRect.width();
                    float normalizedY = (touchY - drawRect.top) / drawRect.height();

                    // Update user location visual immediately
                    setUserLocation(normalizedX, normalizedY);

                    // Notify listener
                    if (onMapClickListener != null) {
                        onMapClickListener.onMapClick(normalizedX, normalizedY);
                    }
                    performClick(); // For accessibility
                    return true;
                }
            }
        }
        return true;
    }

    private void drawDestinationMarker(Canvas canvas, float x, float y) {
        float outerRadius = 18f;
        float innerRadius = 7f;
        float pinTopY = y - outerRadius - 22f;
        float pinBottomY = y - outerRadius + 2f;

        canvas.drawCircle(x, y, outerRadius, destinationFillPaint);
        canvas.drawCircle(x, y, outerRadius, destinationRingPaint);
        canvas.drawCircle(x, y, innerRadius, destinationCenterPaint);
        canvas.drawLine(x, pinTopY, x, pinBottomY, destinationRingPaint);
        canvas.drawCircle(x, pinTopY, 5f, destinationFillPaint);
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}

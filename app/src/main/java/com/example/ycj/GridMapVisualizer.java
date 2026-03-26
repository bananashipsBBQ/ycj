package com.example.ycj;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

/**
 * 用于调试的 Grid Map 可视化工具
 * 将网格地图导出为 Bitmap，可用于显示或保存
 */
public class GridMapVisualizer {

    public static Bitmap visualizeGridMap(int[][] gridMap, int cellSize) {
        if (gridMap == null || gridMap.length == 0) {
            return null;
        }

        int rows = gridMap.length;
        int cols = gridMap[0].length;

        int width = cols * cellSize;
        int height = rows * cellSize;

        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint();

        // Draw walkable and blocked cells
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                int value = gridMap[row][col];

                // 0 = walkable (white), 1 = blocked (black)
                if (value == 0) {
                    paint.setColor(Color.WHITE);
                } else {
                    paint.setColor(Color.BLACK);
                }

                int x = col * cellSize;
                int y = row * cellSize;
                canvas.drawRect(x, y, x + cellSize, y + cellSize, paint);
            }
        }

        // Draw grid lines for debugging
        paint.setColor(Color.GRAY);
        paint.setStrokeWidth(0.5f);
        for (int i = 0; i <= cols; i++) {
            canvas.drawLine(i * cellSize, 0, i * cellSize, height, paint);
        }
        for (int i = 0; i <= rows; i++) {
            canvas.drawLine(0, i * cellSize, width, i * cellSize, paint);
        }

        return bitmap;
    }

    /**
     * 将可视化的 Grid Map 保存为图片文件（用于调试）
     * 需要 WRITE_EXTERNAL_STORAGE 权限
     */
    public static boolean saveGridMapVisualization(int[][] gridMap, int cellSize, String filePath) {
        try {
            Bitmap bitmap = visualizeGridMap(gridMap, cellSize);
            if (bitmap != null) {
                java.io.FileOutputStream fos = new java.io.FileOutputStream(filePath);
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos);
                fos.close();
                return true;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return false;
    }
}


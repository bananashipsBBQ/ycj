package com.example.ycj;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.PointF;
import android.util.Log;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Navigation Manager with proper obstacle inflation for realistic human pathfinding.
 *
 * Map: 41100mm x 11950mm
 * Grid: 100mm x 100mm per cell
 * Obstacle Inflation: 3 cells (300mm) radius
 */
public class NavigationManager {
    private static final String TAG = "NavigationManager";
    private static final int NO_DIRECTION = -1;

    private static NavigationManager instance;

    // Map dimensions (mm)
    private static final int MAP_WIDTH_MM = 41100;
    private static final int MAP_HEIGHT_MM = 11950;
    private static final int GRID_CELL_MM = 50;
    private static final int INFLATION_RADIUS = 4;

    // Grid dimensions
    private static final int GRID_WIDTH = MAP_WIDTH_MM / GRID_CELL_MM;
    private static final int GRID_HEIGHT = MAP_HEIGHT_MM / GRID_CELL_MM;

    private static final int WALKABLE = 0;
    private static final int BLOCKED = 1;

    private static final int CARDINAL_COST = 10;
    private static final int DIAGONAL_COST = 14;
    private static final int TURN_PENALTY_STEP = 4;
    private static final int SOFT_CLEARANCE_RADIUS = 6;
    private static final int SOFT_CLEARANCE_STEP = 4;
    private static final int MAX_SMOOTHING_CLEARANCE_COST = 8;

    private static final int[][] SEARCH_DIRECTIONS = {
            {1, 0}, {1, 1}, {0, 1}, {-1, 1},
            {-1, 0}, {-1, -1}, {0, -1}, {1, -1}
    };
    private static final int[][] PATH_DIRECTIONS = {
            {1, 0}, {0, 1}, {-1, 0}, {0, -1}
    };

    private final Context appContext;
    private final int[][] gridMap;
    private final int[][] clearanceCostMap;
    private final Map<String, int[]> shelves = new HashMap<>();
    private final Map<String, List<int[]>> shelfAccessPoints = new HashMap<>();
    private int activeGridFloor = 0;
    private int floor1ImageWidthPx = 1;
    private int floor1ImageHeightPx = 1;
    private int floor1PlanOffsetXPx = 0;
    private int floor1PlanOffsetYPx = 0;
    private int floor1PlanWidthPx = 1;
    private int floor1PlanHeightPx = 1;
    private int floor2ImageWidthPx = 1;
    private int floor2ImageHeightPx = 1;
    private int floor2PlanOffsetXPx = 0;
    private int floor2PlanOffsetYPx = 0;
    private int floor2PlanWidthPx = 1;
    private int floor2PlanHeightPx = 1;

    private NavigationManager(Context context) {
        appContext = context.getApplicationContext();
        gridMap = new int[GRID_HEIGHT][GRID_WIDTH];
        clearanceCostMap = new int[GRID_HEIGHT][GRID_WIDTH];
        initializeGridMap();
    }

    public static synchronized void initialize(Context context) {
        if (instance == null) {
            instance = new NavigationManager(context);
        }
    }

    public static synchronized NavigationManager getInstance() {
        if (instance == null) {
            throw new IllegalStateException("NavigationManager not initialized");
        }
        return instance;
    }

    /**
     * Initialize grid map with proper obstacle inflation (Optimized)
     */
    private void initializeGridMap() {
        for (int y = 0; y < GRID_HEIGHT; y++) {
            Arrays.fill(gridMap[y], WALKABLE);
            Arrays.fill(clearanceCostMap[y], 0);
        }
        shelves.clear();
        shelfAccessPoints.clear();

        if (!loadFloorMetadataFromAssets(1)) {
            initializeFloor1Shelves();
        }
        if (!loadFloorMetadataFromAssets(2)) {
            initializeFloor2ShelvesFallback();
        }

        if (!ensureFloorMapLoaded(2)) {
            Log.w(TAG, "Falling back to hardcoded floor-2 map.");
            initializeGridMapFromHardcodedData();
        }
        Log.d(TAG, "Navigation data initialized.");
    }

    private void initializeGridMapFromHardcodedData() {
        int[][] rawGrid = new int[GRID_HEIGHT][GRID_WIDTH];
        for (int y = 0; y < GRID_HEIGHT; y++) {
            Arrays.fill(rawGrid[y], WALKABLE);
        }

        Map<String, int[]> obstacles = getObstacleData();
        for (int[] bbox : obstacles.values()) {
            int xMin = clampGridX(bbox[0] / GRID_CELL_MM);
            int yMin = clampGridY(bbox[1] / GRID_CELL_MM);
            int xMax = clampGridX((bbox[2] - 1) / GRID_CELL_MM);
            int yMax = clampGridY((bbox[3] - 1) / GRID_CELL_MM);

            for (int y = yMin; y <= yMax; y++) {
                for (int x = xMin; x <= xMax; x++) {
                    rawGrid[y][x] = BLOCKED;
                }
            }
        }

        applyInflationFromRawGrid(rawGrid);
        initializeFloor2ShelvesFallback();
        activeGridFloor = 2;
    }

    private boolean loadFloorMetadataFromAssets(int floor) {
        try {
            JSONObject root = readJsonAsset(floor == 1 ? "floor1_structured_map.json" : "floor2_structured_map.json");
            JSONObject imageSize = root.getJSONObject("image_size");
            int imageWidth = Math.max(1, imageSize.getInt("width"));
            int imageHeight = Math.max(1, imageSize.getInt("height"));

            JSONObject planBox = root.getJSONObject("plan_bbox");
            int planOffsetX = planBox.getInt("x");
            int planOffsetY = planBox.getInt("y");
            int planWidth = Math.max(1, planBox.getInt("width"));
            int planHeight = Math.max(1, planBox.getInt("height"));

            if (floor == 1) {
                floor1ImageWidthPx = imageWidth;
                floor1ImageHeightPx = imageHeight;
                floor1PlanOffsetXPx = planOffsetX;
                floor1PlanOffsetYPx = planOffsetY;
                floor1PlanWidthPx = planWidth;
                floor1PlanHeightPx = planHeight;
            } else {
                floor2ImageWidthPx = imageWidth;
                floor2ImageHeightPx = imageHeight;
                floor2PlanOffsetXPx = planOffsetX;
                floor2PlanOffsetYPx = planOffsetY;
                floor2PlanWidthPx = planWidth;
                floor2PlanHeightPx = planHeight;
            }

            JSONArray shelfArray = root.getJSONArray("shelves");
            for (int i = 0; i < shelfArray.length(); i++) {
                JSONObject shelfObject = shelfArray.getJSONObject(i);
                String shelfId = shelfObject.getString("id");
                JSONObject center = shelfObject.getJSONObject("center_local");
                int[] centerMm = localPixelToMm(center.getInt("x"), center.getInt("y"), floor);

                JSONArray accessArray = shelfObject.getJSONArray("access_points_local");
                int[][] accessPointsMm = new int[accessArray.length()][2];
                for (int j = 0; j < accessArray.length(); j++) {
                    JSONObject accessPoint = accessArray.getJSONObject(j);
                    accessPointsMm[j] = localPixelToMm(accessPoint.getInt("x"), accessPoint.getInt("y"), floor);
                }

                registerShelf(shelfId, centerMm[0], centerMm[1], floor - 1, accessPointsMm);
            }

            Log.d(TAG, "Loaded floor-" + floor + " shelf metadata from assets: " + shelfArray.length() + " shelves.");
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Failed to load floor-" + floor + " metadata assets", e);
            return false;
        }
    }

    private boolean ensureFloorMapLoaded(int floor) {
        if (activeGridFloor == floor) {
            return true;
        }

        try {
            String assetName = floor == 1 ? "floor1_obstacle_mask.png" : "floor2_obstacle_mask.png";
            Bitmap obstacleBitmap;
            try (InputStream obstacleStream = appContext.getAssets().open(assetName)) {
                obstacleBitmap = BitmapFactory.decodeStream(obstacleStream);
            }

            if (obstacleBitmap == null) {
                return false;
            }

            for (int y = 0; y < GRID_HEIGHT; y++) {
                Arrays.fill(gridMap[y], WALKABLE);
                Arrays.fill(clearanceCostMap[y], 0);
            }

            int[][] rawGrid = new int[GRID_HEIGHT][GRID_WIDTH];
            for (int y = 0; y < GRID_HEIGHT; y++) {
                Arrays.fill(rawGrid[y], WALKABLE);
            }
            populateRawGridFromBitmap(obstacleBitmap, rawGrid);
            applyInflationFromRawGrid(rawGrid);
            buildClearanceCostMap();
            activeGridFloor = floor;
            Log.d(TAG, "Loaded floor-" + floor + " obstacle grid from assets.");
            return true;
        } catch (Exception e) {
            Log.e(TAG, "Failed to load floor-" + floor + " obstacle asset", e);
            return false;
        }
    }

    private void populateRawGridFromBitmap(Bitmap obstacleBitmap, int[][] rawGrid) {
        int width = obstacleBitmap.getWidth();
        int height = obstacleBitmap.getHeight();
        int[] pixels = new int[width * height];
        obstacleBitmap.getPixels(pixels, 0, width, 0, 0, width, height);

        for (int gy = 0; gy < GRID_HEIGHT; gy++) {
            int pyStart = height - ((gy + 1) * height / GRID_HEIGHT);
            int pyEnd = height - (gy * height / GRID_HEIGHT);
            pyStart = Math.max(0, Math.min(pyStart, height - 1));
            pyEnd = Math.max(pyStart + 1, Math.min(pyEnd, height));

            for (int gx = 0; gx < GRID_WIDTH; gx++) {
                int pxStart = gx * width / GRID_WIDTH;
                int pxEnd = Math.max(pxStart + 1, (gx + 1) * width / GRID_WIDTH);
                pxEnd = Math.min(pxEnd, width);

                boolean blocked = false;
                for (int py = pyStart; py < pyEnd && !blocked; py++) {
                    int rowOffset = py * width;
                    for (int px = pxStart; px < pxEnd; px++) {
                        if ((pixels[rowOffset + px] & 0x00FFFFFF) != 0) {
                            blocked = true;
                            break;
                        }
                    }
                }

                if (blocked) {
                    rawGrid[gy][gx] = BLOCKED;
                }
            }
        }
    }

    private void applyInflationFromRawGrid(int[][] rawGrid) {
        Log.d(TAG, "Applying inflation radius: " + INFLATION_RADIUS + " cells");
        for (int y = 0; y < GRID_HEIGHT; y++) {
            for (int x = 0; x < GRID_WIDTH; x++) {
                if (rawGrid[y][x] != BLOCKED) {
                    continue;
                }

                for (int dy = -INFLATION_RADIUS; dy <= INFLATION_RADIUS; dy++) {
                    for (int dx = -INFLATION_RADIUS; dx <= INFLATION_RADIUS; dx++) {
                        int nx = x + dx;
                        int ny = y + dy;
                        if (isWithinGrid(nx, ny)) {
                            gridMap[ny][nx] = BLOCKED;
                        }
                    }
                }
            }
        }
    }

    private JSONObject readJsonAsset(String assetName) throws Exception {
        try (InputStream inputStream = appContext.getAssets().open(assetName);
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, read);
            }
            return new JSONObject(outputStream.toString("UTF-8"));
        }
    }

    private int[] localPixelToMm(int localX, int localY, int floor) {
        int planWidthPx = getFloorPlanWidthPx(floor);
        int planHeightPx = getFloorPlanHeightPx(floor);
        int mmX = Math.round(localX * MAP_WIDTH_MM / (float) planWidthPx);
        int mmY = Math.round((planHeightPx - localY) * MAP_HEIGHT_MM / (float) planHeightPx);
        return new int[]{mmX, mmY};
    }

    private float[] imageNormalizedToMm(PointF norm, int floor) {
        float imageX = norm.x * getFloorImageWidthPx(floor);
        float imageY = norm.y * getFloorImageHeightPx(floor);

        float localX = clamp(imageX - getFloorPlanOffsetXPx(floor), 0f, getFloorPlanWidthPx(floor));
        float localY = clamp(imageY - getFloorPlanOffsetYPx(floor), 0f, getFloorPlanHeightPx(floor));

        float mmX = localX * MAP_WIDTH_MM / (float) getFloorPlanWidthPx(floor);
        float mmY = (getFloorPlanHeightPx(floor) - localY) * MAP_HEIGHT_MM / (float) getFloorPlanHeightPx(floor);
        return new float[]{mmX, mmY};
    }

    private PointF mmToImageNormalized(float mmX, float mmY, int floor) {
        float localX = mmX * getFloorPlanWidthPx(floor) / (float) MAP_WIDTH_MM;
        float localY = getFloorPlanHeightPx(floor) - (mmY * getFloorPlanHeightPx(floor) / (float) MAP_HEIGHT_MM);

        float imageX = getFloorPlanOffsetXPx(floor) + localX;
        float imageY = getFloorPlanOffsetYPx(floor) + localY;
        return new PointF(imageX / getFloorImageWidthPx(floor), imageY / getFloorImageHeightPx(floor));
    }

    private float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(value, max));
    }

    private int getFloorImageWidthPx(int floor) {
        return floor == 1 ? floor1ImageWidthPx : floor2ImageWidthPx;
    }

    private int getFloorImageHeightPx(int floor) {
        return floor == 1 ? floor1ImageHeightPx : floor2ImageHeightPx;
    }

    private int getFloorPlanOffsetXPx(int floor) {
        return floor == 1 ? floor1PlanOffsetXPx : floor2PlanOffsetXPx;
    }

    private int getFloorPlanOffsetYPx(int floor) {
        return floor == 1 ? floor1PlanOffsetYPx : floor2PlanOffsetYPx;
    }

    private int getFloorPlanWidthPx(int floor) {
        return floor == 1 ? floor1PlanWidthPx : floor2PlanWidthPx;
    }

    private int getFloorPlanHeightPx(int floor) {
        return floor == 1 ? floor1PlanHeightPx : floor2PlanHeightPx;
    }

    private void buildClearanceCostMap() {
        for (int y = 0; y < GRID_HEIGHT; y++) {
            for (int x = 0; x < GRID_WIDTH; x++) {
                if (gridMap[y][x] != BLOCKED) {
                    continue;
                }

                for (int dy = -SOFT_CLEARANCE_RADIUS; dy <= SOFT_CLEARANCE_RADIUS; dy++) {
                    for (int dx = -SOFT_CLEARANCE_RADIUS; dx <= SOFT_CLEARANCE_RADIUS; dx++) {
                        int nx = x + dx;
                        int ny = y + dy;
                        if (!isWithinGrid(nx, ny) || gridMap[ny][nx] == BLOCKED) {
                            continue;
                        }

                        int distance = Math.max(Math.abs(dx), Math.abs(dy));
                        if (distance == 0 || distance > SOFT_CLEARANCE_RADIUS) {
                            continue;
                        }

                        int penalty = (SOFT_CLEARANCE_RADIUS - distance + 1) * SOFT_CLEARANCE_STEP;
                        clearanceCostMap[ny][nx] = Math.max(clearanceCostMap[ny][nx], penalty);
                    }
                }
            }
        }
    }

    /**
     * Get all obstacles data (Full Element Grid Map)
     */
    private Map<String, int[]> getObstacleData() {
        Map<String, int[]> obstacles = new HashMap<>();

        obstacles.put("wall_left", new int[]{0, 0, 240, 11950});
        obstacles.put("wall_bottom", new int[]{0, 0, 41100, 240});
        obstacles.put("wall_right", new int[]{40860, 0, 41100, 11950});
        obstacles.put("wall_top", new int[]{0, 11710, 41100, 11950});

        obstacles.put("stairs_main_hole", new int[]{240, 240, 9390, 4900}); // Left-bottom main stair void
        obstacles.put("stairs_spiral", new int[]{32500, 4800, 35500, 7800}); // Right spiral stair

        // === Bookshelves ===
        obstacles.put("shelf_entrance_independent", new int[]{9500, 4500, 9800, 7500}); // Independent shelf near entrance
        obstacles.put("shelf_top_long_1", new int[]{10800, 6800, 16800, 7400});
        obstacles.put("shelf_top_long_2", new int[]{18800, 6800, 24800, 7400});
        obstacles.put("shelf_top_long_3", new int[]{26800, 6800, 32800, 7400});

        obstacles.put("dense_shelf_01", new int[]{21000, 500, 21600, 4500});
        obstacles.put("dense_shelf_02", new int[]{22500, 500, 23100, 4500});
        obstacles.put("dense_shelf_03", new int[]{24000, 500, 24600, 4500});
        obstacles.put("dense_shelf_04", new int[]{25500, 500, 26100, 4500});
        obstacles.put("dense_shelf_05", new int[]{27000, 500, 27600, 4500});
        obstacles.put("dense_shelf_06", new int[]{28500, 500, 29100, 4500});
        obstacles.put("dense_shelf_07_short", new int[]{30000, 500, 30600, 2800}); // Short shelf
        obstacles.put("dense_shelf_08", new int[]{31500, 500, 32100, 4500});
        obstacles.put("dense_shelf_09", new int[]{33000, 500, 33600, 4500});
        obstacles.put("dense_shelf_10", new int[]{34500, 500, 35100, 4500});
        obstacles.put("dense_shelf_11", new int[]{36000, 500, 36600, 4500});
        obstacles.put("dense_shelf_12", new int[]{37500, 500, 38100, 4500});

        // === Furniture & Displays ===
        obstacles.put("desks_top_study_row", new int[]{9500, 10500, 40000, 11950}); // Top window study desks
        obstacles.put("sofa_leisure_area", new int[]{10000, 4500, 20000, 5800}); // Middle sofa area
        obstacles.put("rest_area_left_corner", new int[]{240, 6000, 2000, 10000}); // Top-left rest area
        obstacles.put("display_left_stands", new int[]{4000, 5000, 7000, 9500}); // Left display stands
        obstacles.put("display_spiral_left", new int[]{30000, 5000, 31500, 6500}); // Left of spiral display
        obstacles.put("display_spiral_right", new int[]{36500, 5000, 38500, 6500}); // Right of spiral display

        // === Plants & Misc ===
        obstacles.put("plant_entrance_ind", new int[]{9200, 4500, 9400, 4800}); // Plant near entrance
        obstacles.put("plant_top_long_1", new int[]{16800, 6800, 18800, 7200}); // Plant between long shelves 1
        obstacles.put("plant_top_long_2", new int[]{24800, 6800, 26800, 7200}); // Plant between long shelves 2
        obstacles.put("plant_leisure", new int[]{19800, 4300, 20200, 4700}); // Plant near sofa area

        return obstacles;
    }

    /**
     * Initialize shelf locations for book navigation
     */
    private void initializeFloor1Shelves() {
        registerShelf("1_A", 20000, 6000, 0, new int[]{20000, 5200});
        registerShelf("1_B", 30000, 6000, 0, new int[]{30000, 5200});
        registerShelf("1_C", 10000, 3000, 0, new int[]{10000, 3600});
        registerShelf("1_D", 35000, 3000, 0, new int[]{35000, 3600});
    }

    private void initializeFloor2ShelvesFallback() {
        registerShelf("h_shelf_01", 13800, 7000, 1, new int[]{13800, 6200}, new int[]{13800, 8200});
        registerShelf("h_shelf_02", 21800, 7000, 1, new int[]{21800, 6200}, new int[]{21800, 8200});
        registerShelf("h_shelf_03", 29800, 7000, 1, new int[]{29800, 6200}, new int[]{29800, 8200});

        registerShelf("v_shelf_01", 21300, 2500, 1, new int[]{21300, 5000});
        registerShelf("v_shelf_02", 22800, 2500, 1, new int[]{22800, 5000});
        registerShelf("v_shelf_03", 24300, 2500, 1, new int[]{24300, 5000});
        registerShelf("v_shelf_04", 25800, 2500, 1, new int[]{25800, 5000});
        registerShelf("v_shelf_05", 27300, 2500, 1, new int[]{27300, 5000});
        registerShelf("v_shelf_06", 28800, 2500, 1, new int[]{28800, 5000});
        registerShelf("v_shelf_07_short", 30300, 2000, 1, new int[]{30300, 5000});
        registerShelf("v_shelf_08", 31800, 2500, 1, new int[]{31800, 5000});
        registerShelf("v_shelf_09", 33300, 2500, 1, new int[]{33300, 5000});
        registerShelf("v_shelf_10", 34800, 2500, 1, new int[]{34800, 5000});
        registerShelf("v_shelf_11", 36300, 2500, 1, new int[]{36300, 5000});
        registerShelf("v_shelf_12", 37800, 2500, 1, new int[]{37800, 5000});
    }

    private void registerShelf(String shelfCode, int centerX, int centerY, int floorIndex, int[]... accessPoints) {
        shelves.put(shelfCode, new int[]{centerX, centerY, floorIndex});

        List<int[]> points = new ArrayList<>();
        if (accessPoints != null && accessPoints.length > 0) {
            points.addAll(Arrays.asList(accessPoints));
        } else {
            points.add(new int[]{centerX, centerY});
        }
        shelfAccessPoints.put(shelfCode, points);
    }

    private int clampGridX(int x) {
        return Math.max(0, Math.min(x, GRID_WIDTH - 1));
    }

    private int clampGridY(int y) {
        return Math.max(0, Math.min(y, GRID_HEIGHT - 1));
    }

    private boolean isWithinGrid(int x, int y) {
        return x >= 0 && x < GRID_WIDTH && y >= 0 && y < GRID_HEIGHT;
    }

    /**
     * Convert mm coordinates to grid indices (origin: bottom-left)
     * Grid X: 0 to GRID_WIDTH-1 (left to right)
     * Grid Y: 0 to GRID_HEIGHT-1 (bottom to top)
     */
    private int[] mmToGrid(float mmX, float mmY) {
        return new int[]{clampGridX((int) (mmX / GRID_CELL_MM)), clampGridY((int) (mmY / GRID_CELL_MM))};
    }

    /**
     * Convert grid indices to normalized coordinates (Screen Coordinates: 0,0 at Top-Left)
     * Normalized X: 0 (left) to 1 (right)
     * Normalized Y: 0 (top) to 1 (bottom)
     * Note: Grid uses Cartesian (0=Bottom), so we invert Y.
     */
    private PointF gridToNormalized(int gridX, int gridY) {
        float normX = (float) gridX / GRID_WIDTH;
        float normY = 1.0f - ((float) gridY / GRID_HEIGHT); // Invert Y for Screen Coords
        return new PointF(normX, normY);
    }

    /**
     * Convert normalized coordinates (Screen: 0,0 at Top-Left) to mm (Cartesian: 0,0 at Bottom-Left)
     * Normalized (0, 0) = Top-Left -> mm (0, MAP_HEIGHT)
     * Normalized (1, 1) = Bottom-Right -> mm (MAP_WIDTH, 0)
     */
    private float[] normalizedToMm(PointF norm) {
        float mmX = norm.x * MAP_WIDTH_MM;
        float mmY = (1.0f - norm.y) * MAP_HEIGHT_MM; // Invert Y for Cartesian
        return new float[]{mmX, mmY};
    }

    /**
     * Check if a grid cell is walkable
     */
    private boolean isWalkable(int gridX, int gridY) {
        return isWithinGrid(gridX, gridY) && gridMap[gridY][gridX] == WALKABLE;
    }

    /**
     * Get nearest walkable cell (Goal Snapping)
     * Expands search radius layer by layer until a walkable cell is found.
     */
    private int[] getNearestWalkable(int targetX, int targetY) {
        int startX = clampGridX(targetX);
        int startY = clampGridY(targetY);

        if (isWalkable(startX, startY)) {
            return new int[]{startX, startY};
        }

        boolean[][] visited = new boolean[GRID_HEIGHT][GRID_WIDTH];
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[]{startX, startY});
        visited[startY][startX] = true;

        while (!queue.isEmpty()) {
            int[] current = queue.removeFirst();
            int cx = current[0];
            int cy = current[1];

            if (isWalkable(cx, cy)) {
                return current;
            }

            for (int[] dir : SEARCH_DIRECTIONS) {
                int nx = cx + dir[0];
                int ny = cy + dir[1];
                if (!isWithinGrid(nx, ny) || visited[ny][nx]) {
                    continue;
                }
                visited[ny][nx] = true;
                queue.addLast(new int[]{nx, ny});
            }
        }

        return null;
    }

    /**
     * A* Pathfinding on grid
     */
    public List<PointF> findPathOnFloor2(PointF startNorm, PointF endNorm) {
        if (startNorm == null || endNorm == null) {
            return null;
        }

        if (!ensureFloorMapLoaded(2)) {
            initializeGridMapFromHardcodedData();
        }

        float[] startMm = imageNormalizedToMm(startNorm, 2);
        float[] endMm = imageNormalizedToMm(endNorm, 2);
        int[] startGrid = mmToGrid(startMm[0], startMm[1]);
        int[] endGrid = mmToGrid(endMm[0], endMm[1]);

        RouteResult route = findBestRoute(startGrid, Collections.singletonList(endGrid));
        if (route == null) {
            Log.w(TAG, "No path found for direct floor-2 routing.");
            return null;
        }

        List<PointF> normalizedPath = gridPathToImageNormalized(route.gridPath, 2);
        validateAndLogPath(normalizedPath, 2);
        return normalizedPath;
    }

    private RouteResult findBestRoute(int[] requestedStart, List<int[]> requestedTargets) {
        int[] safeStart = getNearestWalkable(requestedStart[0], requestedStart[1]);
        if (safeStart == null) {
            Log.e(TAG, "Could not snap start point to a walkable cell.");
            return null;
        }

        RouteResult bestResult = null;
        int[] bestTarget = null;
        Set<String> triedTargets = new HashSet<>();

        for (int[] requestedTarget : requestedTargets) {
            int[] safeEnd = getNearestWalkable(requestedTarget[0], requestedTarget[1]);
            if (safeEnd == null) {
                continue;
            }

            String snappedKey = key(safeEnd[0], safeEnd[1]);
            if (!triedTargets.add(snappedKey)) {
                continue;
            }

            RouteResult candidate = findRouteBetweenGrids(safeStart, safeEnd);
            if (candidate == null) {
                continue;
            }

            if (bestResult == null || candidate.totalCost < bestResult.totalCost) {
                bestResult = candidate;
                bestTarget = safeEnd;
            }
        }

        if (bestResult != null && bestTarget != null) {
            Log.d(TAG, String.format(Locale.getDefault(),
                    "Selected route: start=(%d,%d) target=(%d,%d) cost=%d points=%d",
                    safeStart[0], safeStart[1], bestTarget[0], bestTarget[1],
                    bestResult.totalCost, bestResult.gridPath.size()));
        }

        return bestResult;
    }

    private RouteResult findRouteBetweenGrids(int[] startGrid, int[] endGrid) {
        PriorityQueue<GridNode> openSet = new PriorityQueue<>();
        Map<String, Integer> bestCost = new HashMap<>();

        GridNode startNode = new GridNode(
                startGrid[0],
                startGrid[1],
                NO_DIRECTION,
                0,
                heuristic(startGrid[0], startGrid[1], endGrid[0], endGrid[1]),
                null
        );
        openSet.add(startNode);
        bestCost.put(stateKey(startNode.x, startNode.y, startNode.direction), 0);

        while (!openSet.isEmpty()) {
            GridNode current = openSet.poll();
            String currentState = stateKey(current.x, current.y, current.direction);
            if (current.g > bestCost.getOrDefault(currentState, Integer.MAX_VALUE)) {
                continue;
            }

            if (current.x == endGrid[0] && current.y == endGrid[1]) {
                List<int[]> rawPath = reconstructGridPath(current);
                List<int[]> simplifiedPath = simplifyGridPath(rawPath);
                return new RouteResult(simplifiedPath, current.g);
            }

            for (int dirIndex = 0; dirIndex < PATH_DIRECTIONS.length; dirIndex++) {
                int dx = PATH_DIRECTIONS[dirIndex][0];
                int dy = PATH_DIRECTIONS[dirIndex][1];
                int nx = current.x + dx;
                int ny = current.y + dy;

                if (!canMove(current.x, current.y, nx, ny)) {
                    continue;
                }

                int stepCost = movementCost(dx, dy)
                        + clearanceCostMap[ny][nx]
                        + turnPenalty(current.direction, dirIndex);
                int tentativeG = current.g + stepCost;
                String nextState = stateKey(nx, ny, dirIndex);

                if (tentativeG >= bestCost.getOrDefault(nextState, Integer.MAX_VALUE)) {
                    continue;
                }

                bestCost.put(nextState, tentativeG);
                int f = tentativeG + heuristic(nx, ny, endGrid[0], endGrid[1]);
                openSet.add(new GridNode(nx, ny, dirIndex, tentativeG, f, current));
            }
        }

        return null;
    }

    private boolean canMove(int fromX, int fromY, int toX, int toY) {
        if (!isWalkable(toX, toY)) {
            return false;
        }
        return true;
    }

    private int movementCost(int dx, int dy) {
        return CARDINAL_COST;
    }

    private int turnPenalty(int previousDirection, int nextDirection) {
        if (previousDirection == NO_DIRECTION || previousDirection == nextDirection) {
            return 0;
        }

        int diff = Math.abs(previousDirection - nextDirection);
        diff = Math.min(diff, PATH_DIRECTIONS.length - diff);
        return diff * TURN_PENALTY_STEP;
    }

    private int heuristic(int x1, int y1, int x2, int y2) {
        return (Math.abs(x1 - x2) + Math.abs(y1 - y2)) * CARDINAL_COST;
    }

    /**
     * Validate that all waypoints in path are in walkable areas
     */
    private void validateAndLogPath(List<PointF> path, int floor) {
        if (path == null || path.isEmpty()) return;

        Log.d("PathValidation", "=== Validating Path ===");
        boolean hasViolation = false;

        for (int i = 0; i < path.size(); i++) {
            PointF waypoint = path.get(i);
            float[] mm = imageNormalizedToMm(waypoint, floor);
            int[] grid = mmToGrid(mm[0], mm[1]);
            boolean walkable = isWalkable(grid[0], grid[1]);

            if (!walkable) {
                Log.e("PathValidation", String.format(
                    "❌ VIOLATION at [%d]: norm(%.3f, %.3f) -> grid(%d, %d) -> BLOCKED!",
                    i, waypoint.x, waypoint.y, grid[0], grid[1]
                ));
                hasViolation = true;
            }
        }

        if (!hasViolation) {
            Log.d("PathValidation", "✅ Path is valid - all waypoints walkable");
        }
    }

    private String key(int x, int y) {
        return x + "," + y;
    }

    private String stateKey(int x, int y, int direction) {
        return x + "," + y + "," + direction;
    }

    private List<int[]> reconstructGridPath(GridNode endNode) {
        List<int[]> path = new ArrayList<>();
        GridNode current = endNode;

        while (current != null) {
            path.add(new int[]{current.x, current.y});
            current = current.parent;
        }

        Collections.reverse(path);
        return path;
    }

    private List<int[]> simplifyGridPath(List<int[]> rawPath) {
        if (rawPath == null || rawPath.size() <= 2) {
            return rawPath;
        }
        return removeCollinearPoints(rawPath);
    }

    private List<int[]> removeCollinearPoints(List<int[]> points) {
        if (points == null || points.size() <= 2) {
            return points;
        }

        List<int[]> compact = new ArrayList<>();
        compact.add(points.get(0));

        for (int i = 1; i < points.size() - 1; i++) {
            int[] prev = points.get(i - 1);
            int[] current = points.get(i);
            int[] next = points.get(i + 1);

            int dx1 = Integer.compare(current[0] - prev[0], 0);
            int dy1 = Integer.compare(current[1] - prev[1], 0);
            int dx2 = Integer.compare(next[0] - current[0], 0);
            int dy2 = Integer.compare(next[1] - current[1], 0);

            if (dx1 != dx2 || dy1 != dy2) {
                compact.add(current);
            }
        }

        compact.add(points.get(points.size() - 1));
        return compact;
    }

    private boolean hasLineOfSight(int[] from, int[] to) {
        int x0 = from[0];
        int y0 = from[1];
        int x1 = to[0];
        int y1 = to[1];

        int dx = Math.abs(x1 - x0);
        int dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;

        int x = x0;
        int y = y0;
        int prevX = x0;
        int prevY = y0;

        while (true) {
            if (!isWalkable(x, y)) {
                return false;
            }

            if (clearanceCostMap[y][x] > MAX_SMOOTHING_CLEARANCE_COST) {
                return false;
            }

            if (x != prevX && y != prevY) {
                if (!isWalkable(prevX, y) || !isWalkable(x, prevY)) {
                    return false;
                }
                if (clearanceCostMap[prevY][x] > MAX_SMOOTHING_CLEARANCE_COST
                        || clearanceCostMap[y][prevX] > MAX_SMOOTHING_CLEARANCE_COST) {
                    return false;
                }
            }

            if (x == x1 && y == y1) {
                return true;
            }

            prevX = x;
            prevY = y;
            int e2 = err * 2;
            if (e2 > -dy) {
                err -= dy;
                x += sx;
            }
            if (e2 < dx) {
                err += dx;
                y += sy;
            }
        }
    }

    private List<PointF> gridPathToNormalized(List<int[]> gridPath) {
        List<PointF> normalizedPath = new ArrayList<>();
        if (gridPath == null) {
            return normalizedPath;
        }

        for (int[] cell : gridPath) {
            float mmX = (cell[0] + 0.5f) * GRID_CELL_MM;
            float mmY = (cell[1] + 0.5f) * GRID_CELL_MM;
            normalizedPath.add(new PointF(mmX / MAP_WIDTH_MM, 1.0f - (mmY / MAP_HEIGHT_MM)));
        }
        return normalizedPath;
    }

    private List<PointF> gridPathToImageNormalized(List<int[]> gridPath, int floor) {
        List<PointF> normalizedPath = new ArrayList<>();
        if (gridPath == null) {
            return normalizedPath;
        }

        for (int[] cell : gridPath) {
            float mmX = (cell[0] + 0.5f) * GRID_CELL_MM;
            float mmY = (cell[1] + 0.5f) * GRID_CELL_MM;
            normalizedPath.add(mmToImageNormalized(mmX, mmY, floor));
        }
        return normalizedPath;
    }

    private List<int[]> getShelfTargetCells(String shelfCode) {
        List<int[]> targetCells = new ArrayList<>();
        List<int[]> accessPoints = shelfAccessPoints.get(shelfCode);

        if (accessPoints != null) {
            for (int[] pointMm : accessPoints) {
                targetCells.add(mmToGrid(pointMm[0], pointMm[1]));
            }
        }

        if (targetCells.isEmpty()) {
            int[] center = shelves.get(shelfCode);
            if (center != null) {
                targetCells.add(mmToGrid(center[0], center[1]));
            }
        }

        return targetCells;
    }

    private List<PointF> reconstructPath(GridNode endNode, int[] start) {
        List<PointF> path = new ArrayList<>();
        GridNode current = endNode;

        while (current != null) {
            path.add(gridToNormalized(current.x, current.y));
            current = current.parent;
        }

        Collections.reverse(path);
        return path;
    }

    /**
     * Get shelf location by code (Returns Screen Coords: 0=Top, 1=Bottom)
     */
    public PointF getShelfLocationByCode(String shelfCode) {
        if (shelfCode == null) return null;

        int[] shelfData = shelves.get(shelfCode);
        if (shelfData == null) return null;

        int floor = getFloorFromShelfCode(shelfCode);
        return mmToImageNormalized(shelfData[0], shelfData[1], floor);
    }

    /**(Existing Code)**/

    /**
     * Debug: Save grid map as an image to local storage
     * Black = Walkable, White = Obstacle (User Request)
     */
    public void saveGridAsImage(android.content.Context context) {
        try {
            int width = GRID_WIDTH;
            int height = GRID_HEIGHT;
            // Create bitmap
            android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888);

            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    // Grid: 0=Walkable, 1=Blocked
                    // Image: Black=Walkable, White=Blocked
                    int color = (gridMap[y][x] == BLOCKED) ? android.graphics.Color.WHITE : android.graphics.Color.BLACK;
                    // Grid Y=0 is Bottom. Bitmap Y=0 is Top.
                    // To show map correctly oriented (Bottom at Bottom), we map Grid Y to (Height - 1 - Y)
                    bitmap.setPixel(x, height - 1 - y, color);
                }
            }

            java.io.File file = new java.io.File(context.getExternalFilesDir(null), "grid_debug.png");
            java.io.FileOutputStream fos = new java.io.FileOutputStream(file);
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, fos);
            fos.close();

            Log.d("NavigationManager", "Debug grid saved to: " + file.getAbsolutePath());
            android.widget.Toast.makeText(context, "Grid Image Saved: " + file.getAbsolutePath(), android.widget.Toast.LENGTH_LONG).show();

        } catch (Exception e) {
            Log.e("NavigationManager", "Failed to save debug grid", e);
        }
    }

    /**
     * Get floor from shelf code
     */
    public int getFloorFromShelfCode(String shelfCode) {
        if (shelfCode == null) return 1;
        if (shelfCode.startsWith("1_")) return 1;
        if (shelfCode.startsWith("v_") || shelfCode.startsWith("h_")) return 2;
        return 1;
    }

    private int extractVerticalShelfIndex(String shelfId) {
        if (shelfId == null || !shelfId.startsWith("v_shelf_")) {
            return -1;
        }

        String suffix = shelfId.substring("v_shelf_".length());
        int underscoreIndex = suffix.indexOf('_');
        if (underscoreIndex >= 0) {
            suffix = suffix.substring(0, underscoreIndex);
        }

        try {
            return Integer.parseInt(suffix);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public String getLocationDescription(String shelfId) {
        if (shelfId == null) {
            return "Unknown shelf";
        }

        int floor = getFloorFromShelfCode(shelfId);
        String description;
        if (shelfId.startsWith("1_")) {
            switch (shelfId) {
                case "1_A":
                    description = "Zone A (Fiction / Classics)";
                    break;
                case "1_B":
                    description = "Zone B (History / Humanities)";
                    break;
                case "1_C":
                    description = "Zone C (Lifestyle / Skills)";
                    break;
                case "1_D":
                    description = "Zone D (Children / Comics)";
                    break;
                default:
                    description = shelfId;
                    break;
            }
        } else if (shelfId.startsWith("h_")) {
            description = "Design & Art area (horizontal shelves)";
        } else if (shelfId.startsWith("v_")) {
            int shelfIndex = extractVerticalShelfIndex(shelfId);
            if (shelfIndex >= 1 && shelfIndex <= 4) {
                description = "Computer Science area";
            } else if (shelfIndex >= 5 && shelfIndex <= 7) {
                description = "General Computing area";
            } else {
                description = "Science / AI area";
            }
        } else {
            description = shelfId;
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Floor ").append(floor).append(" - ").append(description);

        int[] coords = shelves.get(shelfId);
        if (coords != null && coords.length >= 2) {
            float x = coords[0] / 1000f;
            float y = coords[1] / 1000f;
            sb.append(String.format(Locale.getDefault(), " [%.1fm, %.1fm]", x, y));
        }

        return sb.toString();
    }

    /*
     * Legacy description method retained only for reference.
     * It is commented out because old encoded literals are no longer part of the active flow.
     *
    private String getLocationDescriptionLegacy(String shelfId) {
        int floor = getFloorFromShelfCode(shelfId);
        String description;
        if (shelfId.startsWith("1_")) {
             switch (shelfId) {
                 case "1_A": description = "A区 (文学小说/经典)"; break;
                 case "1_B": description = "B区 (历史人文/社科)"; break;
                 case "1_C": description = "C区 (生活百科/技能)"; break;
                 case "1_D": description = "D区 (少儿读物/动漫)"; break;
                 default: description = shelfId; break;
             }
        } else if (shelfId.startsWith("h_")) {
            description = "设计艺术区 (水平书架)";
        } else if (shelfId.startsWith("v_")) {
            if (shelfId.compareTo("v_shelf_04") <= 0) description = "计算机科学区 (垂直书架)";
            else if (shelfId.compareTo("v_shelf_07") <= 0) description = "通用计算机区";
            else description = "科学技术/AI区";
        } else {
            description = shelfId;
        }

        StringBuilder sb = new StringBuilder();
        sb.append(floor).append("楼 ").append(description);

        if (shelves.containsKey(shelfId)) {
            int[] coords = shelves.get(shelfId);
            if (coords != null && coords.length >= 2) {
                float x = coords[0] / 1000f;
                float y = coords[1] / 1000f;
                // Add coordinates for precision
                sb.append(String.format(Locale.getDefault(), " [坐标: %.1fm, %.1fm]", x, y));
            }
        }

        return sb.toString();
    }
    */

    /**
     * Main pathfinding API
     */
    public List<PointF> findPathToShelf(PointF start, String shelfCode) {
        if (start == null || shelfCode == null) {
            return null;
        }

        int floor = getFloorFromShelfCode(shelfCode);
        if (!ensureFloorMapLoaded(floor)) {
            if (floor == 2) {
                initializeGridMapFromHardcodedData();
            } else {
                Log.w(TAG, "Floor-" + floor + " obstacle map unavailable.");
                return null;
            }
        }

        float[] startMm = imageNormalizedToMm(start, floor);
        int[] startGrid = mmToGrid(startMm[0], startMm[1]);
        List<int[]> targetCells = getShelfTargetCells(shelfCode);

        if (targetCells.isEmpty()) {
            return null;
        }

        PointF shelfCenter = getShelfLocationByCode(shelfCode);
        if (shelfCenter != null) {
            float[] endMm = imageNormalizedToMm(shelfCenter, floor);
            int[] endGrid = mmToGrid(endMm[0], endMm[1]);
            Log.d(TAG, String.format(Locale.getDefault(),
                    "Path request: shelf=%s startGrid=(%d,%d) shelfCenterGrid=(%d,%d) accessOptions=%d",
                    shelfCode, startGrid[0], startGrid[1], endGrid[0], endGrid[1], targetCells.size()));
        }

        RouteResult route = findBestRoute(startGrid, targetCells);
        if (route == null) {
            Log.w(TAG, "No path found to shelf " + shelfCode);
            return null;
        }

        List<PointF> normalizedPath = gridPathToImageNormalized(route.gridPath, floor);
        validateAndLogPath(normalizedPath, floor);
        return normalizedPath;
    }

    public PointF getImageNormalizedPointForFloorCoords(float mmX, float mmY, int floor) {
        return mmToImageNormalized(mmX, mmY, floor);
    }

    private List<PointF> findPathToShelfLegacy(PointF start, String shelfCode) {
        int floor = getFloorFromShelfCode(shelfCode);

        if (floor == 2) {
            PointF end = getShelfLocationByCode(shelfCode);
            if (end != null) {
                Log.d("PathDebug", "=== Pathfinding Debug ===");
                Log.d("PathDebug", "Start normalized: " + start);
                Log.d("PathDebug", "End normalized: " + end);

                float[] startMm = normalizedToMm(start);
                float[] endMm = normalizedToMm(end);
                Log.d("PathDebug", String.format("Start mm: (%.0f, %.0f)", startMm[0], startMm[1]));
                Log.d("PathDebug", String.format("End mm: (%.0f, %.0f)", endMm[0], endMm[1]));

                int[] startGrid = mmToGrid(startMm[0], startMm[1]);
                int[] endGrid = mmToGrid(endMm[0], endMm[1]);
                Log.d("PathDebug", String.format("Start grid: (%d, %d)", startGrid[0], startGrid[1]));
                Log.d("PathDebug", String.format("End grid: (%d, %d)", endGrid[0], endGrid[1]));

                boolean startWalkable = isWalkable(startGrid[0], startGrid[1]);
                boolean endWalkable = isWalkable(endGrid[0], endGrid[1]);
                Log.d("PathDebug", String.format("Start walkable: %b, End walkable: %b", startWalkable, endWalkable));

                return findPathOnFloor2(start, end);
            }
        }

        return null;
    }

    /**
     * Debug: Print grid statistics
     */
    public void debugPrintGridStats() {
        int blockedCount = 0;
        int walkableCount = 0;

        for (int y = 0; y < GRID_HEIGHT; y++) {
            for (int x = 0; x < GRID_WIDTH; x++) {
                if (gridMap[y][x] == BLOCKED) {
                    blockedCount++;
                } else {
                    walkableCount++;
                }
            }
        }

        int total = GRID_WIDTH * GRID_HEIGHT;
        Log.d("GridStats", String.format(
            "Grid: %d x %d cells (%.1f x %.1f m) | Precision: %dmm | Inflation: %d cells\n" +
            "Blocked: %d (%.1f%%) | Walkable: %d (%.1f%%)",
            GRID_WIDTH, GRID_HEIGHT,
            GRID_WIDTH * GRID_CELL_MM / 1000f,
            GRID_HEIGHT * GRID_CELL_MM / 1000f,
            GRID_CELL_MM,
            INFLATION_RADIUS,
            blockedCount, 100f * blockedCount / total,
            walkableCount, 100f * walkableCount / total
        ));
    }

    /**
     * Debug: Check if a point is in obstacle area
     */
    public void debugCheckPoint(float normX, float normY) {
        float[] mm = normalizedToMm(new PointF(normX, normY));
        int[] grid = mmToGrid(mm[0], mm[1]);
        boolean walkable = isWalkable(grid[0], grid[1]);

        Log.d("PointDebug", String.format(
            "Point norm(%.2f, %.2f) -> mm(%.0f, %.0f) -> grid(%d, %d) -> %s",
            normX, normY, mm[0], mm[1], grid[0], grid[1],
            walkable ? "WALKABLE" : "BLOCKED"
        ));
    }

    /**
     * Debug: Print detailed pathfinding trace
     */
    public void debugPrintPath(List<PointF> path, String shelfCode) {
        if (path == null || path.isEmpty()) {
            Log.d("PathTrace", "No path found for " + shelfCode);
            return;
        }

        int floor = getFloorFromShelfCode(shelfCode);
        Log.d("PathTrace", "=== Path for " + shelfCode + " ===");
        Log.d("PathTrace", "Path length: " + path.size() + " waypoints");

        for (int i = 0; i < path.size(); i++) {
            PointF waypoint = path.get(i);
            float[] mm = imageNormalizedToMm(waypoint, floor);
            int[] grid = mmToGrid(mm[0], mm[1]);

            Log.d("PathTrace", String.format(
                "[%d] norm(%.3f, %.3f) -> mm(%.0f, %.0f) -> grid(%d, %d) -> %s",
                i, waypoint.x, waypoint.y, mm[0], mm[1], grid[0], grid[1],
                isWalkable(grid[0], grid[1]) ? "✓WALK" : "✗BLOCK"
            ));
        }
    }

    /**
     * Check if a straight line between two points crosses any obstacles
     */
    public void debugCheckLineSegment(PointF p1, PointF p2) {
        float[] mm1 = normalizedToMm(p1);
        float[] mm2 = normalizedToMm(p2);
        int[] grid1 = mmToGrid(mm1[0], mm1[1]);
        int[] grid2 = mmToGrid(mm2[0], mm2[1]);

        Log.d("LineDebug", String.format(
            "Checking line from grid(%d,%d) to grid(%d,%d)",
            grid1[0], grid1[1], grid2[0], grid2[1]
        ));

        // Bresenham-like line check
        int dx = Math.abs(grid2[0] - grid1[0]);
        int dy = Math.abs(grid2[1] - grid1[1]);
        int sx = grid1[0] < grid2[0] ? 1 : -1;
        int sy = grid1[1] < grid2[1] ? 1 : -1;
        int err = dx - dy;

        int x = grid1[0];
        int y = grid1[1];
        boolean hasBlocked = false;

        for (int step = 0; step <= Math.max(dx, dy); step++) {
            boolean walkable = isWalkable(x, y);
            if (!walkable && step > 0) {
                Log.e("LineDebug", String.format("  ❌ Step %d: grid(%d,%d) BLOCKED", step, x, y));
                hasBlocked = true;
            } else {
                Log.d("LineDebug", String.format("  ✓ Step %d: grid(%d,%d) walkable", step, x, y));
            }

            int e2 = 2 * err;
            if (e2 > -dy) { err -= dy; x += sx; }
            if (e2 < dx) { err += dx; y += sy; }
        }

        if (!hasBlocked) {
            Log.d("LineDebug", "✅ Line segment is clear");
        }
    }

    private static class RouteResult {
        final List<int[]> gridPath;
        final int totalCost;

        RouteResult(List<int[]> gridPath, int totalCost) {
            this.gridPath = gridPath;
            this.totalCost = totalCost;
        }
    }

    private static class GridNode implements Comparable<GridNode> {
        final int x;
        final int y;
        final int direction;
        final int g;
        final int f;
        final GridNode parent;

        GridNode(int x, int y, int direction, int g, int f, GridNode parent) {
            this.x = x;
            this.y = y;
            this.direction = direction;
            this.g = g;
            this.f = f;
            this.parent = parent;
        }

        @Override
        public int compareTo(GridNode other) {
            return Integer.compare(this.f, other.f);
        }
    }

    /**
     * Debug: Get grid map for visualization
     */
    public int[][] getGridMap() {
        return gridMap;
    }
}

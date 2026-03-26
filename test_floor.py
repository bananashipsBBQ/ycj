import cv2
import numpy as np

img = cv2.imread('app/src/main/res/drawable/floor_1.png', cv2.IMREAD_GRAYSCALE)
if img is not None:
    print(f"Min: {np.min(img)}, Max: {np.max(img)}, Mean: {np.mean(img)}")
    hist = cv2.calcHist([img], [0], None, [256], [0, 256])
    # Peak bin?
    print(f"Peak Bin: {np.argmax(hist)}")

    # 1. Binarize (Assuming White=Free, Black=Obstacle) -> Invert so Obstacle=255
    # Use a threshold. 200 is used in AStarPlanner.
    threshold_value = 200
    _, binary_map = cv2.threshold(img, threshold_value, 255, cv2.THRESH_BINARY_INV)
    cv2.imwrite('debug_floor_binary.png', binary_map)
    print("Saved debug_floor_binary.png")

    # 2. Inflate
    inflation_radius = 5
    kernel_size = inflation_radius * 2 + 1
    kernel = np.ones((kernel_size, kernel_size), np.uint8)
    inflated_map = cv2.dilate(binary_map, kernel, iterations=1)
    cv2.imwrite('debug_floor_inflated.png', inflated_map)
    print("Saved debug_floor_inflated.png")

    # 3. Check Grid Dimensions
    cell_size = 5 # from AStarPlanner
    grid_h = inflated_map.shape[0] // cell_size
    grid_w = inflated_map.shape[1] // cell_size
    print(f"Original Shape: {img.shape}")
    print(f"Grid Size: {grid_w} x {grid_h}")

    # 4. Integrate with AStarPlanner
    try:
        from AStarPlanner import OccupancyGridPlanner
        print("\n--- Running A* Pathfinding ---")

        # Initialize Planner with the same parameters
        # Note: image_path needs to be relative to the script location or absolute
        image_path = 'app/src/main/res/drawable/floor_1.png'
        planner = OccupancyGridPlanner(image_path, threshold=200, inflation_radius=5, cell_size=5)

        # Start and End points (Pixels)
        # Based on check_grid.py logic
        sx, sy = 100, 100   # Start: x=100, y=100
        ex, ey = 1600, 500  # End: x=1600, y=500 (Note: img[500, 1600] in check_grid)

        # Run the planner
        planner.run(sx, sy, ex, ey, output_path='path_result_floor_1.png')

    except ImportError:
        print("AStarPlanner.py not found or failed to import.")
    except Exception as e:
        print(f"Planner Error: {e}")

else:
    print("Failed to load image")

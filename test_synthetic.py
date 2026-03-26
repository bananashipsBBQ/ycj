import cv2
import numpy as np

# Create White Image (Free Space)
img = np.full((1000, 1000, 3), 255, dtype=np.uint8)

# Draw Obstacle (Red Rectangle for testing Red Box detection)
# OpenCV uses BGR
cv2.rectangle(img, (400, 0), (600, 800), (0, 0, 255), 5) # Red outline with thickness 5

cv2.imwrite("synthetic_map.png", img)

try:
    from AStarPlanner import OccupancyGridPlanner
    print("Running A* on synthetic map...")
    planner = OccupancyGridPlanner("synthetic_map.png", threshold=200, inflation_radius=5, cell_size=5)

    # Start: (450, 400) - Inside obstacle (near left edge)
    # End: (550, 400) - Inside obstacle (near right edge)
    # Obstacle is rect from x=400 to x=600.

    planner.run(450, 400, 550, 400, output_path='path_result_synthetic.png')

except Exception as e:
    print(f"Error: {e}")

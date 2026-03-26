import cv2
import sys

img = cv2.imread('debug_inflated.png', cv2.IMREAD_GRAYSCALE)
if img is None:
    print("Cannot find debug_inflated.png")
    sys.exit(1)

print(f"Image Shape: {img.shape}")
print(f"Start (100,100): {img[100,100]}")
# Note: cv2 uses (row, col) = (y, x), here accessing by row/col
# Original coords were (sx=100, sy=100) -> grid[100, 100]
# Original coords were (ex=1600, ey=500) -> grid[500, 1600]
print(f"End (500,1600): {img[500,1600]}", flush=True)

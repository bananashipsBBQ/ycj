import cv2
import numpy as np
import math
import heapq
import sys
import argparse

class OccupancyGridPlanner:
    def __init__(self, image_path, threshold=200, inflation_radius=5, cell_size=5):
        # 1. Image Preprocessing & Binary Obstacle Mask Generation
        self.image_path = image_path
        self.original_image = cv2.imread(image_path)
        if self.original_image is None:
            raise FileNotFoundError(f"Image not found at {image_path}")

        # Create pure black background (0 = Free space initially)
        self.binary_map = np.zeros(self.original_image.shape[:2], dtype=np.uint8)

        # Detect Red Obstacles (Red Bounding Boxes/Frames)
        hsv = cv2.cvtColor(self.original_image, cv2.COLOR_BGR2HSV)

        # Red has two ranges in HSV: approx (0-10) and (170-180)
        lower_red1 = np.array([0, 70, 50])
        upper_red1 = np.array([10, 255, 255])
        lower_red2 = np.array([170, 70, 50])
        upper_red2 = np.array([180, 255, 255])

        mask1 = cv2.inRange(hsv, lower_red1, upper_red1)
        mask2 = cv2.inRange(hsv, lower_red2, upper_red2)
        red_mask = mask1 | mask2

        # Find contours of the red regions
        contours, _ = cv2.findContours(red_mask, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)

        # Traverse identified red obstacle bounding boxes and fill in binary map
        for contour in contours:
            x, y, w, h = cv2.boundingRect(contour)
            # Fill the bounding box with white (255 = Obstacle)
            cv2.rectangle(self.binary_map, (x, y), (x + w, y + h), 255, -1)

        # 2. Obstacle Inflation (Safety Buffer)
        # Apply morphological dilation to simulate robot/human body size
        kernel_size = inflation_radius * 2 + 1
        kernel = cv2.getStructuringElement(cv2.MORPH_RECT, (kernel_size, kernel_size))
        self.inflated_map = cv2.dilate(self.binary_map, kernel, iterations=1)

        # DEBUG: Save intermediate maps
        cv2.imwrite("debug_binary.png", self.binary_map)
        cv2.imwrite("debug_inflated.png", self.inflated_map)

        # 3. Grid Construction - Discretize
        # We downsample the map to a grid where each cell represents `cell_size` pixels.
        self.cell_size = cell_size
        self.grid_h = self.inflated_map.shape[0] // self.cell_size
        self.grid_w = self.inflated_map.shape[1] // self.cell_size

        self.grid = np.zeros((self.grid_h, self.grid_w), dtype=np.int8)

        # Populate the grid
        for y in range(self.grid_h):
            for x in range(self.grid_w):
                # Extract the corresponding chunk from the inflated map
                chunk = self.inflated_map[y*self.cell_size:(y+1)*self.cell_size,
                                          x*self.cell_size:(x+1)*self.cell_size]
                # If any part of the chunk is an obstacle, mark the cell as blocked
                if np.max(chunk) == 255:
                    self.grid[y, x] = 1 # Obstacle
                else:
                    self.grid[y, x] = 0 # Free space

    def world_to_grid(self, x, y):
        """Map pixel coordinates to grid indices."""
        gx = int(x // self.cell_size)
        gy = int(y // self.cell_size)
        return min(max(gx, 0), self.grid_w - 1), min(max(gy, 0), self.grid_h - 1)

    def grid_to_world(self, gx, gy):
        """Map grid indices back to pixel coordinates (center of the cell)."""
        return int(gx * self.cell_size + self.cell_size / 2), int(gy * self.cell_size + self.cell_size / 2)

    def find_nearest_walkable(self, gx, gy):
        """BFS search for the nearest free cell if current is blocked."""
        if self.grid[gy, gx] == 0:
            return gx, gy

        # BFS Queue: (x, y)
        visited = set()
        queue = [(gx, gy)]
        visited.add((gx, gy))

        while queue:
            cx, cy = queue.pop(0)
            if self.grid[cy, cx] == 0:
                return cx, cy

            # Check 8 neighbors
            neighbors = [
                (cx+1, cy), (cx-1, cy), (cx, cy+1), (cx, cy-1),
                (cx+1, cy+1), (cx-1, cy-1), (cx-1, cy+1), (cx+1, cy-1)
            ]

            for nx, ny in neighbors:
                if 0 <= nx < self.grid_w and 0 <= ny < self.grid_h:
                    if (nx, ny) not in visited:
                        visited.add((nx, ny))
                        queue.append((nx, ny))
        return None

    def heuristic(self, a, b):
        # Euclidean distance
        return math.sqrt((a[0] - b[0])**2 + (a[1] - b[1])**2)

    def astar(self, start_grid, end_grid):
        """Standard A* algorithm on the grid with Corner Cutting Prevention."""
        # Open Set Priority Queue: (f_score, (x, y))
        open_set = []
        heapq.heappush(open_set, (0, start_grid))

        came_from = {}

        g_score = {start_grid: 0}
        f_score = {start_grid: self.heuristic(start_grid, end_grid)}

        while open_set:
            _, current = heapq.heappop(open_set)

            if current == end_grid:
                return self.reconstruct_path(came_from, current)

            cx, cy = current

            # 8-direction movement
            neighbors = [
                (0, 1), (0, -1), (1, 0), (-1, 0),
                (1, 1), (1, -1), (-1, 1), (-1, -1)
            ]

            for dx, dy in neighbors:
                nx, ny = cx + dx, cy + dy

                if 0 <= nx < self.grid_w and 0 <= ny < self.grid_h:
                    if self.grid[ny, nx] == 1: # Blocked
                        continue

                    # Corner Cutting Check
                    # If moving diagonally, check if the two adjacent cardinal cells are blocked
                    # This prevents cutting through the "crack" between two diagonal obstacles
                    if abs(dx) == 1 and abs(dy) == 1:
                        # Check horizontal neighbor (nx, cy) and vertical neighbor (cx, ny)
                        if self.grid[cy, nx] == 1 or self.grid[ny, cx] == 1:
                            continue

                    # Movement cost: 1.0 for straight, 1.414 for diagonal
                    move_cost = math.sqrt(dx*dx + dy*dy)
                    tentative_g = g_score[current] + move_cost

                    if (nx, ny) not in g_score or tentative_g < g_score[(nx, ny)]:
                        came_from[(nx, ny)] = current
                        g_score[(nx, ny)] = tentative_g
                        f = tentative_g + self.heuristic((nx, ny), end_grid)
                        f_score[(nx, ny)] = f
                        heapq.heappush(open_set, (f, (nx, ny)))

        print("No path found!")
        return []

    def reconstruct_path(self, came_from, current):
        total_path = [current]
        while current in came_from:
            current = came_from[current]
            total_path.append(current)
        total_path.reverse()
        return total_path

    def smooth_path(self, path, epsilon=1.0):
        """Douglas-Peucker algorithm for path smoothing."""
        if len(path) < 3:
            return path

        dmax = 0
        index = 0
        end = len(path) - 1

        p1 = np.array(path[0])
        p2 = np.array(path[end])

        # NumPy 2.0 workaround for cross product check
        # Convert to float to avoid overflow/type issues
        p1 = p1.astype(float)
        p2 = p2.astype(float)

        for i in range(1, end):
            p = np.array(path[i]).astype(float)

            # Perpendicular distance logic
            # If start and end are same, use Euclidean distance
            if np.array_equal(p1, p2):
                d = np.linalg.norm(p - p1)
            else:
                # 2D cross product is ad - bc.
                # Points are (x, y) but numpy arrays.
                # Cross product of (p2-p1) and (p1-p) in 2D returns a scalar (z-component magnitude)
                cross_prod = np.cross(p2-p1, p1-p)
                # For 2D inputs, np.cross returns a 0-D array or scalar
                d = np.abs(cross_prod) / np.linalg.norm(p2-p1)

            if d > dmax:
                index = i
                dmax = d

        if dmax > epsilon:
            rec_results1 = self.smooth_path(path[:index+1], epsilon)
            rec_results2 = self.smooth_path(path[index:], epsilon)
            return rec_results1[:-1] + rec_results2
        else:
            return [path[0], path[end]]

    def run(self, start_x, start_y, end_x, end_y, output_path="path_result.png"):
        print(f"Loading map from {self.image_path}...")
        print(f"Processing path from ({start_x}, {start_y}) to ({end_x}, {end_y})...")

        # 1. Map Coordinates
        sgx, sgy = self.world_to_grid(start_x, start_y)
        egx, egy = self.world_to_grid(end_x, end_y)

        # 2. Goal Snapping (Safety Adsorption)
        # Instead of erroring out, find the nearest walkable cell (BFS)
        safe_start = self.find_nearest_walkable(sgx, sgy)
        safe_end = self.find_nearest_walkable(egx, egy)

        if not safe_start:
             print("Error: Could not find any walkable start point.")
             return
        if not safe_end:
             print("Error: Could not find any walkable end point.")
             return

        if safe_start != (sgx, sgy):
             print(f"Start point snapped to nearest safe location: {self.grid_to_world(*safe_start)}")
        if safe_end != (egx, egy):
             print(f"End point snapped to nearest safe location: {self.grid_to_world(*safe_end)}")

        # 3. Run A*
        print("Running A* search...")
        grid_path = self.astar(safe_start, safe_end)

        if not grid_path:
            return

        print(f"Found path with {len(grid_path)} steps.")

        # 4. Smooth Path
        print("Smoothing path...")
        # Reduce epsilon for less aggressive smoothing if needed
        smoothed_grid_path = self.smooth_path(grid_path, epsilon=2.0)

        # 5. Visualization
        result_img = self.original_image.copy()

        # Convert path back to pixels
        pixel_path = [self.grid_to_world(gx, gy) for gx, gy in smoothed_grid_path]

        # Draw Path
        if len(pixel_path) > 1:
            # Draw line segments
            for i in range(len(pixel_path) - 1):
                cv2.line(result_img, pixel_path[i], pixel_path[i+1], (0, 0, 255), 2, cv2.LINE_AA)

        # Draw Endpoints
        # Request Start (Blue)
        cv2.circle(result_img, (start_x, start_y), 5, (255, 0, 0), -1)
        # Actual Start (Green)
        cv2.circle(result_img, pixel_path[0], 5, (0, 255, 0), -1)
        # Actual End (Green)
        cv2.circle(result_img, pixel_path[-1], 5, (0, 255, 0), -1)

        cv2.imwrite(output_path, result_img)
        print(f"Pathfinding complete. Result saved to {output_path}")

if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="A* Pathfinding on Image Obstacle Map")
    parser.add_argument("image_path", help="Path to the floor plan image")
    parser.add_argument("sx", type=int, help="Start X coordinate")
    parser.add_argument("sy", type=int, help="Start Y coordinate")
    parser.add_argument("ex", type=int, help="End X coordinate")
    parser.add_argument("ey", type=int, help="End Y coordinate")
    parser.add_argument("--out", default="path_result.png", help="Output image path")
    parser.add_argument("--threshold", type=int, default=200, help="Binarization threshold (0-255)")
    parser.add_argument("--inflation", type=int, default=5, help="Obstacle inflation radius (pixels)")
    parser.add_argument("--cell_size", type=int, default=5, help="Grid cell size (pixels)")

    args = parser.parse_args()

    try:
        planner = OccupancyGridPlanner(args.image_path, threshold=args.threshold, inflation_radius=args.inflation, cell_size=args.cell_size)
        planner.run(args.sx, args.sy, args.ex, args.ey, output_path=args.out)
    except Exception as e:
        print(f"Error: {e}")

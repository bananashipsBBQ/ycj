import argparse
import heapq
import json
import math
from collections import deque
from dataclasses import dataclass
from pathlib import Path

import cv2
import numpy as np


@dataclass
class ShelfFeature:
    shelf_id: str
    zone_id: str
    orientation: str
    bbox_local: tuple[int, int, int, int]
    center_local: tuple[int, int]
    access_points_local: list[tuple[int, int]]


class FloorPlanExtractor:
    def __init__(self, image_path: str):
        self.image_path = Path(image_path)
        self.original = cv2.imread(str(self.image_path))
        if self.original is None:
            raise FileNotFoundError(f"Failed to load image: {self.image_path}")

        self.gray = cv2.cvtColor(self.original, cv2.COLOR_BGR2GRAY)
        self.red_mask = self._detect_red_mask(self.original)
        self.line_mask = self._detect_line_mask(self.gray)
        self.plan_bbox = self._detect_plan_bbox(self.line_mask)
        self.crop_x, self.crop_y, self.crop_w, self.crop_h = self.plan_bbox

        self.image_crop = self.original[self.crop_y:self.crop_y + self.crop_h, self.crop_x:self.crop_x + self.crop_w]
        self.red_crop = self.red_mask[self.crop_y:self.crop_y + self.crop_h, self.crop_x:self.crop_x + self.crop_w]
        self.line_crop = self.line_mask[self.crop_y:self.crop_y + self.crop_h, self.crop_x:self.crop_x + self.crop_w]

    @staticmethod
    def _detect_red_mask(image: np.ndarray) -> np.ndarray:
        hsv = cv2.cvtColor(image, cv2.COLOR_BGR2HSV)
        mask1 = cv2.inRange(hsv, np.array([0, 70, 70]), np.array([12, 255, 255]))
        mask2 = cv2.inRange(hsv, np.array([170, 70, 70]), np.array([180, 255, 255]))
        mask = mask1 | mask2
        kernel = cv2.getStructuringElement(cv2.MORPH_RECT, (3, 3))
        return cv2.morphologyEx(mask, cv2.MORPH_CLOSE, kernel)

    @staticmethod
    def _detect_line_mask(gray: np.ndarray) -> np.ndarray:
        _, mask = cv2.threshold(gray, 180, 255, cv2.THRESH_BINARY_INV)
        return mask

    @staticmethod
    def _detect_plan_bbox(line_mask: np.ndarray) -> tuple[int, int, int, int]:
        num_labels, _, stats, _ = cv2.connectedComponentsWithStats(line_mask, 8)
        if num_labels <= 1:
            raise ValueError("Failed to detect floor plan bounds.")

        components = stats[1:]
        largest = max(components, key=lambda row: row[cv2.CC_STAT_AREA])
        x, y, w, h, _ = largest
        pad = 2
        return max(0, x - pad), max(0, y - pad), w + pad * 2, h + pad * 2

    def build_structured_map(self) -> dict:
        zones = self._extract_zones()
        obstacle_mask = self._build_obstacle_mask()
        shelves = self._extract_shelves(zones)

        return {
            "image_size": {"width": int(self.original.shape[1]), "height": int(self.original.shape[0])},
            "plan_bbox": {"x": int(self.crop_x), "y": int(self.crop_y), "width": int(self.crop_w), "height": int(self.crop_h)},
            "zones": zones,
            "shelves": [self._serialize_shelf(shelf) for shelf in shelves],
            "obstacle_mask": obstacle_mask,
        }

    def _extract_zones(self) -> list[dict]:
        contours, _ = cv2.findContours(self.red_crop, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
        boxes = []
        for contour in contours:
            x, y, w, h = cv2.boundingRect(contour)
            if w * h < 5000:
                continue
            boxes.append((x, y, w, h))

        boxes.sort(key=lambda item: (item[1], item[0]))
        zones = []
        for index, (x, y, w, h) in enumerate(boxes):
            zone_id = "top_zone" if index == 0 else "bottom_zone"
            zones.append({
                "id": zone_id,
                "bbox_local": {"x": int(x), "y": int(y), "width": int(w), "height": int(h)},
                "bbox_image": {"x": int(self.crop_x + x), "y": int(self.crop_y + y), "width": int(w), "height": int(h)},
            })
        return zones

    def _build_obstacle_mask(self) -> np.ndarray:
        red_removed = self.line_crop.copy()
        red_removed[self.red_crop > 0] = 0

        num_labels, labels, stats, _ = cv2.connectedComponentsWithStats(red_removed, 8)
        filtered = np.zeros_like(red_removed)
        for label in range(1, num_labels):
            x, y, w, h, area = stats[label]
            if area >= 80 or w >= 20 or h >= 20:
                filtered[labels == label] = 255

        kernel = cv2.getStructuringElement(cv2.MORPH_RECT, (3, 3))
        filtered = cv2.morphologyEx(filtered, cv2.MORPH_CLOSE, kernel)
        return filtered

    def _extract_shelves(self, zones: list[dict]) -> list[ShelfFeature]:
        shelves: list[ShelfFeature] = []
        for zone in zones:
            bbox = zone["bbox_local"]
            x0, y0, w0, h0 = bbox["x"], bbox["y"], bbox["width"], bbox["height"]
            zone_mask = self.line_crop[y0:y0 + h0, x0:x0 + w0].copy()
            zone_red = self.red_crop[y0:y0 + h0, x0:x0 + w0]
            zone_mask[zone_red > 0] = 0

            num_labels, labels, stats, _ = cv2.connectedComponentsWithStats(zone_mask, 8)
            candidates = []
            for label in range(1, num_labels):
                x, y, w, h, area = stats[label]
                if zone["id"] == "top_zone":
                    if area >= 180 and w >= 120 and h <= 25:
                        candidates.append((x, y, w, h))
                else:
                    if area >= 600 and h >= 100 and w <= 35:
                        candidates.append((x, y, w, h))

            candidates.sort(key=lambda item: item[0])
            for index, (x, y, w, h) in enumerate(candidates, start=1):
                shelf_id = f"h_shelf_{index:02d}" if zone["id"] == "top_zone" else f"v_shelf_{index:02d}"
                orientation = "horizontal" if zone["id"] == "top_zone" else "vertical"
                bbox_local = (x0 + x, y0 + y, w, h)
                center_local = (x0 + x + w // 2, y0 + y + h // 2)
                access_points = self._make_access_points(orientation, bbox_local)
                shelves.append(ShelfFeature(
                    shelf_id=shelf_id,
                    zone_id=zone["id"],
                    orientation=orientation,
                    bbox_local=bbox_local,
                    center_local=center_local,
                    access_points_local=access_points,
                ))

        return shelves

    @staticmethod
    def _make_access_points(orientation: str, bbox: tuple[int, int, int, int]) -> list[tuple[int, int]]:
        x, y, w, h = bbox
        cx = x + w // 2
        cy = y + h // 2
        margin = 16
        if orientation == "horizontal":
            return [(cx, y - margin), (cx, y + h + margin)]
        return [(x - margin, cy), (x + w + margin, cy)]

    def _serialize_shelf(self, shelf: ShelfFeature) -> dict:
        x, y, w, h = shelf.bbox_local
        return {
            "id": shelf.shelf_id,
            "zone_id": shelf.zone_id,
            "orientation": shelf.orientation,
            "bbox_local": {"x": int(x), "y": int(y), "width": int(w), "height": int(h)},
            "bbox_image": {"x": int(self.crop_x + x), "y": int(self.crop_y + y), "width": int(w), "height": int(h)},
            "center_local": {"x": int(shelf.center_local[0]), "y": int(shelf.center_local[1])},
            "center_image": {"x": int(self.crop_x + shelf.center_local[0]), "y": int(self.crop_y + shelf.center_local[1])},
            "access_points_local": [{"x": int(px), "y": int(py)} for px, py in shelf.access_points_local],
            "access_points_image": [{"x": int(self.crop_x + px), "y": int(self.crop_y + py)} for px, py in shelf.access_points_local],
        }

    def render_semantic_preview(self, structured_map: dict) -> np.ndarray:
        obstacle_mask = structured_map["obstacle_mask"]
        canvas = np.full((self.crop_h, self.crop_w, 3), 255, dtype=np.uint8)
        canvas[obstacle_mask > 0] = (40, 40, 40)

        for zone in structured_map["zones"]:
            x = zone["bbox_local"]["x"]
            y = zone["bbox_local"]["y"]
            w = zone["bbox_local"]["width"]
            h = zone["bbox_local"]["height"]
            color = (230, 245, 255) if zone["id"] == "top_zone" else (235, 255, 235)
            overlay = canvas.copy()
            cv2.rectangle(overlay, (x, y), (x + w, y + h), color, -1)
            canvas = cv2.addWeighted(overlay, 0.25, canvas, 0.75, 0)
            cv2.rectangle(canvas, (x, y), (x + w, y + h), (0, 90, 200), 2)

        for shelf in structured_map["shelves"]:
            x = shelf["bbox_local"]["x"]
            y = shelf["bbox_local"]["y"]
            w = shelf["bbox_local"]["width"]
            h = shelf["bbox_local"]["height"]
            cv2.rectangle(canvas, (x, y), (x + w, y + h), (0, 140, 255), 2)
            cv2.putText(canvas, shelf["id"], (x, max(14, y - 4)), cv2.FONT_HERSHEY_SIMPLEX, 0.4, (0, 80, 180), 1, cv2.LINE_AA)
            for point in shelf["access_points_local"]:
                cv2.circle(canvas, (point["x"], point["y"]), 4, (0, 180, 0), -1)

        return canvas


class SemanticRoutePlanner:
    def __init__(self, obstacle_mask: np.ndarray, cell_size: int = 4, inflation_radius: int = 5):
        self.cell_size = cell_size
        self.obstacle_mask = obstacle_mask
        kernel = cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (inflation_radius * 2 + 1, inflation_radius * 2 + 1))
        self.inflated_mask = cv2.dilate(obstacle_mask, kernel, iterations=1)

        self.grid_h = self.inflated_mask.shape[0] // cell_size
        self.grid_w = self.inflated_mask.shape[1] // cell_size
        self.grid = np.zeros((self.grid_h, self.grid_w), dtype=np.uint8)

        free_mask = cv2.bitwise_not(self.inflated_mask)
        distance = cv2.distanceTransform(free_mask, cv2.DIST_L2, 5)
        self.clearance_penalty = np.zeros((self.grid_h, self.grid_w), dtype=np.float32)

        for gy in range(self.grid_h):
            for gx in range(self.grid_w):
                y0 = gy * cell_size
                x0 = gx * cell_size
                tile = self.inflated_mask[y0:y0 + cell_size, x0:x0 + cell_size]
                tile_distance = distance[y0:y0 + cell_size, x0:x0 + cell_size]
                if np.any(tile > 0):
                    self.grid[gy, gx] = 1
                else:
                    clearance = float(np.max(tile_distance))
                    self.clearance_penalty[gy, gx] = max(0.0, 12.0 - clearance) * 2.0

        self.directions = [
            (1, 0), (1, 1), (0, 1), (-1, 1),
            (-1, 0), (-1, -1), (0, -1), (1, -1),
        ]

    def world_to_grid(self, x: int, y: int) -> tuple[int, int]:
        return min(max(x // self.cell_size, 0), self.grid_w - 1), min(max(y // self.cell_size, 0), self.grid_h - 1)

    def grid_to_world(self, gx: int, gy: int) -> tuple[int, int]:
        return gx * self.cell_size + self.cell_size // 2, gy * self.cell_size + self.cell_size // 2

    def is_walkable(self, gx: int, gy: int) -> bool:
        return 0 <= gx < self.grid_w and 0 <= gy < self.grid_h and self.grid[gy, gx] == 0

    def find_nearest_walkable(self, gx: int, gy: int) -> tuple[int, int] | None:
        if self.is_walkable(gx, gy):
            return gx, gy

        queue = deque([(gx, gy)])
        visited = {(gx, gy)}
        while queue:
            cx, cy = queue.popleft()
            if self.is_walkable(cx, cy):
                return cx, cy
            for dx, dy in self.directions:
                nx, ny = cx + dx, cy + dy
                if 0 <= nx < self.grid_w and 0 <= ny < self.grid_h and (nx, ny) not in visited:
                    visited.add((nx, ny))
                    queue.append((nx, ny))
        return None

    def plan(self, start_xy: tuple[int, int], end_candidates_xy: list[tuple[int, int]]) -> list[tuple[int, int]]:
        start_grid = self.find_nearest_walkable(*self.world_to_grid(*start_xy))
        if start_grid is None:
            return []

        best_path: list[tuple[int, int]] = []
        best_cost = float("inf")
        for end_xy in end_candidates_xy:
            end_grid = self.find_nearest_walkable(*self.world_to_grid(*end_xy))
            if end_grid is None:
                continue
            path, cost = self._astar(start_grid, end_grid)
            if path and cost < best_cost:
                best_path = path
                best_cost = cost

        if not best_path:
            return []
        return [self.grid_to_world(gx, gy) for gx, gy in self._simplify_path(best_path)]

    def _astar(self, start: tuple[int, int], goal: tuple[int, int]) -> tuple[list[tuple[int, int]], float]:
        open_set = [(0.0, start, -1)]
        came_from = {}
        g_score = {(start, -1): 0.0}
        best_seen = {(start[0], start[1], -1): 0.0}

        while open_set:
            _, current, direction = heapq.heappop(open_set)
            state = (current[0], current[1], direction)
            current_cost = best_seen.get(state, float("inf"))
            if current == goal:
                return self._reconstruct_path(came_from, state), current_cost

            for next_dir, (dx, dy) in enumerate(self.directions):
                nx, ny = current[0] + dx, current[1] + dy
                if not self.is_walkable(nx, ny):
                    continue
                if dx != 0 and dy != 0 and (not self.is_walkable(current[0] + dx, current[1]) or not self.is_walkable(current[0], current[1] + dy)):
                    continue

                move_cost = math.sqrt(2.0) if dx != 0 and dy != 0 else 1.0
                turn_penalty = 0.0 if direction in (-1, next_dir) else min(abs(direction - next_dir), 8 - abs(direction - next_dir)) * 0.25
                penalty = self.clearance_penalty[ny, nx] * 0.08
                tentative = current_cost + move_cost + turn_penalty + penalty
                next_state = (nx, ny, next_dir)

                if tentative >= best_seen.get(next_state, float("inf")):
                    continue

                best_seen[next_state] = tentative
                g_score[(nx, ny), next_dir] = tentative
                came_from[next_state] = state
                heuristic = math.hypot(goal[0] - nx, goal[1] - ny)
                heapq.heappush(open_set, (tentative + heuristic, (nx, ny), next_dir))

        return [], float("inf")

    def _reconstruct_path(self, came_from: dict, end_state: tuple[int, int, int]) -> list[tuple[int, int]]:
        path = [(end_state[0], end_state[1])]
        current = end_state
        while current in came_from:
            current = came_from[current]
            path.append((current[0], current[1]))
        path.reverse()
        return path

    def _has_line_of_sight(self, a: tuple[int, int], b: tuple[int, int]) -> bool:
        x0, y0 = a
        x1, y1 = b
        dx = abs(x1 - x0)
        dy = abs(y1 - y0)
        sx = 1 if x0 < x1 else -1
        sy = 1 if y0 < y1 else -1
        err = dx - dy
        x, y = x0, y0
        prev_x, prev_y = x0, y0

        while True:
            if not self.is_walkable(x, y):
                return False
            if x != prev_x and y != prev_y:
                if not self.is_walkable(prev_x, y) or not self.is_walkable(x, prev_y):
                    return False
            if x == x1 and y == y1:
                return True
            prev_x, prev_y = x, y
            e2 = err * 2
            if e2 > -dy:
                err -= dy
                x += sx
            if e2 < dx:
                err += dx
                y += sy

    def _simplify_path(self, path: list[tuple[int, int]]) -> list[tuple[int, int]]:
        if len(path) <= 2:
            return path
        simplified = [path[0]]
        anchor = 0
        while anchor < len(path) - 1:
            next_index = anchor + 1
            for probe in range(len(path) - 1, anchor + 1, -1):
                if self._has_line_of_sight(path[anchor], path[probe]):
                    next_index = probe
                    break
            simplified.append(path[next_index])
            anchor = next_index
        return simplified


def render_route_preview(image_crop: np.ndarray, shelves: list[dict], route_local: list[tuple[int, int]], start_local: tuple[int, int]) -> np.ndarray:
    canvas = image_crop.copy()
    if route_local:
        for index in range(len(route_local) - 1):
            cv2.line(canvas, route_local[index], route_local[index + 1], (0, 0, 255), 3, cv2.LINE_AA)
        cv2.circle(canvas, route_local[-1], 6, (0, 180, 0), -1)
    cv2.circle(canvas, start_local, 6, (255, 0, 0), -1)

    for shelf in shelves:
        x = shelf["bbox_local"]["x"]
        y = shelf["bbox_local"]["y"]
        w = shelf["bbox_local"]["width"]
        h = shelf["bbox_local"]["height"]
        cv2.rectangle(canvas, (x, y), (x + w, y + h), (0, 180, 255), 2)
    return canvas


def main():
    parser = argparse.ArgumentParser(description="Build a semantic navigation map from floor_2.png.")
    parser.add_argument("--image", default="app/src/main/res/drawable/floor_2.png")
    parser.add_argument("--output-dir", default="generated_navigation")
    parser.add_argument("--start", nargs=2, type=int, metavar=("X", "Y"))
    parser.add_argument("--shelf-id", help="Plan a sample route to one extracted shelf id.")
    args = parser.parse_args()

    extractor = FloorPlanExtractor(args.image)
    structured_map = extractor.build_structured_map()

    output_dir = Path(args.output_dir)
    output_dir.mkdir(parents=True, exist_ok=True)

    obstacle_mask = structured_map["obstacle_mask"]
    semantic_preview = extractor.render_semantic_preview(structured_map)

    cv2.imwrite(str(output_dir / "floor2_obstacle_mask.png"), obstacle_mask)
    cv2.imwrite(str(output_dir / "floor2_semantic_map.png"), semantic_preview)

    route_points = []
    if args.start and args.shelf_id:
        shelf_lookup = {shelf["id"]: shelf for shelf in structured_map["shelves"]}
        shelf = shelf_lookup.get(args.shelf_id)
        if shelf is None:
            raise ValueError(f"Unknown shelf id: {args.shelf_id}")

        start_local = (args.start[0] - extractor.crop_x, args.start[1] - extractor.crop_y)
        access_points = [(point["x"], point["y"]) for point in shelf["access_points_local"]]
        planner = SemanticRoutePlanner(obstacle_mask)
        route_points = planner.plan(start_local, access_points)

        route_preview = render_route_preview(extractor.image_crop, structured_map["shelves"], route_points, start_local)
        cv2.imwrite(str(output_dir / f"route_{args.shelf_id}.png"), route_preview)

        structured_map["sample_route"] = {
            "start_image": {"x": int(args.start[0]), "y": int(args.start[1])},
            "shelf_id": args.shelf_id,
            "route_local": [{"x": int(x), "y": int(y)} for x, y in route_points],
            "route_image": [{"x": int(extractor.crop_x + x), "y": int(extractor.crop_y + y)} for x, y in route_points],
        }

    with open(output_dir / "floor2_structured_map.json", "w", encoding="utf-8") as fp:
        serializable_map = dict(structured_map)
        serializable_map.pop("obstacle_mask", None)
        json.dump(serializable_map, fp, ensure_ascii=False, indent=2)

    print(f"Saved semantic map to {output_dir}")
    print(f"Detected {len(structured_map['shelves'])} shelves.")
    if route_points:
        print(f"Planned route with {len(route_points)} key points.")


if __name__ == "__main__":
    main()

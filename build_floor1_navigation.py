import argparse
import json
from pathlib import Path

import cv2
import numpy as np


MAP_WIDTH_MM = 41100
MAP_HEIGHT_MM = 11950


def detect_red_mask(image: np.ndarray) -> np.ndarray:
    hsv = cv2.cvtColor(image, cv2.COLOR_BGR2HSV)
    mask1 = cv2.inRange(hsv, np.array([0, 70, 70]), np.array([12, 255, 255]))
    mask2 = cv2.inRange(hsv, np.array([170, 70, 70]), np.array([180, 255, 255]))
    mask = mask1 | mask2
    kernel = cv2.getStructuringElement(cv2.MORPH_RECT, (3, 3))
    return cv2.morphologyEx(mask, cv2.MORPH_CLOSE, kernel)


def detect_line_mask(gray: np.ndarray) -> np.ndarray:
    _, mask = cv2.threshold(gray, 180, 255, cv2.THRESH_BINARY_INV)
    return mask


def detect_plan_bbox(line_mask: np.ndarray) -> tuple[int, int, int, int]:
    num_labels, _, stats, _ = cv2.connectedComponentsWithStats(line_mask, 8)
    if num_labels <= 1:
        raise ValueError("Failed to detect floor-1 plan bounds.")
    largest = max(stats[1:], key=lambda row: row[cv2.CC_STAT_AREA])
    x, y, w, h, _ = largest
    pad = 2
    return max(0, x - pad), max(0, y - pad), w + pad * 2, h + pad * 2


def build_obstacle_mask(line_crop: np.ndarray, red_crop: np.ndarray) -> np.ndarray:
    filtered = line_crop.copy()
    filtered[red_crop > 0] = 0

    num_labels, labels, stats, _ = cv2.connectedComponentsWithStats(filtered, 8)
    obstacle_mask = np.zeros_like(filtered)
    for label in range(1, num_labels):
        x, y, w, h, area = stats[label]
        if area >= 90 or w >= 25 or h >= 25:
            obstacle_mask[labels == label] = 255

    kernel = cv2.getStructuringElement(cv2.MORPH_RECT, (3, 3))
    obstacle_mask = cv2.morphologyEx(obstacle_mask, cv2.MORPH_CLOSE, kernel)
    return obstacle_mask


def extract_floor1_shelves(image_crop: np.ndarray, zone_bbox: tuple[int, int, int, int], crop_offset: tuple[int, int]) -> list[dict]:
    x0, y0, w0, h0 = zone_bbox
    zone = image_crop[y0:y0 + h0, x0:x0 + w0]
    gray = cv2.cvtColor(zone, cv2.COLOR_BGR2GRAY)
    circles = cv2.HoughCircles(
        gray,
        cv2.HOUGH_GRADIENT,
        dp=1.2,
        minDist=70,
        param1=80,
        param2=20,
        minRadius=15,
        maxRadius=35,
    )
    if circles is None:
        raise ValueError("Failed to detect floor-1 shelf circles.")

    shelf_codes = ["1_A", "1_B", "1_C", "1_D"]
    circles = np.round(circles[0]).astype(int)
    circles = sorted(circles.tolist(), key=lambda item: item[0])

    shelves = []
    for index, (cx, cy, radius) in enumerate(circles[:4]):
        shelf_id = shelf_codes[index]
        local_x = x0 + cx
        local_y = y0 + cy
        access_distance = radius + 24
        access_points = [
            {"x": int(local_x), "y": int(local_y - access_distance)},
            {"x": int(local_x + access_distance), "y": int(local_y)},
            {"x": int(local_x), "y": int(local_y + access_distance)},
            {"x": int(local_x - access_distance), "y": int(local_y)},
        ]
        shelves.append({
            "id": shelf_id,
            "orientation": "island",
            "bbox_local": {
                "x": int(local_x - radius),
                "y": int(local_y - radius),
                "width": int(radius * 2),
                "height": int(radius * 2),
            },
            "bbox_image": {
                "x": int(crop_offset[0] + local_x - radius),
                "y": int(crop_offset[1] + local_y - radius),
                "width": int(radius * 2),
                "height": int(radius * 2),
            },
            "center_local": {"x": int(local_x), "y": int(local_y)},
            "center_image": {"x": int(crop_offset[0] + local_x), "y": int(crop_offset[1] + local_y)},
            "access_points_local": access_points,
            "access_points_image": [
                {"x": int(crop_offset[0] + point["x"]), "y": int(crop_offset[1] + point["y"])}
                for point in access_points
            ],
        })

    return shelves


def render_semantic_map(image_crop: np.ndarray, zone_bbox: tuple[int, int, int, int], shelves: list[dict], obstacle_mask: np.ndarray) -> np.ndarray:
    canvas = np.full((image_crop.shape[0], image_crop.shape[1], 3), 255, dtype=np.uint8)
    canvas[obstacle_mask > 0] = (40, 40, 40)

    x, y, w, h = zone_bbox
    overlay = canvas.copy()
    cv2.rectangle(overlay, (x, y), (x + w, y + h), (240, 250, 255), -1)
    canvas = cv2.addWeighted(overlay, 0.25, canvas, 0.75, 0)
    cv2.rectangle(canvas, (x, y), (x + w, y + h), (0, 90, 200), 2)

    for shelf in shelves:
        center = shelf["center_local"]
        bbox = shelf["bbox_local"]
        radius = max(8, bbox["width"] // 2)
        cv2.circle(canvas, (center["x"], center["y"]), radius, (0, 140, 255), 2)
        cv2.putText(canvas, shelf["id"], (center["x"] - 16, center["y"] - radius - 8),
                    cv2.FONT_HERSHEY_SIMPLEX, 0.42, (0, 80, 180), 1, cv2.LINE_AA)
        for point in shelf["access_points_local"]:
            cv2.circle(canvas, (point["x"], point["y"]), 4, (0, 180, 0), -1)

    return canvas


def main():
    parser = argparse.ArgumentParser(description="Build a semantic navigation map for floor_1.png.")
    parser.add_argument("--image", default="app/src/main/res/drawable/floor_1.png")
    parser.add_argument("--output-dir", default="generated_navigation")
    args = parser.parse_args()

    image_path = Path(args.image)
    image = cv2.imread(str(image_path))
    if image is None:
        raise FileNotFoundError(f"Failed to load image: {image_path}")

    gray = cv2.cvtColor(image, cv2.COLOR_BGR2GRAY)
    line_mask = detect_line_mask(gray)
    red_mask = detect_red_mask(image)

    crop_x, crop_y, crop_w, crop_h = detect_plan_bbox(line_mask)
    image_crop = image[crop_y:crop_y + crop_h, crop_x:crop_x + crop_w]
    line_crop = line_mask[crop_y:crop_y + crop_h, crop_x:crop_x + crop_w]
    red_crop = red_mask[crop_y:crop_y + crop_h, crop_x:crop_x + crop_w]

    contours, _ = cv2.findContours(red_crop, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
    red_boxes = [cv2.boundingRect(contour) for contour in contours if cv2.contourArea(contour) > 5000]
    if not red_boxes:
        raise ValueError("Failed to locate the highlighted floor-1 shelf zone.")
    zone_bbox = max(red_boxes, key=lambda box: box[2] * box[3])

    shelves = extract_floor1_shelves(image_crop, zone_bbox, (crop_x, crop_y))
    obstacle_mask = build_obstacle_mask(line_crop, red_crop)
    semantic_map = render_semantic_map(image_crop, zone_bbox, shelves, obstacle_mask)

    output_dir = Path(args.output_dir)
    output_dir.mkdir(parents=True, exist_ok=True)

    cv2.imwrite(str(output_dir / "floor1_obstacle_mask.png"), obstacle_mask)
    cv2.imwrite(str(output_dir / "floor1_semantic_map.png"), semantic_map)

    structured_map = {
        "image_size": {"width": int(image.shape[1]), "height": int(image.shape[0])},
        "plan_bbox": {"x": int(crop_x), "y": int(crop_y), "width": int(crop_w), "height": int(crop_h)},
        "zone_bbox_local": {"x": int(zone_bbox[0]), "y": int(zone_bbox[1]), "width": int(zone_bbox[2]), "height": int(zone_bbox[3])},
        "zone_bbox_image": {"x": int(crop_x + zone_bbox[0]), "y": int(crop_y + zone_bbox[1]), "width": int(zone_bbox[2]), "height": int(zone_bbox[3])},
        "shelves": shelves,
    }

    with open(output_dir / "floor1_structured_map.json", "w", encoding="utf-8") as fp:
        json.dump(structured_map, fp, ensure_ascii=False, indent=2)

    print(f"Saved floor-1 semantic map to {output_dir}")
    print(f"Detected {len(shelves)} shelves.")


if __name__ == "__main__":
    main()

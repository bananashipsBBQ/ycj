from build_floor2_navigation import FloorPlanExtractor, SemanticRoutePlanner


def main():
    extractor = FloorPlanExtractor("app/src/main/res/drawable/floor_2.png")
    structured_map = extractor.build_structured_map()

    shelves = structured_map["shelves"]
    assert len(shelves) == 15, f"Expected 15 shelves, got {len(shelves)}"

    horizontal = [shelf for shelf in shelves if shelf["orientation"] == "horizontal"]
    vertical = [shelf for shelf in shelves if shelf["orientation"] == "vertical"]
    assert len(horizontal) == 3, f"Expected 3 horizontal shelves, got {len(horizontal)}"
    assert len(vertical) == 12, f"Expected 12 vertical shelves, got {len(vertical)}"

    planner = SemanticRoutePlanner(structured_map["obstacle_mask"])
    target = next(shelf for shelf in shelves if shelf["id"] == "v_shelf_12")
    access_points = [(point["x"], point["y"]) for point in target["access_points_local"]]
    route = planner.plan((930 - extractor.crop_x, 430 - extractor.crop_y), access_points)
    assert route, "Expected a non-empty route to v_shelf_12"

    print("Shelf extraction and route planning checks passed.")


if __name__ == "__main__":
    main()

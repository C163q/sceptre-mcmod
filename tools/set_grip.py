"""Set both third-person poses in the player's hand frame."""
import argparse
import json
import math
from pathlib import Path
import re


ROOT = Path(__file__).resolve().parents[1]
MODELS = (
    ROOT / "models/sceptre/sceptre.bbmodel",
    ROOT / "src/main/resources/assets/sceptre/models/item/sceptre.json",
)


def set_angles(model, tilt, twist, shift_x=0):
    # In the right-hand display frame, +X points out, +Y toward the blade
    # and +Z toward the shoulder. The model's side rail lies along model -X.
    angle = math.radians(tilt)
    for hand, yaw in (("righthand", 180 - twist), ("lefthand", -twist)):
        pose = model["display"]["thirdperson_" + hand]
        # Minecraft negates the stored left-hand Y rotation when rendering.
        pose["rotation"] = [tilt, (yaw + 180) % 360 - 180, 0]
        # Rotate around model point (8, 2, 8). Minecraft rotates around
        # (8, 8, 8). The palm center is (0,-2,2); hand +X is display -Z.
        offset = (8 - 2) * pose["scale"][1]
        pose["translation"] = [
            0,
            round(-2 + offset * math.cos(angle), 6),
            round(2 - shift_x + offset * math.sin(angle), 6),
        ]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tilt", type=float, required=True, help="shaft angle from +Y toward -X, in degrees")
    parser.add_argument("--twist", type=float, required=True, help="side rail angle from outward toward -X around the shaft, in degrees")
    parser.add_argument("--shift-x", type=float, default=0, help="offset from palm center toward fingertips, in model units (default: 0)")
    args = parser.parse_args()
    if not all(math.isfinite(value) and -180 <= value <= 180 for value in (args.tilt, args.twist)):
        parser.error("angles must be finite and between -180 and 180 degrees")
    if not math.isfinite(args.shift_x):
        parser.error("grip offset must be finite")

    for path in MODELS:
        model = json.loads(path.read_text(encoding="utf-8"))
        set_angles(model, args.tilt, args.twist, args.shift_x)
        text = json.dumps(model, indent=2, ensure_ascii=False, allow_nan=False)
        if path.suffix == ".json":
            # Match the compact vector formatting of the checked-in game model.
            text = re.sub(r"\[\n\s*([-\d.eE+]+(?:,\n\s*[-\d.eE+]+)+)\n\s*\]",
                          lambda m: "[" + " ".join(m[1].split()) + "]", text)
        path.write_text(text + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()

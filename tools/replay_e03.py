"""Read a local E03 profile without connecting to any device."""
import json
import sys
import zipfile
from decimal import Decimal
from pathlib import Path

path = Path(sys.argv[1])
if zipfile.is_zipfile(path):
    with zipfile.ZipFile(path) as archive:
        data = json.loads(archive.read("profile.json"))
else:
    data = json.loads(path.read_bytes())
if data.get("schema") != 1 or data.get("platform") != "E03":
    raise ValueError("Unsupported profile")
print("Android API", data["sdk"], data["width"], "x", data["height"], data["dpi"], "dpi")
print("Boot:", data.get("bootStage"), "Dock:", data.get("persistentDock"))
print("Mode:", {570491137: "Eco", 570491138: "Comfort", 570491139: "Sport"}.get(data.get("driveMode"), "unknown"))
key = data.get("mediaKey")
print("Track:", "next" if key in (87, 90, 200087) else "previous" if key in (88, 89, 200088) else "unknown")
pct = data.get("fuelPct")
if pct is not None and 0 <= pct <= 100:
    print("Refill: %.2f L" % (Decimal(data["tank"]) * (100 - pct) / 100))

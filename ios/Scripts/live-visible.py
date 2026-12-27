"""Exits with 0 if a screenshot shows a zone 3 heart rate in the Dynamic Island ("island") or on the Lock Screen ("card")."""
import os
import struct
import subprocess
import sys
import tempfile

place, image = sys.argv[1:]
# Part of the screen to look at, and how much orange it needs. A card has about 800 orange pixels, an app icon about 45.
top, bottom, needed = {"island": (0.0, 0.08, 30), "card": (0.45, 0.9, 400)}[place]
with tempfile.TemporaryDirectory() as folder:
    bmp = os.path.join(folder, "small.bmp")
    subprocess.run(["sips", "-Z", "655", "-s", "format", "bmp", image, "--out", bmp], check=True, stdout=subprocess.DEVNULL)
    data = open(bmp, "rb").read()
start, = struct.unpack_from("<I", data, 10)
width, height, _, bits = struct.unpack_from("<iiHH", data, 18)
step, row = bits // 8, (width * bits + 31) // 32 * 4
rows = abs(height)
orange = 0
for y in range(int(rows * top), int(rows * bottom)):
    line = start + (rows - 1 - y if height > 0 else y) * row
    for x in range(width):
        blue, green, red = data[line + x * step:line + x * step + 3]
        # Orange, bright or faded: the display fades while it shows "Signal lost".
        orange += red > 110 and 0.4 * red < green < 0.75 * red and blue < 0.4 * red
sys.exit(orange < needed)

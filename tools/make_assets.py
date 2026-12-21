"""Generates the cube texture and model files for the RedCube mod.
Runs on GitHub before the build; needs only Pillow."""
import glob
import json
import math
import os
import random

from PIL import Image, ImageDraw, ImageFilter

# find the resources folder (the one that contains fabric.mod.json)
found = sorted(glob.glob("src/**/fabric.mod.json", recursive=True))
if not found:
    raise SystemExit("fabric.mod.json not found")
res = os.path.dirname(found[0])
base = os.path.join(res, "assets", "redcube")
print("Writing assets into", base)

for sub in ("textures/item", "models/item", "items"):
    os.makedirs(os.path.join(base, sub), exist_ok=True)

# ---- item definition + model
with open(os.path.join(base, "items", "seal_cube.json"), "w") as f:
    json.dump({"model": {"type": "minecraft:model", "model": "redcube:item/seal_cube"}}, f, indent=2)

face = lambda: {"uv": [0, 0, 16, 16], "texture": "#all"}
model = {
    "textures": {"all": "redcube:item/seal_cube", "particle": "redcube:item/seal_cube"},
    "elements": [{
        "from": [0, 0, 0], "to": [16, 16, 16],
        "faces": {k: face() for k in ["north", "south", "east", "west", "up", "down"]},
    }],
}
with open(os.path.join(base, "models", "item", "seal_cube.json"), "w") as f:
    json.dump(model, f, indent=2)

# ---- texture
random.seed(7)
S = 1024  # draw big, then downscale for smooth lines
img = Image.new("RGBA", (S, S), (0, 0, 0, 255))
px = img.load()
cx = cy = S / 2
for y in range(S):
    for x in range(S):
        d0 = min(math.hypot(x - cx, y - cy) / (S * 0.72), 1)
        px[x, y] = (int(120 - 85 * d0), 0, int(6 * (1 - d0)), 255)

glow = Image.new("RGBA", (S, S), (0, 0, 0, 0))
g = ImageDraw.Draw(glow)
d = ImageDraw.Draw(img)
BRIGHT = (255, 40, 40, 255)
HOT = (255, 150, 140, 255)
DARK = (25, 0, 0, 255)

g.rectangle([30, 30, S - 31, S - 31], outline=(255, 30, 30, 255), width=40)
d.rectangle([0, 0, S - 1, S - 1], outline=DARK, width=18)
d.rectangle([18, 18, S - 19, S - 19], outline=BRIGHT, width=44)
d.rectangle([62, 62, S - 63, S - 63], outline=HOT, width=8)
d.rectangle([70, 70, S - 71, S - 71], outline=DARK, width=26)

for sx, sy in [(1, 1), (-1, 1), (1, -1), (-1, -1)]:
    ox = 110 if sx > 0 else S - 110
    oy = 110 if sy > 0 else S - 110
    L = 150
    d.line([ox, oy, ox + sx * L, oy], fill=BRIGHT, width=14)
    d.line([ox, oy, ox, oy + sy * L], fill=BRIGHT, width=14)
    g.line([ox, oy, ox + sx * L, oy], fill=(255, 30, 30, 255), width=24)
    g.line([ox, oy, ox, oy + sy * L], fill=(255, 30, 30, 255), width=24)

for r, w in [(330, 10), (300, 20), (250, 6)]:
    d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=BRIGHT, width=w)
g.ellipse([cx - 315, cy - 315, cx + 315, cy + 315], outline=(255, 30, 30, 255), width=30)
for k in range(48):
    a = k * math.tau / 48
    r1, r2 = 335, (375 if k % 2 == 0 else 355)
    d.line([cx + r1 * math.cos(a), cy + r1 * math.sin(a),
            cx + r2 * math.cos(a), cy + r2 * math.sin(a)], fill=HOT, width=8)


def glyph_row(y0):
    x = 190
    while x < S - 230:
        w = random.choice([34, 44, 54])
        for _ in range(random.randint(2, 4)):
            if random.random() < .5:
                yy = y0 + random.randint(0, 50)
                d.line([x, yy, x + w, yy], fill=HOT, width=7)
            else:
                xx = x + random.randint(0, w)
                d.line([xx, y0, xx, y0 + 56], fill=HOT, width=7)
        x += w + 26


glyph_row(135)
glyph_row(S - 200)

eye_w, eye_h = 270, 120
top = [(cx + t * eye_w, cy - eye_h * (1 - t * t) ** 1.1) for t in [i / 40 - 1 for i in range(81)]]
bot = [(cx + t * eye_w, cy + eye_h * (1 - t * t) ** 1.1) for t in [1 - i / 40 for i in range(81)]]
eye = top + bot
d.polygon(eye, fill=DARK)
g.polygon(eye, fill=(255, 30, 30, 120))
d.line(eye + [eye[0]], fill=HOT, width=14)
ir = 95
d.ellipse([cx - ir, cy - ir, cx + ir, cy + ir], fill=(235, 20, 20, 255), outline=HOT, width=8)
d.ellipse([cx - 30, cy - 95, cx + 30, cy + 95], fill=(0, 0, 0, 255))
d.ellipse([cx - ir + 25, cy - ir + 22, cx - ir + 55, cy - ir + 52], fill=(255, 220, 210, 255))

glow = glow.filter(ImageFilter.GaussianBlur(26))
r, gg, b, a = glow.split()
glow = Image.merge("RGBA", (r, gg, b, a.point(lambda v: int(v * 0.55))))
img = Image.alpha_composite(img, glow).convert("RGBA").resize((256, 256), Image.LANCZOS)
img.save(os.path.join(base, "textures", "item", "seal_cube.png"))
print("Done")

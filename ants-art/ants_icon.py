"""Mod icon for PowerKeys Ants: a 32x32 pixel-art giant ant seen from above (PowerKeys icon style), scaled to 128.
Run: python ants_icon.py  (writes assets/powerkeys_ants/icon.png)"""
from pathlib import Path
from PIL import Image

HERE = Path(__file__).parent
OUT = HERE.parent / "ants-fabric-1.21.4" / "src" / "main" / "resources" / "assets" / "powerkeys_ants" / "icon.png"
N = 32
BODY, LIGHT, DARK, LEG, JAW, MARK, EYE, SADDLE = (112, 58, 34), (150, 84, 48), (58, 28, 16), (92, 48, 26), (196, 136, 60), (60, 200, 90), (24, 20, 20), (170, 100, 50)
px = {}

def ellipse(cx, cy, rx, ry, c):
    for y in range(N):
        for x in range(N):
            if ((x + 0.5 - cx) / rx) ** 2 + ((y + 0.5 - cy) / ry) ** 2 <= 1: px[(x, y)] = c

def line(x0, y0, x1, y1, c):
    n = max(abs(x1 - x0), abs(y1 - y0))
    for i in range(n + 1):
        px[(round(x0 + (x1 - x0) * i / n), round(y0 + (y1 - y0) * i / n))] = c

for s in (-1, 1):  # legs, antennae, mandibles (mirrored)
    cx = 16
    for (hy, kx, ky, fx, fy) in ((13, 7, 10, 4, 7), (16, 8, 16, 3, 17), (19, 7, 22, 4, 28)):
        line(cx, hy, cx + s * kx, ky, LEG); line(cx + s * kx, ky, cx + s * (kx + (fx - kx) // 1 * 0 + 4), fy, LEG)
    line(cx + s * 2, 5, cx + s * 5, 1, LEG); line(cx + s * 5, 1, cx + s * 8, 2, LEG)
ellipse(16, 7.5, 4.2, 3.8, BODY)   # head
ellipse(16, 15, 3.2, 4.2, BODY)    # thorax
ellipse(16, 24.5, 6.2, 6.5, BODY)  # gaster
for x in range(13, 20): px[(x, 15)] = SADDLE  # saddle strap
for x, y in ((14, 6), (18, 6)): px[(x, y)] = EYE
for s in (-1, 1):  # mandibles, in front of the head
    px[(16 + s * 2, 3)] = JAW; px[(16 + s * 2, 2)] = JAW; px[(16 + s * 1, 1)] = JAW
for y in range(22, 27):
    for x in range(14, 19): px[(x, y)] = MARK  # the green mark: tameable
for (x, y), c in list(px.items()):  # highlight left/top edges
    if c == BODY and (x - 1, y) not in px: px[(x, y)] = LIGHT
img = Image.new("RGBA", (N, N), (0, 0, 0, 0))
for (x, y), c in px.items():
    if 0 <= x < N and 0 <= y < N: img.putpixel((x, y), c + (255,))
outline = img.copy()  # dark 1px outline like the PowerKeys icon
for y in range(N):
    for x in range(N):
        if img.getpixel((x, y))[3] == 0 and any(0 <= x + dx < N and 0 <= y + dy < N and img.getpixel((x + dx, y + dy))[3]
                                               for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
            outline.putpixel((x, y), DARK + (255,))
outline.resize((128, 128), Image.NEAREST).save(OUT)
outline.resize((256, 256), Image.NEAREST).save(HERE / "icon_x2.png")
print("icon written", OUT)

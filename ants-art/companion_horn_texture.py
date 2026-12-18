"""PowerKeys Companion Horn textures (16x16): companion_horn.png (the horn) + companion_horn_bands.png (white, tinted by the dye).
Run: python companion_horn_texture.py"""
from pathlib import Path
from PIL import Image
OUT = Path(__file__).parent.parent / "common-1.21.4" / "resources" / "assets" / "powerkeys" / "textures" / "item"
DARK, MID, LIGHT, TIP = (92, 74, 58), (176, 156, 124), (222, 208, 176), (60, 48, 40)
# horn curling from the mouthpiece (bottom left) up to a wide bell (top right); rows of (x0, x1) per y
shape = {14: (1, 3), 13: (2, 4), 12: (3, 5), 11: (4, 7), 10: (5, 8), 9: (6, 9), 8: (7, 10), 7: (7, 11), 6: (8, 12), 5: (8, 13), 4: (9, 14), 3: (9, 14), 2: (10, 14), 1: (11, 13)}
bands = {(y) for y in (11, 7, 4)}  # coloured rings: near the mouthpiece, middle, and at the bell
horn = Image.new("RGBA", (16, 16)); band = Image.new("RGBA", (16, 16))
for y, (a, b) in shape.items():
    for x in range(a, b + 1):
        c = DARK if x in (a, b) or y in (1, 14) else (LIGHT if x == a + 1 else MID)
        if y >= 13 and x == a: c = TIP
        horn.putpixel((x, y), c + (255,))
        if y in bands and a < x < b: band.putpixel((x, y), (255, 255, 255, 255)); horn.putpixel((x, y), (0, 0, 0, 0))
for (x, y) in ((11, 2), (12, 2), (13, 2), (12, 1)): horn.putpixel((x, y), (40, 32, 28, 255))  # the bell's opening
horn.save(OUT / "companion_horn.png"); band.save(OUT / "companion_horn_bands.png")
prev = Image.new("RGBA", (16, 16), (139, 139, 139, 255)); prev.alpha_composite(horn)
tint = Image.new("RGBA", (16, 16), (178, 46, 38, 255)); tint.putalpha(band.getchannel("A")); prev.alpha_composite(tint)
prev.resize((160, 160), Image.NEAREST).save(Path(__file__).parent / "horn_preview.png")

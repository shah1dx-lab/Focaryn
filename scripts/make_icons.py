#!/usr/bin/env python3
"""Rebuild every Focaryn icon from branding/focaryn-icon.png (needs Pillow only).

Run from the repo root:   python3 scripts/make_icons.py

Writes:
  app/src/main/res/mipmap-<density>/ic_launcher_foreground.png   adaptive foreground (108 dp canvas)
  app/src/main/res/mipmap-<density>/ic_launcher_monochrome.png   themed icon layer (Android 13+)
  app/src/main/res/drawable-<density>/ic_stat_focaryn.png        white notification glyph (24 dp)
  branding/focaryn-store-512.png                                  store-size icon
  branding/preview-masks.png                                      check sheet: circle / squircle / square

The glyph is cut out of the supplied image: opacity comes from the green channel (the dark plate
is about 15, the mint glyph 227 to 252) and the colour is re-drawn as the measured vertical
gradient #8FFCC3 -> #1CE392, so the edges stay clean and the plate glow is not carried over.
"""
import os
import sys
from PIL import Image, ImageChops, ImageDraw, ImageOps

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "branding", "focaryn-icon.png")
RES = os.path.join(ROOT, "app", "src", "main", "res")

DENSITIES = {"mdpi": 1.0, "hdpi": 1.5, "xhdpi": 2.0, "xxhdpi": 3.0, "xxxhdpi": 4.0}
GLYPH_DP = 44          # longest side of the glyph inside the 108 dp adaptive canvas (safe zone is 66 dp)
NOTIF_GLYPH_DP = 20    # longest side of the glyph inside the 24 dp notification canvas
TOP = "#8FFCC3"
BOTTOM = "#1CE392"
PLATE_TOP = (0x0B, 0x18, 0x1E)
PLATE_BOTTOM = (0x03, 0x09, 0x0F)


def load_glyph():
    src = Image.open(SRC).convert("RGB")
    green = src.getchannel("G")

    def lut(v):
        if v < 24:
            return 0
        return max(0, min(255, int((v - 18) * 255 / (225 - 18))))

    alpha = green.point([lut(v) for v in range(256)])
    # The plate has a faint lighter rim (green up to about 60), so find the glyph from strong pixels
    # only, then ignore everything outside that box (plus a small margin for the soft edges).
    strong = green.point(lambda v: 255 if v > 150 else 0).getbbox()
    if strong is None:
        sys.exit("no glyph found in the icon image")
    m = 8
    box = (strong[0] - m, strong[1] - m, strong[2] + m, strong[3] + m)
    keep = Image.new("L", alpha.size, 0)
    keep.paste(255, box)
    alpha = ImageChops.multiply(alpha, keep)
    box = alpha.point(lambda v: 255 if v > 16 else 0).getbbox()
    w, h = box[2] - box[0], box[3] - box[1]
    expect = (634, 618)
    if abs(w - expect[0]) > 12 or abs(h - expect[1]) > 12:
        print("warning: glyph box %dx%d differs from the measured 634x618" % (w, h))
    a = alpha.crop(box)
    grad = Image.linear_gradient("L").resize((w, h), Image.BILINEAR)
    color = ImageOps.colorize(grad, black=TOP, white=BOTTOM).convert("RGBA")
    color.putalpha(a)
    return color, a


def fit(img, longest):
    w, h = img.size
    s = longest / float(max(w, h))
    return img.resize((max(1, round(w * s)), max(1, round(h * s))), Image.LANCZOS)


def centred(layer, canvas_px):
    canvas = Image.new("RGBA", (canvas_px, canvas_px), (0, 0, 0, 0))
    x = (canvas_px - layer.size[0]) // 2
    y = (canvas_px - layer.size[1]) // 2
    canvas.paste(layer, (x, y), layer)
    return canvas


def white_from_alpha(alpha_img):
    out = Image.new("RGBA", alpha_img.size, (255, 255, 255, 0))
    out.putalpha(alpha_img)
    return out


def plate(size):
    """The adaptive background as a bitmap (only used for the preview sheet)."""
    top = Image.new("RGB", (size, size), PLATE_TOP)
    bot = Image.new("RGB", (size, size), PLATE_BOTTOM)
    mask = Image.linear_gradient("L").resize((size, size), Image.BILINEAR)
    return Image.composite(bot, top, mask).convert("RGBA")


def main():
    color, alpha = load_glyph()
    for name, scale in DENSITIES.items():
        mip = os.path.join(RES, "mipmap-" + name)
        drw = os.path.join(RES, "drawable-" + name)
        os.makedirs(mip, exist_ok=True)
        os.makedirs(drw, exist_ok=True)
        canvas = round(108 * scale)
        fg = centred(fit(color, GLYPH_DP * scale), canvas)
        fg.save(os.path.join(mip, "ic_launcher_foreground.png"), optimize=True)
        mono = centred(fit(white_from_alpha(alpha), GLYPH_DP * scale), canvas)
        mono.save(os.path.join(mip, "ic_launcher_monochrome.png"), optimize=True)
        n = round(24 * scale)
        notif = centred(fit(white_from_alpha(alpha), NOTIF_GLYPH_DP * scale), n)
        notif.save(os.path.join(drw, "ic_stat_focaryn.png"), optimize=True)

    src = Image.open(SRC).convert("RGB")
    src.resize((512, 512), Image.LANCZOS).save(os.path.join(ROOT, "branding", "focaryn-store-512.png"), optimize=True)

    # Check sheet: the adaptive icon under three masks, at 216 px (xhdpi).
    size = 216
    base = plate(size)
    base.alpha_composite(centred(fit(color, GLYPH_DP * 2), size))
    sheet = Image.new("RGBA", (size * 3 + 40, size + 20), (60, 60, 60, 255))
    for i, kind in enumerate(("circle", "squircle", "square")):
        m = Image.new("L", (size, size), 0)
        d = ImageDraw.Draw(m)
        # the visible window of an adaptive icon is the inner 72 dp of 108: scale the mask to it
        inset = round(size * 18 / 108)
        box = (inset, inset, size - inset, size - inset)
        if kind == "circle":
            d.ellipse(box, fill=255)
        elif kind == "squircle":
            d.rounded_rectangle(box, radius=round((size - 2 * inset) * 0.3), fill=255)
        else:
            d.rectangle(box, fill=255)
        tile = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        tile.paste(base, (0, 0), m)
        sheet.alpha_composite(tile, (10 + i * (size + 10), 10))
    sheet.save(os.path.join(ROOT, "branding", "preview-masks.png"))
    print("icons written under", RES)


if __name__ == "__main__":
    main()

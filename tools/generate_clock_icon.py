"""Generate Globus Clock launcher artwork (no third-party images).

Design brief: a dedicated world clock on a TV, not an IPTV app.
- dark midnight glass with faint burgundy + malachite velvet glows;
- antique-gold rectangular TV/clock bezel (square corners language of the app);
- luminous blue hologram globe in the centre, red city beacons;
- ivory hour/minute hands and the amber second hand, all tapered flat-tip blades;
- separate monochrome layer for Android 13 themed icons;
- legacy rounded-square and round webp icons for older Android TV launchers.

Run from globus-clock/:
  python tools/generate_clock_icon.py
Requires Pillow + numpy (bundled with the workspace runtime).
"""
from __future__ import annotations

import math
import random
from pathlib import Path

import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "app" / "src" / "main" / "res"
DOCS = ROOT / "docs"
SS = 4                       # supersampling for the 432 px adaptive foreground
SIZE = 432
W = SIZE * SS
CX, CY = 216.0, 213.0        # bezel centre in the 432 px viewport
CONTENT_SCALE = 1.24         # bold enough at 48 px TV-launcher sizes, still inside every adaptive mask


def px(v: float) -> int:
    return int(round(v * SS))


def scale_emblem(image: Image.Image) -> Image.Image:
    """Scale the emblem about its own centre while keeping the 108 dp adaptive viewport."""
    a = 1.0 / CONTENT_SCALE
    cx, cy = px(CX), px(CY)
    return image.transform(
        image.size, Image.Transform.AFFINE,
        (a, 0, cx * (1 - a), 0, a, cy * (1 - a)),
        resample=Image.Resampling.BICUBIC,
    )


def vertical_rgba(width: int, height: int, stops: list[tuple[float, tuple[int, int, int], int]]) -> Image.Image:
    """Vertical multi-stop gradient as RGBA."""
    ys = np.linspace(0.0, 1.0, height, dtype=np.float32)
    positions = np.array([s[0] for s in stops], dtype=np.float32)
    colors = np.array([s[1] for s in stops], dtype=np.float32)
    rgb = np.stack([np.interp(ys, positions, colors[:, c]) for c in range(3)], axis=1)
    alpha = np.interp(ys, positions, np.array([s[2] for s in stops], dtype=np.float32))
    arr = np.empty((height, width, 4), dtype=np.uint8)
    arr[:, :, :3] = np.clip(rgb[:, None, :], 0, 255).astype(np.uint8)
    arr[:, :, 3] = np.clip(alpha[:, None], 0, 255).astype(np.uint8)
    return Image.fromarray(arr, "RGBA")


def make_background() -> Image.Image:
    """1024 px adaptive-icon background: midnight + velvet jewel glows + star dust."""
    n = 1024
    yy, xx = np.mgrid[0:n, 0:n].astype(np.float32)
    nx = xx / (n - 1) * 2.0 - 1.0
    ny = yy / (n - 1) * 2.0 - 1.0
    t = yy / (n - 1)
    top = np.array([11, 28, 43], dtype=np.float32)
    bottom = np.array([2, 7, 15], dtype=np.float32)
    arr = top[None, None, :] * (1.0 - t[..., None]) + bottom[None, None, :] * t[..., None]

    def glow(cx: float, cy: float, sigma: float, color: tuple[int, int, int], strength: float) -> None:
        nonlocal arr
        g = np.exp(-(((nx - cx) ** 2 + (ny - cy) ** 2) / (2.0 * sigma * sigma))).astype(np.float32)
        arr += g[..., None] * np.array(color, dtype=np.float32)[None, None, :] * strength

    # Cool space light above, wine velvet lower-left, dark malachite lower-right.
    glow(0.0, -0.25, 0.62, (24, 114, 150), 0.25)
    glow(-0.68, 0.68, 0.48, (156, 52, 78), 0.19)
    glow(0.68, 0.68, 0.48, (22, 143, 114), 0.18)
    # Soft vignette for depth, but keep the edge above pure black for TV overscan.
    vignette = np.clip(1.0 - 0.28 * (nx * nx + ny * ny), 0.60, 1.0)
    arr *= vignette[..., None]
    arr8 = np.clip(arr, 0, 255).astype(np.uint8)
    bg = Image.fromarray(np.dstack([arr8, np.full((n, n), 255, dtype=np.uint8)]), "RGBA")

    rng = random.Random(1961)  # Gagarin's year: deterministic artwork
    stars = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    sd = ImageDraw.Draw(stars)
    for i in range(74):
        x, y = rng.randrange(n), rng.randrange(n)
        # Keep the central emblem area calm, put dust around it.
        if (x - n / 2) ** 2 + (y - n / 2) ** 2 < (n * 0.23) ** 2:
            continue
        radius = rng.choice([0.7, 0.8, 0.9, 1.0, 1.2, 1.5, 1.8, 2.1])
        alpha = rng.randrange(32, 126)
        palette = [(234, 246, 255), (186, 226, 250), (207, 202, 255), (180, 240, 231), (255, 241, 211)]
        color = rng.choice(palette)
        sd.ellipse((x - radius, y - radius, x + radius, y + radius), fill=(*color, alpha))
        if radius >= 1.8:
            sd.ellipse((x - radius * 2.5, y - radius * 2.5, x + radius * 2.5, y + radius * 2.5), fill=(*color, alpha // 9))
    bg = Image.alpha_composite(bg, stars).convert("RGBA")
    return bg


def draw_foreground() -> Image.Image:
    """432 px adaptive foreground (transparent around a centred TV-clock emblem)."""
    canvas = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    bezel_bounds = [px(102), px(132), px(330), px(294)]
    bezel_radius = px(27)
    inner_bounds = [px(111), px(141), px(321), px(285)]
    inner_radius = px(19)

    # Warm halo around the antique-gold bezel.
    halo = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    ImageDraw.Draw(halo).rounded_rectangle(bezel_bounds, radius=bezel_radius, fill=(225, 177, 93, 95))
    halo = halo.filter(ImageFilter.GaussianBlur(px(15)))
    canvas = Image.alpha_composite(canvas, halo)

    # Ring = outer rounded rect minus its inner cut-out, filled with a gold bevel gradient.
    ring = Image.new("L", (W, W), 0)
    rd = ImageDraw.Draw(ring)
    rd.rounded_rectangle(bezel_bounds, radius=bezel_radius, fill=255)
    rd.rounded_rectangle(inner_bounds, radius=inner_radius, fill=0)
    gold = vertical_rgba(W, W, [
        (0.00, (235, 214, 157), 255),
        (0.22, (190, 160, 103), 255),
        (0.55, (145, 116, 69), 255),
        (1.00, (101, 80, 46), 255),
    ])
    gold.putalpha(ring)
    canvas = Image.alpha_composite(canvas, gold)

    # Glass dial inside: deep navy vertical shading, bevelled inner lip.
    face_mask = Image.new("L", (W, W), 0)
    ImageDraw.Draw(face_mask).rounded_rectangle(inner_bounds, radius=inner_radius, fill=255)
    face = vertical_rgba(W, W, [
        (0.00, (16, 44, 64), 255),
        (0.30, (9, 29, 46), 255),
        (1.00, (3, 12, 23), 255),
    ])
    face.putalpha(face_mask)
    canvas = Image.alpha_composite(canvas, face)
    # A quiet inner shadow makes the bezel feel milled rather than flat.
    edge = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    ImageDraw.Draw(edge).rounded_rectangle(inner_bounds, radius=inner_radius, outline=(1, 5, 10, 165), width=px(1.7))
    canvas = Image.alpha_composite(canvas, edge)

    # Soft eclipse shadow under the globe medallion.
    shadow = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    ImageDraw.Draw(shadow).ellipse((px(CX - 55), px(CY - 51), px(CX + 55), px(CY + 57)), fill=(0, 3, 9, 190))
    shadow = shadow.filter(ImageFilter.GaussianBlur(px(7)))
    canvas = Image.alpha_composite(canvas, shadow)

    # Hologram globe: blue radial ocean sphere with a cool upper-left reflection.
    r = 48.0
    rh = px(r)
    d = rh * 2
    gy, gx = np.mgrid[0:d, 0:d].astype(np.float32)
    nx = (gx + 0.5 - d / 2) / rh
    ny = (gy + 0.5 - d / 2) / rh
    rho = np.sqrt(nx * nx + ny * ny)
    light = np.exp(-(((nx + 0.34) ** 2 + (ny + 0.40) ** 2) / 0.72)).astype(np.float32)
    deep = np.array([4, 30, 56], dtype=np.float32)
    bright = np.array([51, 153, 203], dtype=np.float32)
    rgb = deep[None, None, :] * (1.0 - light[..., None]) + bright[None, None, :] * light[..., None]
    rim = (0.62 + 0.38 * np.sqrt(np.clip(1.0 - rho * rho, 0.0, 1.0))).astype(np.float32)
    rgb *= rim[..., None]
    globe_arr = np.zeros((d, d, 4), dtype=np.uint8)
    globe_arr[:, :, :3] = np.clip(rgb, 0, 255).astype(np.uint8)
    globe_arr[:, :, 3] = np.where(rho <= 1.0, 255, 0).astype(np.uint8)
    globe_img = Image.fromarray(globe_arr, "RGBA")
    left, top = px(CX) - rh, px(CY) - rh
    canvas.alpha_composite(globe_img, (left, top))

    # Graticule clipped to the sphere. Thin, cool and translucent like the real clock.
    grat = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    gd = ImageDraw.Draw(grat)
    c_x, c_y, rr = px(CX), px(CY), rh
    line = (183, 232, 248, 118)
    w1, w2 = px(1.05), px(0.8)

    def ellipse_bbox(rx: float, ry: float, cy: float = CY) -> list[int]:
        return [px(CX - rx), px(cy - ry), px(CX + rx), px(cy + ry)]

    gd.ellipse(ellipse_bbox(r, r), outline=(203, 241, 252, 170), width=px(1.35))
    for rx in (r * 0.34, r * 0.70):
        gd.ellipse(ellipse_bbox(rx, r), outline=line, width=w2)
    gd.line((c_x, c_y - rr + px(1.3), c_x, c_y + rr - px(1.3)), fill=line, width=w2)
    for ry in (r * 0.24, r * 0.54, r * 0.81):
        gd.ellipse(ellipse_bbox(r, ry), outline=line, width=w2)
    circle_mask = Image.new("L", (W, W), 0)
    ImageDraw.Draw(circle_mask).ellipse((c_x - rr, c_y - rr, c_x + rr, c_y + rr), fill=255)
    grat.putalpha(ImageChops.multiply(grat.getchannel("A"), circle_mask))
    canvas = Image.alpha_composite(canvas, grat)

    # Tiny red city beacons — the clock is also a world-time map. Positions echo
    # London, Moscow, Beijing and Vladivostok projected onto the globe icon.
    beacon_layer = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    bd = ImageDraw.Draw(beacon_layer)
    for ox, oy in ((-26, -12), (-15, -4), (24, 5), (30, -5)):
        bx, by = CX + ox, CY + oy
        bd.ellipse((px(bx - 5.3), px(by - 5.3), px(bx + 5.3), px(by + 5.3)), fill=(255, 91, 85, 43))
    for ox, oy in ((-26, -12), (-15, -4), (24, 5), (30, -5)):
        bx, by = CX + ox, CY + oy
        bd.ellipse((px(bx - 2.55), px(by - 2.55), px(bx + 2.55), px(by + 2.55)), fill=(255, 107, 99, 255))
        bd.ellipse((px(bx - 0.85), px(by - 0.95), px(bx + 0.45), px(by + 0.35)), fill=(255, 188, 170, 215))
    canvas = Image.alpha_composite(canvas, beacon_layer)

    draw = ImageDraw.Draw(canvas, "RGBA")

    def hand(angle_deg: float, length: float, base_width: float, tip_width: float, color: tuple[int, int, int], tail: float = 0.0) -> None:
        angle = math.radians(angle_deg)
        dx, dy = math.sin(angle), -math.cos(angle)
        bx, by = CX - dx * tail, CY - dy * tail
        tx, ty = CX + dx * length, CY + dy * length
        nx, ny = -dy, dx

        def polygon(bw: float, tw: float) -> list[tuple[int, int]]:
            return [
                (px(bx + nx * bw / 2), px(by + ny * bw / 2)),
                (px(tx + nx * tw / 2), px(ty + ny * tw / 2)),
                (px(tx - nx * tw / 2), px(ty - ny * tw / 2)),
                (px(bx - nx * bw / 2), px(by - ny * bw / 2)),
            ]

        # Thin dark contour gives contrast over the bright ocean and graticule.
        draw.polygon(polygon(base_width + 3.1, tip_width + 2.1), fill=(2, 10, 19, 190))
        draw.polygon(polygon(base_width, tip_width), fill=(*color, 255))

    # 10:10:30 — a balanced, immediately readable clock silhouette.
    hand(305.0, 40.0, 11.2, 4.5, (245, 250, 255), tail=2.0)       # hour: cool ivory
    hand(60.0, 58.0, 7.7, 3.1, (232, 245, 255), tail=2.6)         # minute: icy white
    hand(180.0, 64.0, 3.5, 1.4, (246, 183, 74), tail=2.2)         # second: amber, longest

    # Warm jewel hub, echoing the amber meridian on the live clock.
    hx, hy = px(CX), px(CY)
    for radius, color in ((12.3, (4, 15, 27, 235)), (10.0, (231, 181, 92, 255)), (6.3, (246, 197, 103, 255)), (3.3, (7, 18, 31, 255))):
        rrad = px(radius)
        draw.ellipse((hx - rrad, hy - rrad, hx + rrad, hy + rrad), fill=color)
    # Tiny highlight on the hub for a machined-metal glint.
    draw.ellipse((hx - px(2.35), hy - px(4.1), hx + px(0.1), hy - px(1.65)), fill=(255, 242, 198, 180))

    return scale_emblem(canvas).resize((SIZE, SIZE), Image.Resampling.LANCZOS)


def draw_monochrome() -> Image.Image:
    """Android 13 themed-icon alpha mask: ivory shapes only, transparent elsewhere."""
    mono = Image.new("RGBA", (W, W), (255, 255, 255, 0))
    md = ImageDraw.Draw(mono)
    white = (255, 255, 255, 255)
    # TV-clock bezel.
    md.rounded_rectangle([px(104), px(134), px(328), px(292)], radius=px(25), outline=white, width=px(8.5))
    # Hologram globe outline and one restrained meridian.
    md.ellipse([px(CX - 46), px(CY - 46), px(CX + 46), px(CY + 46)], outline=white, width=px(4.2))
    md.ellipse([px(CX - 17), px(CY - 46), px(CX + 17), px(CY + 46)], outline=white, width=px(2.0))
    md.ellipse([px(CX - 46), px(CY - 15), px(CX + 46), px(CY + 15)], outline=white, width=px(2.0))

    def mono_hand(angle_deg: float, length: float, base_width: float, tip_width: float) -> None:
        angle = math.radians(angle_deg)
        dx, dy = math.sin(angle), -math.cos(angle)
        nx, ny = -dy, dx
        tx, ty = CX + dx * length, CY + dy * length
        points = [
            (px(CX + nx * base_width / 2), px(CY + ny * base_width / 2)),
            (px(tx + nx * tip_width / 2), px(ty + ny * tip_width / 2)),
            (px(tx - nx * tip_width / 2), px(ty - ny * tip_width / 2)),
            (px(CX - nx * base_width / 2), px(CY - ny * base_width / 2)),
        ]
        md.polygon(points, fill=white)

    mono_hand(305.0, 39.0, 12.0, 5.0)
    mono_hand(60.0, 57.0, 8.6, 3.7)
    mono_hand(180.0, 62.0, 4.6, 2.0)
    md.ellipse((px(CX - 9.2), px(CY - 9.2), px(CX + 9.2), px(CY + 9.2)), fill=white)
    md.ellipse((px(CX - 3.4), px(CY - 3.4), px(CX + 3.4), px(CY + 3.4)), fill=(255, 255, 255, 0))
    return scale_emblem(mono).resize((SIZE, SIZE), Image.Resampling.LANCZOS)


def legacy_icons(background: Image.Image, foreground: Image.Image) -> None:
    base = background.resize((512, 512), Image.Resampling.LANCZOS).convert("RGBA")
    # The adaptive foreground already represents the full 108 dp viewport:
    # scale 432 → 512 and composite at (0,0), never shrink it into a badge.
    fg = foreground.resize((512, 512), Image.Resampling.LANCZOS)
    base.alpha_composite(fg, (0, 0))
    # Rounded-square (OEM TV launchers) and circle fallbacks at every legacy density.
    smask = Image.new("L", (2048, 2048), 0)
    ImageDraw.Draw(smask).rounded_rectangle((0, 0, 2047, 2047), radius=380, fill=255)
    smask = smask.resize((512, 512), Image.Resampling.LANCZOS)
    cmask = Image.new("L", (2048, 2048), 0)
    ImageDraw.Draw(cmask).ellipse((0, 0, 2047, 2047), fill=255)
    cmask = cmask.resize((512, 512), Image.Resampling.LANCZOS)
    square = base.copy()
    square.putalpha(smask)
    circle = base.copy()
    circle.putalpha(cmask)
    densities = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
    for density, size in densities.items():
        folder = RES / f"mipmap-{density}"
        folder.mkdir(parents=True, exist_ok=True)
        square.resize((size, size), Image.Resampling.LANCZOS).save(folder / "ic_launcher.webp", "WEBP", lossless=False, quality=96, method=6)
        circle.resize((size, size), Image.Resampling.LANCZOS).save(folder / "ic_launcher_round.webp", "WEBP", lossless=False, quality=96, method=6)


def main() -> None:
    bg = make_background()
    fg = draw_foreground()
    mono = draw_monochrome()
    out = RES / "drawable-xxxhdpi"
    out.mkdir(parents=True, exist_ok=True)
    bg.save(out / "ic_launcher_background.png", "PNG", optimize=True)
    fg.save(out / "ic_launcher_foreground.png", "PNG", optimize=True)
    mono.save(out / "ic_launcher_monochrome.png", "PNG", optimize=True)
    legacy_icons(bg, fg)

    # Review sheet (not shipped): full icon, masked round preview, and silhouette mask on its themed tint.
    DOCS.mkdir(parents=True, exist_ok=True)
    preview = Image.new("RGBA", (1280, 520), (15, 21, 31, 255))
    bg512 = bg.resize((512, 512), Image.Resampling.LANCZOS).convert("RGBA")
    fg512 = fg.resize((512, 512), Image.Resampling.LANCZOS)
    full = bg512.copy()
    full.alpha_composite(fg512, (0, 0))
    preview.alpha_composite(full, (30, 4))
    mask = Image.new("L", (2048, 2048), 0)
    ImageDraw.Draw(mask).ellipse((0, 0, 2047, 2047), fill=255)
    round_icon = full.copy()
    round_icon.putalpha(mask.resize((512, 512), Image.Resampling.LANCZOS))
    preview.alpha_composite(round_icon, (435, 4))
    # Themed monochrome rendered in a muted blue-gray as an Android launcher would tint it.
    mono_big = mono.resize((384, 384), Image.Resampling.LANCZOS)
    tinted = Image.new("RGBA", (384, 384), (183, 208, 222, 255))
    a = ImageChops.multiply(tinted.getchannel("A"), mono_big.getchannel("A"))
    tinted.putalpha(a)
    themed_bg = Image.new("RGBA", (384, 384), (22, 35, 48, 255))
    themed_bg.alpha_composite(tinted)
    preview.alpha_composite(themed_bg, (865, 66))
    preview.convert("RGB").save(DOCS / "icon-preview.png", "PNG", optimize=True)
    print("Wrote adaptive background/foreground/monochrome, 10 legacy webp mipmaps, docs/icon-preview.png")


if __name__ == "__main__":
    main()

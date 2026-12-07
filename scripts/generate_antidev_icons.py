#!/usr/bin/env python3
"""Generate the AntiDev launcher PNGs (all densities, square + round) from the logo mark.

Pure stdlib (no Pillow): the shield/A/swoosh/</> shapes are evaluated per pixel at 2x2
supersampling and written as PNGs with a minimal encoder. The adaptive-icon foreground
vector (app/src/main/res/drawable/ic_launcher_foreground.xml) draws the same mark.

Run from anywhere:  python3 scripts/generate_antidev_icons.py
"""
import math
import os
import struct
import zlib

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app/src/main/res")

DENSITIES = {
    "mdpi": 48,
    "hdpi": 72,
    "xhdpi": 96,
    "xxhdpi": 144,
    "xxxhdpi": 192,
}

SHIELD = [(0.50, 0.10), (0.79, 0.205), (0.79, 0.46), (0.72, 0.66), (0.50, 0.90),
          (0.28, 0.66), (0.21, 0.46), (0.21, 0.205)]
A_OUTER = [(0.50, 0.26), (0.685, 0.70), (0.59, 0.70), (0.50, 0.47), (0.41, 0.70), (0.315, 0.70)]
A_COUNTER = [(0.50, 0.50), (0.545, 0.625), (0.455, 0.625)]
CODE_SEGMENTS = [
    ((0.42, 0.765), (0.382, 0.805)), ((0.382, 0.805), (0.42, 0.845)),
    ((0.58, 0.765), (0.618, 0.805)), ((0.618, 0.805), (0.58, 0.845)),
    ((0.528, 0.75), (0.472, 0.86)),
]


def in_polygon(x, y, poly):
    inside = False
    j = len(poly) - 1
    for i in range(len(poly)):
        xi, yi = poly[i]
        xj, yj = poly[j]
        if (yi > y) != (yj > y):
            x_at = xi + (y - yi) * (xj - xi) / (yj - yi)
            if x < x_at:
                inside = not inside
        j = i
    return inside


def dist_to_segment(x, y, ax, ay, bx, by):
    dx, dy = bx - ax, by - ay
    if dx == 0 and dy == 0:
        return math.hypot(x - ax, y - ay)
    t = max(0.0, min(1.0, ((x - ax) * dx + (y - ay) * dy) / (dx * dx + dy * dy)))
    return math.hypot(x - (ax + t * dx), y - (ay + t * dy))


def dist_to_polygon(x, y, poly):
    return min(
        dist_to_segment(x, y, poly[i][0], poly[i][1], poly[(i + 1) % len(poly)][0], poly[(i + 1) % len(poly)][1])
        for i in range(len(poly))
    )


def lerp_color(c1, c2, t):
    return tuple(round(a + (b - a) * t) for a, b in zip(c1, c2))


def shield_color(y):
    return lerp_color((46, 57, 71), (18, 24, 31), max(0.0, min(1.0, (y - 0.10) / 0.80)))


def classify(x, y):
    """RGBA at normalized (x, y) in 0..1, before round-masking."""
    r, g, b, a = 11, 14, 19, 255  # opaque near-black background
    if in_polygon(x, y, SHIELD):
        r, g, b = shield_color(y)
    if dist_to_polygon(x, y, SHIELD) < 0.020:
        r, g, b = (233, 238, 245)
    if in_polygon(x, y, A_OUTER):
        r, g, b = lerp_color((255, 255, 255), (159, 176, 194), max(0.0, min(1.0, (y - 0.26) / 0.44)))
    if in_polygon(x, y, A_COUNTER):
        r, g, b = shield_color(y)
    # red swoosh: band along cy(x) = 0.66 - 0.30x, tapered at both ends
    if 0.08 <= x <= 0.92:
        taper = min((x - 0.08) / 0.10, (0.92 - x) / 0.10, 1.0)
        taper = max(0.0, taper) ** 0.5
        cy = 0.66 - 0.30 * x
        d = abs(y - cy)
        if d < 0.046 * taper:  # glow
            r, g, b = tuple(round(old * 0.35 + new * 0.65) for old, new in zip((r, g, b), (229, 16, 46)))
        if d < 0.026 * taper:
            r, g, b = (229, 16, 46)
    for (ax, ay), (bx, by) in CODE_SEGMENTS:
        if dist_to_segment(x, y, ax, ay, bx, by) < 0.014:
            r, g, b = (255, 42, 68)
    return r, g, b, a


def render(size, round_icon=False):
    rows = []
    ss = 2  # 2x2 supersampling
    for py in range(size):
        row = bytearray()
        for px in range(size):
            tr = tg = tb = ta = 0
            for sy in range(ss):
                for sx in range(ss):
                    x = (px + (sx + 0.5) / ss) / size
                    y = (py + (sy + 0.5) / ss) / size
                    r, g, b, a = classify(x, y)
                    if round_icon and math.hypot(x - 0.5, y - 0.5) > 0.5:
                        r, g, b, a = 0, 0, 0, 0
                    tr += r; tg += g; tb += b; ta += a
            n = ss * ss
            row += bytes((tr // n, tg // n, tb // n, ta // n))
        rows.append(bytes(row))
    return rows


def write_png(path, size, rows):
    raw = b"".join(b"\x00" + row for row in rows)

    def chunk(tag, data):
        out = struct.pack(">I", len(data)) + tag + data
        return out + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    png = b"\x89PNG\r\n\x1a\n"
    png += chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(raw, 9))
    png += chunk(b"IEND", b"")
    with open(path, "wb") as f:
        f.write(png)


def render_from_image(size, round_icon=False):
    """Rasterize the original AntiDev logo (docs/readme/antidev-logo.png): shield crop, resized.
    Requires Pillow; falls back to the drawn shapes when unavailable."""
    from PIL import Image, ImageChops, ImageDraw

    img = Image.open(os.path.join(ROOT, "docs/readme/antidev-logo.png")).convert("RGBA")
    w, h = img.size
    crop = img.crop((int(w * 0.08), int(h * 0.03), int(w * 0.92), int(h * 0.62)))
    # Keep only the shield+swoosh component: flood-fill from a seed inside the shield and
    # erase everything else (the tops of the "AntiDev" wordmark below it are separate blobs).
    if not hasattr(render_from_image, "_cache"):
        alpha = crop.split()[3]
        cw, ch = crop.size
        px = alpha.load()
        visited = bytearray(cw * ch)
        seed = None
        for yy in range(ch):
            for xx in range(cw):
                if px[xx, yy] > 8:
                    seed = (xx, yy)
                    break
            if seed:
                break
        stack = [seed]
        visited[seed[1] * cw + seed[0]] = 1
        while stack:
            x, y = stack.pop()
            for nx, ny in ((x - 1, y), (x + 1, y), (x, y - 1), (x, y + 1)):
                if 0 <= nx < cw and 0 <= ny < ch:
                    idx = ny * cw + nx
                    if not visited[idx] and px[nx, ny] > 8:
                        visited[idx] = 1
                        stack.append((nx, ny))
        keep = Image.frombytes("L", (cw, ch), bytes(visited))
        crop = crop.copy()
        crop.putalpha(ImageChops.multiply(alpha, keep))
        render_from_image._cache = crop
    crop = render_from_image._cache.copy()
    bbox = crop.split()[3].point(lambda a: 255 if a > 8 else 0).getbbox()
    if bbox:
        crop = crop.crop(bbox)
    side = max(crop.size)
    canvas = Image.new("RGBA", (side, side), (0, 0, 0, 0))
    canvas.paste(crop, ((side - crop.size[0]) // 2, (side - crop.size[1]) // 2), crop)
    if not round_icon:
        bg = Image.new("RGBA", (side, side), (11, 14, 19, 255))
        bg.alpha_composite(canvas)
        canvas = bg
    out = canvas.resize((size, size), Image.LANCZOS)
    if round_icon:
        mask = Image.new("L", (size, size), 0)
        ImageDraw.Draw(mask).ellipse([0, 0, size - 1, size - 1], fill=255)
        out.putalpha(ImageChops.multiply(out.split()[3], mask))
    raw = out.tobytes()
    return [raw[i * size * 4:(i + 1) * size * 4] for i in range(size)]


def main():
    source = os.path.join(ROOT, "docs/readme/antidev-logo.png")
    use_image = os.path.isfile(source)
    if use_image:
        try:
            import PIL  # noqa: F401
        except ImportError:
            print("Pillow not installed — falling back to drawn shapes (pip install pillow for image icons)")
            use_image = False
    for density, size in DENSITIES.items():
        folder = os.path.join(RES, f"mipmap-{density}")
        os.makedirs(folder, exist_ok=True)
        if use_image:
            write_png(os.path.join(folder, "ic_launcher.png"), size, render_from_image(size, round_icon=False))
            write_png(os.path.join(folder, "ic_launcher_round.png"), size, render_from_image(size, round_icon=True))
        else:
            write_png(os.path.join(folder, "ic_launcher.png"), size, render(size, round_icon=False))
            write_png(os.path.join(folder, "ic_launcher_round.png"), size, render(size, round_icon=True))
        print(f"{density}: {size}x{size} written ({'from logo image' if use_image else 'drawn shapes'})")


if __name__ == "__main__":
    main()

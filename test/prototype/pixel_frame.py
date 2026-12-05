"""Shared primitives for the background-scene prototypes.

Mirrors the Android renderer: a small RGB buffer, flat rects, hash dithering,
text-art sprites and translucent overlays composited in one pass.
"""

from PIL import Image, ImageDraw

W, H = 384, 216
BAYER = [0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5]


def h2(a, b, salt=0):
    a, b, salt = int(a), int(b), int(salt)
    n = (a * 73856093) ^ (b * 19349663) ^ (salt * 83492791)
    n = (n ^ (n >> 13)) * 1274126177
    return (n ^ (n >> 16)) & 0xFFFFFFFF


def rand01(x, y, salt=0):
    return (h2(x, y, salt) % 1000) / 1000.0


def rgb(value):
    return (value >> 16 & 255, value >> 8 & 255, value & 255)


def as_rgb(color):
    return rgb(color) if isinstance(color, int) else color


def bayer(x, y):
    return BAYER[(y & 3) * 4 + (x & 3)] / 16.0


class Frame:
    def __init__(self):
        self.img = Image.new("RGB", (W, H), (0, 0, 0))
        self.draw = ImageDraw.Draw(self.img)
        self.overlay = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        self.odraw = ImageDraw.Draw(self.overlay)

    def px(self, x, y, color, alpha=255):
        if not (0 <= x < W and 0 <= y < H):
            return
        x, y, alpha = int(x), int(y), int(alpha)
        if alpha >= 255:
            self.draw.point((x, y), fill=as_rgb(color))
        else:
            self.odraw.point((x, y), fill=(*as_rgb(color), alpha))

    def rect(self, x, y, w, h, color, alpha=255):
        if w <= 0 or h <= 0:
            return
        alpha = int(alpha)
        x0, y0 = max(0, int(x)), max(0, int(y))
        x1, y1 = min(W, int(x + w)), min(H, int(y + h))
        if x1 <= x0 or y1 <= y0:
            return
        if alpha >= 255:
            self.draw.rectangle((x0, y0, x1 - 1, y1 - 1), fill=as_rgb(color))
        else:
            self.odraw.rectangle((x0, y0, x1 - 1, y1 - 1), fill=(*as_rgb(color), alpha))

    def blend_region(self, color, alpha, y0=0, y1=H):
        if alpha <= 0:
            return
        y0, y1 = max(0, y0), min(H, y1)
        if y1 <= y0:
            return
        region = self.img.crop((0, y0, W, y1))
        solid = Image.new("RGB", (W, y1 - y0), as_rgb(color))
        self.img.paste(Image.blend(region, solid, min(1.0, alpha / 255.0)), (0, y0))

    def speckle(self, x0, y0, x1, y1, color, density, salt=0, alpha=255):
        for y in range(max(0, y0), min(H, y1)):
            for x in range(max(0, x0), min(W, x1)):
                if rand01(x, y, salt) < density:
                    self.px(x, y, color, alpha)

    def glow(self, cx, cy, rx, ry, color, strength, salt=0, alpha=255):
        for y in range(int(cy - ry), int(cy + ry) + 1):
            for x in range(int(cx - rx), int(cx + rx) + 1):
                dx = (x - cx) / rx
                dy = (y - cy) / ry
                d = dx * dx + dy * dy
                if d >= 1.0:
                    continue
                if (1.0 - d) * strength > rand01(x, y, salt):
                    self.px(x, y, color, alpha)

    def sprite(self, rows, mapping, x, y, alpha=255):
        for cy, row in enumerate(rows):
            for cx, ch in enumerate(row):
                if ch == ".":
                    continue
                color = mapping.get(ch)
                if color is None:
                    continue
                self.px(x + cx, y + cy, color, alpha)

    def composite(self):
        return Image.alpha_composite(self.img.convert("RGBA"), self.overlay).convert("RGB")

    def flatten(self):
        self.img = self.composite()
        self.draw = ImageDraw.Draw(self.img)
        self.overlay = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        self.odraw = ImageDraw.Draw(self.overlay)

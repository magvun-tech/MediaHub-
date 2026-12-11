"""Underwater pier background: schools, light bands and a diving cormorant.

384x216 pixel buffer. Everything is a pure function of time, so any frame can be
rendered in isolation and the Android port can be compared frame by frame.

The school fills most of the frame as a mesh of flow threads (like a real shoal
seen from below), parts around an open lens where the bird swims, and swirls in
a ring around the right piling. Fish catch travelling bands of light, so the
whole mass shimmers. A cormorant dives at a different spot each time and the
threads open ahead of it.
"""

import math
import os
import sys

from PIL import Image, ImageDraw, ImageFont

W, H = 384, 216
N = W * H
TWO_PI = math.pi * 2.0

BAYER = [0, 8, 2, 10, 12, 4, 14, 6,
         3, 11, 1, 9, 15, 7, 13, 5]

# device scrim (PixelBackgroundView): grey-blue veil, top 0.52, mid 0.40, bottom 0.15
SCRIM_COLOR = (14, 17, 22)
SCRIM_TOP = 0.52
SCRIM_MID = 0.40
SCRIM_BOTTOM = 0.15

# set to {} to count how many fish land in each brightness tier
STATS = None


# ------------------------------------------------------------------ helpers

def h2(a, b, salt=0):
    """32-bit hash; identical arithmetic in the Android port."""
    a, b, salt = int(a), int(b), int(salt)
    n = (a * 73856093 ^ b * 19349663 ^ salt * 83492791) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return (n ^ (n >> 16)) & 0x7FFFFFFF


def rand01(a, b, salt=0):
    return (h2(a, b, salt) % 1000) / 1000.0


def bayer(x, y):
    return BAYER[(int(y) & 3) * 4 + (int(x) & 3)] / 16.0


def clamp01(v):
    return 0.0 if v < 0.0 else 1.0 if v > 1.0 else v


def smoothstep(a, b, x):
    if a == b:
        return 0.0 if x < a else 1.0
    k = clamp01((x - a) / (b - a))
    return k * k * (3.0 - 2.0 * k)


def mix(c1, c2, t):
    t = clamp01(t)
    r1, g1, b1 = (c1 >> 16) & 255, (c1 >> 8) & 255, c1 & 255
    r2, g2, b2 = (c2 >> 16) & 255, (c2 >> 8) & 255, c2 & 255
    return (int(r1 + (r2 - r1) * t) << 16 |
            int(g1 + (g2 - g1) * t) << 8 |
            int(b1 + (b2 - b1) * t))


def shade(color, amount):
    r = max(0, min(255, ((color >> 16) & 255) + amount))
    g = max(0, min(255, ((color >> 8) & 255) + amount))
    b = max(0, min(255, (color & 255) + amount))
    return (r << 16) | (g << 8) | b


def split(color):
    return (color >> 16) & 255, (color >> 8) & 255, color & 255


# ------------------------------------------------------------------- canvas

class Canvas:
    """Plain byte buffer with alpha, so per-pixel blending stays cheap."""

    __slots__ = ("w", "h", "rgb", "a")

    def __init__(self, w=W, h=H, color=0, alpha=255):
        self.w = w
        self.h = h
        r, g, b = split(color)
        self.rgb = bytearray((r, g, b) * (w * h))
        self.a = bytearray([alpha]) * (w * h)

    def copy(self):
        other = Canvas.__new__(Canvas)
        other.w = self.w
        other.h = self.h
        other.rgb = bytearray(self.rgb)
        other.a = bytearray(self.a)
        return other

    def put(self, x, y, color, alpha=255):
        if not (0 <= x < self.w and 0 <= y < self.h):
            return
        i = y * self.w + x
        j = i * 3
        r, g, b = split(color)
        self.rgb[j] = r
        self.rgb[j + 1] = g
        self.rgb[j + 2] = b
        if alpha > self.a[i]:
            self.a[i] = alpha

    def blend(self, x, y, color, alpha):
        if not (0 <= x < self.w and 0 <= y < self.h):
            return
        if alpha <= 0:
            return
        i = y * self.w + x
        j = i * 3
        if alpha >= 255:
            r, g, b = split(color)
            self.rgb[j] = r
            self.rgb[j + 1] = g
            self.rgb[j + 2] = b
            self.a[i] = 255
            return
        inv = 255 - alpha
        buf = self.rgb
        r, g, b = split(color)
        buf[j] = (r * alpha + buf[j] * inv) >> 8
        buf[j + 1] = (g * alpha + buf[j + 1] * inv) >> 8
        buf[j + 2] = (b * alpha + buf[j + 2] * inv) >> 8
        if self.a[i] < 255:
            self.a[i] = min(255, self.a[i] + alpha)

    def paste(self, src):
        buf, dst = src.rgb, self.rgb
        a = src.a
        for i in range(self.w * self.h):
            alpha = a[i]
            if alpha == 0:
                continue
            j = i * 3
            if alpha >= 255:
                dst[j] = buf[j]
                dst[j + 1] = buf[j + 1]
                dst[j + 2] = buf[j + 2]
                continue
            inv = 255 - alpha
            dst[j] = (buf[j] * alpha + dst[j] * inv) >> 8
            dst[j + 1] = (buf[j + 1] * alpha + dst[j + 1] * inv) >> 8
            dst[j + 2] = (buf[j + 2] * alpha + dst[j + 2] * inv) >> 8

    def image(self):
        return Image.frombytes("RGB", (self.w, self.h), bytes(self.rgb))


# ------------------------------------------------------------------- palette

# deep, saturated blue: the reference side-by-side sits around rgb(8,57,124)
WATER_STOPS = [
    (0, 0x0B8CE0),
    (14, 0x0882D8),
    (42, 0x0776CC),
    (78, 0x0566BC),
    (120, 0x0556AC),
    (160, 0x04469A),
    (192, 0x033888),
    (216, 0x022A74),
]
GLOW = 0xA8E6FA
RAY = 0x8FD4EE
PILLAR = 0x04101E
PILLAR_DARK = 0x020A14
PILLAR_RIM = 0x1C4E76
PILLAR_SPEC = 0x2C6890
PILLAR_SPEC_DIM = 0x143A5A

# fish are bright dashes against the blue; only the shadowed ones go dark
FISH_HEAD = (0x2A5C82, 0x74B4DC, 0xBCE8FA, 0xFFFFFF)
FISH_BODY = (0x0E2A46, 0x3E7EA8, 0x92D0EE, 0xE4F8FF)
FISH_TAIL = (0x081A2E, 0x1D4A6E, 0x3E7EA4, 0x9CD4EC)
FISH_SHADOW = 0x020C18

BIRD = 0x02070C
BIRD_BELLY = 0x0A1B2A
BIRD_RIM = 0x5FA8D0
BIRD_BEAK = 0x08141F
BIRD_EYE = 0xD8F4FF
BUBBLE = 0x9ADCF2
BUBBLE_HI = 0xE4FAFF
SNOW = 0x5E9CC0
DEEP = 0x010C1E

LENS_X = 176.0
LENS_Y = 88.0
LENS_RX = 34.0
LENS_RY = 27.0


# -------------------------------------------------------------------- water

def water_color(x, y):
    color = WATER_STOPS[-1][1]
    for i in range(len(WATER_STOPS) - 1):
        y0, c0 = WATER_STOPS[i]
        y1, c1 = WATER_STOPS[i + 1]
        if y <= y1:
            color = mix(c0, c1, (y - y0) / (y1 - y0))
            break
    ripple = math.sin(x * 0.032 + y * 0.085) * 1.2 + math.sin(y * 0.19 + 1.3)
    return shade(color, int(round(ripple + (bayer(x, y) - 0.5) * 1.2)))


def build_water():
    c = Canvas()
    for y in range(H):
        for x in range(W):
            c.put(x, y, water_color(x, y))

    for y in range(0, 150):
        for x in range(0, W):
            dx = (x - 176) / 210.0
            dy = (y + 62) / 190.0
            d = dx * dx + dy * dy
            if d >= 1.0:
                continue
            strength = (1.0 - d) ** 2 * 48
            if bayer(x, y) < strength / 48.0:
                c.blend(x, y, GLOW, int(strength))

    for i in range(34):
        y = 2 + rand01(i, 41) * 26
        x = rand01(i, 42) * W
        length = 4 + rand01(i, 43) * 18
        alpha = 16 + rand01(i, 44) * 32
        for k in range(int(length)):
            c.blend(int(x + k), int(y + math.sin(k * 0.9 + i) * 0.7),
                    GLOW, int(alpha))

    for y in range(H):
        for x in range(W):
            edge = max(0.0, abs(x - 192.0) / 192.0 - 0.42) / 0.58
            deep = max(0.0, (y - 152.0) / 64.0)
            alpha = int((edge ** 2 * 52.0 + deep ** 2 * 18.0) *
                        (0.75 + 0.25 * bayer(x, y)))
            if alpha > 0:
                c.blend(x, y, DEEP, alpha)
    return c


# ------------------------------------------------------------------ pillars

def _segment_quad(x0, y0, x1, y1, width):
    dx, dy = x1 - x0, y1 - y0
    length = math.hypot(dx, dy) or 1.0
    nx, ny = -dy / length * width * 0.5, dx / length * width * 0.5
    return [
        (x0 + nx, y0 + ny), (x1 + nx, y1 + ny),
        (x1 - nx, y1 - ny), (x0 - nx, y0 - ny),
    ]


def _pillar_polygon(cx, top, bottom, half_top, half_bottom):
    return [
        (cx - half_top, top), (cx + half_top, top),
        (cx + half_bottom, bottom), (cx - half_bottom, bottom),
    ]


def _speckle_pillar(d, cx, top, bottom, half_top, half_bottom, seed):
    for y in range(max(0, int(top)), min(H, int(bottom))):
        k = (y - top) / max(1, bottom - top)
        lx = int(cx - half_top + (half_top - half_bottom) * k)
        rx = int(cx + half_top - (half_top - half_bottom) * k)
        width = rx - lx
        for step in range(max(1, width // 16)):
            sx = lx + 2 + int(rand01(y, step, seed) * max(1, width - 4))
            color = PILLAR_SPEC_DIM if h2(sx, y, seed + 1) % 5 == 0 else PILLAR_DARK
            d.point((sx, y), fill=split(color) + (255,))
        for step in range(width // 13):
            sx = lx + 3 + int(rand01(y, step, seed + 2) * max(1, width - 5))
            if h2(sx, y, seed + 3) % 6 == 0:
                d.point((sx, y), fill=split(PILLAR_SPEC) + (255,))


def draw_pillar(d, cx, top, bottom, half_top, half_bottom, seed=1):
    d.polygon(_pillar_polygon(cx, top, bottom, half_top, half_bottom),
              fill=split(PILLAR) + (255,))
    left_top = cx - half_top
    left_bottom = cx - half_bottom
    right_top = cx + half_top
    right_bottom = cx + half_bottom
    for y in range(max(0, int(top)), min(H, int(bottom))):
        k = (y - top) / max(1, bottom - top)
        lx = int(left_top + (left_bottom - left_top) * k)
        rx = int(right_top + (right_bottom - right_top) * k)
        d.point((lx, y), fill=split(PILLAR_RIM) + (255,))
        d.point((rx, y), fill=split(PILLAR_DARK) + (255,))
        if h2(lx, y, seed) % 9 == 0:
            d.point((lx + 1, y), fill=split(PILLAR_SPEC) + (255,))
        if h2(rx, y, seed + 1) % 7 == 0:
            d.point((rx - 1, y), fill=split(PILLAR_SPEC_DIM) + (255,))
    _speckle_pillar(d, cx, top, bottom, half_top, half_bottom, seed + 4)


def build_pillars():
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    d.polygon(_segment_quad(12, -10, 72, 226, 22), fill=split(PILLAR) + (255,))
    d.polygon(_segment_quad(12, -10, 72, 226, 2), fill=split(PILLAR_DARK) + (255,))
    d.polygon(_segment_quad(22, -10, 82, 226, 2), fill=split(PILLAR_RIM) + (255,))
    d.polygon(_segment_quad(-6, 30, 106, 128, 11), fill=split(PILLAR) + (255,))
    d.polygon(_segment_quad(-6, 30, 106, 128, 2), fill=split(PILLAR_RIM) + (255,))
    d.polygon(_segment_quad(16, 184, 112, 66, 10), fill=split(PILLAR) + (255,))
    d.polygon(_segment_quad(16, 184, 112, 66, 2), fill=split(PILLAR_DARK) + (255,))
    draw_pillar(d, 99, -10, H + 10, 7, 9, seed=3)

    draw_pillar(d, 262, -8, H + 8, 12, 16, seed=11)
    d.rectangle((236, 20, 289, 26), fill=split(PILLAR) + (255,))
    d.rectangle((236, 20, 289, 21), fill=split(PILLAR_RIM) + (255,))
    d.rectangle((240, 27, 248, 31), fill=split(PILLAR_DARK) + (255,))
    d.rectangle((278, 27, 286, 31), fill=split(PILLAR_DARK) + (255,))
    d.rectangle((248, 99, 284, 102), fill=split(PILLAR) + (255,))
    d.rectangle((248, 99, 284, 100), fill=split(PILLAR_SPEC_DIM) + (255,))
    d.rectangle((226, 156, 246, 160), fill=split(PILLAR) + (255,))
    d.rectangle((226, 156, 246, 157), fill=split(PILLAR_RIM) + (255,))

    draw_pillar(d, 354, -8, H + 8, 11, 13, seed=17)
    d.polygon(_segment_quad(386, 36, 334, 112, 10), fill=split(PILLAR) + (255,))
    d.polygon(_segment_quad(386, 36, 334, 112, 2), fill=split(PILLAR_RIM) + (255,))
    d.polygon(_segment_quad(386, 158, 344, 200, 7), fill=split(PILLAR) + (255,))

    d.polygon(_segment_quad(300, -8, 384, 46, 14), fill=split(PILLAR) + (255,))
    d.polygon(_segment_quad(300, -8, 384, 46, 2), fill=split(PILLAR_RIM) + (255,))

    layer = Canvas()
    layer.rgb = bytearray(img.convert("RGB").tobytes())
    layer.a = bytearray(img.getchannel("A").tobytes())
    return layer


def draw_caustics(c, t):
    for y in range(0, 76):
        fade = (1.0 - y / 76.0) ** 1.5
        for x in range(W):
            v = (math.sin(x * 0.085 + y * 0.048 + t * 0.75) *
                 math.sin(x * 0.052 - y * 0.093 - t * 0.53 + 1.9))
            if v > 0.42:
                alpha = int((v - 0.42) * 52.0 * fade)
                if alpha > 2:
                    c.blend(x, y, GLOW, alpha)

    mask = PILLARS.a
    for y in range(0, H):
        row = y * W
        for x in range(0, W):
            if mask[row + x] == 0:
                continue
            v = math.sin(x * 0.075 + y * 0.021 + t * 0.62) * \
                math.sin(x * 0.033 - y * 0.041 - t * 0.41 + 2.4)
            if v > 0.52:
                alpha = int((v - 0.52) * 26.0)
                if alpha > 1:
                    c.blend(x, y, PILLAR_SPEC, alpha)


# ------------------------------------------------------------------- curves

def catmull(points, u):
    n = len(points) - 1
    u = u % 1.0
    seg = min(int(u * n), n - 1)
    k = u * n - seg
    p0 = points[max(0, seg - 1)]
    p1 = points[seg]
    p2 = points[seg + 1]
    p3 = points[min(n, seg + 2)]
    k2, k3 = k * k, k * k * k
    x = 0.5 * ((2 * p1[0]) + (-p0[0] + p2[0]) * k +
               (2 * p0[0] - 5 * p1[0] + 4 * p2[0] - p3[0]) * k2 +
               (-p0[0] + 3 * p1[0] - 3 * p2[0] + p3[0]) * k3)
    y = 0.5 * ((2 * p1[1]) + (-p0[1] + p2[1]) * k +
               (2 * p0[1] - 5 * p1[1] + 4 * p2[1] - p3[1]) * k2 +
               (-p0[1] + 3 * p1[1] - 3 * p2[1] + p3[1]) * k3)
    tx = 0.5 * ((-p0[0] + p2[0]) +
                2 * (2 * p0[0] - 5 * p1[0] + 4 * p2[0] - p3[0]) * k +
                3 * (-p0[0] + 3 * p1[0] - 3 * p2[0] + p3[0]) * k2)
    ty = 0.5 * ((-p0[1] + p2[1]) +
                2 * (2 * p0[1] - 5 * p1[1] + 4 * p2[1] - p3[1]) * k +
                3 * (-p0[1] + 3 * p1[1] - 3 * p2[1] + p3[1]) * k2)
    length = math.hypot(tx, ty) or 1.0
    return x, y, tx / length, ty / length


STREAMS = [
    # main sheet: the whole shoal drifts up and to the right
    dict(kind="curve", pts=[(-40, 236), (60, 206), (150, 172), (250, 130),
                            (340, 86), (430, 44)],
         width=150, count=2900, speed=0.016, salt=37, far=0.15, phase=0.10,
         gap=3.1),
    # second sheet, higher, feeding the vortex
    dict(kind="curve", pts=[(-40, 150), (90, 128), (200, 96), (300, 60),
                            (430, 20)],
         width=96, count=1700, speed=0.015, salt=43, far=0.15, phase=0.35,
         gap=3.1),
    # top band along the surface
    dict(kind="curve", pts=[(-30, 44), (90, 30), (206, 40), (320, 24),
                            (420, 34)],
         width=64, count=1000, speed=0.014, salt=41, far=0.18, phase=0.55,
         gap=3.1),
    # ring around the right piling
    dict(kind="ring", cx=262.0, cy=116.0, rx=76.0, ry=58.0, tilt=-0.14,
         width=44, count=940, speed=0.040, salt=31, far=0.14, phase=0.0,
         gap=3.4),
    # right column, the return flow past the piling
    dict(kind="curve", pts=[(330, -22), (352, 60), (326, 140), (364, 226)],
         width=76, count=900, speed=0.015, salt=53, far=0.16, phase=0.25,
         gap=3.1),
    # bottom drift
    dict(kind="curve", pts=[(-30, 192), (92, 176), (204, 196), (330, 180),
                            (420, 196)],
         width=46, count=600, speed=0.013, salt=47, far=0.18, phase=0.70,
         gap=3.3),
    # far background: a wide diffuse sheet behind the pilings
    dict(kind="curve", pts=[(-40, 120), (100, 96), (232, 120), (420, 84)],
         width=210, count=2100, speed=0.010, salt=59, far=0.92, phase=0.45,
         gap=4.0),
]


def _density_warp(u, salt):
    """Non-uniform spacing along a stream: clumps and gaps, never popping."""
    a = rand01(salt, 71) * TWO_PI
    b = rand01(salt, 72) * TWO_PI
    return (u + 0.105 * math.sin(TWO_PI * u + a) +
            0.055 * math.sin(2.0 * TWO_PI * u + b)) % 1.0


def stream_state(stream, i, t):
    salt = stream["salt"]
    count = stream["count"]
    gap = stream["gap"]
    threads = max(3, int(stream["width"] / gap))
    per_thread = max(1, count // threads)

    k = i % threads
    j = i // threads
    u0 = (j + 0.5) / per_thread
    u0 = (u0 + stream["phase"] + k * 0.09) % 1.0
    u0 = _density_warp(u0, salt)
    u0 = (u0 + (rand01(i, salt + 14) - 0.5) * 1.4 / per_thread) % 1.0
    speed = stream["speed"] * (0.72 + 0.56 * rand01(i, salt + 3))
    u = (u0 + t * speed) % 1.0

    if stream["kind"] == "ring":
        a = u * TWO_PI
        breathe = 1.0 + 0.055 * math.sin(3.0 * a + t * 0.30) + \
            0.025 * math.sin(7.0 * a - t * 0.19)
        rx = (stream["rx"] + (k - threads * 0.5) * gap) * breathe
        ry = (stream["ry"] + (k - threads * 0.5) * gap) * breathe
        ca, sa = math.cos(a), math.sin(a)
        x = rx * ca
        y = ry * sa
        tx, ty = -rx * sa, ry * ca
        length = math.hypot(tx, ty) or 1.0
        tx, ty = tx / length, ty / length
        tilt = stream["tilt"] + 0.05 * math.sin(t * 0.07)
        ct, st = math.cos(tilt), math.sin(tilt)
        x, y = x * ct - y * st, x * st + y * ct
        tx, ty = tx * ct - ty * st, tx * st + ty * ct
        x += stream["cx"]
        y += stream["cy"]
    else:
        x, y, tx, ty = catmull(stream["pts"], u)
        taper = 1.0 - 0.30 * abs(2.0 * u - 1.0)
        offset = (k - (threads - 1) * 0.5 +
                  (rand01(k, salt + 20) - 0.5) * 0.75) * gap * taper
        amp = 0.45 + 1.10 * rand01(k, salt + 21)
        meander = amp * math.sin(u * TWO_PI * 1.1 + k * 0.25 + t * 0.17) + \
            0.4 * math.sin(u * TWO_PI * 2.7 - k * 0.1 + t * 0.11)
        lat = offset + meander + (rand01(i, salt + 2) - 0.5) * 3.2
        x += -ty * lat
        y += tx * lat

    radius = 0.3 + 0.9 * rand01(i, salt + 4)
    omega = 0.5 + 1.0 * rand01(i, salt + 5)
    phase = rand01(i, salt + 6) * TWO_PI
    x += radius * math.cos(t * omega + phase)
    y += radius * math.sin(t * omega + phase)

    x, y = lens_push(x, y, t)

    heading = (0.26 * math.sin(t * 0.55 + rand01(i, salt + 7) * TWO_PI) +
               0.10 * math.sin(t * 1.7 + i * 2.3))
    return x, y, tx, ty, u, heading


def lens_push(x, y, t):
    """Soft open-water lens where the bird swims; no popping, just displacement."""
    cx = LENS_X + 5.0 * math.sin(t * 0.07)
    cy = LENS_Y + 3.0 * math.sin(t * 0.05 + 1.2)
    dx = (x - cx) / LENS_RX
    dy = (y - cy) / LENS_RY
    d = math.hypot(dx, dy)
    if d >= 1.0 or d < 1e-4:
        return x, y
    ang = math.atan2(dy, dx)
    wob = 1.0 + 0.10 * math.sin(3.0 * ang + t * 0.25) + \
        0.06 * math.sin(5.0 * ang - t * 0.17)
    d = d * wob
    k = max(0.0, 1.0 - d) ** 1.8
    scale = 1.0 + 0.85 * k / max(d, 0.32)
    return cx + (x - cx) * scale, cy + (y - cy) * scale


# ----------------------------------------------------------------- the bird

EVENT_PERIOD = 21.0
EVENT_START = 4.0
EVENT_LIFE = 10.0

KIND_DIVE = 0
KIND_PASS = 1
KIND_QUICK = 2
KIND_NONE = 3

LANES = (56.0, 150.0, 232.0, 312.0)
LANE_DEPTH = (104.0, 122.0, 100.0, 126.0)


def event_kind(cycle):
    pick = h2(cycle, 101) % 10
    if pick < 5:
        return KIND_DIVE
    if pick < 7:
        return KIND_PASS
    if pick < 9:
        return KIND_QUICK
    return KIND_NONE


def event_setup(cycle):
    kind = event_kind(cycle)
    lane_index = h2(cycle, 102) % 4
    setup = {
        "kind": kind,
        "lane": LANES[lane_index],
        "depth": LANE_DEPTH[lane_index] + (h2(cycle, 103) % 24) - 12,
        # swim towards the middle so the bird never leaves through the edge
        "dir": 1.0 if LANES[lane_index] > W * 0.5 else -1.0,
    }
    if kind == KIND_PASS:
        setup["depth"] = 84.0 + (h2(cycle, 103) % 44)
    if kind == KIND_QUICK:
        setup["depth"] = 76.0 + (h2(cycle, 103) % 34)
    return setup


def _ease(k):
    k = clamp01(k)
    return k * k * (3.0 - 2.0 * k)


def bird_path(local, setup):
    kind = setup["kind"]
    lane = setup["lane"]
    depth = setup["depth"]
    d = setup["dir"]

    if kind == KIND_PASS:
        k = clamp01(local / 6.4)
        x = -34.0 + (W + 68.0) * k if d > 0 else W + 34.0 - (W + 68.0) * k
        y = 84.0 + 20.0 * math.sin(k * 3.0) + 9.0 * math.sin(k * 6.2) + \
            (depth - 84.0) * 0.35
        return x, y, 0.0, "swim", 0.30 <= k <= 0.86, 26.0

    if kind == KIND_QUICK:
        if local < 0.55:
            k = local / 0.55
            return lane, -30.0 + 30.0 * k, 0.0, "dive", False, 0.0
        if local < 1.15:
            k = (local - 0.55) / 0.60
            return lane, 30.0 * k, 0.0, "dive", True, 46.0
        if local < 2.55:
            k = _ease((local - 1.15) / 1.40)
            return lane, 30.0 + (depth - 30.0) * k, 0.0, "dive", True, 62.0
        if local < 3.35:
            k = _ease((local - 2.55) / 0.80)
            return lane + 10.0 * d * k, depth - 6.0 * math.sin(k * math.pi), \
                0.0, "swim", True, 30.0
        if local < 6.15:
            k = _ease((local - 3.35) / 2.80)
            return lane + 10.0 * d + 14.0 * d * k, depth - (depth + 30.0) * k, \
                0.0, "climb", True, 64.0
        k = clamp01((local - 6.15) / 0.5)
        return lane + 24.0 * d, -30.0 - 20.0 * k, 0.0, "climb", False, 0.0

    if local < 0.55:
        k = local / 0.55
        return lane, -34.0 + 34.0 * k, 0.0, "dive", False, 0.0
    if local < 1.20:
        k = (local - 0.55) / 0.65
        return lane + 3.0 * d * k, 26.0 * k, 0.0, "dive", True, 40.0
    if local < 3.60:
        k = _ease((local - 1.20) / 2.40)
        return lane + 3.0 * d + 9.0 * d * k, 26.0 + (depth - 26.0) * k, \
            0.0, "dive", True, 48.0
    if local < 5.70:
        k = (local - 3.60) / 2.10
        wob = math.sin(k * math.pi * 2.0) * 3.0
        return lane + 12.0 * d - 34.0 * d * k, depth + wob, \
            0.0, "swim", True, 22.0
    if local < 6.60:
        k = _ease((local - 5.70) / 0.90)
        return lane - 22.0 * d, depth - 10.0 * k, 0.0, "brake", True, 28.0
    if local < 9.40:
        k = _ease((local - 6.60) / 2.80)
        return lane - 22.0 * d - 26.0 * d * k, depth - 10.0 - (depth + 26.0) * k, \
            0.0, "climb", True, 66.0
    k = clamp01((local - 9.40) / 0.6)
    return lane - 48.0 * d, -36.0 - 14.0 * k, 0.0, "climb", False, 0.0


def bird_pressure(local):
    if local < 0.5:
        return 0.0
    if local < 1.2:
        return smoothstep(0.5, 1.2, local)
    if local < 4.6:
        return 1.0
    if local < 8.0:
        return 1.0 - smoothstep(4.6, 8.0, local) * 0.8
    return max(0.0, 0.2 - (local - 8.0) * 0.1)


def active_events(t):
    cycle = int(math.floor(t / EVENT_PERIOD))
    out = []
    for c in (cycle - 1, cycle):
        local = t - (c * EVENT_PERIOD + EVENT_START)
        if local < -0.1 or local > EVENT_LIFE:
            continue
        setup = event_setup(c)
        if setup["kind"] == KIND_NONE:
            continue
        out.append((local, setup))
    return out


def impacts(t, events):
    out = []
    for local, setup in events:
        kind = setup["kind"]
        if kind == KIND_PASS:
            for s in range(7):
                tau = local - s * 0.30
                if tau < 0.0 or tau > 6.4:
                    continue
                x, y, _, _, visible, _ = bird_path(tau, setup)
                if not visible:
                    continue
                strength = 26.0 * (1.0 - s / 8.6)
                out.append((x, y, strength, 58.0))
            continue

        for s in range(5):
            tau = local - s * 0.34
            if tau < 0.0:
                continue
            x, y, _, _, visible, _ = bird_path(tau, setup)
            if not visible:
                continue
            press = bird_pressure(tau)
            if press <= 0.02:
                continue
            decay = math.exp(-s * 0.34 / 1.35)
            out.append((x, y, 15.0 * press * decay, 34.0))

        if kind == KIND_DIVE and 0.55 <= local <= 3.4:
            pulse = local - 0.55
            radius = 12.0 + pulse * 18.0
            strength = 16.0 * (1.0 - pulse / 2.85)
            out.append((setup["lane"], 8.0, strength, radius))
    return out


def fear_of(x, y, impact_list):
    dx = dy = 0.0
    for ix, iy, strength, radius in impact_list:
        if abs(x - ix) > radius or abs(y - iy) > radius:
            continue
        d = math.hypot(x - ix, y - iy)
        if d >= radius or d < 0.01:
            continue
        fall = (1.0 - d / radius) ** 1.5
        ux, uy = (x - ix) / d, (y - iy) / d
        dx += ux * strength * fall
        dy += uy * strength * fall
    length = math.hypot(dx, dy)
    if length > 12.0:
        dx = dx / length * 12.0
        dy = dy / length * 12.0
        length = 12.0
    return dx, dy, min(1.0, length / 8.0)


# ----------------------------------------------------------------- the fish

def fish_tier(x, y, t, i, salt):
    band = light_at(x, y, t)
    depth = 1.0 - clamp01((y - 24.0) / 176.0)
    flash = smoothstep(0.94, 0.998,
                       math.sin(t * 0.83 + i * 2.13 + salt * 0.7))
    bias = rand01(i, salt + 17) - 0.5
    value = (0.55 + 0.18 * depth + 0.22 * bias +
             band * (0.55 + 0.20 * depth) +
             flash * 0.45 * (0.4 + 0.6 * band))
    value -= (bayer(x, y) - 0.5) * 0.16
    if value > 0.90:
        tier = 3
    elif value > 0.50:
        tier = 2
    elif value > 0.30:
        tier = 1
    else:
        tier = 0
    return tier


def fish_length(i, salt, far):
    if far:
        return 3
    if rand01(i, salt + 7) > 0.82:
        return 6
    return 4 + (1 if rand01(i, salt + 8) > 0.45 else 0)


def _shadow_color(x, y):
    """Every fish gets a dark drop shadow so a dense school reads as a mass."""
    if y > 180:
        return 0x02101C
    return FISH_SHADOW


def draw_fish(c, x, y, tx, ty, t, i, salt, far, fear_x, fear_y, fear_k, u):
    dx, dy = tx, ty
    if fear_k > 0.02:
        ang = math.atan2(fear_y, fear_x)
        blend = 0.55 * fear_k
        ca, sa = math.cos(ang), math.sin(ang)
        dx = dx * (1.0 - blend) + ca * blend
        dy = dy * (1.0 - blend) + sa * blend
        length = math.hypot(dx, dy) or 1.0
        dx, dy = dx / length, dy / length

    upx, upy = -dy, dx
    if upy > 0:
        upx, upy = -upx, -upy

    tier = fish_tier(x, y, t, i, salt)
    if fear_k > 0.3:
        tier = min(3, tier + 1)
    if far:
        tier = min(tier, 2)
    if STATS is not None:
        STATS[tier] = STATS.get(tier, 0) + 1

    head = depth_fade(FISH_HEAD[tier], x, y, far)
    body = depth_fade(FISH_BODY[tier], x, y, far)
    tail = depth_fade(FISH_TAIL[tier], x, y, far)

    length = fish_length(i, salt, far)
    shadow = None if far else _shadow_color(x, y)
    if shadow is not None:
        _dash(c, x + 0.6, y + 1.1, dx, dy, 1, shadow, 0.55)
        _dash(c, x + 0.6, y + 1.1, dx, dy, 2, shadow, 0.50)
        _dash(c, x + 0.6, y + 1.1, dx, dy, 3, shadow, 0.42)
        _dash(c, x + 0.6, y + 1.1, dx, dy, length - 1, shadow, 0.34)

    _soft_axis(c, x, y, dx, dy, head, 0.55)
    _dash(c, x, y, dx, dy, 1, body, 1.0)
    _dash(c, x, y, dx, dy, 2, body, 0.96)
    if length >= 4:
        _dash(c, x, y, dx, dy, 3, body, 0.88)
    if length >= 5:
        _dash(c, x, y, dx, dy, 4, body, 0.74)
    if length >= 6:
        _dash(c, x, y, dx, dy, 5, body, 0.60)
    _dash(c, x, y, dx, dy, length - 1, tail, 0.78)
    _dash(c, x, y, dx, dy, length, tail, 0.55)

    if tier >= 2 and not far:
        _dash(c, x - dx + upx, y - dy + upy, dx, dy, 0, head, 0.48)
    if tier >= 3:
        c.blend(int(round(x + upx * 0.5)), int(round(y + upy * 0.5)),
                FISH_HEAD[3], 200)


def depth_fade(color, x, y, far):
    fade = clamp01((y - 128.0) / 96.0) * 0.5
    if far:
        fade = max(fade, 0.45)
    if fade <= 0.01:
        return color
    return mix(color, water_color(int(x) & 383, int(y) & 215), fade)


def _dash(c, x, y, dx, dy, step, color, coverage):
    c.blend(int(round(x - dx * step)), int(round(y - dy * step)),
            color, int(255 * coverage))


def _soft(c, x, y, color, coverage):
    fx = x - math.floor(x)
    fy = y - math.floor(y)
    ix = int(math.floor(x))
    iy = int(math.floor(y))
    a = int(255 * coverage)
    c.blend(ix, iy, color, int(a * (1.0 - fx) * (1.0 - fy)))
    c.blend(ix + 1, iy, color, int(a * fx * (1.0 - fy)))
    c.blend(ix, iy + 1, color, int(a * (1.0 - fx) * fy))
    c.blend(ix + 1, iy + 1, color, int(a * fx * fy))


def _soft_axis(c, x, y, dx, dy, color, coverage):
    """Soft head only along the heading, so the body stays one pixel wide."""
    a = int(255 * coverage * 0.5)
    c.blend(int(round(x - dx * 0.45)), int(round(y - dy * 0.45)), color, a)
    c.blend(int(round(x + dx * 0.45)), int(round(y + dy * 0.45)), color, a)


def light_at(x, y, t):
    a = math.sin(x * 0.030 - y * 0.009 - t * 0.75 + 0.9)
    b = math.sin(x * 0.012 + y * 0.020 - t * 0.31 + 2.2)
    band = max(0.0, 0.72 * a + 0.28 * b) ** 2
    depth = 1.0 - clamp01((y - 24.0) / 176.0)
    return band * (0.30 + 0.70 * depth)


def draw_streams(c, t, far, impact_list):
    for stream in STREAMS:
        salt = stream["salt"]
        count = stream["count"]
        far_ratio = stream["far"]
        for i in range(count):
            if (rand01(i, salt + 9) < far_ratio) != far:
                continue
            x, y, tx, ty, u, heading = stream_state(stream, i, t)
            if not (-10 <= x <= W + 10 and -10 <= y <= H + 10):
                continue
            dx, dy, fk = fear_of(x, y, impact_list)
            x += dx
            y += dy
            ca, sa = math.cos(heading), math.sin(heading)
            rtx = tx * ca - ty * sa
            rty = tx * sa + ty * ca
            draw_fish(c, x, y, rtx, rty, t, i, salt, far, dx, dy, fk, u)


# --------------------------------------------------------------- bird rig

def _rot(points, ang, cx, cy):
    ca, sa = math.cos(ang), math.sin(ang)
    return [(cx + px * ca - py * sa, cy + px * sa + py * ca) for px, py in points]


def _stroke(points, half_width):
    left, right = [], []
    for idx, (x, y) in enumerate(points):
        if idx < len(points) - 1:
            tx, ty = points[idx + 1][0] - x, points[idx + 1][1] - y
        else:
            tx, ty = x - points[idx - 1][0], y - points[idx - 1][1]
        length = math.hypot(tx, ty) or 1.0
        nx, ny = -ty / length, tx / length
        k = idx / max(1, len(points) - 1)
        w = half_width * (1.0 - 0.45 * k)
        left.append((x + nx * w, y + ny * w))
        right.append((x - nx * w, y - ny * w))
    return left + right[::-1]


# side view: slim torpedo body, S-neck raised forward, small head, long bill
BODY = [(8.4, 0.6), (6.8, -2.0), (4.0, -3.2), (0.0, -3.4), (-4.0, -3.0),
        (-7.2, -2.2), (-9.4, -1.0), (-9.4, 1.3), (-7.2, 2.8), (-3.0, 3.6),
        (2.0, 3.8), (6.2, 2.9)]
TAIL = [(-8.6, -1.2), (-18.2, 0.2), (-18.2, 1.5), (-8.6, 2.4)]
WING = [(-6.2, -2.0), (-0.5, -3.0), (3.4, -2.0), (0.2, 1.1), (-4.8, 1.9)]


def draw_bird(c, t, events):
    for local, setup in events:
        if local < 0.0 or local > EVENT_LIFE:
            continue
        x, y, fallback, pose, visible, speed = bird_path(local, setup)
        px, py, _, _, pvisible, _ = bird_path(local - 0.06, setup)
        heading = fallback
        if pvisible:
            mdx, mdy = x - px, y - py
            if math.hypot(mdx, mdy) > 0.6:
                heading = math.atan2(mdy, mdx)

        if setup["kind"] == KIND_DIVE and 0.55 <= local <= 2.4:
            _splash(c, setup["lane"] + 3.0 * setup["dir"], local - 0.55, t)
        _wake(c, t, local, setup)

        if visible:
            _bird_sprite(c, x, y, heading, pose, t, local, setup)


def _splash(c, x, life, t):
    k = clamp01(life / 1.6)
    if k >= 1.0:
        return
    rx = 6.0 + k * 26.0
    for i in range(26):
        a = rand01(i, 121) * TWO_PI
        px = x + math.cos(a) * rx * (0.8 + rand01(i, 122) * 0.4)
        py = 1.0 + math.sin(a) * rx * 0.22
        alpha = int(150 * (1.0 - k) * (0.5 + rand01(i, 123)))
        c.blend(int(px), int(py), BUBBLE_HI, alpha)
    for i in range(18):
        px = x + (rand01(i, 124) - 0.5) * rx * 1.4
        py = 1.0 - rand01(i, 125) * 9.0 * (1.0 - k)
        c.blend(int(px), int(py), GLOW, int(90 * (1.0 - k)))


def _wake(c, t, local, setup):
    for s in range(9):
        tau = local - 0.12 - s * 0.16
        if tau < 0.0:
            continue
        x, y, _, pose, visible, _ = bird_path(tau, setup)
        if not visible:
            continue
        wob = math.sin(s * 2.4 + t * 3.1)
        px = int(x + 2.0 + wob * 1.5)
        py = int(y - 6.0 - s * 0.5 - (t * 4.0 + s * 7.0) % 5.0)
        if h2(s, int(local * 8.0), 131) % 5 != 0:
            c.blend(px, py, BUBBLE, 110)
            if s % 4 == 0:
                c.blend(px, py - 1, BUBBLE_HI, 80)
    for s in range(5):
        tau = local - 0.2 - s * 0.22
        if tau < 0.0:
            continue
        x, y, _, _, visible, _ = bird_path(tau, setup)
        if not visible:
            continue
        c.blend(int(x - 9.0), int(y + 1.0), 0x0B2740, 40)


def _bird_sprite(c, x, y, ang, pose, t, local, setup):
    scale = 1.22
    wing = {"dive": 0.25, "swim": 0.45, "brake": 0.95, "climb": 0.85}[pose]
    wing += 0.12 * math.sin(t * 5.2 + local * 2.0)
    neck_lift = {"dive": -0.25, "swim": 0.35, "brake": 0.75, "climb": 0.55}[pose]
    beak_dip = {"dive": 1.7, "swim": 0.5, "brake": 0.9, "climb": -0.1}[pose]
    tail_lift = {"dive": 0.0, "swim": 0.12, "brake": 0.3, "climb": 0.2}[pose]

    body = [(px * scale, py * scale) for px, py in BODY]
    tail = [(px * scale, (py - tail_lift * (px + 11.0) * 0.16) * scale)
            for px, py in TAIL]

    # S-shaped neck: up from the shoulder, then forward to the head
    neck_pts = [(6.0 * scale, -1.6 * scale),
                (5.8 * scale, (-3.6 - 1.6 * neck_lift) * scale),
                (8.4 * scale, (-5.6 - 2.2 * neck_lift) * scale),
                (11.0 * scale, (-6.6 - 2.4 * neck_lift) * scale)]
    neck = _stroke(neck_pts, 1.3 * scale)
    head_cx = 12.2 * scale
    head_cy = (-7.4 - 2.4 * neck_lift) * scale
    head = []
    for i in range(10):
        a = TWO_PI * i / 10.0
        head.append((head_cx + math.cos(a) * 1.9 * scale,
                     head_cy + math.sin(a) * 1.7 * scale))
    beak = [
        (head_cx + 1.0 * scale, head_cy - 0.9 * scale),
        (head_cx + 5.2 * scale, head_cy + (-0.4 + beak_dip) * scale),
        (head_cx + 5.0 * scale, head_cy + (0.1 + beak_dip) * scale),
        (head_cx + 1.0 * scale, head_cy + 0.4 * scale),
    ]

    parts = [body, tail, neck, head]
    if wing > 0.55:
        blade = [(-2.0 * scale, -3.0 * scale),
                 (-7.5 * scale, (-3.4 + wing * 2.0) * scale),
                 ((-10.0 + wing * 2.0) * scale, (-8.0 - wing * 3.0) * scale),
                 (-4.0 * scale, -6.0 * scale)]
        parts.append(blade)

    # rim light: silhouette shifted one pixel up (screen space, light above)
    for part in parts:
        _fill(c, [(px, py - 1.2) for px, py in _rot(part, ang, x, y)], BIRD_RIM)
    _fill(c, [(px, py - 1.0) for px, py in _rot(beak, ang, x, y)], BIRD_RIM)

    for part in parts:
        _fill(c, _rot(part, ang, x, y), BIRD)
    _fill(c, _rot(beak, ang, x, y), BIRD_BEAK)
    _fill(c, _rot([(px * scale, py * scale) for px, py in WING], ang, x, y),
          BIRD_BELLY)

    ex, ey = _rot([(head_cx + 0.6 * scale, head_cy - 0.7 * scale)],
                  ang, x, y)[0]
    c.blend(int(ex), int(ey), BIRD_EYE, 235)
    fx, fy = _rot([(head_cx + 4.6 * scale,
                    head_cy + (-0.5 + beak_dip) * scale)], ang, x, y)[0]
    c.blend(int(fx), int(fy), BIRD_RIM, 200)

    if pose in ("climb", "brake"):
        for i in range(2):
            a = ((-8.0 - i * 1.2) * scale, (2.6 + i * 0.6) * scale)
            b = ((-13.0 - i * 1.5) * scale, (4.4 + i * 0.8) * scale)
            p0 = _rot([a], ang, x, y)[0]
            p1 = _rot([b], ang, x, y)[0]
            for k in range(4):
                t2 = k / 3.0
                c.put(int(p0[0] + (p1[0] - p0[0]) * t2),
                      int(p0[1] + (p1[1] - p0[1]) * t2), BIRD)


def _fill(c, points, color):
    n = len(points)
    if n < 3:
        return
    ys = [p[1] for p in points]
    y0 = max(0, int(math.floor(min(ys))))
    y1 = min(H - 1, int(math.ceil(max(ys))))
    for y in range(y0, y1 + 1):
        xs = []
        for i in range(n):
            ax, ay = points[i]
            bx, by = points[(i + 1) % n]
            if ay == by:
                continue
            if (ay <= y < by) or (by <= y < ay):
                k = (y - ay) / (by - ay)
                xs.append(ax + (bx - ax) * k)
        if not xs:
            continue
        xs.sort()
        for i in range(0, len(xs) - 1, 2):
            xa = int(math.floor(xs[i] + 0.5))
            xb = int(math.floor(xs[i + 1] + 0.5))
            for x in range(xa, xb):
                c.put(x, y, color)


# --------------------------------------------------------------- background

def draw_rays(c, t):
    ox = 166.0
    rays = ((-0.95, 10.0, 30.0), (-0.62, 7.0, 44.0), (-0.28, 15.0, 34.0),
            (0.08, 9.0, 48.0), (0.46, 6.0, 24.0), (0.78, 11.0, 18.0))
    for i, (slope, half, base_alpha) in enumerate(rays):
        alpha = base_alpha * (0.66 + 0.34 * math.sin(t * 0.31 + i * 1.7))
        length = 150 + i * 10
        for y in range(0, min(H, length)):
            cx = ox + slope * y
            hw = half * (0.55 + y / length * 0.9) * \
                (0.9 + 0.1 * math.sin(t * 0.37 + i))
            x0 = max(0, int(cx - hw))
            x1 = min(W - 1, int(cx + hw))
            fade = (1.0 - y / length) ** 1.3
            for x in range(x0, x1 + 1):
                edge = 1.0 - abs(x - cx) / max(1.0, hw)
                a = alpha * fade * edge * (0.7 + 0.3 * bayer(x, y))
                if a >= 2.0:
                    c.blend(x, y, RAY, int(a))


DEEP_CLUSTERS = (
    (86.0, 168.0, 34.0, 18.0, 1.8),
    (196.0, 198.0, 42.0, 14.0, 2.4),
    (312.0, 168.0, 38.0, 22.0, -1.6),
    (236.0, 146.0, 28.0, 16.0, 1.2),
    (48.0, 118.0, 26.0, 20.0, 2.0),
    (352.0, 102.0, 24.0, 24.0, -2.2),
    (124.0, 74.0, 30.0, 15.0, 1.5),
)


def draw_deep(c, t):
    for i in range(480):
        cluster = i % len(DEEP_CLUSTERS)
        cx, cy, sx, sy, drift = DEEP_CLUSTERS[cluster]
        x = cx + (rand01(i, 111) - 0.5) * sx * 2.0
        y = cy + (rand01(i, 112) - 0.5) * sy * 2.0
        x = (x + t * drift + W + 12) % (W + 24) - 12
        y += math.sin(t * 0.5 + i * 1.7) * 1.4
        if not (0 <= x < W and 0 <= y < H):
            continue
        pick = h2(i, 113) % 10
        color = 0x1D4A72 if pick < 3 else 0x2A5C82 if pick < 7 else 0x3A7096
        c.blend(int(x), int(y), color, 190)
        if pick < 2:
            c.blend(int(x) + 1, int(y), 0x1D4A72, 160)


def draw_motes(c, t):
    for i in range(80):
        speed = 1.2 + rand01(i, 91) * 2.6
        x = (rand01(i, 92) * W + t * (0.3 + rand01(i, 93) * 0.5)) % W
        y = (rand01(i, 94) * H + t * speed * 0.30) % H
        swirl = 1.6 * math.sin(t * 0.25 + i)
        twinkle = 0.35 + 0.65 * abs(math.sin(t * 0.7 + i * 1.3))
        alpha = int(24 + 68 * twinkle)
        c.blend(int(x + swirl), int(y), SNOW, alpha)
        if i % 17 == 0:
            c.blend(int(x + swirl) + 1, int(y), SNOW, alpha // 2)


def draw_surface(c, t):
    for i in range(34):
        base = rand01(i, 101) * W
        y = 1.0 + rand01(i, 102) * 8.0
        drift = (t * (2.0 + rand01(i, 103) * 4.0)) % (W + 40) - 20
        x = int((base + drift) % W)
        length = 3 + int(rand01(i, 104) * 11)
        alpha = int(16 + 30 * (0.5 + 0.5 * math.sin(t * 1.4 + i)))
        for k in range(length):
            c.blend(x + k, int(y + math.sin(k * 0.7 + t + i) * 0.6),
                    GLOW, alpha)


# -------------------------------------------------------------------- scene

WATER = None
PILLARS = None


def prepare():
    global WATER, PILLARS
    if WATER is None:
        WATER = build_water()
    if PILLARS is None:
        PILLARS = build_pillars()


def render(t):
    prepare()
    c = WATER.copy()
    draw_caustics(c, t)
    draw_rays(c, t)
    draw_deep(c, t)

    events = active_events(t)
    impact_list = impacts(t, events)

    draw_streams(c, t, far=True, impact_list=impact_list)
    c.paste(PILLARS)
    draw_streams(c, t, far=False, impact_list=impact_list)
    draw_bird(c, t, events)
    draw_motes(c, t)
    draw_surface(c, t)
    return c


def scrim_alpha(y):
    k = y / max(1.0, H - 1.0)
    if k <= 0.45:
        return SCRIM_TOP + (SCRIM_MID - SCRIM_TOP) * (k / 0.45)
    return SCRIM_MID + (SCRIM_BOTTOM - SCRIM_MID) * ((k - 0.45) / 0.55)


def draw_scene(t):
    """Raw scene, exactly what the Android renderer paints."""
    return render(t).image()


def draw_final(t):
    """Scene as it reaches the viewer: the same scrim the app draws over it."""
    c = render(t)
    for y in range(H):
        a = scrim_alpha(y)
        if a <= 0.0:
            continue
        inv = 1.0 - a
        base = y * W * 3
        for x in range(W):
            j = base + x * 3
            c.rgb[j] = int(c.rgb[j] * inv + SCRIM_COLOR[0] * a)
            c.rgb[j + 1] = int(c.rgb[j + 1] * inv + SCRIM_COLOR[1] * a)
            c.rgb[j + 2] = int(c.rgb[j + 2] * inv + SCRIM_COLOR[2] * a)
    return c.image()


# ------------------------------------------------------------------- output

def upscale(img, scale):
    return img.resize((W * scale, H * scale), Image.NEAREST)


def labelled_sheet(tiles, out_path, cols, scale, title_font):
    labels = 22
    rows = (len(tiles) + cols - 1) // cols
    sheet = Image.new("RGB", (W * scale * cols + 4 * (cols + 1),
                              (H * scale + labels) * rows + 4 * (rows + 1)),
                      (14, 18, 24))
    draw = ImageDraw.Draw(sheet)
    for idx, (img, label) in enumerate(tiles):
        col = idx % cols
        row = idx // cols
        x = 4 + col * (W * scale + 4)
        y = 4 + row * (H * scale + labels + 4)
        sheet.paste(upscale(img, scale), (x, y + labels))
        draw.text((x + 2, y + 3), label, fill=(220, 220, 228), font=title_font)
    sheet.save(out_path)


def first_dive():
    for c in range(0, 12):
        if event_setup(c)["kind"] == KIND_DIVE:
            return c * EVENT_PERIOD + EVENT_START
    return None


def dive_sheet():
    """Frames around the first real dive, picked from the schedule."""
    start = first_dive()
    if start is None:
        return []
    return [(draw_final(start + d), f"{start + d:5.1f}s  {label}")
            for d, label in ((0.35, "the surface breaks"), (1.6, "plunge"),
                             (3.2, "the school parts"), (4.8, "glide"),
                             (6.4, "brake and turn"), (8.6, "climbing out"))]


def main():
    out_dir = sys.argv[1] if len(sys.argv) > 1 else "screenshots/prototype"
    os.makedirs(out_dir, exist_ok=True)
    try:
        font = ImageFont.truetype("arialbd.ttf", 14)
    except OSError:
        font = ImageFont.load_default()

    upscale(draw_final(2.0), 4).save(os.path.join(out_dir, "underwater_hero.png"))

    start = first_dive() or 0.0
    moments = [
        (draw_final(2.0), "calm  the shoal holds its threads"),
        (draw_final(2.0 + 12.0), "calm  a band of light runs through"),
        (draw_final(start + 0.85), "the bird breaks the surface"),
        (draw_final(start + 3.2), "the school opens"),
        (draw_final(start + 6.4), "glide  a hole follows the bird"),
        (draw_final(start + 11.5), "the threads close again"),
    ]
    labelled_sheet(moments, os.path.join(out_dir, "underwater_moments.png"),
                   2, 3, font)

    shimmer = [
        (draw_final(t), f"{t:.1f}s  silver band")
        for t in (12.6, 13.2, 13.8, 14.4)
    ]
    labelled_sheet(shimmer, os.path.join(out_dir, "underwater_shimmer.png"),
                   2, 3, font)

    dives = dive_sheet()
    if dives:
        labelled_sheet(dives, os.path.join(out_dir, "underwater_dive.png"),
                       2, 3, font)
        print("saved:", os.path.join(out_dir, "underwater_dive.png"))

    print("saved:", os.path.join(out_dir, "underwater_hero.png"))
    print("saved:", os.path.join(out_dir, "underwater_moments.png"))
    print("saved:", os.path.join(out_dir, "underwater_shimmer.png"))


if __name__ == "__main__":
    main()

"""Prototype of the Quidditch pitch background scene.

384x216 pixel-art buffer, time-of-day sun/moon cycle and three mini-story
loops. Renders a hero frame plus time-of-day and story contact sheets.
"""

import math
import os
import sys

from PIL import Image, ImageDraw, ImageFont

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from pixel_frame import Frame, W, H, h2, rand01, bayer  # noqa: E402

MONTHS_CYCLE = 240.0
MOON_PHASE = 0.28
FAR_Y = 120
NEAR_Y = 182
CX = 192
PERIOD = 96.0

SKY_KEYS = [
    (0.0, 0x0A1430, 0x141E38, 0x1E2840),
    (4.5, 0x0A1430, 0x141E38, 0x1E2840),
    (5.5, 0x1E2A4E, 0x3A3A5E, 0x8A5A5A),
    (6.5, 0x3E5A86, 0x8A6A7A, 0xE8A070),
    (8.0, 0x4E86B8, 0x8FB8D0, 0xD8E0D8),
    (16.5, 0x4E86B8, 0x8FB8D0, 0xD8E0D8),
    (18.0, 0x5E7A9E, 0xA88A80, 0xF0C080),
    (19.5, 0x3E4E78, 0x8A5E60, 0xE89050),
    (20.5, 0x24304E, 0x3A3A5E, 0x7A4A50),
    (21.5, 0x141E3A, 0x1E2842, 0x2E3450),
    (22.5, 0x0A1430, 0x141E38, 0x1E2840),
    (24.0, 0x0A1430, 0x141E38, 0x1E2840),
]
STAND_WOOD = 0x5A3E26
STAND_DARK = 0x46301C
SEAT = 0x6E4A2E
SEAT_DARK = 0x5E3E26
GRASS_DARK = 0x3A7032
GRASS = 0x4A8A3C
GRASS_LIGHT = 0x569A46
LINE = 0xE8E4D4
GOLD = 0xE8C24A
GOLD_DARK = 0x8A6A20
GOLD_HI = 0xFFE9A0
WOOD = 0x6E4A2E
WOOD_LIGHT = 0x8E6440
WOOD_DARK = 0x3A2414
CROWD_COLORS = [0xA82A38, 0xE8C24A, 0x2E6E46, 0xC8D0D8, 0x3A5A9E, 0xD8B43A]
CROWD_MUTED = [0x2E2E3A, 0x3A3A48, 0x46424E, 0x33303C]

SCARLET = {"k": 0x1A1018, "s": 0xE8B98E, "r": 0xA82A38, "R": 0x7A1A26,
           "g": 0xE8C24A, "b": WOOD, "d": 0x4E3418, "B": 0xC8A868,
           "h": 0x3A2414, "o": 0x2A1A12, "O": 0x4A3424, "t": 0x5A4030,
           "C": 0xB89A58}
GREEN = {"k": 0x101A14, "s": 0xE8B98E, "r": 0x2E6E46, "R": 0x1E4A2E,
         "g": 0xC8D0D8, "b": WOOD, "d": 0x4E3418, "B": 0xC8A868,
         "h": 0x3A2414, "o": 0x2A1A12, "O": 0x4A3424, "t": 0x5A4030,
         "C": 0xB89A58}
SEEKER = {"k": 0x1A1410, "s": 0xE8B98E, "r": 0xE8C24A, "R": 0xA88A28,
          "g": 0xFFFFFF, "b": WOOD, "d": 0x4E3418, "B": 0xC8A868,
          "h": 0x3A2414, "o": 0x2A1A12, "O": 0x4A3424, "t": 0x5A4030,
          "C": 0xB89A58}

RIDER_A = [
    "..............kkk.......",
    ".............khhhk......",
    ".............khsssk.....",
    ".............kskssk.....",
    ".............ksssk......",
    "..........ggkRrrrk......",
    "........ggkRrrrrrrk.....",
    "........gkRrrrrrrrrk....",
    "........kRRrrrrrrrkssk..",
    ".......kRttrrrrrksssk...",
    ".....koOktRRRRrrkssk....",
    "BBBBBBddbbbbbbbbbssbbbbg",
    "BBBBBBdddddddddddddddddd",
    "BBBBBC..................",
    ".BBBC...................",
    "..BB....................",
]

RIDER_B = [
    "..............kkk.......",
    ".............khhhk......",
    ".............khsssk.....",
    ".............kskssk.....",
    ".............ksssk......",
    "..........ggkRrrrk......",
    "........ggkRrrrrrrk.....",
    ".......ggkRrrrrrrrrk....",
    ".......gkRRrrrrrrrkssk..",
    ".......kRttrrrrrksssk...",
    ".....koOktRRRRrrkssk....",
    "BBBBBBddbbbbbbbbbssbbbbg",
    "BBBBBBdddddddddddddddddd",
    "BBBBBC..................",
    ".BBBC...................",
    "..BB....................",
]

CLOUD_SMALL = [
    "..####..",
    ".######.",
    "########",
    ".++++++.",
]

CLOUD_BIG = [
    "...####....",
    ".########..",
    "###########",
    ".+++++++++.",
]

BIRD_UP = [
    "..#...#..",
    "...#.#...",
    ".........",
]

BIRD_DOWN = [
    ".........",
    "...#.#...",
    "..#...#..",
]

LIGHT_KEYS = [
    (0.0, 0x070C18, 150, 200, 0.0),
    (4.5, 0x070C18, 150, 200, 0.0),
    (5.5, 0x0C1420, 125, 150, 0.15),
    (6.5, 0x2A2028, 80, 30, 0.75),
    (7.5, 0x403020, 30, 0, 0.30),
    (9.0, 0x000000, 0, 0, 0.0),
    (16.5, 0x000000, 0, 0, 0.0),
    (18.0, 0x3A2018, 30, 0, 0.5),
    (19.5, 0x402018, 55, 25, 0.9),
    (20.5, 0x201822, 95, 90, 0.5),
    (21.5, 0x0A1220, 130, 150, 0.1),
    (22.5, 0x070C18, 150, 200, 0.0),
    (24.0, 0x070C18, 150, 200, 0.0),
]


def lerp(a, b, t):
    return a + (b - a) * t


def mix(c1, c2, t):
    t = max(0.0, min(1.0, t))
    r = int(lerp((c1 >> 16) & 255, (c2 >> 16) & 255, t))
    g = int(lerp((c1 >> 8) & 255, (c2 >> 8) & 255, t))
    b = int(lerp(c1 & 255, c2 & 255, t))
    return (r << 16) | (g << 8) | b


def sky_colors(hour):
    h = hour % 24.0
    for i in range(len(SKY_KEYS) - 1):
        if SKY_KEYS[i][0] <= h <= SKY_KEYS[i + 1][0]:
            h0, t0, m0, b0 = SKY_KEYS[i]
            h1, t1, m1, b1 = SKY_KEYS[i + 1]
            k = (h - h0) / (h1 - h0) if h1 > h0 else 0.0
            return mix(t0, t1, k), mix(m0, m1, k), mix(b0, b1, k)
    return SKY_KEYS[0][1], SKY_KEYS[0][2], SKY_KEYS[0][3]


def light_at(hour):
    h = hour % 24.0
    for i in range(len(LIGHT_KEYS) - 1):
        if LIGHT_KEYS[i][0] <= h <= LIGHT_KEYS[i + 1][0]:
            h0, gc0, ga0, st0, wm0 = LIGHT_KEYS[i]
            h1, gc1, ga1, st1, wm1 = LIGHT_KEYS[i + 1]
            k = (h - h0) / (h1 - h0) if h1 > h0 else 0.0
            return {
                "ground_tint": mix(gc0, gc1, k),
                "ground_alpha": lerp(ga0, ga1, k),
                "stars": lerp(st0, st1, k),
                "warmth": lerp(wm0, wm1, k),
            }
    return {"ground_tint": 0, "ground_alpha": 0, "stars": 0, "warmth": 0.0}


def sun_state(hour):
    t = (hour - 5.5) / 15.0
    if t < 0.0 or t > 1.0:
        return None
    x = -50 + (W + 100) * t
    y = 158 - math.sin(math.pi * t) * 128
    low = 1.0 - 4.0 * (t - 0.5) ** 2
    edge = min(1.0, t / 0.02, (1.0 - t) / 0.02)
    return x, y, max(0.0, edge), max(0.0, min(1.0, low))


def moon_state(hour):
    t = ((hour - 19.0) % 24.0) / 12.0
    if t > 1.0:
        return None
    x = -50 + (W + 100) * t
    y = 152 - math.sin(math.pi * t) * 122
    edge = min(1.0, t / 0.02, (1.0 - t) / 0.02)
    return x, y, max(0.0, edge)


def draw_sky(f, hour):
    top, mid, horizon = sky_colors(hour)
    for y in range(FAR_Y + 6):
        v = y / float(FAR_Y)
        if v < 0.55:
            color = mix(top, mid, v / 0.55)
        else:
            color = mix(mid, horizon, (v - 0.55) / 0.45)
        f.rect(0, y, W, 1, color)


def draw_hills(f):
    for x in range(W):
        top = 112 + int(3 * math.sin(x * 0.03)) + int(2 * math.sin(x * 0.011 + 2))
        f.rect(x, top, 1, FAR_Y + 6 - top, 0x4E6656)
        f.rect(x, top, 1, 2, 0x5E7A66)


def draw_castle(f):
    base_y = 106
    f.rect(126, base_y - 8, 104, 8, 0x3E5062)
    towers = [(132, 12, 24, False), (150, 16, 40, True),
              (176, 26, 52, False), (206, 14, 38, True), (224, 10, 26, True)]
    for x, w, h, spire in towers:
        top = base_y - h
        f.rect(x, top, w, h, 0x3E5062)
        f.rect(x, top, 1, h, 0x4A5E72)
        f.rect(x + w - 1, top, 1, h, 0x33445A)
        if spire:
            roof_h = 12
            for y in range(top - roof_h, top):
                half = (y - (top - roof_h)) * (w // 2 + 2) // roof_h
                f.rect(x + w // 2 - half, y, half * 2 + 1, 1, 0x2E3E50)
            f.rect(x + w // 2, top - roof_h - 4, 1, 4, 0x2E3E50)
            f.rect(x + w // 2, top - roof_h - 4, 4, 2, 0x4A5E72)
        else:
            for bx in range(x, x + w, 3):
                f.rect(bx, top - 2, 2, 3, 0x3E5062)
        for k in range(2):
            wy = top + 6 + k * 9
            if wy < base_y - 2 and h2(x, k) % 3 != 2:
                f.px(x + w // 2 - 2, wy, 0xC8A85A)
                f.px(x + w // 2 + 2, wy, 0xC8A85A)
    f.rect(158, base_y - 5, 52, 5, 0x33445A)
    f.rect(158, base_y - 5, 52, 1, 0x425468)
    for x in range(162, 208, 9):
        f.rect(x, base_y - 4, 3, 4, 0x3E5062)

    clock_x, clock_w, clock_top, clock_h = 238, 20, 56, 50
    f.rect(clock_x, clock_top, clock_w, clock_h, 0x3E5062)
    f.rect(clock_x, clock_top, 1, clock_h, 0x4A5E72)
    f.rect(clock_x + clock_w - 1, clock_top, 1, clock_h, 0x33445A)
    for bx in range(clock_x, clock_x + clock_w, 4):
        f.rect(bx, clock_top - 2, 2, 3, 0x3E5062)
    cxc, cyc, r = clock_x + clock_w // 2, clock_top + 15, 6
    for dy in range(-r, r + 1):
        for dx in range(-r, r + 1):
            d = (dx * dx + dy * dy) ** 0.5
            if d <= r:
                f.px(cxc + dx, cyc + dy, 0xE4DCC8 if d < r - 1 else 0x8E8676)
    f.rect(cxc, cyc - 3, 1, 5, 0x2A2A34)
    f.rect(cxc, cyc, 3, 1, 0x2A2A34)


def draw_stand(f):
    f.rect(0, 96, W, FAR_Y - 96 + 4, STAND_DARK)
    for row in range(5):
        y = 97 + row * 5
        f.rect(0, y, W, 4, SEAT if row % 2 == 0 else SEAT_DARK)
        f.rect(0, y, W, 1, 0x7A5434 if row % 2 == 0 else 0x6A4628)
        for x in range(1 + (row % 2), W, 3):
            h = h2(x, row, 3)
            if h % 4 == 0:
                continue
            body = CROWD_COLORS[h % len(CROWD_COLORS)] if h % 6 == 0 else CROWD_MUTED[h % len(CROWD_MUTED)]
            f.px(x, y + 2, body)
            if h % 3 == 0:
                f.px(x, y + 1, 0xC8A882)
    f.rect(0, 94, W, 2, WOOD_DARK)
    f.rect(0, 94, W, 1, WOOD_LIGHT)
    for x in range(34, W, 78):
        f.rect(x, 96, 4, 26, STAND_DARK)
        f.rect(x + 2, 96, 1, 26, 0x2A1C10)
    for x in range(0, W, 38):
        f.rect(x, 96, 2, 26, 0x3E2A18)
    for x in range(11, W, 24):
        color = CROWD_COLORS[(x // 24) % len(CROWD_COLORS)]
        f.rect(x, 91, 1, 3, WOOD_DARK)
        f.rect(x + 1, 91, 3, 2, color)
        f.rect(x + 2, 92, 1, 1, color)

    for bx, bmain, btrim in [(94, 0xA82A38, 0xE8C24A), (276, 0x2E6E46, 0xC8D0D8)]:
        f.rect(bx - 1, 99, 14, 2, 0x2A1A0E)
        for i in range(16):
            cut = max(0, (i - 11) * 2)
            f.rect(bx, 101 + i, max(1, 12 - cut), 1, bmain)
        f.rect(bx, 101, 12, 1, btrim)
        f.rect(bx, 101, 1, 11, btrim)
        f.rect(bx + 11, 101, 1, 11, btrim)
        f.rect(bx + 4, 105, 5, 5, btrim)
        f.rect(bx + 5, 106, 3, 3, bmain)


def draw_tower(f, x0, x1, roof_color, t, phase):
    cx = (x0 + x1) // 2
    f.rect(x0, 66, x1 - x0, FAR_Y - 66, 0x4E4032)
    f.rect(x0, 66, 2, FAR_Y - 66, 0x645442)
    f.rect(x1 - 2, 66, 2, FAR_Y - 66, 0x3A2E1E)
    for y in range(72, FAR_Y, 8):
        f.rect(x0, y, x1 - x0, 1, 0x42341F)
    for k in range(3):
        f.rect(cx - 5, 72 + k * 13, 3, 7, 0x2A2018)
        f.px(cx - 4, 74 + k * 13, 0xC8A85A)

    roof_light = 0xC85A5E if roof_color == 0xA82A38 else 0x6A9A82
    roof_dark = 0x6E1420 if roof_color == 0xA82A38 else 0x14301E
    for y in range(44, 67):
        half = (y - 44) * (x1 - x0 + 8) // 44
        f.rect(cx - half // 2 - 1, y, half + 2, 1, 0x24303E)
        f.rect(cx - half // 2, y, half, 1, roof_color)
        f.rect(cx - half // 2, y, 1, 1, roof_light)
        f.rect(cx + half // 2 - 1, y, 1, 1, roof_dark)
    f.rect(x0 - 2, 66, (x1 - x0) + 4, 2, 0x3E2E1C)

    f.rect(cx, 30, 2, 15, 0x2A2A34)
    wave = int(t * 3 + phase) % 2
    flag_main = 0xE8C24A if roof_color == 0xA82A38 else 0xC8D0D8
    for i in range(5):
        off = wave if i % 2 == 0 else 0
        f.rect(cx + 2 + off, 31 + i, 9 - i, 1, flag_main)

    f.rect(x0 + 7, 76, x1 - x0 - 14, 20, 0x3E2A18)
    f.rect(x0 + 7, 76, x1 - x0 - 14, 1, WOOD_LIGHT)
    bmain = 0xA82A38 if roof_color == 0xA82A38 else 0x2E6E46
    btrim = 0xE8C24A if bmain == 0xA82A38 else 0xC8D0D8
    bw = x1 - x0 - 18
    for i in range(16):
        cut = max(0, (i - 11) * 2)
        f.rect(x0 + 9, 79 + i, max(1, bw - cut), 1, bmain)
    f.rect(x0 + 9, 79, 1, 12, btrim)
    f.rect(x0 + 9 + bw - 1, 79, 1, 12, btrim)
    f.rect(cx - 3, 83, 7, 7, btrim)
    f.rect(cx - 2, 84, 5, 5, bmain)
    f.px(cx, 85, btrim)


def half_at(y):
    t = (y - FAR_Y) / float(NEAR_Y - FAR_Y)
    return 120 + int(120 * t)


def pitch_point(x_near, y):
    return int(CX + (x_near - CX) * half_at(y) / 240.0)


def draw_pitch(f):
    f.rect(0, FAR_Y, W, NEAR_Y - FAR_Y + 2, GRASS)
    rows = NEAR_Y - FAR_Y
    for y in range(FAR_Y, NEAR_Y + 2):
        t = (y - FAR_Y) / float(rows)
        f.rect(0, y, W, 1, mix(GRASS_DARK, GRASS_LIGHT, t))
    for i in range(-2, 15):
        xn = i * 34
        color = GRASS if i % 2 == 0 else GRASS_LIGHT
        for y in range(FAR_Y, NEAR_Y + 2):
            t = (y - FAR_Y) / float(rows)
            x0 = pitch_point(xn, y)
            x1 = pitch_point(xn + 30, y)
            f.rect(x0, y, max(1, x1 - x0), 1, mix(GRASS_DARK, color, 0.30 + t * 0.70))
    for i in range(34):
        gx = h2(i, 4) % W
        gy = FAR_Y + 6 + h2(i, 5) % (rows - 8)
        f.rect(gx, gy, 2, 1, GRASS_DARK, 120)
        f.px(gx, gy - 1, GRASS_LIGHT, 90)
    for y in range(FAR_Y, NEAR_Y + 2):
        half = half_at(y)
        f.px(CX - half, y, LINE)
        f.px(CX + half - 1, y, LINE)
    f.rect(0, FAR_Y, W, 1, LINE)
    f.rect(0, NEAR_Y, W, 1, LINE)
    f.rect(0, FAR_Y + 30, W, 1, LINE)
    for a in range(0, 360, 2):
        x = CX + int(28 * math.cos(a * math.pi / 180))
        y = 150 + int(9 * math.sin(a * math.pi / 180))
        if FAR_Y < y < NEAR_Y:
            f.px(x, y, LINE)
    for side in (-1, 1):
        hx = CX + side * 120
        for y in range(FAR_Y + 4, FAR_Y + 44):
            f.px(pitch_point(hx - 24, y), y, LINE)
            f.px(pitch_point(hx + 24, y), y, LINE)
        f.rect(pitch_point(hx - 24, FAR_Y + 44), FAR_Y + 44,
               max(1, pitch_point(hx + 24, FAR_Y + 44) - pitch_point(hx - 24, FAR_Y + 44)), 1, LINE)


def draw_ring(f, x, y, r):
    for a in range(0, 360, 4):
        px = x + int(r * math.cos(a * math.pi / 180))
        py = y + int(r * 0.8 * math.sin(a * math.pi / 180))
        f.px(px, py, GOLD)
        if py > y:
            f.px(px, py + 1, GOLD_DARK)
            f.px(px, py + 2, GOLD_DARK, 120)
        elif py < y:
            f.px(px, py, GOLD_HI)
    f.px(x - r + 2, y - r // 2, GOLD_HI)


def draw_hoops_end(f, cx):
    base_y = 152
    specs = [(-11, 50), (0, 62), (11, 55)]
    for off, height in specs:
        x = cx + off
        top = base_y - height
        f.rect(x, top, 2, height, 0x5A3E26)
        f.rect(x, top, 1, height, 0x7A5434)
        f.rect(x - 2, base_y - 2, 6, 3, 0x3E2A18)
        f.rect(x - 5, base_y + 1, 12, 1, 0x2E5628, 150)
        draw_ring(f, x + 1, top - 5, 5)
        f.rect(x + 1, top - 1, 1, 2, GOLD_DARK)


def draw_railing(f, t):
    f.rect(0, NEAR_Y + 2, W, 6, WOOD_DARK)
    f.rect(0, NEAR_Y + 2, W, 2, WOOD)
    f.rect(0, NEAR_Y + 4, W, 1, 0x2A1A0E)
    for x in range(8, W, 42):
        f.rect(x, NEAR_Y + 2, 5, H - NEAR_Y - 2, 0x3E2A18)
        f.rect(x, NEAR_Y + 2, 2, H - NEAR_Y - 2, WOOD_LIGHT)
        f.rect(x + 2, NEAR_Y + 2, 1, H - NEAR_Y - 2, 0x2A1A0E)
    f.rect(0, NEAR_Y + 14, W, 4, 0x3E2A18)
    f.rect(0, NEAR_Y + 14, W, 1, WOOD)
    for x in range(0, W, 42):
        f.rect(x + 2, NEAR_Y + 18, 1, H - NEAR_Y - 18, 0x2A1A0E)

    for i, (bx, main, trim) in enumerate([(150, 0xA82A38, 0xE8C24A),
                                          (192, 0x2E6E46, 0xC8D0D8),
                                          (234, 0x3A5A9E, 0xD8B43A)]):
        sway = int(math.sin(t * 0.6 + i) * 1.2)
        f.rect(bx - 1, NEAR_Y + 2, 3, 3, WOOD_DARK)
        for yy in range(20):
            cut = max(0, (yy - 14) * 2)
            f.rect(bx + sway, NEAR_Y + 5 + yy, 16 - cut, 1, main)
            f.rect(bx + sway, NEAR_Y + 5 + yy, 1, 1, trim)
            f.rect(bx + sway + 15 - cut, NEAR_Y + 5 + yy, 1, 1, trim)
        f.rect(bx + 5 + sway, NEAR_Y + 10, 6, 6, trim)
        f.rect(bx + 6 + sway, NEAR_Y + 11, 4, 4, main)

    draw_silhouette(f, 30, H + 6, 0xE8C24A)
    draw_silhouette(f, 352, H + 6, 0xA82A38)


def draw_silhouette(f, cx, bottom, scarf):
    head_y = bottom - 30
    for dy in range(-5, 6):
        half = int((26 - dy * dy) ** 0.5)
        f.rect(cx - half, head_y + dy, half * 2, 1, 0x0A0A10)
    f.rect(cx - 2, head_y + 5, 4, 6, 0x0A0A10)
    for dy in range(0, 16):
        half = 9 + dy * 2
        f.rect(cx - half, bottom - 14 + dy, half * 2, 1, 0x0A0A10)
    f.rect(cx - 7, head_y + 9, 14, 3, scarf)
    f.px(cx - 1, head_y + 1, 0x2A2A34)


def draw_clouds(f, t, hour):
    horizon = sky_colors(hour)[2]
    core = mix(0xF0E8DC, horizon, 0.45)
    shade = mix(0xD0C4B0, horizon, 0.55)
    clouds = [
        (CLOUD_BIG, 30, 26, 0.7),
        (CLOUD_SMALL, 120, 46, 1.1),
        (CLOUD_BIG, 210, 18, 0.5),
        (CLOUD_SMALL, 300, 54, 1.3),
    ]
    for rows, base_x, y, speed in clouds:
        span = W + 60
        x = int((base_x + t * speed * 4) % span) - 30
        f.sprite(rows, {"#": core, "+": shade}, x, y)


def draw_birds(f, t, hour):
    color = mix(0x3A4A58, sky_colors(hour)[2], 0.4)
    for i in range(3):
        bx = int((70 + i * 64 + t * 6 + i * 7) % (W + 30)) - 15
        by = 40 + (i * 11) % 26 + int(2 * math.sin(t * 2 + i))
        rows = BIRD_UP if int(t * 6 + i) % 2 == 0 else BIRD_DOWN
        f.sprite(rows, {"#": color}, bx, by)


def draw_stars(f, t, stars):
    if stars <= 0:
        return
    for i in range(80):
        sx = h2(i, 1) % W
        sy = 4 + h2(i, 2) % 86
        twinkle = 0.55 + 0.45 * math.sin(t * 1.7 + i * 1.3)
        a = int(stars * twinkle)
        if a <= 0:
            continue
        f.px(sx, sy, 0xD8E0F0, a)
        if i % 10 == 0 and a > 100:
            for ox, oy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                f.px(sx + ox, sy + oy, 0xE8EEF8, a // 2)
        elif i % 7 == 0 and a > 90:
            f.px(sx + 1, sy, 0xB8C4E0, a // 2)
            f.px(sx, sy + 1, 0xB8C4E0, a // 2)


def draw_sun(f, sun):
    x, y, vis, low = sun
    core = mix(0xFFF6D8, 0xFFB44E, 1.0 - low)
    rim = mix(0xFFE4A0, 0xF09030, 1.0 - low)
    f.glow(x, y, 20, 18, 0xE8A050, 0.08 * vis, 11)
    f.glow(x, y, 11, 10, 0xF0C070, 0.11 * vis, 12)
    for dy in range(-8, 9):
        for dx in range(-8, 9):
            d = (dx * dx + dy * dy) ** 0.5
            if d <= 6:
                f.px(x + dx, y + dy, core, 255 * vis)
            elif d <= 8 and (dx + dy) % 2 == 0:
                f.px(x + dx, y + dy, rim, 255 * vis)


def moon_body(dx, dy):
    if dx in (-6, -5) and dy == -6:
        return 0xF8F8F8
    if dx == -7 and dy == -5:
        return 0xF8F8F8
    if -5 <= dx <= -3 and -3 <= dy <= -2:
        return 0xAC7C00
    if 2 <= dx <= 3 and 1 <= dy <= 3:
        return 0xAC7C00
    if -2 <= dx <= -1 and dy == 5:
        return 0xAC7C00
    if dx == 4 and dy == -4:
        return 0xAC7C00
    if dx == -6 and dy == 1:
        return 0xAC7C00
    return 0xFCE0A8


def draw_moon(f, moon, phase=MOON_PHASE):
    x, y, vis = moon
    a = int(255 * vis)
    r = 11
    halo = r + 6
    k = math.cos(phase * 2 * math.pi)
    waxing = phase < 0.5
    glow = 0.15 + (1.0 - k) * 0.5 * 0.45
    for dy in range(-halo, halo + 1):
        for dx in range(-halo, halo + 1):
            dist = math.hypot(dx, dy)
            threshold = bayer(dx + int(x), dy + int(y))
            if dist > r:
                fall = 1.0 - (dist - r) / (halo - r)
                if fall > 0 and threshold < fall * glow:
                    f.px(x + dx, y + dy, 0x9878F8, a)
                continue
            half = math.sqrt(max(0.0, r * r - dy * dy))
            lit = dx >= k * half if waxing else dx <= -k * half
            if lit:
                if dist > r - 1.5 and threshold >= 0.6:
                    continue
                f.px(x + dx, y + dy, moon_body(dx, dy), a)
            elif threshold < 0.45:
                f.px(x + dx, y + dy, 0x281060, a)


def scenario_at(t):
    p = t % 240.0
    if 90.0 <= p < 108.0:
        return "crowd", (p - 90.0) / 18.0
    if 135.0 <= p < 160.0:
        return "dementors", (p - 135.0) / 25.0
    if 200.0 <= p < 210.0:
        return "owl", (p - 200.0) / 10.0
    return "match", 0.0


def draw_front_crowd(f, t, duck):
    robes = [0xA82A38, 0xE8C24A, 0x2E6E46, 0xC8D0D8, 0x3A5A9E, 0xD8B43A]
    for i in range(10):
        x = 16 + i * 36
        robe = robes[i % len(robes)]
        ground_y = 121 if not duck else 124
        f.rect(x, ground_y - 9, 4, 4, 0xC8A882)
        f.rect(x, ground_y - 9, 4, 1, 0x2A2018)
        f.rect(x - 1, ground_y - 5, 6, 5, robe)
        f.rect(x - 1, ground_y - 5, 6, 1, mix(robe, 0xFFFFFF, 0.25))
        if not duck and int(t * 2 + i) % 3 != 0:
            f.px(x - 2, ground_y - 6, robe)
            f.px(x + 5, ground_y - 6, robe)
            f.px(x - 2, ground_y - 7, 0xC8A882)
            f.px(x + 5, ground_y - 7, 0xC8A882)
    f.rect(98, 104, 9, 6, 0xA82A38)
    f.rect(99, 105, 7, 4, 0xE8C24A)
    f.rect(102, 104, 1, 6, 0x7A1A26)


FAN_ROBES = [0xA82A38, 0x2E6E46, 0x3A5A9E, 0xE8C24A, 0x5A3E8E, 0x2E6E46, 0xA82A38]
FAN_STARTS = [-30, 410, -45, 420, -25, 415, -60]


def draw_fans(f, t, phase):
    ease = phase * phase * (3 - 2 * phase)
    targets = [150, 165, 180, 195, 210, 225, 240]
    for i, tx in enumerate(targets):
        x = int(FAN_STARTS[i] + (tx - FAN_STARTS[i]) * ease)
        y = 174 + (i % 3)
        robe = FAN_ROBES[i % len(FAN_ROBES)]
        f.rect(x, y - 8, 4, 4, 0xC8A882)
        f.rect(x, y - 8, 4, 1, 0x2A2018)
        f.rect(x - 1, y - 4, 6, 5, robe)
        f.rect(x - 1, y - 4, 6, 1, mix(robe, 0xFFFFFF, 0.25))
        f.rect(x, y + 1, 2, 2, 0x2A2A34)
        f.rect(x + 3, y + 1, 1, 2, 0x2A2A34)
        if i == 3:
            f.rect(x + 5, y - 14, 1, 10, WOOD_DARK)
            f.rect(x + 5, y - 14, 8, 5, robe)
            f.px(x + 12, y - 13, mix(robe, 0xFFFFFF, 0.3))
        else:
            f.px(x - 2, y - 5, robe)
            f.px(x + 5, y - 5, robe)


DEMENTOR_OUTLINE = 0x06090F
DEMENTOR_ROBE = 0x232C3B
DEMENTOR_SHADOW = 0x141B26
DEMENTOR_RIM = 0x46566C
DEMENTOR_VOID = 0x03050A
DEMENTOR_BONE = 0x9AA9B7
DEMENTOR_BONE_HI = 0xC9D6DE

DEMENTOR_HOOD_HALF = [1, 2, 3, 4, 5, 6, 7, 7, 8, 8, 8, 8, 8, 8, 8, 8, 7, 6, 5]
DEMENTOR_OPENING_HALF = [0, 0, 0, 0, 0, 0, 2, 3, 4, 4, 4, 4, 4, 4, 4, 3, 2, 0, 0]
DEMENTOR_BODY_HALF = [6, 7, 8, 9, 10, 9, 8, 8, 7, 7, 7, 8, 8, 9, 9, 10, 10, 10,
                      10, 10, 10, 9, 9]


def dementor_sway(t, phase, row):
    amount = max(0.0, (row - 18) / 22.0)
    return int(round(math.sin(t * 1.1 + phase + row * 0.06) * amount * 2.0))


def draw_dementor(f, cx, top, t, phase=0.0):
    dx = int(round(math.sin(t * 0.7 + phase) * 0.4))
    for row, half in enumerate(DEMENTOR_HOOD_HALF):
        left = cx - half + dx
        right = cx + half + dx
        for x in range(left, right + 1):
            if x in (left, right):
                color = DEMENTOR_OUTLINE
            elif x == left + 1 and 4 <= row <= 7:
                color = DEMENTOR_RIM
            elif x == cx + 3 + dx and 5 <= row <= 7:
                color = DEMENTOR_SHADOW
            else:
                color = DEMENTOR_ROBE
            f.px(x, top + row, color)
        opening = DEMENTOR_OPENING_HALF[row]
        if opening > 0:
            f.rect(cx - opening + dx, top + row, opening * 2 + 1, 1, DEMENTOR_VOID)

    for index, half in enumerate(DEMENTOR_BODY_HALF):
        row = 18 + index
        dx = dementor_sway(t, phase, row)
        left = cx - half + dx
        right = cx + half + dx
        for x in range(left, right + 1):
            if x in (left, right):
                color = DEMENTOR_OUTLINE
            elif x == left + 1 and 20 <= row <= 24:
                color = DEMENTOR_RIM
            else:
                color = DEMENTOR_ROBE
            f.px(x, top + row, color)

    hand_spans = {
        29: ((-11, -9), (9, 11)),
        30: ((-11, -9), (9, 11)),
        31: ((-11, -11), (-9, -9), (9, 9), (11, 11)),
        32: ((-11, -11), (-9, -9), (9, 9), (11, 11)),
        33: ((-10, -10), (10, 10)),
    }
    for row, spans in hand_spans.items():
        dx = dementor_sway(t, phase, row)
        for lo, hi in spans:
            for x in range(cx + lo + dx, cx + hi + dx + 1):
                color = DEMENTOR_BONE_HI if (x + row) % 4 == 0 else DEMENTOR_BONE
                f.px(x, top + row, color)

    for row in range(23, 41):
        half = DEMENTOR_BODY_HALF[row - 18]
        dx = dementor_sway(t, phase, row)
        for local in (16 - half, 14):
            if h2(local, row, 11) % 3 != 0:
                f.px(cx + local - 13 + dx, top + row, DEMENTOR_RIM)

    dx = dementor_sway(t, phase, 40)
    for local in range(3, 24):
        end = 41 + h2(local, 1, 17) % 7
        for row in range(41, end + 1):
            color = DEMENTOR_OUTLINE if h2(local, row, 19) % 5 == 0 else DEMENTOR_SHADOW
            f.px(cx + local - 13 + dx, top + row, color)
    for i in range(5):
        local = 4 + h2(i, 2, 21) % 19
        row = 44 + h2(i, 3, 23) % 6
        drift = int(math.sin(t + i))
        f.px(cx + local - 13 + dx + drift, top + row, DEMENTOR_SHADOW)


def draw_dementor_mist(f, cx, top, t, index):
    for k in range(5):
        x = (cx - 14 + h2(k, index, 140) % 28 +
             int(math.sin(t * 0.8 + k * 1.7 + index) * 3))
        y = top + 30 + h2(k, index, 141) % 16
        length = 1 + h2(k, index, 142) % 3
        f.rect(x, y, length, 1, 0x8A9AB0, 18 + h2(k, index, 143) % 14)


def draw_dementors(f, t, phase):
    for i, base in enumerate((82, 192, 302)):
        cx = base + int(math.sin(t * 0.37 + i * 1.9) * 8)
        top = 64 + int(math.sin(t * 0.55 + i * 1.3) * 5) + i * 2
        draw_dementor_mist(f, cx, top, t, i)
        draw_dementor(f, cx, top, t, i * 2.1)


OWL_A = [
    "..k.k..",
    "kkkkkkk",
    "kbkkkbk",
    "kkkkkkk",
    ".kkkkk.",
    "..k.k..",
]

OWL_B = [
    ".k...k.",
    "kkkkkkk",
    "kbkkkbk",
    "kkkkkkk",
    "kkkkkkk",
    "..k.k..",
]


def draw_owl(f, t, phase):
    x = int(-20 + (W + 40) * phase)
    y = 34 + int(math.sin(phase * math.pi * 2) * 8)
    wing = OWL_A if int(t * 8) % 2 == 0 else OWL_B
    f.sprite(wing, {"k": 0x6A5238, "b": 0xE8C24A}, x, y)
    f.px(x + 7, y + 2, 0xE8E0D0)
    f.px(x + 8, y + 3, 0xD8D0C0)
    f.px(x + 9, y + 3, 0xC8C0B0)


def draw_horizon_glow(f, sun, warmth):
    if warmth <= 0:
        return
    sx = sun[0] if sun is not None else CX
    color = mix(0xE8B070, 0xF08040, max(0.0, min(1.0, warmth)))
    for y in range(74, 96):
        edge = 1.0 - abs(y - 88) / 12.0
        if edge <= 0:
            continue
        for x in range(W):
            falloff = max(0.0, 1.0 - abs(x - sx) / 210.0)
            strength = warmth * 0.34 * edge * (0.22 + 0.78 * falloff)
            if strength > rand01(x, y, 71):
                f.px(x, y, color, 190)


def rider_positions(t):
    phase = t % PERIOD
    if 64 <= phase < 92:
        k = (phase - 64) / 28.0
        ease = k * k * (3 - 2 * k)
        snitch = snitch_pos(t, chase=True)
        base_x = 140 + 95 * math.sin(t * 0.17 + 0.5)
        base_y = 52 + 10 * math.sin(t * 0.33)
        seeker = (base_x + (snitch[0] - 8 - base_x) * ease,
                  base_y + (snitch[1] - 10 - base_y) * ease)
    else:
        seeker = (140 + 95 * math.sin(t * 0.17 + 0.5),
                  52 + 10 * math.sin(t * 0.33))
    chaser_a = (110 + 100 * math.sin(t * 0.21 + 1.2),
                78 + 10 * math.sin(t * 0.47))
    chaser_b = (232 + 86 * math.sin(t * 0.19 + 3.0),
                88 + 9 * math.sin(t * 0.44 + 1.0))
    chaser_c = (280 + 70 * math.sin(t * 0.25 + 4.5),
                72 + 8 * math.sin(t * 0.6))
    beater = (86 + 74 * math.sin(t * 0.21 + 2.2),
              62 + 8 * math.sin(t * 0.37))
    return {"seeker": seeker, "a": chaser_a, "b": chaser_b,
            "c": chaser_c, "beater": beater}


def snitch_pos(t, chase=False):
    w = 2.6 if chase else 1.2
    x = 210 + 46 * math.sin(t * 1.1 * w) + 12 * math.sin(t * 2.9 * w)
    y = 62 + 14 * math.sin(t * 1.7 * w) + 5 * math.sin(t * 4.3 * w)
    return (x, y)


def bludger_positions(t, chaser):
    phase = t % PERIOD
    b1 = (200 + 110 * math.sin(t * 0.5 + 1.2), 80 + 18 * math.sin(t * 0.9))
    b2 = (170 + 95 * math.sin(t * 0.43 + 4.0), 58 + 14 * math.sin(t * 0.7 + 2))
    if 32 <= phase < 64:
        k = (phase - 32) / 32.0
        ease = k * k * (3 - 2 * k)
        target_x = chaser[0] + 16
        target_y = chaser[1] + 6
        b1 = (b1[0] + (target_x - b1[0]) * ease, b1[1] + (target_y - b1[1]) * ease)
    return b1, b2


def rider_hand(x, y, vx):
    return x + (19 if vx >= 0 else 4), y + 8


def draw_rider(f, x, y, vx, palette, t, idx):
    mirror = vx < 0
    art = (RIDER_A, RIDER_B)[int(t * 7 + idx) % 2]
    if mirror:
        art = [line[::-1] for line in art]
    f.sprite(art, palette, int(x), int(y))
    trail_dir = -1 if vx >= 0 else 1
    base = 4 if trail_dir < 0 else 20
    for k in range(1, 4):
        f.px(int(x) + base + trail_dir * k * 2,
             int(y) + 10 + k // 2, palette["r"], 110 - k * 25)


def draw_players(f, t, scare=0.0):
    pos = rider_positions(t)
    phase = t % PERIOD
    shift = -10.0 * scare
    wobble = 1.5 * scare
    v_seek = math.cos(t * 0.17) * 0.17
    v_a = math.cos(t * 0.21 + 1.2) * 0.21
    v_b = math.cos(t * 0.19 + 3.0) * 0.19
    v_c = math.cos(t * 0.25 + 4.5) * 0.25
    v_beater = math.cos(t * 0.21 + 2.2) * 0.21

    for key, palette, v, idx in [("beater", GREEN, v_beater, 1),
                                 ("c", GREEN, v_c, 2),
                                 ("b", SCARLET, v_b, 3),
                                 ("a", SCARLET, v_a, 4)]:
        draw_rider(f, pos[key][0] + math.sin(t * 7 + idx) * wobble,
                   pos[key][1] + shift, v, palette, t, idx)
    if phase < 64 or phase >= 92:
        draw_rider(f, pos["seeker"][0] + math.sin(t * 6) * wobble,
                   pos["seeker"][1] + shift, v_seek, SEEKER, t, 0)

    b1, b2 = bludger_positions(t, pos["a"])
    for bx, by in (b1, b2):
        f.rect(int(bx), int(by), 3, 3, 0x22222A)
        f.px(int(bx), int(by), 0x44444E)
        f.px(int(bx) - 2, int(by) - 1, 0x2A2A32, 120)
        f.px(int(bx) - 4, int(by) - 1, 0x2A2A32, 70)

    local = (phase - 2) % 6
    a_x = pos["a"][0] + math.sin(t * 7 + 4) * wobble
    a_y = pos["a"][1] + shift
    b_x = pos["b"][0] + math.sin(t * 7 + 3) * wobble
    b_y = pos["b"][1] + shift
    if local < 1.2 and 0 <= phase - 2:
        p = local / 1.2
        ax, ay = rider_hand(a_x, a_y, v_a)
        bx, by = rider_hand(b_x, b_y, v_b)
        qx = ax + (bx - ax) * p
        qy = ay + (by - ay) * p - math.sin(p * math.pi) * 12
    else:
        qx, qy = rider_hand(a_x, a_y, v_a)
    f.rect(int(qx), int(qy), 3, 3, 0xA83228)
    f.px(int(qx), int(qy), 0xD85A44)
    f.px(int(qx) + 2, int(qy) + 2, 0x7A1A1A)

    if 92 <= phase < 96:
        cx, cy = snitch_pos(92, chase=True)
        burst = phase - 92
        for i in range(16):
            ang = i / 16.0 * 2 * math.pi
            r = 2 + burst * 3.2
            f.px(int(cx + math.cos(ang) * r), int(cy + math.sin(ang) * r * 0.8),
                 GOLD_HI if i % 2 == 0 else GOLD, 220 - int(burst * 40))
        f.glow(cx, cy, 14 + burst * 3, 12 + burst * 2, 0xE8C24A, 0.3, 21)
    else:
        sx, sy = snitch_pos(t, chase=64 <= phase < 92)
        f.px(int(sx), int(sy), GOLD_HI)
        f.px(int(sx) + 1, int(sy) + 1, GOLD, 180)
        wob = int(math.sin(t * 9) * 2)
        f.px(int(sx) - 3, int(sy) + wob, GOLD, 90)
        f.px(int(sx) - 5, int(sy) + wob + 1, GOLD, 60)
        f.px(int(sx) - 2, int(sy) - 2, GOLD_HI, 70)

    bx = pos["beater"][0] + math.sin(t * 7 + 1) * wobble
    by = pos["beater"][1] + shift
    hand_x = int(bx) + (18 if v_beater >= 0 else 4)
    hand_y = int(by) + 10
    f.rect(hand_x, hand_y - 7, 1, 7, WOOD)
    f.rect(hand_x - 1, hand_y - 10, 3, 3, WOOD_LIGHT)
    f.px(hand_x + 1, hand_y - 10, WOOD_DARK)

    for key in ("seeker", "a", "b", "c", "beater"):
        x, y = pos[key]
        f.rect(int(x) + 8, 168, 8, 1, 0x2E5628, 120)
        f.rect(int(x) + 9, 169, 6, 1, 0x2E5628, 80)


def draw_scene(t, hour=12.0):
    f = Frame()
    light = light_at(hour)
    scenario, sc_phase = scenario_at(t)
    duck = scenario == "dementors"

    draw_sky(f, hour)
    sun = sun_state(hour)
    moon = moon_state(hour)
    draw_horizon_glow(f, sun, light["warmth"])
    draw_stars(f, t, light["stars"])
    if moon is not None:
        draw_moon(f, moon)
    if sun is not None:
        draw_sun(f, sun)
    draw_clouds(f, t, hour)
    draw_birds(f, t, hour)
    if scenario == "owl":
        draw_owl(f, t, sc_phase)
    f.flatten()

    draw_hills(f)
    draw_castle(f)
    draw_stand(f)
    draw_front_crowd(f, t, duck)
    draw_tower(f, 0, 46, 0xA82A38, t, 0.0)
    draw_tower(f, 338, 384, 0x2E6E46, t, 1.7)
    draw_pitch(f)
    if scenario == "crowd":
        draw_fans(f, t, sc_phase)
    draw_railing(f, t)
    f.blend_region(light["ground_tint"], int(light["ground_alpha"]), 96, H)
    f.flatten()

    if scenario == "dementors":
        f.blend_region(0x141C2C, 70, 0, 96)
        f.blend_region(0x141C2C, 50, 96, H)
        f.rect(0, 138, W, 42, 0x8A9AB0, 26)
        f.speckle(0, 96, W, 180, 0x9AAAC0, 0.07, 123, 80)
        f.speckle(0, 118, W, 178, 0x8A9AB0, 0.06, 124, 60)

    darkness = min(1.0, light["stars"] / 200.0)
    draw_hoops_end(f, 58)
    draw_hoops_end(f, 326)
    if scenario == "dementors":
        draw_dementors(f, t, sc_phase)
    draw_players(f, t, 0.85 if scenario == "dementors" else 0.0)
    return f.composite()


def upscale(img, scale):
    return img.resize((W * scale, H * scale), Image.NEAREST)


def labelled_sheet(tiles, out_path, cols, scale, title_font):
    labels = 22
    rows = (len(tiles) + cols - 1) // cols
    sheet = Image.new("RGB", (W * scale * cols + 4 * (cols + 1),
                              (H * scale + labels) * rows + 4 * (rows + 1)), (14, 18, 24))
    draw = ImageDraw.Draw(sheet)
    for idx, (img, label) in enumerate(tiles):
        col = idx % cols
        row = idx // cols
        x = 4 + col * (W * scale + 4)
        y = 4 + row * (H * scale + labels + 4)
        sheet.paste(upscale(img, scale), (x, y + labels))
        draw.text((x + 2, y + 3), label, fill=(220, 220, 228), font=title_font)
    sheet.save(out_path)


def main():
    out_dir = sys.argv[1] if len(sys.argv) > 1 else "screenshots/prototype"
    os.makedirs(out_dir, exist_ok=True)
    try:
        font = ImageFont.truetype("arialbd.ttf", 14)
    except OSError:
        font = ImageFont.load_default()

    hero = draw_scene(10.0, 12.0)
    upscale(hero, 4).save(os.path.join(out_dir, "quidditch_hero.png"))

    story = [
        (draw_scene(10.0, 12.0), "12:00  quaffle pass between chasers"),
        (draw_scene(40.0, 12.0), "12:00  bludger hunts the chaser, beater swings"),
        (draw_scene(80.0, 12.0), "12:00  seeker chases the golden snitch"),
        (draw_scene(94.0, 12.0), "12:00  snitch caught, spark burst"),
    ]
    labelled_sheet(story, os.path.join(out_dir, "quidditch_moments.png"), 2, 3, font)

    times = [
        (draw_scene(20.0, 6.5), "06:30  dawn"),
        (draw_scene(20.0, 12.0), "12:00  day"),
        (draw_scene(20.0, 19.5), "19:30  sunset"),
        (draw_scene(20.0, 23.3), "23:20  night, moon and stars"),
    ]
    labelled_sheet(times, os.path.join(out_dir, "quidditch_times.png"), 2, 3, font)

    events = [
        (draw_scene(10.0, 12.0), "match  riders weave and pass the quaffle"),
        (draw_scene(103.0, 12.0), "crowd  fans gather below the stands"),
        (draw_scene(154.0, 12.0), "dementors  the pitch goes cold"),
        (draw_scene(203.0, 12.0), "easter egg  owl courier crosses the sky"),
    ]
    labelled_sheet(events, os.path.join(out_dir, "quidditch_events.png"), 2, 3, font)

    dusk = [(draw_scene(20.0, h), f"{h:.1f}:00") for h in
            (17.5, 18.3, 19.1, 19.9, 20.7, 21.5)]
    labelled_sheet(dusk, os.path.join(out_dir, "quidditch_dusk.png"), 3, 2, font)

    print("saved:", os.path.join(out_dir, "quidditch_hero.png"))
    print("saved:", os.path.join(out_dir, "quidditch_moments.png"))
    print("saved:", os.path.join(out_dir, "quidditch_times.png"))
    print("saved:", os.path.join(out_dir, "quidditch_events.png"))
    print("saved:", os.path.join(out_dir, "quidditch_dusk.png"))


if __name__ == "__main__":
    main()

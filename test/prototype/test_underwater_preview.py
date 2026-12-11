"""Smoke tests for the underwater scene prototype."""

import os
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import underwater_preview as scene


def bright_share(image, threshold=110):
    colours = image.getcolors(scene.W * scene.H)
    total = scene.W * scene.H
    bright = 0
    for count, colour in colours:
        if 0.299 * colour[0] + 0.587 * colour[1] + 0.114 * colour[2] > threshold:
            bright += count
    return bright / total


def dark_count(image, box, limit=40):
    x0, y0, x1, y1 = box
    pixels = image.load()
    count = 0
    for y in range(max(0, y0), min(scene.H, y1)):
        for x in range(max(0, x0), min(scene.W, x1)):
            r, g, b = pixels[x, y]
            if 0.299 * r + 0.587 * g + 0.114 * b < limit:
                count += 1
    return count


class UnderwaterPreviewTest(unittest.TestCase):

    @classmethod
    def setUpClass(cls):
        scene.prepare()
        cls.dive_start = scene.first_dive()
        cls.calm = scene.draw_scene(2.0)
        cls.dive = scene.draw_scene(cls.dive_start + 3.0)

    def test_frame_has_water_and_fish(self):
        self.assertEqual(self.calm.size, (scene.W, scene.H))
        colours = self.calm.getcolors(scene.W * scene.H)
        self.assertGreater(len(colours), 48)
        share = bright_share(self.calm)
        # a dense shoal: visible fish, but the water still shows through
        self.assertGreater(share, 0.03)
        self.assertLess(share, 0.32)

    def test_scrim_matches_the_app(self):
        final = scene.draw_final(2.0)
        scrimmed = sum(final.tobytes()) / len(final.tobytes())
        raw = sum(self.calm.tobytes()) / len(self.calm.tobytes())
        self.assertLess(scrimmed, raw)

    def test_light_band_moves(self):
        first = scene.draw_scene(12.6)
        second = scene.draw_scene(13.6)
        changed = sum(1 for a, b in zip(first.tobytes(), second.tobytes())
                      if a != b)
        self.assertGreater(changed, 400)

    def test_dive_parts_the_school(self):
        calm = scene.draw_scene(self.dive_start + 2.0)
        changed = sum(1 for a, b in zip(calm.tobytes(), self.dive.tobytes())
                      if a != b)
        self.assertGreater(changed, 2500)
        # the bird itself is a dark silhouette inside the frame
        events = scene.active_events(self.dive_start + 3.0)
        self.assertTrue(events)
        bx, by, _, _, _, _ = scene.bird_path(events[0][0], events[0][1])
        box = (int(bx) - 26, int(by) - 16, int(bx) + 26, int(by) + 16)
        self.assertGreater(dark_count(self.dive, box), 120)

    def test_dives_use_different_places(self):
        lanes = set()
        kinds = set()
        for cycle in range(16):
            setup = scene.event_setup(cycle)
            kinds.add(setup["kind"])
            lanes.add(setup["lane"])
        self.assertGreaterEqual(len(lanes), 3)
        self.assertGreaterEqual(len(kinds), 2)

    def test_bird_path_is_continuous(self):
        import math
        for cycle in range(8):
            setup = scene.event_setup(cycle)
            if setup["kind"] == scene.KIND_NONE:
                continue
            prev = None
            for step in range(0, 230):
                local = step * 0.05
                x, y, _, _, _, _ = scene.bird_path(local, setup)
                if prev is not None:
                    self.assertLess(math.hypot(x - prev[0], y - prev[1]), 9.0)
                prev = (x, y)


if __name__ == "__main__":
    unittest.main()

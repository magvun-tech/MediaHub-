"""Render a short MP4 of the underwater prototype for the desktop preview."""

import os
import shutil
import subprocess
import sys

from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import underwater_preview as scene

FPS = 30
START = 2.0
DURATION = 24.0
SCALE = 3
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)),
                   "underwater_demo.mp4")


def main():
    ffmpeg = shutil.which("ffmpeg")
    if not ffmpeg:
        raise SystemExit("ffmpeg not found")

    width = scene.W * SCALE
    height = scene.H * SCALE
    process = subprocess.Popen(
        [
            ffmpeg, "-y", "-loglevel", "error",
            "-f", "rawvideo", "-vcodec", "rawvideo", "-pix_fmt", "rgb24",
            "-s", f"{width}x{height}", "-r", str(FPS), "-i", "-",
            "-an", "-c:v", "libx264", "-preset", "veryfast", "-crf", "17",
            "-pix_fmt", "yuv420p", "-movflags", "+faststart", OUT,
        ],
        stdin=subprocess.PIPE,
    )

    frames = int(DURATION * FPS)
    for index in range(frames):
        t = START + index / FPS
        frame = scene.draw_final(t)
        frame = frame.resize((width, height), Image.NEAREST)
        process.stdin.write(frame.tobytes())
        if index % 60 == 0:
            print(f"{index}/{frames}", flush=True)

    process.stdin.close()
    code = process.wait()
    if code != 0:
        raise SystemExit(f"ffmpeg exited with {code}")
    print("saved:", OUT)


if __name__ == "__main__":
    main()

"""Synthetic decoder fixtures only. Encoder and all generated files stay on D:."""
import os
import sys
import subprocess
from pathlib import Path

sys.path.insert(0, r"D:\kyEQ-build\verification\python")
import imageio_ffmpeg
from PIL import Image, ImageDraw

out = Path(r"D:\kyEQ-build\verification\player-fixtures")
out.mkdir(parents=True, exist_ok=True)
ffmpeg = imageio_ffmpeg.get_ffmpeg_exe()
cover = Image.new("RGB", (480, 480), "#b8ae97")
draw = ImageDraw.Draw(cover)
draw.ellipse((70, 70, 410, 410), fill="#777d69")
draw.ellipse((190, 190, 290, 290), fill="#e4dccb")
cover.save(out / "cover.jpg")
formats = [
    ("01-tone.wav", "pcm_s16le", 44100, []),
    ("02-tone.mp3", "libmp3lame", 44100, ["-b:a", "192k"]),
    ("03-flac16.flac", "flac", 44100, ["-sample_fmt", "s16"]),
    ("04-flac24.flac", "flac", 44100, ["-sample_fmt", "s32", "-bits_per_raw_sample", "24"]),
    ("05-flac48.flac", "flac", 48000, ["-sample_fmt", "s16"]),
    ("06-aac.m4a", "aac", 44100, ["-b:a", "192k"]),
    ("07-alac.m4a", "alac", 44100, ["-sample_fmt", "s16p"]),
    ("08-vorbis.ogg", "libvorbis", 44100, []),
    ("09-opus.opus", "libopus", 48000, []),
]
for index, (name, codec, rate, options) in enumerate(formats, 1):
    command = [ffmpeg, "-hide_banner", "-loglevel", "error", "-y", "-f", "lavfi",
               "-i", f"sine=frequency={220+index*80}:sample_rate={rate}:duration=15"]
    artwork = name.endswith((".mp3", ".flac"))
    if artwork:
        command += ["-i", str(out / "cover.jpg"), "-map", "0:a", "-map", "1:v", "-c:v", "copy", "-disposition:v", "attached_pic"]
    command += ["-ac", "2", "-c:a", codec, *options, "-metadata", f"title=kyEQ fixture {index}",
                "-metadata", "artist=kyEQ test generator", "-metadata", "album=Local Player Proof",
                "-metadata", f"track={index}", str(out / name)]
    subprocess.run(command, check=True)
print(out)

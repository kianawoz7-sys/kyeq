"""Bounded synthetic SAF fixtures. All generated files and dependencies stay on D:."""
import math
import shutil
import struct
import subprocess
import sys
import wave
from pathlib import Path

sys.path.insert(0, r"D:\kyEQ-build\verification\python")
import imageio_ffmpeg
from PIL import Image

base = Path(r"D:\kyEQ-build\verification\player-fixtures")
out = Path(r"D:\kyEQ-build\verification\folder-fixtures")
music = out / "kyEQ-FolderProof"
for folder in [music, music / "Album", music / ".hidden", music / "System Volume Information", out / "sources", out / "kyEQ-Unselected"]:
    folder.mkdir(parents=True, exist_ok=True)
shutil.copyfile(base / "01-tone.wav", music / "01-tone.wav")
shutil.copyfile(base / "02-tone.mp3", music / "Album" / "02-tone.mp3")
shutil.copyfile(base / "02-tone.mp3", out / "sources" / "original.mp3")
shutil.copyfile(base / "01-tone.wav", music / ".hidden" / "hidden.wav")
shutil.copyfile(base / "01-tone.wav", music / "System Volume Information" / "system.wav")
shutil.copyfile(base / "cover.jpg", music / "cover.jpg")
shutil.copyfile(base / "03-flac16.flac", out / "kyEQ-Unselected" / "outside.flac")
(music / "fake.mp3").write_text("This is text, not audio.", encoding="utf-8")
with wave.open(str(music / "01-short.wav"), "wb") as audio:
    audio.setparams((2, 2, 44100, 0, "NONE", "not compressed"))
    audio.writeframes(b"".join(struct.pack("<hh", *(2 * [int(2000 * math.sin(2 * math.pi * 440 * i / 44100))])) for i in range(4410)))
Image.new("RGB", (480, 480), "#cbb59d").save(out / "sources" / "changed-cover.jpg")
subprocess.run([imageio_ffmpeg.get_ffmpeg_exe(), "-hide_banner", "-loglevel", "error", "-y",
                "-i", str(base / "02-tone.mp3"), "-i", str(out / "sources" / "changed-cover.jpg"),
                "-map", "0:a", "-map", "1:v", "-c", "copy", "-disposition:v", "attached_pic",
                "-metadata", "title=Changed Folder Metadata", "-metadata", "artist=Rescan Artist",
                str(out / "sources" / "changed.mp3")], check=True)
print(out)

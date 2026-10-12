"""120 distinct SAF documents with real MP3/embedded artwork. Outputs stay on D:."""
import shutil
from pathlib import Path

source = Path(r"D:\kyEQ-build\verification\player-fixtures\02-tone.mp3")
root = Path(r"D:\kyEQ-build\verification\library-cache-fixtures\kyEQ-CacheProof")
for number in range(120):
    album = root / ("Album-" + "ABC"[number // 40])
    album.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(source, album / f"{number:03d}.mp3")
print(root)

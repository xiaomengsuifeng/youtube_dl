import subprocess
import sys

args = sys.argv[1:]
filtered = []
skip_next = False
for arg in args:
    if skip_next:
        skip_next = False
        continue
    if arg == '-f':
        skip_next = True
        continue
    filtered.append(arg)
cmd = [sys.executable, '-m', 'yt_dlp', '-f', '18'] + filtered
raise SystemExit(subprocess.call(cmd))

"""Generate local test-only video, sound and posters without any network requests."""
from pathlib import Path
from subprocess import run

out = Path(__file__).resolve().parents[2] / 'app/src/androidTest/assets/playtest'
out.mkdir(exist_ok=True)
for i, (letter, color, dark) in enumerate([
        ('A', 'ed3428', '73170d'), ('B', '2de452', '107022'), ('C', '3262ff', '152884')]):
    # Left and right exchange brightness twice a second. The blinking white strip
    # helps a human distinguish a freeze even in a small replay.
    movie = (f"color=0x{dark}:size=320x180:rate=12:duration=60,"
             f"drawbox=x=0:y=0:w=160:h=180:color=0x{color}:t=fill:enable='lt(mod(t,1),0.5)',"
             f"drawbox=x=160:y=0:w=160:h=180:color=0x{color}:t=fill:enable='gte(mod(t,1),0.5)',"
             "drawbox=x=0:y=164:w=320:h=5:color=white:t=fill:enable='lt(mod(t,1),0.5)'")
    run(['ffmpeg', '-loglevel', 'error', '-y', '-f', 'lavfi', '-i', movie,
         '-f', 'lavfi', '-i', f'sine=frequency={440 + i * 220}:sample_rate=48000:duration=60',
         '-c:v', 'libx264', '-g', '12', '-pix_fmt', 'yuv420p', '-c:a', 'aac', '-b:a', '48k',
         '-movflags', '+faststart', out / f'{letter}.mp4'], check=True)
    run(['ffmpeg', '-loglevel', 'error', '-y', '-f', 'lavfi', '-i',
         f'color=0x{dark}:size=320x180,drawbox=x=15:y=15:w=290:h=150:color=0x{color}:t=6',
         '-frames:v', '1', '-threads', '1', out / f'{letter}.png'], check=True)

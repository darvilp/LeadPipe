"""Render one or more downloaded evidence directories into a standalone HTML report."""
import base64
import html
import re
import sys
from pathlib import Path


def read(file):
    return file.read_text(errors='replace').strip() if file.exists() else ''


NAMES = {
    'playNow': 'Play now and keep queue',
    'enqueueNext': 'Enqueue next',
    'coveredVideoControl': 'Deliberately covered video',
    'musicHome': 'Music · Home and resume',
    'miniFullscreen': 'Mini-player · Enter and leave fullscreen',
    'queueRotation': 'Play queue · Rotate to landscape and back',
    'playlistDrag': 'Playlist · Reorder and quick enqueue',
    'androidAuto': 'Simulated Android Auto · Media controls',
}


def visible_delays(steps):
    """Seconds from the dialog tap until first sampled B and confirmed motion."""
    tap = None
    samples = []
    for line in steps:
        if '-selected-B.png' in line:
            break
        if re.match(r'^\d+ tap .* Rect\(', line):
            tap = int(line.split()[0])
    else:
        return None
    for line in steps:
        match = re.match(r'^\d+ (\d+)-clip2-phase-?1\.png', line)
        if match:
            samples.append(int(match[1]))
    if tap is not None and len(samples) == 2 and tap <= samples[0] <= samples[1]:
        return tuple((time - tap) / 1000 for time in samples)
    return None


def journey(folder):
    result = read(folder / 'result.txt') or 'Incomplete'
    status = {'Passed': 'pass', 'Reproduced': 'known'}.get(result, 'fail')
    steps = read(folder / 'steps.txt').splitlines()
    start = None
    flow, _, index = folder.name.partition('-')
    label = NAMES.get(flow, flow) + (f' · Run {index}' if index else '')
    opened = ' open' if not index or status != 'pass' else ''
    yield f'<details class="replay"{opened}>'
    yield f'<summary>{html.escape(label)} <b class="{status}">{html.escape(result)}</b></summary>'
    times = visible_delays(steps) if flow == 'playNow' else None
    if times:
        yield (f'<small>After the dialog tap · First B sample {times[0]:.2f} s'
               f' · Motion confirmed {times[1]:.2f} s</small>')
    if status != 'pass':
        error = next((line.partition('stack=')[2] for line in read(folder / 'test.txt').splitlines()
                      if 'stack=' in line), '')
        yield f'<pre>{html.escape(error)}</pre>'
    yield '<section>'
    for line in steps:
        prefix, _, state = line.partition(' | ')
        clock, _, action = prefix.partition(' ')
        if not clock.isdigit():
            continue
        # Screenshot names contain the time of capture, before PNG compression.
        if action.endswith('.png') and action.partition('-')[0].isdigit():
            clock = action.partition('-')[0]
        start = start or int(clock)
        delta = (int(clock) - start) / 1000
        if re.fullmatch(r'[\w.-]+\.png', action) and (folder / action).is_file():
            pic = base64.b64encode((folder / action).read_bytes()).decode('ascii')
            caption = action.partition('-')[2][:-4]
            yield (f'<figure><img loading="lazy" alt="{caption}" src="data:image/png;base64,{pic}">'
                   f'<figcaption>+{delta:.2f}s · {caption}</figcaption>'
                   f'<small>{html.escape(state)}</small></figure>')
        else:
            yield f'<p>+{delta:.2f}s · {html.escape(action)}</p>'
    yield '</section>'
    yield f'<pre>{html.escape(read(folder / "tones.txt"))}</pre>'
    for label, filename in [('Steps', 'steps.txt'), ('Player events', 'log.txt'),
                            ('Audio route', 'audio-state.txt'), ('Monitor', 'monitor.txt'),
                            ('Test output', 'test.txt'), ('Window', 'window.txt')]:
        if (folder / filename).exists():
            yield (f'<details><summary>{label}</summary>'
                   f'<pre>{html.escape(read(folder / filename))}</pre></details>')

    yield '</details>'


def render(roots):
    yield """<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width">
<title>LeadPipe playtests</title><style>
body{background:#101721;color:#f6f5f0;font:16px system-ui;margin:auto;padding:24px;max-width:1100px}
h2{margin:2em 0 4px}b{font-size:15px}small,pre{color:#b5c5dc;overflow-wrap:anywhere;white-space:pre-wrap}
section{display:flex;overflow-x:auto;gap:14px;padding:16px 0;align-items:center}
figure{flex:0 0 210px;margin:0}img{width:100%;border-radius:9px}figcaption{margin:5px 0}
p{flex:0 0 150px;color:#96c9ff}details{padding:8px 0;border-bottom:1px solid #364151}
summary{cursor:pointer}details.replay{padding:12px 0}details.replay>summary{font-weight:600}
details.replay>summary:hover{color:#96c9ff}.pass{color:#66dfac}.known{color:#ffc066}.fail{color:#ff8980}
</style><h1>LeadPipe playtests</h1>
Scroll each sequence to follow the taps. A is red, B is green and C is blue.
The bright side changes twice a second during playback.
<br><br>Each verdict covers the actions and screen checks. Tone measurements are reported separately.
A gap between detections can include a deliberate pause or a switch between clips."""
    for root in roots:
        revision = read(root / 'source.txt')
        folders = sorted((p for p in root.iterdir() if p.is_dir()),
                         key=lambda p: (read(p / 'result.txt') == 'Passed', p.name))
        passed = sum(read(p / 'result.txt') == 'Passed' for p in folders)
        yield f'<h2>{html.escape(root.name)} · {passed} of {len(folders)} passed</h2>'
        yield f'<small>{html.escape(revision)}</small>'
        for path in folders:
            yield from journey(path)


if __name__ == '__main__':
    print('\n'.join(render(map(Path, sys.argv[1:]))))

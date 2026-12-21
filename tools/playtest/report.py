"""Render one or more downloaded evidence directories into a standalone HTML report."""
import base64
import html
import re
import sys
from pathlib import Path


def read(file):
    return file.read_text(errors='replace').strip() if file.exists() else ''


def journey(folder, revision):
    result = read(folder / 'result.txt') or 'Incomplete'
    status = {'Passed': 'pass', 'Reproduced': 'known'}.get(result, 'fail')
    steps = read(folder / 'steps.txt').splitlines()
    start = None
    yield f'<h2>{html.escape(folder.name)} <b class="{status}">{html.escape(result)}</b></h2>'
    yield f'<small>{html.escape(revision)}</small><section>'
    for line in steps:
        prefix, _, state = line.partition(' | ')
        clock, _, action = prefix.partition(' ')
        if not clock.isdigit():
            continue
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
                            ('Audio route', 'audio-state.txt'), ('Test output', 'test.txt'), ('Window', 'window.txt')]:
        if (folder / filename).exists():
            yield (f'<details><summary>{label}</summary>'
                   f'<pre>{html.escape(read(folder / filename))}</pre></details>')


def render(roots):
    yield """<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width">
<title>LeadPipe playtests</title><style>
body{background:#101721;color:#f6f5f0;font:16px system-ui;margin:auto;padding:24px;max-width:1100px}
h2{margin:2em 0 4px}b{font-size:15px}small,pre{color:#b5c5dc;overflow-wrap:anywhere;white-space:pre-wrap}
section{display:flex;overflow-x:auto;gap:14px;padding:16px 0;align-items:center}
figure{flex:0 0 210px;margin:0}img{width:100%;border-radius:9px}figcaption{margin:5px 0}
p{flex:0 0 150px;color:#96c9ff}details{padding:8px 0;border-bottom:1px solid #364151}
summary{cursor:pointer}.pass{color:#66dfac}.known{color:#ffc066}.fail{color:#ff8980}
</style><h1>LeadPipe playtests</h1>
Scroll each sequence to follow the taps. A is red, B is green and C is blue.
The bright side changes twice a second during playback."""
    for root in roots:
        revision = read(root / 'source.txt')
        for path in sorted(root.iterdir()):
            if path.is_dir():
                yield from journey(path, revision)


if __name__ == '__main__':
    print('\n'.join(render(map(Path, sys.argv[1:]))))

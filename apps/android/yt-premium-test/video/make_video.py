"""slides/*.jpg + narration.txt (one line per slide) + presenter.jpg (still) -> out/presentation.mp4; each scripts/<name>.txt -> out/<name>.mp4
PowerPoint-style motion: a slide transition, then the parts of the slide (found from its white gaps) build in one by one."""
import glob, os, subprocess, numpy as np, soundfile as sf
import re
import sherpa_onnx as so
from PIL import Image, ImageDraw, ImageFont

photo = Image.open('presenter.jpg')
font = lambda s: ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', s)
M = 'sherpa-onnx-supertonic-3-tts-int8-2026-05-11/'
tts = so.OfflineTts(so.OfflineTtsConfig(model=so.OfflineTtsModelConfig(num_threads=4, supertonic=so.OfflineTtsSupertonicModelConfig(
    duration_predictor=M + 'duration_predictor.int8.onnx', text_encoder=M + 'text_encoder.int8.onnx',
    vector_estimator=M + 'vector_estimator.int8.onnx', vocoder=M + 'vocoder.int8.onnx', tts_json=M + 'tts.json',
    unicode_indexer=M + 'unicode_indexer.bin', voice_style=M + 'voice.bin'))))


def speak(line):
    """sentence by sentence, so long slides are never cut"""
    g = so.GenerationConfig()
    g.sid, g.num_steps, g.speed, g.extra = 7, 12, 1.0, {'lang': 'en'}
    out = []
    for sentence in re.split(r'(?<=[.!?;])\s+', line.strip()):
        r = tts.generate(sentence, g)
        out += [np.array(r.samples, dtype=np.float32), np.zeros(int(r.sample_rate * .25), dtype=np.float32)]
    return np.concatenate(out), r.sample_rate


FPS = 30
W, H, AT = 1470, 827, (12, 126)          # where the slide sits in the 1920x1080 frame
BG = (25, 28, 34)
TRANSITIONS = ('fade', 'push', 'wipe', 'cover', 'split', 'zoom')
TRANS_S, BUILD_S = 0.7, 0.55


def ease(t):
    t = min(max(t, 0.0), 1.0)
    return 1 - (1 - t) ** 3


def gaps(line, least=11):
    """(start, end) of blank runs inside a 1-D 'has ink' profile, ignoring the outer margins"""
    ink = np.flatnonzero(line)
    if not len(ink):
        return []
    jump = np.flatnonzero(np.diff(ink) > least)
    return [(int(ink[j]) + 1, int(ink[j + 1])) for j in jump]


def trim(mask, box):
    x0, y0, x1, y1 = box
    m = mask[y0:y1, x0:x1]
    ys, xs = np.flatnonzero(m.any(1)), np.flatnonzero(m.any(0))
    if not len(ys):
        return None
    return (x0 + int(xs[0]), y0 + int(ys[0]), x0 + int(xs[-1]) + 1, y0 + int(ys[-1]) + 1)


def blocks(mask, top, limit=9):
    """cut the slide only along blank gaps, so no picture or table is ever torn apart; reading order"""
    first = trim(mask, (0, top, mask.shape[1], mask.shape[0]))
    leaves, done = ([first] if first else []), set()
    while len(leaves) < limit:
        todo = [b for b in leaves if b not in done]
        if not todo:
            break
        b = max(todo, key=lambda q: (q[2] - q[0]) * (q[3] - q[1]))
        x0, y0, x1, y1 = b
        m = mask[y0:y1, x0:x1]
        # sideways needs a wider gap, so words and bullet arrows stay with their line
        cuts, axis = max(((gaps(m.any(1)), 'y'), (gaps(m.any(0), 19) if y1 - y0 > 90 else [], 'x')),   # never split one line of text
                         key=lambda c: max((e - s for s, e in c[0]), default=0))
        if not cuts:
            done.add(b)
            continue
        big = max(e - s for s, e in cuts)
        cuts = [c for c in cuts if c[1] - c[0] >= big * .6]
        cuts = sorted(sorted(cuts, key=lambda c: c[0] - c[1])[:limit - len(leaves)])
        edges = [0] + [(s + e) // 2 for s, e in cuts] + [(y1 - y0) if axis == 'y' else (x1 - x0)]
        parts = [trim(mask, (x0, y0 + a, x1, y0 + z) if axis == 'y' else (x0 + a, y0, x0 + z, y1))
                 for a, z in zip(edges, edges[1:])]
        i = leaves.index(b)
        leaves[i:i + 1] = [p for p in parts if p]
    return leaves


def load_slide(path):
    """(full slide, its starting state = only the title bar and side frame, list of building blocks)"""
    im = Image.open(path).convert('RGB').resize((1600, 900), Image.LANCZOS)
    a = np.asarray(im).astype(np.int16)
    mask = (255 - a).max(axis=2) > 10
    # dark bars down the sides belong to the template, not to the content
    side = (a[150:890].max(axis=2) < 100).mean(0) > .95
    side[:2] = side[-2:] = True                 # ragged outermost pixels
    left = int(np.argmin(side))
    right = 1600 - int(np.argmin(side[::-1]))
    top = 0
    if a[18:70, 620:980].mean() < 150:          # dark title pill -> keep the title bar on screen
        blank = [y for y in range(112, 150) if not mask[y, left:right].any()]
        top = blank[0] if blank else 116
    mask[:, :left + 4] = False
    mask[:, right - 4:] = False
    base = Image.new('RGB', im.size, 'white')
    for box in ((0, 0, 1600, top), (0, 0, left, 900), (right, 0, 1600, 900)):
        if box[2] > box[0] and box[3] > box[1]:
            base.paste(im.crop(box), box[:2])
    sx, sy = W / 1600, H / 900
    boxes = [(int(x0 * sx), int(y0 * sy), min(W, int(x1 * sx) + 2), min(H, int(y1 * sy) + 2))
             for x0, y0, x1, y1 in blocks(mask, top)]
    return im.resize((W, H), Image.LANCZOS), base.resize((W, H), Image.LANCZOS), boxes


def transition(kind, old, new, t):
    e = ease(t)
    if kind == 'fade':
        return Image.blend(old, new, e)
    out = old.copy()
    if kind == 'push':
        dx = int(W * e)
        out.paste(old, (-dx, 0))
        out.paste(new, (W - dx, 0))
    elif kind == 'wipe':
        if int(W * e):
            out.paste(new.crop((0, 0, int(W * e), H)), (0, 0))
    elif kind == 'cover':
        out.paste(new, (0, H - int(H * e)))
    elif kind == 'split':
        half = max(1, int(W / 2 * e))
        out.paste(new.crop((W // 2 - half, 0, W // 2 + half, H)), (W // 2 - half, 0))
    else:                                       # zoom in from the centre
        w, h = int(W * (.6 + .4 * e)), int(H * (.6 + .4 * e))
        layer = old.copy()
        layer.paste(new.resize((w, h), Image.BILINEAR), ((W - w) // 2, (H - h) // 2))
        out = Image.blend(old, layer, e)
    return out


def build(canvas, full, box, t):
    """one block coming in: wide things wipe, small cards zoom, the rest float up"""
    x0, y0, x1, y1 = box
    w, h, e = x1 - x0, y1 - y0, ease(t)
    piece = full.crop(box)
    if w > W * .55:                             # Wipe
        cw = max(1, int(w * e))
        canvas.paste(piece.crop((0, 0, cw, h)), (x0, y0))
        return
    under = canvas.copy()
    if h > H * .3 and w < W * .3:               # Zoom
        k = .7 + .3 * e
        nw, nh = max(1, int(w * k)), max(1, int(h * k))
        under.paste(piece.resize((nw, nh), Image.BILINEAR), (x0 + (w - nw) // 2, y0 + (h - nh) // 2))
    else:                                       # Float in
        under.paste(piece, (x0, y0 + int(45 * (1 - e))))
    canvas.paste(Image.blend(canvas, under, e))


def animate(path, seconds_frames, shell, old, full, base, boxes, kind):
    """writes the silent clip of one slide"""
    n = seconds_frames
    secs = n / FPS
    start = TRANS_S + .1
    step = min(3.0, max(.3, (secs * .65 - start) / max(1, len(boxes))))
    times = [start + i * step for i in range(len(boxes))]
    ff = subprocess.Popen(['ffmpeg', '-y', '-loglevel', 'error', '-f', 'rawvideo', '-pix_fmt', 'rgb24', '-s', '1920x1080',
                           '-r', str(FPS), '-i', '-', '-c:v', 'libx264', '-preset', 'veryfast', '-crf', '21',
                           '-pix_fmt', 'yuv420p', path], stdin=subprocess.PIPE)
    done = base.copy()
    placed, last, raw = 0, None, None
    for f in range(n):
        t = f / FPS
        while placed < len(boxes) and t >= times[placed] + BUILD_S:
            done.paste(full.crop(boxes[placed]), boxes[placed][:2])
            placed += 1
            if placed == len(boxes):
                done = full.copy()          # anything too faint to be a block appears too
        if t < TRANS_S:
            view, key = transition(kind, old, base, t / TRANS_S), None
        else:
            active = [i for i in range(placed, len(boxes)) if t >= times[i]]
            key = None if active else placed
            view = done
            if active:
                view = done.copy()
                for i in active:
                    build(view, full, boxes[i], (t - times[i]) / BUILD_S)
        if key is None or key != last:
            shell.paste(view, AT)
            raw, last = shell.tobytes(), key
        ff.stdin.write(raw)
    ff.stdin.close()
    if ff.wait():
        raise RuntimeError('ffmpeg failed for ' + path)


def make(name, script, voice_dir):
    text = open(script, encoding='utf-8').read().strip().split('\n')
    parts, sound = [], []
    old = Image.new('RGB', (W, H), BG)
    for i, line in enumerate(text, 1):
        mine = sorted(glob.glob(f'{voice_dir}/{i:02d}.*'))      # your own recording of this slide, if present
        if mine:
            subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', mine[0], '-ac', '1', '-ar', '44100', 'mine.wav'], check=True)
            a, sr = sf.read('mine.wav')
        else:
            a, sr = speak(line)
        # room for the transition before the voice starts
        a = np.concatenate([np.zeros(int(sr * .7)), a, np.zeros(int(sr * .7))])
        frames = int(np.ceil(len(a) / sr * FPS))
        a = np.concatenate([a, np.zeros(max(0, round(frames * sr / FPS) - len(a)))])
        # one rate for the whole track, whether the slide is recorded or synthetic
        x = np.arange(round(frames * 48000 / FPS)) / 48000
        sound.append(np.interp(x, np.arange(len(a)) / sr, a).astype(np.float32))

        shell = Image.new('RGB', (1920, 1080), BG)
        shell.paste(photo, (1500 + (408 - photo.width) // 2, 180))
        d = ImageDraw.Draw(shell)
        d.text((1704, 220 + photo.height), 'Recorded narration' if mine else 'AI voice narration', font=font(28), fill='white', anchor='mm')
        d.text((1704, 260 + photo.height), 'Still photo', font=font(22), fill=(170, 170, 170), anchor='mm')

        full, base, boxes = load_slide(f'slides/{i:02d}.jpg')
        animate(f'c{i}.mp4', frames, shell, old, full, base, boxes, TRANSITIONS[(i - 1) % len(TRANSITIONS)])
        old = full
        parts.append(f'file c{i}.mp4')
    open('list.txt', 'w').write('\n'.join(parts))
    sf.write('sound.wav', np.concatenate(sound), 48000)
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-f', 'concat', '-i', 'list.txt', '-i', 'sound.wav',
                    '-map', '0:v', '-map', '1:a', '-c:v', 'copy', '-c:a', 'aac', '-b:a', '128k',
                    '-movflags', '+faststart', f'out/{name}.mp4'], check=True)

os.makedirs('out', exist_ok=True)
make('presentation', 'narration.txt', 'voice')
for path in sorted(glob.glob('scripts/*.txt')):
    n = os.path.splitext(os.path.basename(path))[0]
    make(n, path, f'voice/{n}')

"""slides/*.jpg + narration.txt (one line per slide) + presenter.jpg (still) -> out/presentation.mp4; each scripts/<name>.txt -> out/<name>.mp4"""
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


def make(name, script, voice_dir):
    text = open(script, encoding='utf-8').read().strip().split('\n')
    parts = []
    for i, line in enumerate(text, 1):
        mine = sorted(glob.glob(f'{voice_dir}/{i:02d}.*'))      # your own recording of this slide, if present
        if mine:
            subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', mine[0], '-ac', '1', '-ar', '44100', 'mine.wav'], check=True)
            a, sr = sf.read('mine.wav')
        else:
            a, sr = speak(line)
        a = np.concatenate([np.zeros(int(sr * .4)), a, np.zeros(int(sr * .7))])
        sf.write(f'a{i}.wav', a, sr)
        frame = Image.new('RGB', (1920, 1080), (25, 28, 34))
        frame.paste(Image.open(f'slides/{i:02d}.jpg').convert('RGB').resize((1470, 827), Image.LANCZOS), (12, 126))
        frame.paste(photo, (1500 + (408 - photo.width) // 2, 180))
        d = ImageDraw.Draw(frame)
        d.text((1704, 220 + photo.height), 'Recorded narration' if mine else 'AI voice narration', font=font(28), fill='white', anchor='mm')
        d.text((1704, 260 + photo.height), 'Still photo', font=font(22), fill=(170, 170, 170), anchor='mm')
        frame.save(f'f{i}.png')
        subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-loop', '1', '-framerate', '10', '-i', f'f{i}.png',
                        '-i', f'a{i}.wav', '-t', f'{len(a) / sr:.2f}', '-c:v', 'libx264', '-tune', 'stillimage',
                        '-pix_fmt', 'yuv420p', '-c:a', 'aac', '-b:a', '128k', '-ar', '48000', f'c{i}.mp4'], check=True)
        parts.append(f'file c{i}.mp4')
    open('list.txt', 'w').write('\n'.join(parts))
    subprocess.run(f'ffmpeg -y -loglevel error -f concat -i list.txt -c copy -movflags +faststart out/{name}.mp4',
                   shell=True, check=True)

os.makedirs('out', exist_ok=True)
make('presentation', 'narration.txt', 'voice')
for path in sorted(glob.glob('scripts/*.txt')):
    n = os.path.splitext(os.path.basename(path))[0]
    make(n, path, f'voice/{n}')

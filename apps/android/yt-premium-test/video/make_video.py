"""slides/*.jpg + narration.txt (one line per slide) + presenter.jpg (still) -> presentation.mp4"""
import glob, subprocess, numpy as np, soundfile as sf
from kokoro_onnx import Kokoro
from PIL import Image, ImageDraw, ImageFont

text = open('narration.txt', encoding='utf-8').read().strip().split('\n')
photo = Image.open('presenter.jpg')
font = lambda s: ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', s)
tts = Kokoro('kokoro-v1.0.onnx', 'voices-v1.0.bin')
parts = []
for i, line in enumerate(text, 1):
    mine = sorted(glob.glob(f'voice/{i:02d}.*'))      # your own recording of this slide, if present
    if mine:
        subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', mine[0], '-ac', '1', '-ar', '24000', 'mine.wav'], check=True)
        a, sr = sf.read('mine.wav')
    else:
        a, sr = tts.create(line, voice='am_michael', speed=0.95, lang='en-us')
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
subprocess.run('ffmpeg -y -loglevel error -f concat -i list.txt -c copy -movflags +faststart presentation.mp4',
               shell=True, check=True)

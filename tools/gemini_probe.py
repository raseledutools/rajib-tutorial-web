import os, time, json, base64, urllib.request, urllib.error, io, zipfile
K = os.environ['GEMINI_API_KEY']; B = 'https://generativelanguage.googleapis.com/v1beta/'
os.makedirs('out', exist_ok=True); log = []
def call(path, body=None, tries=5):
    r = urllib.request.Request(B + path, json.dumps(body).encode() if body else None,
                               {'x-goog-api-key': K, 'Content-Type': 'application/json'})
    try:
        with urllib.request.urlopen(r, timeout=180) as x: return json.load(x), None
    except urllib.error.HTTPError as e:
        try: m = json.load(e)['error']['message']
        except Exception: m = ''
        if e.code == 503 and tries > 1:
            time.sleep(20); return call(path, body, tries - 1)
        return None, f'HTTP {e.code} {m[:160]}'.replace('\n', ' ')
    except Exception as e: return None, type(e).__name__
def valid(n, d):
    if n.endswith(('docx', 'xlsx')):
        try: return zipfile.ZipFile(io.BytesIO(d)).testzip() is None
        except Exception: return False
    if n.endswith('pdf'): return d.startswith(b'%PDF') and b'%%EOF' in d[-1024:]
    return len(d) > 0
def run(tag, model, prompt, extra=None):
    body = {'contents': [{'parts': [{'text': prompt}]}]}; body.update(extra or {})
    j, err = call(f'models/{model}:generateContent', body)
    if err: log.append(f'{tag} [{model}] FAIL {err}'); return []
    parts = j.get('candidates', [{}])[0].get('content', {}).get('parts', [])
    got = []
    for i, p in enumerate(parts):
        if 'inlineData' in p:
            mime = p['inlineData']['mimeType']; d = base64.b64decode(p['inlineData']['data'])
            open(f'out/{tag}_{i}.{mime.split("/")[-1][:8]}', 'wb').write(d); got.append(f'{mime} {len(d)}B')
    log.append(f'{tag} [{model}] OK files={got or "none"}')
    return parts
j, err = call('models?pageSize=200')
names = [m['name'].split('/')[1] for m in (j or {}).get('models', [])]
log.append('models: ' + (err or ', '.join(n for n in names if 'gemini' in n)))
for m in [n for n in names if ('image' in n or 'banana' in n) and 'gemini' in n]:
    run('image', m, 'Generate a picture of a red apple on a table.', {'generationConfig': {'responseModalities': ['TEXT', 'IMAGE']}})
text = 'gemini-3.8-flash'
tool = {'tools': [{'code_execution': {}}]}
run('chart', text, 'Use code to plot a bar chart of 3, 5, 2 with matplotlib.', tool)
for ext in ['docx', 'xlsx', 'pdf', 'csv']:
    parts = run('code_' + ext, text, f'Run code that creates a tiny sample file test.{ext} and give me the file itself.', tool)
    res = ' '.join(p.get('codeExecutionResult', {}).get('outcome', '') for p in parts).strip()
    log.append(f'  code_{ext} run={res or "no code"}')
for ext in ['csv', 'html']:
    parts = run('text_' + ext, text, f'Reply with only the raw contents of a small sample .{ext} file.')
    d = ''.join(p.get('text', '') for p in parts).encode()
    if d: open(f'out/text.{ext}', 'wb').write(d); log.append(f'  text.{ext} saved {len(d)}B')
open('out/report.txt', 'w').write('\n'.join(log))
print('::notice title=gemini-probe::' + '%0A'.join(l.replace('%', '%25') for l in log))

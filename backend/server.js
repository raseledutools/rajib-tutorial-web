// Push backend: /register, /notify, /history (+ /chat → Claude reply, /room/* → AI group chat for Ras Clone)
// Firebase credential & ADMIN_KEY are embedded — no env vars needed for these.
const crypto = require('crypto');
const express = require('express');

// ── Embedded secrets ───────────────────────────────────────────────────────────
const ADMIN_KEY = process.env.ADMIN_KEY || '27a1a6aa90ada9b4d5136f7dd34e2079ccf2d150b91b775dd096308c227fcc7c';

// Prefer env vars on the host (ADMIN_KEY, FIREBASE_SERVICE_ACCOUNT = whole JSON); the embedded values are only a fallback.
const FIREBASE_SA = process.env.FIREBASE_SERVICE_ACCOUNT ? JSON.parse(process.env.FIREBASE_SERVICE_ACCOUNT) : {
  type: 'service_account',
  project_id: 'mywebtools-f8d53',
  private_key_id: 'c420a8253fe6fb794a4d869d4d1949c9b27d5bff',
  private_key: '-----BEGIN PRIVATE KEY-----\nMIIEvgIBADANBgkqhkiG9w0BAQEFAASCBKgwggSkAgEAAoIBAQDWqseNhhm6ZpLz\nuGEJMdv61j1wKE6+mv2Jt6b4mM6jszlTk2IsbliKo9ZoUYxC2VMhShJFcb6ZjWif\nul5VVw+0/u5s2pxxdKR0odb0ZxEqsofF5EnZMdqX8zYcqK/7Ns+iDN/GXKuSJOgo\n+cQV4BODKJ1NTJb8932JYUJEa+DuyHUZgggXl63D5EtXkpweVk5mYMF1B3vaPv1c\nS9KX7FoXAFY3qILBrODG+FuaebUDR0t+1Q/ZFfjKbxmVzlgGGCx0iA4JP2D41Rk8\njv1bQJGHb8w78V/La4n1asHKB+D2xkFDlHALFgA4LX0xlp4627fR/kHpKs5NvfCM\ngtxH9oVLAgMBAAECggEAQb4lxUMHiB237apPFYjOjSClyj6d9yPyeAXlvgbWai4O\nZXkivObCeRs6I9KtuR9jpTNRKzFtpQs4uopSL6KtLcpRbMb62IhXgVy7Pzh9em0Y\nxdNnhnwNLTIQJXDIDJC5wDBfLBnfda+V5k6v7d8lOqrqmezV5P1K1hMSP3AmgBoW\nerj4W8YfbgRkSIRswzYGFc/kVDHeJkH29oDTzDD1Cx6IAB/9QXi4G3Wx+TbV9976\nqRdASrVnvapa0wknyBnps1mRIvHip44jwuHU5G5lwGEukYWY6YSbClBjV3pmNwm9\ngsZdRmbG+gJ00i+/y63LjaTxuFqPQSkQl28V1dBaUQKBgQD1y2ndFn4GtJkRoLQd\nkATc26EUslJCksYjDnINayUBbuwLqo65LqtjIkaR2yr+KDETjaoTqDF9yVQFB6Me\nR8MfzJfpneAxE0oEsND4VGY4XRoEi7gnLMcLTaUzOwAPjJGpfNvmTGir1a/KQlPE\nWZrWXC7qYGtH9mfYVREKxzgFgwKBgQDflIHqlV4hTJhmgpQXrlXQio7FfaoCCXHF\nZKVh+zEEJI7ZjHnTWep/2P3Jtc7BsDTCYYM661HB19fRgvUsYtIs/6Ybj6VeYcol\n9/Ic3+9APthz600gMWRLCbw5jNpQJyeJrPvBOxlEnB/DOhk7kBZuFpBnzi5oE+ko\n4XGSlcy+mQKBgQCMX2NSNGo9Ah75BkJXL8zXJUdVPpHkG1a05qcUKsCzlNmRwBJK\nh/CxaP3MhtKC3AlLFXiwSToakEQ/qyDpRiqVmo6XiOZkoJOBIkn1yJ2oSuN0/SZq\nmRQDzJAwNd3PA4ScuwYK/FA68oq2hDK6zEG1cmgIyo/6RSsBTXOyKBxCaQKBgGuW\nukHZaPebNUc3FO6kXPVCh9uvUg0y4EW93fvddcPpl7hGaiVzgm3NTKsxSvJXybu0\nUwMaVDh0lo1ieHrIfx1aVGO05z4Yzr8gpqiQdkAzPdPiajXQrtORNrt29WNWxCbz\nUB63QryKaJp4rcXE25ZUU18wj5JT6oJaol2IqoMZAoGBAKHeuI6HsSzBgUxfbBij\nG8ouPie8AgCXpPeB3gFRvZk8A/i73xYxzOf9zvv1XZWrrwEJC7qwS8Ww5kyMbjVO\n8jsuJQ3ESy2BBlyzi+B5iE6+85KUQTus/SLT0Ge/jytHzVoosL3zgJdAveDuNsAy\nTs2QZJE9zynpvH7Xr8YBgOWu\n-----END PRIVATE KEY-----\n',
  client_email: 'firebase-adminsdk-fbsvc@mywebtools-f8d53.iam.gserviceaccount.com',
  client_id: '103376990897205692904',
  auth_uri: 'https://accounts.google.com/o/oauth2/auth',
  token_uri: 'https://oauth2.googleapis.com/token',
  auth_provider_x509_cert_url: 'https://www.googleapis.com/oauth2/v1/certs',
  client_x509_cert_url: 'https://www.googleapis.com/robot/v1/metadata/x509/firebase-adminsdk-fbsvc%40mywebtools-f8d53.iam.gserviceaccount.com',
  universe_domain: 'googleapis.com',
};

const ALLOWED_ORIGIN = process.env.ALLOWED_ORIGIN || 'https://raseledutools.github.io';
const PORT = process.env.PORT || 3000;
// ──────────────────────────────────────────────────────────────────────────────

const app = express();
app.set('trust proxy', true);
app.use(express.json({ limit: '20kb' }));

// CORS
app.use((req, res, next) => {
  const origin = req.headers.origin;
  if (origin && origin === ALLOWED_ORIGIN) {
    res.set('Access-Control-Allow-Origin', origin);
    res.set('Vary', 'Origin');
    res.set('Access-Control-Allow-Headers', 'Content-Type, x-admin-key, x-room-token');
    res.set('Access-Control-Allow-Methods', 'GET, POST, OPTIONS');
  }
  if (req.method === 'OPTIONS') return res.sendStatus(204);
  next();
});

// ── Firebase Admin init ───────────────────────────────────────────────────────
const fbAdmin = require('firebase-admin');
fbAdmin.initializeApp({ credential: fbAdmin.credential.cert(FIREBASE_SA) });
const fsdb = fbAdmin.firestore();
const fcm  = fbAdmin.messaging();

// ── Helpers ───────────────────────────────────────────────────────────────────
const safeEq = (a, b) => {
  const x = Buffer.from(String(a || '')), y = Buffer.from(String(b || ''));
  return x.length === y.length && crypto.timingSafeEqual(x, y);
};
const digits = (v) => String(v || '').replace(/\D/g, '').slice(0, 15);
const sha    = (v) => crypto.createHash('sha256').update(v).digest('hex').slice(0, 40);

function needAdmin(req, res, next) {
  if (!safeEq(req.get('x-admin-key'), ADMIN_KEY))
    return res.status(403).json({ error: 'Admin key ভুল' });
  next();
}

// ── POST /register  (Android app → save FCM token) ───────────────────────────
app.post('/register', async (req, res) => {
  try {
    const { token, device, mobile } = req.body || {};
    if (typeof token !== 'string' || token.length < 40 || token.length > 4096)
      return res.status(400).json({ error: 'bad token' });
    await fsdb.collection('push_tokens').doc(sha(token)).set({
      token,
      mobile: digits(mobile),
      device: String(device || '').slice(0, 80),
      updatedAt: Date.now(),
    }, { merge: true });
    res.json({ ok: true });
  } catch (e) {
    console.error('register', e);
    res.status(500).json({ error: 'server error' });
  }
});

// ── POST /notify  (admin panel → send push) ──────────────────────────────────
app.post('/notify', needAdmin, async (req, res) => {
  try {
    const title  = String(req.body.title  || '').trim().slice(0, 100);
    const body   = String(req.body.body   || '').trim().slice(0, 500);
    const target = req.body.target === 'user' ? 'user' : req.body.target === 'batch' ? 'batch' : 'all';
    const batch  = String(req.body.batch || '').trim().slice(0, 60);
    const mobile = digits(req.body.mobile);

    if (!title || !body)
      return res.status(400).json({ error: 'Title ও Message দিন' });
    if (target === 'user' && mobile.length < 6)
      return res.status(400).json({ error: 'সঠিক মোবাইল নম্বর দিন' });
    if (target === 'batch' && !batch)
      return res.status(400).json({ error: 'Batch এর নাম দিন' });

    // Data-only: the app builds the notification itself (sound/vibration + tap -> overlay page)
    const mid = 'm' + Date.now();
    const message = {
      data: { title, body, kind: 'admin', id: mid, time: String(Date.now()) },
      android: { priority: 'high', ttl: '86400s' },
    };

    let result;
    if (target === 'all') {
      // topic + every registered token (same id => shown once per phone)
      let topicOk = false;
      try { await fcm.send({ ...message, topic: 'all' }); topicOk = true; } catch (e) { console.error('topic', e.message); }
      const snap = await fsdb.collection('push_tokens').get();
      const tokens = [...new Set(snap.docs.map((d) => d.data().token).filter(Boolean))];
      let ok = 0, failed = 0;
      for (let i = 0; i < tokens.length; i += 500) {
        const r = await fcm.sendEachForMulticast({ ...message, tokens: tokens.slice(i, i + 500) });
        ok += r.successCount; failed += r.failureCount;
      }
      if (!topicOk && !ok) return res.status(502).json({ error: 'কোনো device এ পাঠানো যায়নি' });
      result = { sent: 'all', ok, failed };
    } else if (target === 'batch') {
      const bk = batch.toLowerCase();
      const ms = await fsdb.collection('tutorial_courses').where('isMember', '==', true).get();
      const mobs = new Set();
      ms.forEach((d) => {
        const x = d.data();
        if (String(x.batch || '').trim().toLowerCase() !== bk) return;
        const m = digits(x.mobile);
        if (m) { mobs.add(m); if (m.startsWith('0')) mobs.add('88' + m); }
      });
      if (!mobs.size) return res.status(404).json({ error: 'এই batch এ কোনো member নেই' });
      const list = [...mobs], tokens = new Set();
      for (let i = 0; i < list.length; i += 30) {
        const s2 = await fsdb.collection('push_tokens').where('mobile', 'in', list.slice(i, i + 30)).get();
        s2.forEach((d) => { const t = d.data().token; if (t) tokens.add(t); });
      }
      if (!tokens.size) return res.status(404).json({ error: 'এই batch এর কারো device registered নেই' });
      const arr = [...tokens];
      let ok = 0, failed = 0;
      for (let i = 0; i < arr.length; i += 500) {
        const r = await fcm.sendEachForMulticast({ ...message, tokens: arr.slice(i, i + 500) });
        ok += r.successCount; failed += r.failureCount;
      }
      if (!ok) return res.status(502).json({ error: 'কোনো device এ পাঠানো যায়নি' });
      result = { sent: ok, failed };
    } else {
      const snap = await fsdb.collection('push_tokens').where('mobile', '==', mobile).get();
      if (snap.empty)
        return res.status(404).json({ error: 'এই user এর কোনো device registered নেই' });

      const docs = snap.docs.slice(0, 500);
      const r = await fcm.sendEachForMulticast({
        ...message,
        tokens: docs.map((d) => d.data().token),
      });

      const dead = [];
      r.responses.forEach((x, i) => {
        const c = x.error && x.error.code;
        if (
          c === 'messaging/registration-token-not-registered' ||
          c === 'messaging/invalid-registration-token'
        ) dead.push(docs[i].ref);
      });
      await Promise.all(dead.map((ref) => ref.delete()));

      result = { sent: r.successCount, failed: r.failureCount };
      if (!r.successCount)
        return res.status(502).json({ error: 'কোনো device এ পাঠানো যায়নি' });
    }

    await fsdb.collection('push_messages').add({
      title, body, target,
      mobile: target === 'user' ? mobile : '',
      batch: target === 'batch' ? batch : '',
      at: Date.now(),
      result,
    });
    res.json({ ok: true, ...result });
  } catch (e) {
    console.error('notify', e);
    res.status(500).json({ error: 'Send failed: ' + e.message });
  }
});

// ── GET /history  (admin panel → last messages + device count) ───────────────
app.get('/history', needAdmin, async (_req, res) => {
  try {
    const [msgs, cnt] = await Promise.all([
      fsdb.collection('push_messages').orderBy('at', 'desc').limit(50).get(),
      fsdb.collection('push_tokens').count().get(),
    ]);
    res.json({
      devices: cnt.data().count,
      messages: msgs.docs.map((d) => ({ id: d.id, ...d.data() })),
    });
  } catch (e) {
    console.error('history', e);
    res.status(500).json({ error: 'server error' });
  }
});


// ── Free-call registry: /phone/register, /phone/lookup (numbers are stored only as hashes) ──
const bdNum = (v) => {
  let d = String(v || '').replace(/\D/g, '');
  if (/^8801[3-9]\d{8}$/.test(d)) return d;
  if (/^01[3-9]\d{8}$/.test(d)) return '88' + d;
  if (/^1[3-9]\d{8}$/.test(d)) return '880' + d;
  return '';
};
const numHash = (n) => crypto.createHash('sha256').update('ytp-call:' + n).digest('hex');

app.post('/phone/register', async (req, res) => {
  try {
    const n = bdNum((req.body || {}).mobile);
    if (!n) return res.status(400).json({ error: 'bad number' });
    await fsdb.collection('call_users').doc(numHash(n)).set({ updatedAt: Date.now(), verified: false }, { merge: true });
    res.json({ ok: true });
  } catch (e) { console.error('phone/register', e); res.status(500).json({ error: 'server error' }); }
});

app.post('/phone/lookup', async (req, res) => {
  try {
    const list = Array.isArray((req.body || {}).hashes) ? req.body.hashes.slice(0, 500) : [];
    const ids = list.filter((h) => /^[0-9a-f]{64}$/.test(h));
    if (!ids.length) return res.json({ registered: [] });
    const refs = ids.map((h) => fsdb.collection('call_users').doc(h));
    const snaps = await fsdb.getAll(...refs);
    res.json({ registered: snaps.filter((x) => x.exists).map((x) => x.id) });
  } catch (e) { console.error('phone/lookup', e); res.status(500).json({ error: 'server error' }); }
});

// ── POST /chat  (Ras Clone chat screen → Claude reply) ───────────────────────
// Env vars on the host: ANTHROPIC_API_KEY (secret), CHAT_KEY (any long random string the app sends),
// optional CHAT_MODEL (default claude-sonnet-5-5). The Anthropic key never goes into the APK.
const CHAT_MODEL = process.env.CHAT_MODEL || 'claude-sonnet-5-5';
const CHAT_SYSTEM = process.env.CHAT_SYSTEM || 'You are a helpful assistant. Reply in the same language the user writes in. Keep answers clear and reasonably short.';
const chatHits = new Map(); // ip -> [timestamps]

app.post('/chat', async (req, res) => {
  const apiKey = process.env.ANTHROPIC_API_KEY, chatKey = process.env.CHAT_KEY;
  if (!apiKey || !chatKey) return res.status(503).json({ error: 'চ্যাট সার্ভারে সেট করা নেই (ANTHROPIC_API_KEY, CHAT_KEY)' });
  if (!safeEq(req.get('x-chat-key'), chatKey)) return res.status(403).json({ error: 'Chat key ভুল' });

  // 20 requests per minute per IP
  const now = Date.now(), ip = req.ip;
  const hits = (chatHits.get(ip) || []).filter((t) => now - t < 60000);
  if (hits.length >= 20) return res.status(429).json({ error: 'একটু পরে আবার চেষ্টা করুন' });
  hits.push(now); chatHits.set(ip, hits);
  if (chatHits.size > 5000) chatHits.clear();

  const raw = Array.isArray((req.body || {}).messages) ? req.body.messages.slice(-20) : [];
  const messages = [];
  for (const m of raw) {
    if (!m || (m.role !== 'user' && m.role !== 'assistant') || typeof m.content !== 'string') continue;
    const content = m.content.trim().slice(0, 4000);
    if (!content) continue;
    const last = messages[messages.length - 1];
    if (last && last.role === m.role) last.content += '\n' + content; // roles must alternate
    else messages.push({ role: m.role, content });
  }
  while (messages.length && messages[0].role !== 'user') messages.shift();
  if (!messages.length || messages[messages.length - 1].role !== 'user')
    return res.status(400).json({ error: 'মেসেজ নেই' });

  try {
    const r = await fetch('https://api.anthropic.com/v1/messages', {
      method: 'POST',
      headers: { 'content-type': 'application/json', 'x-api-key': apiKey, 'anthropic-version': '2023-06-01' },
      body: JSON.stringify({ model: CHAT_MODEL, max_tokens: 1024, system: CHAT_SYSTEM, messages }),
      signal: AbortSignal.timeout(55000),
    });
    const data = await r.json().catch(() => ({}));
    if (!r.ok) {
      console.error('chat upstream', r.status, JSON.stringify(data).slice(0, 300));
      return res.status(502).json({ error: 'উত্তর আনা যায়নি (' + r.status + ')' });
    }
    const text = (data.content || []).filter((b) => b.type === 'text').map((b) => b.text).join('').trim();
    res.json({ reply: text || '…' });
  } catch (e) {
    console.error('chat', e);
    res.status(504).json({ error: 'সার্ভার সাড়া দেয়নি, আবার চেষ্টা করুন' });
  }
});

// ── AI group rooms (Ras Clone "AI গ্রুপ") ─────────────────────────────────────
// Several people and several AIs (Claude, Gemini, ChatGPT) in one chat. The room owner adds each AI with
// their own API key; keys are stored encrypted (AES-256-GCM, ROOM_SECRET env var or ADMIN_KEY) and never
// sent back to any phone. An AI answers when it is @mentioned (@সবাই / @all → every AI).
const ROOM_KEY = crypto.createHash('sha256').update(process.env.ROOM_SECRET || ADMIN_KEY).digest();
const roomsCol = fsdb.collection('ai_rooms');
const BOT_KINDS = {
  claude: { label: 'Claude', model: process.env.ROOM_CLAUDE_MODEL || 'claude-sonnet-5-5', alias: ['claude'] },
  gemini: { label: 'Gemini', model: process.env.ROOM_GEMINI_MODEL || 'gemini-flash-latest', alias: ['gemini'] },
  openai: { label: 'ChatGPT', model: process.env.ROOM_OPENAI_MODEL || 'gpt-5-mini', alias: ['chatgpt', 'gpt', 'openai'] },
};
const ALL_TAGS = ['all', 'সবাই', 'ai'];

function encKey(plain) {
  const iv = crypto.randomBytes(12);
  const c = crypto.createCipheriv('aes-256-gcm', ROOM_KEY, iv);
  const data = Buffer.concat([c.update(plain, 'utf8'), c.final()]);
  return [iv, c.getAuthTag(), data].map((b) => b.toString('base64')).join('.');
}
function decKey(blob) {
  const [iv, tag, data] = String(blob).split('.').map((x) => Buffer.from(x, 'base64'));
  const d = crypto.createDecipheriv('aes-256-gcm', ROOM_KEY, iv);
  d.setAuthTag(tag);
  return Buffer.concat([d.update(data), d.final()]).toString('utf8');
}
const newToken = () => crypto.randomBytes(24).toString('hex');
const newId = () => crypto.randomBytes(6).toString('hex');
const newCode = () => Array.from(crypto.randomBytes(6), (b) => 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'[b % 32]).join('');
const cleanName = (v, max = 30) => String(v || '').replace(/\s+/g, ' ').trim().slice(0, max);
const handleOf = (name) => cleanName(name).toLowerCase().replace(/[^\p{L}\p{M}\p{N}_]+/gu, '') || 'ai';

let lastT = 0;
const stamp = () => (lastT = Math.max(Date.now(), lastT + 1));

async function addMsg(roomId, from, text) {
  const t = stamp();
  await roomsCol.doc(roomId).collection('msgs').doc(String(t)).set({ t, from, text: String(text).slice(0, 8000) });
  return t;
}

/** Loads the room and the member owning x-room-token; sends the error itself and returns null if not allowed. */
async function roomAuth(req, res) {
  const token = String(req.get('x-room-token') || '');
  const snap = await roomsCol.doc(String(req.params.id || '')).get();
  if (!snap.exists) { res.status(404).json({ error: 'গ্রুপ পাওয়া যায়নি' }); return null; }
  const room = snap.data();
  const h = sha(token);
  const meId = Object.keys(room.members || {}).find((k) => safeEq(room.members[k].tokenHash, h));
  if (!token || !meId) { res.status(403).json({ error: 'এই গ্রুপে আপনি নেই' }); return null; }
  return { ref: snap.ref, room, meId, me: room.members[meId] };
}

const publicBots = (room) => Object.entries(room.bots || {}).map(([id, b]) =>
  ({ id, kind: b.kind, name: b.name, handle: b.handle, model: b.model }));
const publicMembers = (room) => Object.entries(room.members || {}).map(([id, m]) =>
  ({ id, name: m.name, handle: m.handle, owner: !!m.owner }));

function uniqueHandle(room, name) {
  const taken = new Set([...Object.values(room.members || {}), ...Object.values(room.bots || {})].map((x) => x.handle));
  let h = handleOf(name), base = h, n = 2;
  while (taken.has(h) || ALL_TAGS.includes(h)) h = base + n++;
  return h;
}

/** Bots named in the text: by handle, by kind (@claude, @gemini, @gpt) or all of them (@সবাই / @all). */
function mentionedBots(room, text, exceptId) {
  const tags = [...String(text).matchAll(/@([\p{L}\p{M}\p{N}_]+)/gu)].map((m) => m[1].toLowerCase());
  const bots = Object.entries(room.bots || {}).filter(([id]) => id !== exceptId);
  if (tags.some((t) => ALL_TAGS.includes(t))) return bots;
  return bots.filter(([, b]) => tags.includes(b.handle) || tags.some((t) => (BOT_KINDS[b.kind] || {}).alias.includes(t)));
}

async function askBot(roomId, room, botId, bot) {
  const snap = await roomsCol.doc(roomId).collection('msgs').orderBy('t', 'desc').limit(30).get();
  const history = snap.docs.map((d) => d.data()).reverse();
  const turns = [];
  for (const m of history) {
    if (m.from.type === 'system') continue;
    const mine = m.from.type === 'bot' && m.from.id === botId;
    const role = mine ? 'assistant' : 'user';
    const content = mine ? m.text : m.from.name + ': ' + m.text;
    const last = turns[turns.length - 1];
    if (last && last.role === role) last.content += '\n\n' + content;
    else turns.push({ role, content });
  }
  while (turns.length && turns[0].role !== 'user') turns.shift();
  if (!turns.length) return null;
  if (turns[turns.length - 1].role !== 'user') turns.push({ role: 'user', content: '(continue)' });

  const others = [...publicMembers(room).map((m) => m.name + ' (মানুষ, @' + m.handle + ')'),
    ...publicBots(room).filter((b) => b.id !== botId).map((b) => b.name + ' (AI, @' + b.handle + ')')].join(', ');
  const system = 'You are ' + bot.name + ', an AI taking part in a group chat called "' + room.name + '". '
    + 'Others in the chat: ' + (others || 'none') + '. Messages from others start with "Name: ". '
    + 'Write only your own reply, without putting your name in front. Reply in the language the person wrote in. '
    + 'Keep replies conversational and reasonably short. To ask another AI something, mention them with @handle.';
  const key = decKey(bot.key);
  const model = bot.model || BOT_KINDS[bot.kind].model;
  const opts = (url, headers, body) => fetch(url, { method: 'POST', headers: { 'content-type': 'application/json', ...headers },
    body: JSON.stringify(body), signal: AbortSignal.timeout(90000) });

  let r, data, text = '';
  if (bot.kind === 'claude') {
    r = await opts('https://api.anthropic.com/v1/messages', { 'x-api-key': key, 'anthropic-version': '2023-06-01' },
      { model, max_tokens: 1500, system, messages: turns });
    data = await r.json().catch(() => ({}));
    text = (data.content || []).filter((b) => b.type === 'text').map((b) => b.text).join('');
  } else if (bot.kind === 'gemini') {
    r = await opts('https://generativelanguage.googleapis.com/v1beta/models/' + encodeURIComponent(model) + ':generateContent',
      { 'x-goog-api-key': key },
      { systemInstruction: { parts: [{ text: system }] },
        contents: turns.map((m) => ({ role: m.role === 'assistant' ? 'model' : 'user', parts: [{ text: m.content }] })) });
    data = await r.json().catch(() => ({}));
    text = ((((data.candidates || [])[0] || {}).content || {}).parts || []).map((p) => p.text || '').join('');
  } else {
    r = await opts('https://api.openai.com/v1/chat/completions', { authorization: 'Bearer ' + key },
      { model, messages: [{ role: 'system', content: system }, ...turns] });
    data = await r.json().catch(() => ({}));
    text = (((data.choices || [])[0] || {}).message || {}).content || '';
  }
  if (!r.ok) {
    const why = (data.error && (data.error.message || data.error.type)) || ('HTTP ' + r.status);
    throw new Error(String(why).slice(0, 200));
  }
  return text.trim() || '…';
}

/** Lets each mentioned bot answer in turn; a bot's answer can @mention another bot (two hops at most). */
async function runBots(roomId, text, exceptId, depth = 0) {
  if (depth > 2) return;
  const ref = roomsCol.doc(roomId);
  const snap = await ref.get();
  if (!snap.exists) return;
  const room = snap.data();
  for (const [botId, bot] of mentionedBots(room, text, exceptId)) {
    await ref.update({ ['thinking.' + botId]: Date.now() }).catch(() => {});
    try {
      const reply = await askBot(roomId, room, botId, bot);
      if (reply) {
        await addMsg(roomId, { type: 'bot', id: botId, name: bot.name, kind: bot.kind }, reply);
        await runBots(roomId, reply, botId, depth + 1);
      }
    } catch (e) {
      console.error('room bot', bot.kind, e.message);
      await addMsg(roomId, { type: 'system', id: '', name: '' }, bot.name + ' উত্তর দিতে পারেনি: ' + e.message);
    } finally {
      await ref.update({ ['thinking.' + botId]: fbAdmin.firestore.FieldValue.delete() }).catch(() => {});
    }
  }
}

app.post('/room/create', async (req, res) => {
  try {
    const roomName = cleanName((req.body || {}).roomName, 40), name = cleanName((req.body || {}).name);
    if (!roomName || !name) return res.status(400).json({ error: 'গ্রুপ ও নিজের নাম দিন' });
    const token = newToken(), memberId = newId(), code = newCode();
    const ref = roomsCol.doc();
    await ref.set({ name: roomName, code, createdAt: Date.now(), bots: {}, thinking: {},
      members: { [memberId]: { name, handle: handleOf(name), tokenHash: sha(token), owner: true, joinedAt: Date.now() } } });
    await addMsg(ref.id, { type: 'system', id: '', name: '' }, name + ' গ্রুপ খুলেছেন');
    res.json({ roomId: ref.id, name: roomName, code, memberId, token });
  } catch (e) { console.error('room/create', e); res.status(500).json({ error: 'server error' }); }
});

app.post('/room/join', async (req, res) => {
  try {
    const code = String((req.body || {}).code || '').trim().toUpperCase(), name = cleanName((req.body || {}).name);
    if (!code || !name) return res.status(400).json({ error: 'কোড ও নিজের নাম দিন' });
    const q = await roomsCol.where('code', '==', code).limit(1).get();
    if (q.empty) return res.status(404).json({ error: 'এই কোডে কোনো গ্রুপ নেই' });
    const ref = q.docs[0].ref, room = q.docs[0].data();
    if (Object.keys(room.members || {}).length >= 50) return res.status(400).json({ error: 'গ্রুপ পূর্ণ' });
    const token = newToken(), memberId = newId();
    await ref.update({ ['members.' + memberId]: { name, handle: uniqueHandle(room, name), tokenHash: sha(token), owner: false, joinedAt: Date.now() } });
    await addMsg(ref.id, { type: 'system', id: '', name: '' }, name + ' যোগ দিয়েছেন');
    res.json({ roomId: ref.id, name: room.name, code, memberId, token });
  } catch (e) { console.error('room/join', e); res.status(500).json({ error: 'server error' }); }
});

app.get('/room/:id/state', async (req, res) => {
  try {
    const a = await roomAuth(req, res); if (!a) return;
    const after = Number(req.query.after) || 0;
    const col = a.ref.collection('msgs');
    const snap = after
      ? await col.where('t', '>', after).orderBy('t').limit(200).get()
      : await col.orderBy('t', 'desc').limit(150).get();
    const messages = snap.docs.map((d) => d.data()).sort((x, y) => x.t - y.t);
    const now = Date.now(), bots = a.room.bots || {};
    const thinking = Object.entries(a.room.thinking || {})
      .filter(([id, t]) => bots[id] && now - t < 120000).map(([id]) => bots[id].name);
    res.json({ name: a.room.name, code: a.room.code, me: a.meId, owner: !!a.me.owner,
      members: publicMembers(a.room), bots: publicBots(a.room), thinking, messages });
  } catch (e) { console.error('room/state', e); res.status(500).json({ error: 'server error' }); }
});

const roomHits = new Map();
app.post('/room/:id/send', async (req, res) => {
  try {
    const a = await roomAuth(req, res); if (!a) return;
    const text = String((req.body || {}).text || '').trim().slice(0, 4000);
    if (!text) return res.status(400).json({ error: 'খালি মেসেজ' });
    const now = Date.now(), hits = (roomHits.get(a.meId) || []).filter((t) => now - t < 60000);
    if (hits.length >= 30) return res.status(429).json({ error: 'একটু ধীরে পাঠান' });
    hits.push(now); roomHits.set(a.meId, hits);
    if (roomHits.size > 5000) roomHits.clear();
    const t = await addMsg(req.params.id, { type: 'user', id: a.meId, name: a.me.name }, text);
    res.json({ t });
    runBots(req.params.id, text, null).catch((e) => console.error('runBots', e));
  } catch (e) { console.error('room/send', e); res.status(500).json({ error: 'server error' }); }
});

app.post('/room/:id/bot', async (req, res) => {
  try {
    const a = await roomAuth(req, res); if (!a) return;
    if (!a.me.owner) return res.status(403).json({ error: 'শুধু গ্রুপের মালিক AI যোগ করতে পারেন' });
    const b = req.body || {};
    if (!BOT_KINDS[b.kind]) return res.status(400).json({ error: 'AI বাছুন' });
    const key = String(b.key || '').trim();
    if (key.length < 10) return res.status(400).json({ error: 'API key দিন' });
    if (Object.keys(a.room.bots || {}).length >= 10) return res.status(400).json({ error: 'সর্বোচ্চ ১০টা AI' });
    const name = cleanName(b.name) || BOT_KINDS[b.kind].label;
    const id = newId(), handle = uniqueHandle(a.room, name);
    await a.ref.update({ ['bots.' + id]: { kind: b.kind, name, handle, model: cleanName(b.model, 80), key: encKey(key), addedAt: Date.now() } });
    await addMsg(req.params.id, { type: 'system', id: '', name: '' }, name + ' (AI) যোগ হয়েছে — ডাকতে লিখুন @' + handle);
    res.json({ id, handle });
  } catch (e) { console.error('room/bot', e); res.status(500).json({ error: 'server error' }); }
});

app.post('/room/:id/bot/remove', async (req, res) => {
  try {
    const a = await roomAuth(req, res); if (!a) return;
    if (!a.me.owner) return res.status(403).json({ error: 'শুধু গ্রুপের মালিক পারেন' });
    const id = String((req.body || {}).botId || ''), bot = (a.room.bots || {})[id];
    if (!bot) return res.status(404).json({ error: 'AI পাওয়া যায়নি' });
    await a.ref.update({ ['bots.' + id]: fbAdmin.firestore.FieldValue.delete() });
    await addMsg(req.params.id, { type: 'system', id: '', name: '' }, bot.name + ' (AI) সরানো হয়েছে');
    res.json({ ok: true });
  } catch (e) { console.error('room/bot/remove', e); res.status(500).json({ error: 'server error' }); }
});

app.post('/room/:id/leave', async (req, res) => {
  try {
    const a = await roomAuth(req, res); if (!a) return;
    if (a.me.owner) {
      const msgs = await a.ref.collection('msgs').listDocuments();
      for (let i = 0; i < msgs.length; i += 400) {
        const batch = fsdb.batch();
        msgs.slice(i, i + 400).forEach((d) => batch.delete(d));
        await batch.commit();
      }
      await a.ref.delete();
    } else {
      await a.ref.update({ ['members.' + a.meId]: fbAdmin.firestore.FieldValue.delete() });
      await addMsg(req.params.id, { type: 'system', id: '', name: '' }, a.me.name + ' গ্রুপ ছেড়েছেন');
    }
    res.json({ ok: true });
  } catch (e) { console.error('room/leave', e); res.status(500).json({ error: 'server error' }); }
});

app.get('/', (_req, res) => res.send('ok'));

app.listen(PORT, () => console.log('push backend on ' + PORT));

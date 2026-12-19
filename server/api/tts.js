// Zerkso AI voice: turns a reply into natural speech with Gemini TTS and streams it back as it is generated.
// The key stays on the server. Output: raw 16-bit mono PCM at 24 kHz.
const chat = require("./chat.js");

const MODEL = process.env.TTS_MODEL || "gemini-3.1-flash-tts-preview";
const VOICE = process.env.TTS_VOICE || "Kore"; // other prebuilt voices: Puck, Charon, Aoede, Fenrir, Leda, Zephyr, Orus
const DAILY_LIMIT = Number(process.env.TTS_DAILY_LIMIT || 150);
const MAX_CHARS = 600;
const BASE = "https://generativelanguage.googleapis.com/v1beta/models/" + MODEL;
const usage = new Map();

function underLimit(user) {
  const day = new Date().toISOString().slice(0, 10);
  const entry = usage.get(user);
  const count = entry && entry.day === day ? entry.count : 0;
  if (count >= DAILY_LIMIT) return false;
  usage.set(user, { day, count: count + 1 });
  return true;
}

const audioOf = (data) =>
  ((data && data.candidates && data.candidates[0] && data.candidates[0].content && data.candidates[0].content.parts) || [])
    .filter((p) => p.inlineData && p.inlineData.data)
    .map((p) => Buffer.from(p.inlineData.data, "base64"));

module.exports = async (req, res) => {
  if (req.method !== "POST") return res.status(405).json({ error: "method not allowed" });
  const auth = req.headers.authorization || "";
  const user = auth.startsWith("Bearer ") ? await chat.verifyGoogleToken(auth.slice(7)) : null;
  if (!user) return res.status(401).json({ error: "sign in required" });

  const text = req.body && typeof req.body.text === "string" ? req.body.text.trim() : "";
  if (!text || text.length > MAX_CHARS) return res.status(400).json({ error: "bad text" });
  if (!underLimit(user)) return res.status(429).json({ error: "daily limit reached" });

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 25000);
  const call = (url) =>
    fetch(url, {
      method: "POST",
      headers: { "x-goog-api-key": process.env.GEMINI_API_KEY, "Content-Type": "application/json" },
      body: JSON.stringify({
        contents: [{ parts: [{ text: "Say in a warm, natural, relaxed, friendly voice, like a real person chatting: " + text }] }],
        generationConfig: {
          responseModalities: ["AUDIO"],
          speechConfig: { voiceConfig: { prebuiltVoiceConfig: { voiceName: VOICE } } },
        },
      }),
      signal: controller.signal,
    });

  let sent = false;
  const send = (buf) => {
    if (!sent) {
      sent = true;
      res.status(200).setHeader("Content-Type", "application/octet-stream").setHeader("Cache-Control", "no-store");
    }
    res.write(buf);
  };
  const event = (block) => {
    for (const line of block.split(/\r?\n/)) {
      if (!line.startsWith("data:")) continue;
      try { audioOf(JSON.parse(line.slice(5))).forEach(send); } catch (e) { /* skip a broken event */ }
    }
  };

  try {
    // Streaming first: the phone starts playing while the rest is still being generated.
    try {
      const up = await call(BASE + ":streamGenerateContent?alt=sse");
      if (up.ok && up.body) {
        const reader = up.body.getReader();
        const decoder = new TextDecoder();
        let pending = "";
        for (;;) {
          const { done, value } = await reader.read();
          if (done) break;
          pending += decoder.decode(value, { stream: true });
          let m;
          while ((m = /\r?\n\r?\n/.exec(pending))) {
            event(pending.slice(0, m.index));
            pending = pending.slice(m.index + m[0].length);
          }
        }
        if (pending.trim()) event(pending);
      }
    } catch (e) {
      if (sent) return res.end(); // cut off mid-way: the phone keeps what it already received
    }
    // Fallback: one normal request when streaming is not available for this model.
    if (!sent) {
      const up = await call(BASE + ":generateContent");
      if (!up.ok) return res.status(up.status === 429 ? 429 : 502).json({ error: "tts failed" });
      audioOf(await up.json()).forEach(send);
    }
    if (!sent) return res.status(502).json({ error: "no audio" });
    res.end();
  } catch (e) {
    if (sent) return res.end();
    res.status(504).json({ error: "tts timed out" });
  } finally {
    clearTimeout(timer);
  }
};

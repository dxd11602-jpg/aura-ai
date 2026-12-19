// Zerkso AI voice: turns a reply into natural speech with Gemini TTS. The key stays on the server.
const chat = require("./chat.js");

const MODEL = process.env.TTS_MODEL || "gemini-3.1-flash-tts-preview";
const VOICE = process.env.TTS_VOICE || "Kore"; // other prebuilt voices: Puck, Charon, Aoede, Fenrir, Leda, Zephyr, Orus
const DAILY_LIMIT = Number(process.env.TTS_DAILY_LIMIT || 150);
const MAX_CHARS = 600;
const usage = new Map();

function underLimit(user) {
  const day = new Date().toISOString().slice(0, 10);
  const entry = usage.get(user);
  const count = entry && entry.day === day ? entry.count : 0;
  if (count >= DAILY_LIMIT) return false;
  usage.set(user, { day, count: count + 1 });
  return true;
}

module.exports = async (req, res) => {
  if (req.method !== "POST") return res.status(405).json({ error: "method not allowed" });
  const auth = req.headers.authorization || "";
  const user = auth.startsWith("Bearer ") ? await chat.verifyGoogleToken(auth.slice(7)) : null;
  if (!user) return res.status(401).json({ error: "sign in required" });

  const text = req.body && typeof req.body.text === "string" ? req.body.text.trim() : "";
  if (!text || text.length > MAX_CHARS) return res.status(400).json({ error: "bad text" });
  if (!underLimit(user)) return res.status(429).json({ error: "daily limit reached" });

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 20000);
  try {
    const upstream = await fetch(`https://generativelanguage.googleapis.com/v1beta/models/${MODEL}:generateContent`, {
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
    if (!upstream.ok) return res.status(upstream.status === 429 ? 429 : 502).json({ error: "tts failed" });
    const data = await upstream.json();
    const part = ((data.candidates || [])[0]?.content?.parts || []).find((p) => p.inlineData && p.inlineData.data);
    if (!part) return res.status(502).json({ error: "no audio" });
    // Raw 16-bit mono PCM at 24 kHz.
    res.status(200).setHeader("Content-Type", "application/octet-stream").send(Buffer.from(part.inlineData.data, "base64"));
  } catch (e) {
    res.status(504).json({ error: "tts timed out" });
  } finally {
    clearTimeout(timer);
  }
};

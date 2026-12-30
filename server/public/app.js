// Zerkso web: chat and voice only. No device control from the browser.
// The Google ID token is kept in memory only and sent to /api/chat and
// /api/tts, which verify it server-side and decide plan and model.
"use strict";

const GOOGLE_CLIENT_ID = "743336532115-c56it1bkak636rgnkhggh1c03n83oktt.apps.googleusercontent.com";
let idToken = null;
const history = [];

const chatEl = document.getElementById("chat");
const textEl = document.getElementById("text");
const sendEl = document.getElementById("send");
const micEl = document.getElementById("mic");

function bubble(text, cls) {
  const div = document.createElement("div");
  div.className = "msg " + cls;
  div.textContent = text;
  chatEl.appendChild(div);
  chatEl.scrollTop = chatEl.scrollHeight;
  return div;
}

function setEnabled(on) {
  textEl.disabled = !on;
  sendEl.disabled = !on;
  micEl.disabled = !on || !(window.SpeechRecognition || window.webkitSpeechRecognition);
}

window.addEventListener("load", () => {
  if ("serviceWorker" in navigator) navigator.serviceWorker.register("/sw.js").catch(() => {});
  const init = () => {
    if (!window.google || !google.accounts) return setTimeout(init, 300);
    google.accounts.id.initialize({
      client_id: GOOGLE_CLIENT_ID,
      callback: (response) => {
        idToken = response.credential;
        document.getElementById("welcome").textContent = "تمام، اكتب أو دوس الميكروفون واتكلم.";
        setEnabled(true);
        textEl.focus();
      },
    });
    google.accounts.id.renderButton(document.getElementById("signin"),
      { theme: "filled_blue", size: "large", text: "signin_with" });
  };
  init();
});

async function speak(text) {
  // Prefer the natural voice from /api/tts (raw 24 kHz PCM); fall back to
  // the browser voice when the plan does not include it.
  try {
    const r = await fetch("/api/tts", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: "Bearer " + idToken },
      body: JSON.stringify({ text }),
    });
    if (!r.ok) throw new Error("tts " + r.status);
    const pcm = new Int16Array(await r.arrayBuffer());
    const ctx = new (window.AudioContext || window.webkitAudioContext)({ sampleRate: 24000 });
    const buffer = ctx.createBuffer(1, pcm.length, 24000);
    const channel = buffer.getChannelData(0);
    for (let i = 0; i < pcm.length; i++) channel[i] = pcm[i] / 32768;
    const source = ctx.createBufferSource();
    source.buffer = buffer;
    source.connect(ctx.destination);
    source.start();
  } catch (e) {
    const utterance = new SpeechSynthesisUtterance(text);
    utterance.lang = "ar-EG";
    speechSynthesis.speak(utterance);
  }
}

async function send(text, voice) {
  bubble(text, "user");
  history.push({ role: "user", content: text });
  const pending = bubble("بيفكر…", "bot");
  try {
    const r = await fetch("/api/chat", {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: "Bearer " + idToken },
      body: JSON.stringify({ messages: history, voice: !!voice }),
    });
    const data = await r.json().catch(() => ({}));
    if (!r.ok) throw new Error((data.error && data.error.message) || data.error || ("خطأ " + r.status));
    const reply = data.choices[0].message.content;
    pending.textContent = reply;
    history.push({ role: "assistant", content: reply });
    if (voice) speak(reply);
  } catch (e) {
    pending.textContent = "حصلت مشكلة: " + e.message;
    history.pop();
  }
  chatEl.scrollTop = chatEl.scrollHeight;
}

document.getElementById("composer").addEventListener("submit", (event) => {
  event.preventDefault();
  const text = textEl.value.trim();
  if (!text || !idToken) return;
  textEl.value = "";
  send(text, false);
});

micEl.addEventListener("click", () => {
  const Recognition = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!Recognition || !idToken) return;
  const recognition = new Recognition();
  recognition.lang = "ar-EG";
  recognition.interimResults = false;
  micEl.textContent = "⏺";
  recognition.onresult = (event) => send(event.results[0][0].transcript, true);
  recognition.onend = () => { micEl.textContent = "🎙"; };
  recognition.onerror = () => { micEl.textContent = "🎙"; };
  recognition.start();
});

// Owner-only page to activate a plan after a payment arrives. Needs the ADMIN_KEY environment variable.
const crypto = require("crypto");
const plans = require("../lib/plans");

const PAGE = `<!doctype html><html lang="ar" dir="rtl"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="robots" content="noindex"><title>Zerkso admin</title>
<style>body{font-family:system-ui,sans-serif;background:#0b0f19;color:#e8ecf4;max-width:480px;margin:0 auto;padding:20px}input,select,button{width:100%;padding:12px;margin:6px 0;border-radius:10px;border:1px solid #2a3350;background:#141b2d;color:#fff;font-size:16px}button{background:#3d76ee;border:0}pre{background:#141b2d;padding:12px;border-radius:10px;white-space:pre-wrap;word-break:break-all}</style></head><body>
<h2>تفعيل خطة</h2>
<input id="key" type="password" placeholder="ADMIN_KEY" autocomplete="off">
<input id="email" type="email" placeholder="إيميل المشترك (Gmail)" autocomplete="off">
<select id="plan"><option value="cloud">سحابة</option><option value="sky">سماء</option><option value="orbit">مدار</option><option value="free">مجاني (إلغاء)</option></select>
<select id="months"><option value="1">شهر</option><option value="6">6 شهور</option><option value="12">سنة</option></select>
<button onclick="go(true)">تفعيل</button><button onclick="go(false)" style="background:#2a3350">استعلام</button>
<pre id="out"></pre>
<script>
async function go(activate){
  const body={email:document.getElementById('email').value.trim()};
  if(activate){body.plan=document.getElementById('plan').value;body.months=Number(document.getElementById('months').value);}
  const r=await fetch('/api/admin',{method:'POST',headers:{'Content-Type':'application/json','x-admin-key':document.getElementById('key').value},body:JSON.stringify(body)});
  document.getElementById('out').textContent=JSON.stringify(await r.json(),null,2);
}
</script></body></html>`;

const same = (a, b) => {
  const ha = crypto.createHash("sha256").update(String(a)).digest();
  const hb = crypto.createHash("sha256").update(String(b)).digest();
  return crypto.timingSafeEqual(ha, hb);
};

module.exports = async (req, res) => {
  if (req.method === "GET") return res.status(200).setHeader("Content-Type", "text/html; charset=utf-8").send(PAGE);
  if (req.method !== "POST") return res.status(405).json({ error: "method not allowed" });
  const key = process.env.ADMIN_KEY || "";
  if (key.length < 16) return res.status(503).json({ error: "set ADMIN_KEY (16+ characters) in Vercel first" });
  if (!same(req.headers["x-admin-key"] || "", key)) {
    await new Promise((r) => setTimeout(r, 800));
    return res.status(401).json({ error: "wrong key" });
  }
  const body = req.body || {};
  const email = String(body.email || "").trim().toLowerCase();
  if (!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email)) return res.status(400).json({ error: "bad email" });
  if (body.plan !== undefined) {
    if (!plans.PLANS[body.plan]) return res.status(400).json({ error: "bad plan" });
    const months = Math.floor(Number(body.months));
    if (![1, 6, 12].includes(months) && body.plan !== "free") return res.status(400).json({ error: "months must be 1, 6 or 12" });
    await plans.setPlan(email, body.plan, body.plan === "free" ? 0 : months);
  }
  const plan = await plans.getPlan(email);
  res.status(200).json({
    email,
    plan: plan.key,
    until: plan.until ? new Date(plan.until).toISOString() : null,
    used: await plans.usedTokens(email, plan),
    budget: plan.budget,
  });
};

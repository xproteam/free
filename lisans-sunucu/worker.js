// Cloudflare Worker. Gerekli: KV bağlantısı "LIC", secret "ADMIN_PASSWORD".
const save = (env, key, rec) => env.LIC.put("key:" + key, JSON.stringify(rec),
  { metadata: { name: rec.name || "", expires: rec.expires, used: !!rec.device } });
const json = (o, s = 200) => new Response(JSON.stringify(o), { status: s, headers: { "content-type": "application/json" } });
const PAGE = `<!doctype html><meta charset=utf-8><meta name=viewport content="width=device-width"><title>Lisans</title>
<style>body{font:16px sans-serif;padding:16px;max-width:480px}input,select,button{width:100%;padding:10px;margin:4px 0;box-sizing:border-box}</style>
<input id=password type=password placeholder="Yönetici şifresi"><input id=name placeholder="Müşteri adı">
<select id=mode><option value=xtream>Xtream</option><option value=m3u>M3U</option></select>
<input id=host placeholder="Sunucu (Xtream)"><input id=user placeholder="Kullanıcı"><input id=pass placeholder="Şifre"><input id=url placeholder="M3U adresi">
<input id=days type=number value=30 placeholder="Gün"><input id=key placeholder="Lisans (sıfırla / iptal)">
<button onclick="go('create')">Yeni lisans üret</button><button onclick="go('extend')">Süre uzat (Gün kadar)</button><button onclick="go('source')">Kaynağı değiştir</button><button onclick="go('reset')">Cihazı sıfırla</button>
<button onclick="go('revoke')">İptal et</button><button onclick="go('list')">Lisansları listele</button><pre id=out style="white-space:pre-wrap"></pre><div id=list></div>
<script>async function go(action){const b={action};for(const e of document.querySelectorAll('input,select'))b[e.id]=e.value.trim();
const r=await fetch('/api/admin',{method:'POST',body:JSON.stringify(b)});const d=await r.json();list.textContent='';
if(!d.items){out.textContent=JSON.stringify(d);return}out.textContent=d.items.length+' lisans (seçmek için dokun)';
for(const i of d.items){const e=document.createElement('button');e.textContent=i.key+' · '+(i.name||'-')+' · '+new Date(i.expires).toLocaleDateString('tr-TR')+(i.expires<Date.now()?' (bitti)':'')+(i.used?' · kullanımda':' · boş');
e.onclick=()=>{key.value=i.key;document.getElementById('name').value=i.name||'';scrollTo(0,0)};list.appendChild(e)}}</script>`;

export default {
  async fetch(req, env) {
    const path = new URL(req.url).pathname;
    if (req.method === "GET") return new Response(PAGE, { headers: { "content-type": "text/html;charset=utf-8" } });
    const b = await req.json().catch(() => null);
    if (!b) return json({ error: "istek" }, 400);
    const ip = "fail:" + req.headers.get("cf-connecting-ip");
    const fails = Number(await env.LIC.get(ip)) || 0;
    if (fails >= 10) return json({ error: "cok deneme" }, 429);
    const fail = async () => { await env.LIC.put(ip, String(fails + 1), { expirationTtl: 3600 }); return json({ error: "gecersiz" }, 403); };

    if (path === "/api/activate") {
      const rec = await env.LIC.get("key:" + b.key, "json");
      if (!rec || rec.expires < Date.now() || !b.device || (rec.device && rec.device !== b.device)) return fail();
      if (!rec.device) { rec.device = b.device; await save(env, b.key, rec); }
      return json(rec.source);
    }
    if (path !== "/api/admin" || !env.ADMIN_PASSWORD || b.password !== env.ADMIN_PASSWORD) return fail();
    if (b.action === "list") {
      const items = [];
      let cursor;
      do {
        const page = await env.LIC.list({ prefix: "key:", cursor });
        for (const k of page.keys) items.push({ key: k.name.slice(4), ...k.metadata });
        cursor = page.list_complete ? null : page.cursor;
      } while (cursor);
      return json({ items: items.sort((x, y) => x.expires - y.expires) });
    }
    const source = { mode: b.mode, host: b.host, user: b.user, pass: b.pass, url: b.url };
    const complete = b.mode === "xtream" ? b.host && b.user && b.pass : b.url;
    const days = Number(b.days) || 30;
    if (b.action === "create") {
      if (!complete) return json({ error: "kaynak eksik" }, 400);
      let key;
      do { key = String(100000 + (crypto.getRandomValues(new Uint32Array(1))[0] % 900000)); }
      while (await env.LIC.get("key:" + key));
      await save(env, key, { source, name: b.name, device: "", expires: Date.now() + days * 864e5 });
      return json({ lisans: key });
    }
    const rec = await env.LIC.get("key:" + b.key, "json");
    if (!rec) return json({ error: "lisans yok" }, 404);
    if (b.action === "revoke") await env.LIC.delete("key:" + b.key);
    else {
      if (b.action === "reset") rec.device = "";
      else if (b.action === "extend") rec.expires = Math.max(rec.expires, Date.now()) + days * 864e5;
      else if (b.action === "source") {
        if (!complete) return json({ error: "kaynak eksik" }, 400);
        rec.source = source;
      } else return json({ error: "islem" }, 400);
      if (b.name) rec.name = b.name;
      await save(env, b.key, rec);
    }
    return json({ tamam: true });
  }
};

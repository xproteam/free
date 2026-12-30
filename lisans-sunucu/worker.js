// Cloudflare Worker. Gerekli: KV bağlantısı "LIC", secret "ADMIN_PASSWORD".
const save = (env, key, rec) => env.LIC.put("key:" + key, JSON.stringify(rec),
  { metadata: { name: rec.name || "", expires: rec.expires, used: !!rec.device } });
const json = (o, s = 200) => new Response(JSON.stringify(o), { status: s, headers: { "content-type": "application/json" } });
const PAGE = `<!doctype html><html lang=tr><meta charset=utf-8><meta name=viewport content="width=device-width,initial-scale=1"><title>Kaplan Lisans Paneli</title>
<style>
*{box-sizing:border-box}body{margin:0;font:14px system-ui,Segoe UI,sans-serif;background:radial-gradient(1100px 500px at 50% -10%,#2a1c4d,#0b0a14 70%) fixed #0b0a14;color:#f4f2fb;min-height:100vh}
.wrap{max-width:1120px;margin:auto;padding:24px 16px}
.panel{background:#15132499;border:1px solid #ffffff14;border-radius:18px;padding:20px;box-shadow:0 20px 50px #0006}
.brand{font-size:19px;font-weight:700}.brand small{display:block;font-size:11px;font-weight:600;letter-spacing:.18em;color:#f5b942}
header{display:flex;justify-content:space-between;align-items:center;margin-bottom:20px}
#login{max-width:360px;margin:12vh auto;text-align:center}
input,select{width:100%;padding:12px 14px;margin:5px 0;border-radius:11px;border:1px solid #ffffff1c;background:#0c0b17;color:#fff;font:inherit;outline:0}
input:focus,select:focus{border-color:#f5b942}
button{padding:9px 13px;border:1px solid #ffffff1c;border-radius:10px;background:#ffffff0a;color:#fff;font:600 13px system-ui;cursor:pointer}button:hover{border-color:#f5b942}
.go{width:100%;margin-top:10px;padding:13px;border:0;background:linear-gradient(90deg,#f5b942,#ff7a1f);color:#1a0b00;font-weight:700}
.stats{display:grid;grid-template-columns:repeat(4,1fr);gap:12px;margin-bottom:16px}.stats div{padding:14px 18px}.stats b{display:block;font-size:28px}.stats span{color:#a7a2c4}
.cols{display:grid;grid-template-columns:340px 1fr;gap:16px;align-items:start}h2{margin:0 0 10px;font-size:15px}
.card{display:grid;grid-template-columns:1fr auto;gap:6px 12px;padding:14px 0;border-top:1px solid #ffffff12}.code{grid-area:1/1;font:700 20px ui-monospace,monospace;letter-spacing:3px;color:#f5b942}
.tag{grid-area:1/2;justify-self:end;align-self:center;font-size:12px;padding:3px 10px;border-radius:99px;background:#12866f}.card div{grid-column:1/-1;color:#a7a2c4}.card div:last-child{display:flex;flex-wrap:wrap;gap:6px}.red{color:#ff8a98}
#msg{position:fixed;left:16px;right:16px;bottom:16px;max-width:480px;margin:auto;padding:13px;border-radius:12px;background:#f5b942;color:#1a0b00;font-weight:600;text-align:center}
@media(max-width:760px){.cols{grid-template-columns:1fr}.stats{grid-template-columns:repeat(2,1fr)}}
[hidden]{display:none!important}
</style>
<div class=wrap>
<div id=login class=panel><div class=brand>🐯 Kaplan Player<small>PREMIUM LİSANS PANELİ</small></div><br>
<input id=password type=password placeholder="Yönetici şifresi"><button class=go id=enter>Giriş yap</button></div>
<div id=app hidden>
<header><div class=brand>🐯 Kaplan Player<small>PREMIUM LİSANS PANELİ</small></div><span><button id=load>Yenile</button> <button id=out>Çıkış</button></span></header>
<div class=stats><div class=panel><b id=s0>0</b><span>Toplam lisans</span></div><div class=panel><b id=s1>0</b><span>Kullanımda</span></div><div class=panel><b id=s2>0</b><span>Boşta</span></div><div class=panel><b id=s3>0</b><span>Süresi biten</span></div></div>
<div class=cols>
<section class=panel><h2 id=title>Yeni lisans</h2><input id=name placeholder="Müşteri adı">
<select id=mode><option value=xtream>Xtream</option><option value=m3u>M3U</option></select>
<div id=xt><input id=host placeholder="Sunucu (http://adres:port)"><input id=user placeholder="Kullanıcı adı"><input id=pass placeholder="Şifre"></div>
<input id=url placeholder="M3U adresi" hidden>
<input id=days type=number min=1 value=30 placeholder="Süre (gün)">
<button class=go id=save>Lisans üret</button><button class=go id=cancel hidden>Vazgeç</button></section>
<section class=panel><h2 id=count>Lisanslar</h2><input id=search placeholder="Ad veya kod ara"><div id=list></div></section>
</div><section class=panel style="margin-top:16px"><h2>Duyuru ve destek</h2>
<textarea id=ntext rows=3 maxlength=1000 placeholder="Tüm kullanıcılara gösterilecek duyuru (boş bırakırsan kapanır)" style="width:100%;padding:12px;border-radius:11px;background:#0c0b17;color:#fff;border:1px solid #ffffff1c;font:inherit"></textarea>
<input id=nsupport maxlength=200 placeholder="Destek bilgisi (WhatsApp, Telegram, e-posta)"><button class=go id=nsave>Kaydet ve yayınla</button></section></div></div><div id=msg hidden></div>
<script>
var $=function(i){return document.getElementById(i)},items=[],editing='',timer;
function say(t){$('msg').textContent=t;$('msg').hidden=false;clearTimeout(timer);timer=setTimeout(function(){$('msg').hidden=true},6000)}
async function api(b){b.password=$('password').value;
try{var r=await fetch('/api/admin',{method:'POST',body:JSON.stringify(b)}),d=await r.json();
if(r.ok)return d;say(r.status==429?'Çok fazla hatalı deneme. Bir saat bekleyin.':r.status==403?'Şifre yanlış.':d.error=='kaynak eksik'?'Yayın bilgilerini eksiksiz doldurun.':'İşlem yapılamadı: '+d.error)}
catch(e){say('Sunucuya ulaşılamadı.')}return null}
async function load(){var d=await api({action:'list'});if(d){items=d.items;$('login').hidden=true;$('app').hidden=false;draw()}}
function el(tag,text,cls){var e=document.createElement(tag);e.textContent=text;if(cls)e.className=cls;return e}
function stats(){var n=[items.length,0,0,0];items.forEach(function(i){if(i.expires<=Date.now())n[3]++;else if(i.used)n[1]++;else n[2]++});n.forEach(function(v,k){$('s'+k).textContent=v})}
function draw(){stats();var q=$('search').value.toLocaleLowerCase('tr');$('list').textContent='';$('count').textContent='Lisanslar ('+items.length+')';
items.forEach(function(i){if((i.key+' '+(i.name||'')).toLocaleLowerCase('tr').indexOf(q)<0)return;
var left=Math.ceil((i.expires-Date.now())/864e5),c=el('div','','card'),tag=el('span',left<=0?'Süresi bitti':i.used?'Kullanımda':'Boş','tag'),row=el('div','');
if(left<=0)tag.style.background='#a3263a';else if(!i.used)tag.style.background='#2f4bc7';
c.append(tag,el('span',i.key,'code'),el('div',(i.name||'İsimsiz')+' · '+new Date(i.expires).toLocaleDateString('tr-TR')+(left>0?' · '+left+' gün kaldı':'')));
function btn(t,f,cls){var b=el('button',t,cls);b.onclick=f;row.append(b)}
btn('Kopyala',function(){navigator.clipboard.writeText(i.key);say('Kod kopyalandı: '+i.key)});
btn('Süre uzat',function(){var n=prompt('Kaç gün eklensin?','30');if(n>0)act({action:'extend',key:i.key,days:n},'Süre uzatıldı.')});
btn('Kaynağı değiştir',function(){edit(i)});
btn('Cihazı sıfırla',function(){if(confirm(i.key+' cihaz bağlantısı sıfırlansın mı?'))act({action:'reset',key:i.key},'Cihaz sıfırlandı.')});
btn('İptal et',function(){if(confirm(i.key+' lisansı silinsin mi?'))act({action:'revoke',key:i.key},'Lisans iptal edildi.')},'red');
c.append(row);$('list').append(c)})}
async function act(b,done){if(await api(b)){say(done+' Listeye yansıması bir dakikayı bulabilir.');load();return true}return false}
function edit(i){editing=i?i.key:'';$('title').textContent=i?'Kaynağı değiştir: '+i.key:'Yeni lisans';$('save').textContent=i?'Kaynağı kaydet':'Lisans üret';
$('cancel').hidden=!i;$('days').hidden=!!i;$('name').value=i?i.name||'':'';if(i)scrollTo(0,0)}
$('mode').onchange=function(){var m=$('mode').value=='m3u';$('xt').hidden=m;$('url').hidden=!m};
$('load').onclick=load;
async function loadNotice(){var n=await api({action:'getnotice'});if(n){$('ntext').value=n.text||'';$('nsupport').value=n.support||''}}
$('enter').addEventListener('click',loadNotice);$('password').addEventListener('keydown',function(e){if(e.key=='Enter')loadNotice()});
$('nsave').onclick=async function(){if(await api({action:'notice',text:$('ntext').value.trim(),support:$('nsupport').value.trim()}))say('Yayınlandı. Kullanıcılar uygulamayı açınca görür.')};$('enter').onclick=load;$('out').onclick=function(){location.reload()};$('search').oninput=draw;$('cancel').onclick=function(){edit()};
$('password').onkeydown=function(e){if(e.key=='Enter')load()};
$('save').onclick=async function(){var b={action:editing?'source':'create',key:editing};
['name','mode','host','user','pass','url','days'].forEach(function(k){b[k]=$(k).value.trim()});b.host=b.host.replace(/[/]+$/,'');
$('save').disabled=true;var d=await api(b);$('save').disabled=false;if(!d)return;
say(d.lisans?'Yeni lisans: '+d.lisans:'Kaynak değiştirildi.');if(d.lisans)items.unshift({key:d.lisans,name:b.name,expires:Date.now()+(Number(b.days)||30)*864e5});edit();draw()};
</script></html>`;

export default {
  async fetch(req, env) {
    const path = new URL(req.url).pathname;
    if (req.method === "GET" && path === "/api/notice") return json((await env.LIC.get("notice", "json")) || {});
    if (req.method === "GET") return new Response(PAGE, { headers: { "content-type": "text/html;charset=utf-8" } });
    const b = await req.json().catch(() => null);
    if (!b) return json({ error: "istek" }, 400);
    const ip = "fail:" + path + req.headers.get("cf-connecting-ip");
    const fails = Number(await env.LIC.get(ip)) || 0;
    const limited = fails >= 10;
    if (limited && path !== "/api/activate") return json({ error: "cok deneme" }, 429);
    const fail = async () => { await env.LIC.put(ip, String(fails + 1), { expirationTtl: 3600 }); return json({ error: "gecersiz" }, 403); };

    if (path === "/api/activate") {
      const rec = await env.LIC.get("key:" + b.key, "json");
      // Sınır aşıldıysa yalnızca bu cihaza zaten bağlı lisans denetlenebilir
      if (limited && !(rec && rec.device === b.device)) return json({ error: "cok deneme" }, 429);
      // Cihaz sıfırlandıysa eski telefon arka planda kendini yeniden bağlayamaz
      if (b.renew && rec && !rec.device) return fail();
      if (!rec || rec.expires < Date.now() || !b.device || (rec.device && rec.device !== b.device)) return fail();
      if (!rec.device) { rec.device = b.device; await save(env, b.key, rec); }
      return json({ ...rec.source, expires: rec.expires });
    }
    if (path !== "/api/admin" || !env.ADMIN_PASSWORD || b.password !== env.ADMIN_PASSWORD) return fail();
    if (b.action === "getnotice") return json((await env.LIC.get("notice", "json")) || {});
    if (b.action === "notice") {
      await env.LIC.put("notice", JSON.stringify({ text: String(b.text || "").slice(0, 1000), support: String(b.support || "").slice(0, 200) }));
      return json({ tamam: true });
    }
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

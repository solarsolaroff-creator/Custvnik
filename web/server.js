import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const PORT = process.env.PORT || 3000;
const UPSTREAM = 'https://ms-edu.tatar.ru';

// simple in-memory gifts backend
const giftUsers = new Map(); // key: userId -> { balance, owned:[], inbox:[] }
const diagStore = new Map(); // id -> {text, ts, app}
function makeId(){ return Math.random().toString(36).slice(2,10) + Date.now().toString(36).slice(-4); }
function getUser(id){ if(!giftUsers.has(id)) giftUsers.set(id,{balance:500,owned:[],inbox:[]}); return giftUsers.get(id); }
const giftCatalog = [
  {id:'star',title:'Звезда',emoji:'⭐',price:50},{id:'fire',title:'Огонь',emoji:'🔥',price:75},{id:'cake',title:'Торт',emoji:'🎂',price:100},
  {id:'game',title:'Геймпад',emoji:'🎮',price:150},{id:'rocket',title:'Ракета',emoji:'🚀',price:200},{id:'diamond',title:'Алмаз',emoji:'💎',price:350},
  {id:'crown',title:'Корона',emoji:'👑',price:500},{id:'trophy',title:'Кубок',emoji:'🏆',price:700}
];
async function readJson(req){ return await new Promise((resolve)=>{ const chunks=[]; req.on('data',c=>chunks.push(c)); req.on('end',()=>{ try{ resolve(JSON.parse(Buffer.concat(chunks).toString()||'{}')); }catch{ resolve({}); } }); }); }

const mime = {
  '.html':'text/html; charset=utf-8', '.js':'application/javascript; charset=utf-8', '.css':'text/css; charset=utf-8',
  '.json':'application/json; charset=utf-8', '.webmanifest':'application/manifest+json; charset=utf-8', '.svg':'image/svg+xml', '.png':'image/png'
};

function send(res, status, body, headers={}) {
  res.writeHead(status, { 'access-control-allow-origin': '*', ...headers });
  res.end(body);
}

const server = http.createServer(async (req, res) => {
  try {
    const u = new URL(req.url, `http://${req.headers.host || 'localhost'}`);
    const p = u.pathname;

    if (req.method === 'OPTIONS') {
      return send(res, 204, '', {
        'access-control-allow-methods': 'GET,POST,PUT,PATCH,DELETE,OPTIONS',
        'access-control-allow-headers': req.headers['access-control-request-headers'] || '*'
      });
    }

    // Diagnostics upload (for debugging)
    if (p === '/diag/upload' && req.method === 'POST') {
      const body = await readJson(req);
      const text = String(body.text || '').slice(0, 400000);
      if (!text) return send(res, 400, JSON.stringify({error:'empty'}), {'content-type':'application/json'});
      const id = makeId();
      diagStore.set(id, { text, ts: Date.now(), app: String(body.app||'').slice(0,40) });
      while (diagStore.size > 50) diagStore.delete(diagStore.keys().next().value);
      return send(res, 200, JSON.stringify({ok:true,id,url:`/diag/${id}`}), {'content-type':'application/json'});
    }
    if (p.startsWith('/diag/') && req.method === 'GET') {
      const id = p.slice('/diag/'.length).trim();
      const item = diagStore.get(id);
      if (!item) return send(res, 404, 'not found', {'content-type':'text/plain; charset=utf-8'});
      return send(res, 200, item.text, {'content-type':'text/plain; charset=utf-8'});
    }

    // Gifts API (real)
    if (p.startsWith('/gifts/')) {
      const body = await readJson(req);
      const uid = String(body.userId || u.searchParams.get('userId') || 'anon').slice(0,80);
      const me = getUser(uid);
      if (p === '/gifts/catalog') return send(res,200,JSON.stringify({catalog:giftCatalog,currency:'каст мани'}),{'content-type':'application/json'});
      if (p === '/gifts/me') return send(res,200,JSON.stringify({userId:uid,balance:me.balance,owned:me.owned,inbox:me.inbox,currency:'каст мани'}),{'content-type':'application/json'});
      if (p === '/gifts/buy') {
        const gift = giftCatalog.find(g=>g.id===body.giftId);
        if(!gift) return send(res,404,JSON.stringify({error:'gift not found'}),{'content-type':'application/json'});
        if(me.balance < gift.price) return send(res,400,JSON.stringify({error:'not enough kast mani'}),{'content-type':'application/json'});
        me.balance -= gift.price; me.owned.push({giftId:gift.id,ts:Date.now()});
        return send(res,200,JSON.stringify({ok:true,balance:me.balance,owned:me.owned,currency:'каст мани'}),{'content-type':'application/json'});
      }
      if (p === '/gifts/send') {
        const gift = giftCatalog.find(g=>g.id===body.giftId);
        const to = String(body.toUserId||'').slice(0,80);
        if(!gift || !to) return send(res,400,JSON.stringify({error:'bad request'}),{'content-type':'application/json'});
        if(me.balance < gift.price) return send(res,400,JSON.stringify({error:'not enough kast mani'}),{'content-type':'application/json'});
        me.balance -= gift.price;
        const rec = getUser(to);
        rec.inbox.push({from:uid,giftId:gift.id,title:gift.title,emoji:gift.emoji,ts:Date.now()});
        return send(res,200,JSON.stringify({ok:true,balance:me.balance,currency:'каст мани'}),{'content-type':'application/json'});
      }
      if (p === '/gifts/claim') {
        const ts = Number(body.ts||0);
        const idx = me.inbox.findIndex(x=>x.ts===ts);
        if(idx<0) return send(res,404,JSON.stringify({error:'not found'}),{'content-type':'application/json'});
        const [g]=me.inbox.splice(idx,1); me.owned.push({giftId:g.giftId,from:g.from,ts:Date.now()});
        return send(res,200,JSON.stringify({ok:true,owned:me.owned,inbox:me.inbox}),{'content-type':'application/json'});
      }
      if (p === '/gifts/bonus') { me.balance += 100; return send(res,200,JSON.stringify({ok:true,balance:me.balance,currency:'каст мани'}),{'content-type':'application/json'}); }
      return send(res,404,JSON.stringify({error:'unknown'}),{'content-type':'application/json'});
    }

    const isProxy = p.startsWith('/api/') || p.startsWith('/v1/') || p.startsWith('/v2/') || p.startsWith('/v3/') || p.startsWith('/esia') || p.startsWith('/oauth') || p.startsWith('/login') || p.startsWith('/auth') || p.startsWith('/sudir') || p.startsWith('/webapi');
    if (isProxy) {
      const target = UPSTREAM + p + u.search;
      const headers = {};
      for (const [k,v] of Object.entries(req.headers)) {
        if (['host','connection','content-length'].includes(k.toLowerCase())) continue;
        headers[k] = v;
      }
      headers['origin'] = UPSTREAM;
      headers['referer'] = UPSTREAM + '/';
      const body = ['GET','HEAD'].includes(req.method) ? undefined : await new Promise((resolve) => { const chunks=[]; req.on('data',c=>chunks.push(c)); req.on('end',()=>resolve(Buffer.concat(chunks))); });
      const upstream = await fetch(target, { method: req.method, headers, body, redirect: 'manual' });
      const out = {};
      upstream.headers.forEach((v,k) => {
        const lk=k.toLowerCase();
        if(['content-encoding','content-length','transfer-encoding','connection'].includes(lk)) return;
        if(lk === 'set-cookie') return; // handled below
        if(lk === 'location') {
          let loc = v;
          if (loc.startsWith(UPSTREAM)) loc = loc.slice(UPSTREAM.length) || '/';
          if (loc.startsWith('https://esia.gosuslugi.ru') || loc.startsWith('https://login.gosuslugi.ru')) { out[k]=v; return; }
          out[k]=loc; return;
        }
        out[k]=v;
      });
      // rewrite cookies to current host
      const setCookies = (upstream.headers.getSetCookie ? upstream.headers.getSetCookie() : (upstream.headers.raw ? upstream.headers.raw()['set-cookie'] : []) ) || [];
      if (setCookies.length) {
        out['set-cookie'] = setCookies.map(c => c.replace(/;\s*Domain=[^;]+/ig,'').replace(/;\s*Secure/ig,''));
      }
      out['access-control-allow-origin'] = req.headers.origin || '*';
      out['access-control-allow-credentials'] = 'true';
      out['access-control-expose-headers'] = '*';
      const buf = Buffer.from(await upstream.arrayBuffer());
      return send(res, upstream.status, buf, out);
    }

    let filePath = p === '/' ? '/index.html' : p;
    if (filePath.includes('..')) return send(res, 400, 'bad path');
    const full = path.join(__dirname, filePath);
    if (!fs.existsSync(full) || fs.statSync(full).isDirectory()) {
      // SPA fallback
      const index = path.join(__dirname, 'index.html');
      return send(res, 200, fs.readFileSync(index), {'content-type':'text/html; charset=utf-8'});
    }
    const ext = path.extname(full).toLowerCase();
    return send(res, 200, fs.readFileSync(full), {'content-type': mime[ext] || 'application/octet-stream'});
  } catch (e) {
    return send(res, 500, 'error: ' + (e && e.message || e), {'content-type':'text/plain; charset=utf-8'});
  }
});

server.listen(PORT, () => console.log('Custvnik web listening on ' + PORT));

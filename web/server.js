import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const PORT = process.env.PORT || 3000;
const UPSTREAM = 'https://ms-edu.tatar.ru';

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

// Cloudflare Worker: serves Custvnik Web and proxies API requests to ms-edu.tatar.ru
// Deploy: Cloudflare Dashboard -> Workers -> create worker -> paste this code -> Deploy.
const UPSTREAM = 'https://ms-edu.tatar.ru';

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    // Proxy API/auth paths to upstream
    const proxy = url.pathname.startsWith('/api/') || url.pathname.startsWith('/v1/') || url.pathname.startsWith('/v2/') || url.pathname.startsWith('/v3/') || url.pathname.startsWith('/esia') || url.pathname.startsWith('/oauth') || url.pathname.startsWith('/login');
    if (proxy) {
      const target = UPSTREAM + url.pathname + url.search;
      const headers = new Headers(request.headers);
      headers.set('Origin', UPSTREAM);
      headers.set('Referer', UPSTREAM + '/');
      headers.delete('host');
      const init = { method: request.method, headers, redirect: 'manual' };
      if (!['GET','HEAD'].includes(request.method)) init.body = request.body;
      const resp = await fetch(target, init);
      const outHeaders = new Headers(resp.headers);
      outHeaders.set('Access-Control-Allow-Origin', url.origin);
      outHeaders.set('Access-Control-Allow-Credentials', 'true');
      outHeaders.delete('content-security-policy');
      outHeaders.delete('x-frame-options');
      return new Response(resp.body, { status: resp.status, headers: outHeaders });
    }
    if (url.pathname === '/version.txt') return new Response('web-1.0', {headers:{'content-type':'text/plain'}});
    // Serve static app
    return env.ASSETS ? env.ASSETS.fetch(request) : new Response('Custvnik Worker is running. Upload static files or use the standalone HTML.', {headers:{'content-type':'text/plain; charset=utf-8'}});
  }
};

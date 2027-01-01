// Serves the KONA Play country libraries from R2: GET /kona/lib/v1/<cc>.json and /kona/lib/v1/index.json.
// Runs on the route nilex.work/kona/lib/* only, so the main nilex-work site is untouched.
export default {
  async fetch(request, env) {
    if (request.method !== "GET" && request.method !== "HEAD") return new Response("Method not allowed", { status: 405 });
    const path = new URL(request.url).pathname.replace(/^\/+/, "");
    if (!/^kona\/lib\/v1\/[a-z0-9_-]+\.json$/.test(path)) return json({ error: "not_found" }, 404);
    const obj = await env.FILES.get(path);
    if (!obj) return json({ error: "not_found" }, 404);
    const headers = new Headers();
    obj.writeHttpMetadata(headers);
    headers.set("content-type", "application/json; charset=utf-8");
    headers.set("cache-control", "public, max-age=86400");
    headers.set("access-control-allow-origin", "*");
    headers.set("etag", obj.httpEtag);
    return new Response(request.method === "HEAD" ? null : obj.body, { headers });
  },
};
const json = (o, status) => new Response(JSON.stringify(o), { status, headers: { "content-type": "application/json" } });

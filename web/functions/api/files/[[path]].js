export async function onRequestGet(context) {
  const { env, params } = context;
  if (!env.JAECOO_R2) {
    return new Response("JAECOO_R2 is not configured", { status: 500 });
  }
  const key = Array.isArray(params.path) ? params.path.join("/") : params.path;
  if (!key) return new Response("Not found", { status: 404 });

  const obj = await env.JAECOO_R2.get(key);
  if (!obj) return new Response("File not found", { status: 404 });

  const headers = new Headers();
  obj.writeHttpMetadata(headers);
  headers.set("etag", obj.httpEtag);
  headers.set("Cache-Control", "public, max-age=31536000, immutable");

  if (!key.startsWith("images/")) {
    const fileName = key.split("/").pop();
    headers.set("Content-Disposition", `attachment; filename="${fileName}"`);
  }

  return new Response(obj.body, { headers });
}

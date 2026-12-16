function inferContentType(key, metaType) {
  if (metaType && metaType !== "application/octet-stream") return metaType;
  const lower = String(key || "").toLowerCase();
  if (lower.endsWith(".png")) return "image/png";
  if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
  if (lower.endsWith(".webp")) return "image/webp";
  if (lower.endsWith(".gif")) return "image/gif";
  if (lower.endsWith(".svg")) return "image/svg+xml";
  return "application/octet-stream";
}

export async function onRequestGet(context) {
  const { env, params } = context;
  if (!env.JAECOO_R2 && !env.JAECOO_KV) {
    return new Response("Storage binding (JAECOO_R2 / JAECOO_KV) is not configured", { status: 500 });
  }
  const key = Array.isArray(params.path) ? params.path.join("/") : params.path;
  if (!key) return new Response("Not found", { status: 404 });
  if (key.startsWith("private-premium/") || key === "private-premium") {
    return new Response("Forbidden: Premium files require authenticated device token", { status: 403 });
  }

  // 1) Try R2 first if configured
  if (env.JAECOO_R2) {
    const obj = await env.JAECOO_R2.get(key);
    if (obj) {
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
  }

  // 2) Fallback to Cloudflare KV storage
  if (env.JAECOO_KV) {
    const { value, metadata } = await env.JAECOO_KV.getWithMetadata(`file:${key}`, { type: "arrayBuffer" });
    if (value) {
      const headers = new Headers();
      headers.set("Content-Type", inferContentType(key, metadata?.contentType));
      headers.set("Cache-Control", "public, max-age=31536000, immutable");
      if (!key.startsWith("images/")) {
        const fileName = metadata?.fileName || key.split("/").pop();
        headers.set("Content-Disposition", `attachment; filename="${fileName}"`);
      }
      return new Response(value, { headers });
    }
  }

  return new Response("File not found", { status: 404 });
}

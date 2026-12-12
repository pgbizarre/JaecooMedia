import { recordDonation } from "../_analytics.js";

export async function onRequestPost(context) {
  const { request, env } = context;
  const configuredToken = String(env.KOFI_VERIFICATION_TOKEN || "").trim();
  if (!configuredToken) {
    return new Response(
      JSON.stringify({ ok: false, error: "KOFI_VERIFICATION_TOKEN is not configured" }),
      { status: 503, headers: { "Content-Type": "application/json" } }
    );
  }

  let rawData = "";
  try {
    const contentType = String(request.headers.get("Content-Type") || "").toLowerCase();
    if (contentType.includes("application/json")) {
      const jsonBody = await request.json();
      rawData = typeof jsonBody?.data === "string" ? jsonBody.data : JSON.stringify(jsonBody || {});
    } else {
      const textBody = await request.text();
      const form = new URLSearchParams(textBody);
      rawData = form.get("data") || textBody;
    }
  } catch (err) {
    return new Response(
      JSON.stringify({ ok: false, error: `Invalid body: ${err.message}` }),
      { status: 400, headers: { "Content-Type": "application/json" } }
    );
  }

  let payload;
  try {
    payload = JSON.parse(rawData);
  } catch {
    return new Response(
      JSON.stringify({ ok: false, error: "Invalid JSON in Ko-fi payload" }),
      { status: 400, headers: { "Content-Type": "application/json" } }
    );
  }

  const incomingToken = String(payload?.verification_token || "").trim();
  if (!incomingToken || incomingToken !== configuredToken) {
    return new Response(
      JSON.stringify({ ok: false, error: "Forbidden: invalid verification_token" }),
      { status: 403, headers: { "Content-Type": "application/json" } }
    );
  }

  try {
    const res = await recordDonation(env, payload);
    return new Response(JSON.stringify({ ok: true, ...res }), {
      status: 200,
      headers: { "Content-Type": "application/json" }
    });
  } catch (err) {
    return new Response(
      JSON.stringify({ ok: false, error: err.message || "Failed to record donation" }),
      { status: 500, headers: { "Content-Type": "application/json" } }
    );
  }
}

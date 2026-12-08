import { isAuthorized, jsonResponse } from "../_shared.js";

export async function onRequestPost(context) {
  if (!isAuthorized(context.request, context.env)) {
    return jsonResponse({ ok: false, error: "Unauthorized" }, 401);
  }
  return jsonResponse({ ok: true });
}

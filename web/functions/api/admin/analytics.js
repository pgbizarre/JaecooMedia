import { isAuthorized, jsonResponse } from "../_shared.js";
import { clearAllAnalytics, queryAnalytics } from "../_analytics.js";

export async function onRequestGet(context) {
  const { request, env } = context;
  if (!isAuthorized(request, env)) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }
  const url = new URL(request.url);
  const data = await queryAnalytics(env, url.searchParams);
  return jsonResponse(data);
}

export async function onRequestDelete(context) {
  const { request, env } = context;
  if (!isAuthorized(request, env)) {
    return jsonResponse({ error: "Unauthorized" }, 401);
  }
  const result = await clearAllAnalytics(env);
  return jsonResponse(result);
}

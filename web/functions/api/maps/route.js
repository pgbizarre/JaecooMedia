import { jsonResponse } from "../_shared.js";
import { authenticatePremiumSession, requireDb } from "../_premium.js";

function translateOsrmManeuver(type = "", modifier = "", roadName = "") {
  const road = roadName ? ` เข้าสู่ ${roadName}` : "";
  const modMap = {
    left: "เลี้ยวซ้าย",
    "slight left": "เบี่ยงซ้าย",
    "sharp left": "เลี้ยวซ้ายหักศอก",
    right: "เลี้ยวขวา",
    "slight right": "เบี่ยงขวา",
    "sharp right": "เลี้ยวขวาหักศอก",
    uturn: "กลับรถ",
    straight: "ตรงไป"
  };
  const action = modMap[modifier] || "ขับตรงไป";
  if (type === "depart") return `เริ่มออกเดินทาง${road}`;
  if (type === "arrive") return "ถึงจุดหมายปลายทางของคุณแล้ว";
  if (type === "roundabout" || type === "rotary") return `เข้าวงเวียนแล้วออก${road}`;
  if (type === "merge") return `เบี่ยงเข้าทางหลัก${road}`;
  if (type === "off ramp" || type === "on ramp") return `${action}ขึ้น/ลงทางแยก${road}`;
  if (type === "fork") return `ทางแยกข้างหน้า ${action}${road}`;
  return `${action}${road}`;
}

async function routeViaOrs(fromLat, fromLon, toLat, toLon, apiKey, avoidTolls, avoidFerries) {
  if (!apiKey) return null;
  const avoidFeatures = [];
  if (avoidTolls) avoidFeatures.push("tollways");
  if (avoidFerries) avoidFeatures.push("ferries");

  const payload = {
    coordinates: [
      [fromLon, fromLat],
      [toLon, toLat]
    ],
    instructions: true,
    language: "en"
  };
  if (avoidFeatures.length > 0) {
    payload.options = { avoid_features: avoidFeatures };
  }

  const res = await fetch("https://api.openrouteservice.org/v2/directions/driving-car/geojson", {
    method: "POST",
    headers: {
      Authorization: apiKey,
      "Content-Type": "application/json"
    },
    body: JSON.stringify(payload)
  });
  if (!res.ok) return null;
  const data = await res.json().catch(() => null);
  const feature = data?.features?.[0];
  const coords = feature?.geometry?.coordinates;
  const summary = feature?.properties?.summary;
  const rawSteps = feature?.properties?.segments?.[0]?.steps || [];
  if (!Array.isArray(coords) || coords.length < 2) return null;

  const steps = rawSteps.map((s) => {
    const wpIndex = Array.isArray(s.way_points) ? s.way_points[0] : 0;
    const pt = coords[wpIndex] || coords[0];
    return {
      instruction: String(s.instruction || "ขับตรงไป"),
      distanceMeters: Math.round(Number(s.distance || 0)),
      durationSeconds: Math.round(Number(s.duration || 0)),
      maneuverType: String(s.type ?? ""),
      maneuverModifier: "",
      lon: Number(pt[0]),
      lat: Number(pt[1])
    };
  });

  return {
    provider: "ors",
    distanceMeters: Math.round(Number(summary?.distance || 0)),
    durationSeconds: Math.round(Number(summary?.duration || 0)),
    coordinates: coords,
    steps
  };
}

async function callOsrm(fromLat, fromLon, toLat, toLon, excludeList) {
  const excludeParam = excludeList.length > 0 ? `&exclude=${excludeList.join(",")}` : "";
  const url =
    `https://router.project-osrm.org/route/v1/driving/` +
    `${fromLon},${fromLat};${toLon},${toLat}?overview=full&geometries=geojson&steps=true${excludeParam}`;
  const res = await fetch(url, {
    headers: { "User-Agent": "JaecooGMaps/1.5" }
  });
  if (!res.ok) return null;
  const data = await res.json().catch(() => null);
  const route = data?.routes?.[0];
  const coords = route?.geometry?.coordinates;
  if (!Array.isArray(coords) || coords.length < 2) return null;

  const rawSteps = route?.legs?.[0]?.steps || [];
  const steps = rawSteps.map((s) => {
    const loc = s?.maneuver?.location || coords[0];
    const type = s?.maneuver?.type || "";
    const modifier = s?.maneuver?.modifier || "";
    return {
      instruction: translateOsrmManeuver(type, modifier, s.name || ""),
      distanceMeters: Math.round(Number(s.distance || 0)),
      durationSeconds: Math.round(Number(s.duration || 0)),
      maneuverType: type,
      maneuverModifier: modifier,
      lon: Number(loc[0]),
      lat: Number(loc[1])
    };
  });

  return {
    provider: "osrm",
    distanceMeters: Math.round(Number(route.distance || 0)),
    durationSeconds: Math.round(Number(route.duration || 0)),
    coordinates: coords,
    steps
  };
}

async function routeViaOsrm(fromLat, fromLon, toLat, toLon, avoidTolls, avoidFerries) {
  // Public router.project-osrm.org supports motorway/ferry (not "toll"), so try motorway+ferry first, then fallback cleanly
  const excludes = [];
  if (avoidTolls) excludes.push("motorway");
  if (avoidFerries) excludes.push("ferry");

  if (excludes.length > 0) {
    const resWithExcl = await callOsrm(fromLat, fromLon, toLat, toLon, excludes).catch(() => null);
    if (resWithExcl) return resWithExcl;
  }
  return callOsrm(fromLat, fromLon, toLat, toLon, []);
}

export async function onRequestGet(context) {
  const { request, env } = context;
  const dbErr = requireDb(env);
  if (dbErr) return dbErr;

  const auth = await authenticatePremiumSession(request, env);
  if (!auth.ok) {
    return jsonResponse({ ok: false, code: auth.code, error: auth.error }, auth.status);
  }

  const url = new URL(request.url);
  const fromLat = Number(url.searchParams.get("fromLat"));
  const fromLon = Number(url.searchParams.get("fromLon"));
  const toLat = Number(url.searchParams.get("toLat"));
  const toLon = Number(url.searchParams.get("toLon"));
  const avoidTolls = url.searchParams.get("avoidTolls") === "1";
  const avoidFerries = url.searchParams.get("avoidFerries") === "1";

  if (
    !Number.isFinite(fromLat) ||
    !Number.isFinite(fromLon) ||
    !Number.isFinite(toLat) ||
    !Number.isFinite(toLon)
  ) {
    return jsonResponse({ ok: false, error: "พิกัดต้นทางหรือปลายทางไม่ถูกต้อง" }, 400);
  }

  let route = null;
  if ((avoidTolls || avoidFerries) && env.ORS_API_KEY) {
    route = await routeViaOrs(fromLat, fromLon, toLat, toLon, env.ORS_API_KEY, avoidTolls, avoidFerries).catch(() => null);
  }
  if (!route) {
    route = await routeViaOsrm(fromLat, fromLon, toLat, toLon, avoidTolls, avoidFerries).catch(() => null);
  }
  if (!route && env.ORS_API_KEY) {
    route = await routeViaOrs(fromLat, fromLon, toLat, toLon, env.ORS_API_KEY, avoidTolls, avoidFerries).catch(() => null);
  }

  if (!route) {
    return jsonResponse({ ok: false, error: "ไม่สามารถคำนวณเส้นทางได้ในขณะนี้" }, 502);
  }

  return jsonResponse({ ok: true, ...route });
}

import { send, clientIp, clamp } from "../lib/http.js";
import { allow } from "../lib/limit.js";

const BASE = "https://api.jamendo.com/v3.0/tracks/";
const KEEP = "public, max-age=600, s-maxage=86400, stale-while-revalidate=604800";

export default async function handler(req, res) {
  if (req.method !== "GET") return send(res, 405, { error: "method" });
  const clientId = process.env.JAMENDO_CLIENT_ID;
  if (!clientId) return send(res, 503, { error: "not_configured" });
  if (!allow(clientIp(req))) return send(res, 429, { error: "slow_down" });

  const url = new URL(req.url, "http://local");
  const query = (url.searchParams.get("q") || "").trim().toLowerCase().replace(/\s+/g, " ").slice(0, 80);
  const limit = clamp(parseInt(url.searchParams.get("limit"), 10) || 15, 1, 20);

  const target = new URL(BASE);
  target.searchParams.set("client_id", clientId);
  target.searchParams.set("format", "json");
  target.searchParams.set("limit", String(limit));
  target.searchParams.set("audioformat", "mp32");
  target.searchParams.set("imagesize", "300");
  if (query) target.searchParams.set("search", query);
  else target.searchParams.set("order", "popularity_week");

  let data;
  try {
    const answer = await fetch(target, { signal: AbortSignal.timeout(8000), headers: { Accept: "application/json" } });
    if (!answer.ok) return send(res, 502, { error: "upstream", status: answer.status });
    data = await answer.json();
  } catch (e) {
    return send(res, 504, { error: "timeout" });
  }

  const list = Array.isArray(data.results) ? data.results : [];
  const results = list
    .filter((t) => t && t.id && t.audio)
    .map((t) => ({
      id: String(t.id),
      title: t.name || "",
      artist: t.artist_name || "",
      duration: Number(t.duration) || 0,
      audio: t.audio,
      download: t.audiodownload_allowed ? t.audiodownload || "" : "",
      image: t.image || "",
      license: t.license_ccurl || ""
    }));
  send(res, 200, { query, results }, KEEP);
}

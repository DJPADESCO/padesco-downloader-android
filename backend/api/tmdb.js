const ALLOWED = [
  "search/",
  "movie/",
  "tv/",
  "trending/",
  "discover/",
  "genre/",
  "configuration",
];

const hits = new Map();

function limited(ip) {
  const now = Date.now();
  const entry = hits.get(ip) || [];
  const recent = entry.filter((t) => now - t < 60000);
  recent.push(now);
  hits.set(ip, recent);
  return recent.length > 40;
}

export default async function handler(req, res) {
  res.setHeader("Access-Control-Allow-Origin", "*");

  if (req.method === "OPTIONS") return res.status(204).end();
  if (req.method !== "GET") return res.status(405).json({ error: "GET uniquement" });

  const token = process.env.TMDB_TOKEN;
  if (!token) return res.status(500).json({ error: "service indisponible" });

  const ip = String(req.headers["x-forwarded-for"] || "inconnu").split(",")[0].trim();
  if (limited(ip)) return res.status(429).json({ error: "trop de requêtes" });

  const path = String(req.query.path || "").replace(/^\/+/, "");
  if (!/^[a-z0-9_\/-]+$/i.test(path) || path.includes("..")) {
    return res.status(400).json({ error: "path invalide" });
  }
  if (!ALLOWED.some((p) => path.startsWith(p))) {
    return res.status(403).json({ error: "path non autorisé" });
  }

  const params = new URLSearchParams();
  for (const [k, v] of Object.entries(req.query)) {
    if (k !== "path") params.set(k, Array.isArray(v) ? v[0] : v);
  }
  if (!params.has("language")) params.set("language", "fr-FR");

  try {
    const r = await fetch(`https://api.themoviedb.org/3/${path}?${params}`, {
      headers: { Authorization: `Bearer ${token}`, accept: "application/json" },
    });
    const body = await r.text();
    res.setHeader("Content-Type", "application/json");
    res.setHeader("Cache-Control", "s-maxage=3600, stale-while-revalidate=86400");
    return res.status(r.status).send(body);
  } catch (e) {
    return res.status(502).json({ error: "TMDB injoignable" });
  }
}

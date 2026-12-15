import { writeFile } from "node:fs/promises";
import { pathToFileURL } from "node:url";

const AGENT = "PDL-catalog/1.0 (https://github.com/DJPADESCO/padesco-downloader-android)";
const MAX_FILMS = 120;
const LICENSE = /publicdomain|creativecommons\.org/i;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function getJson(fetchImpl, url, tries = 3) {
  let last;
  for (let i = 0; i < tries; i++) {
    try {
      const answer = await fetchImpl(url, { headers: { "User-Agent": AGENT }, signal: AbortSignal.timeout(30000) });
      if (answer.ok) return await answer.json();
      last = new Error("http " + answer.status);
    } catch (e) {
      last = e;
    }
    await sleep(800 * (i + 1));
  }
  throw last;
}

function plain(text) {
  const raw = Array.isArray(text) ? text.join(" ") : String(text || "");
  return raw.replace(/<[^>]*>/g, " ").replace(/\s+/g, " ").trim().slice(0, 300);
}

function pickVideo(files) {
  const list = Array.isArray(files) ? files : [];
  const good = list.find((f) => f.format === "h.264" && /\.mp4$/i.test(f.name || ""));
  const any = list.find((f) => /\.mp4$/i.test(f.name || ""));
  return (good || any || {}).name || "";
}

function normal(text) {
  return String(text || "").toLowerCase().replace(/[^a-z0-9]+/g, " ").trim();
}

async function tmdbPoster(fetchImpl, key, title, year) {
  if (!key || !title) return "";
  const url = new URL("https://api.themoviedb.org/3/search/movie");
  url.searchParams.set("api_key", key);
  url.searchParams.set("query", title);
  if (year) url.searchParams.set("year", String(year));
  try {
    const data = await getJson(fetchImpl, url, 2);
    const hit = (data.results || []).find((r) => normal(r.title) === normal(title) && r.poster_path);
    return hit ? "https://image.tmdb.org/t/p/w342" + hit.poster_path : "";
  } catch (e) {
    return "";
  }
}

export async function build(fetchImpl = fetch, options = {}) {
  const pause = options.pause === undefined ? 300 : options.pause;
  const tmdb = options.tmdbKey || "";
  const search = new URL("https://archive.org/advancedsearch.php");
  search.searchParams.set("q", "collection:feature_films AND mediatype:movies");
  for (const f of ["identifier", "title", "year", "creator", "downloads", "licenseurl"]) search.searchParams.append("fl[]", f);
  search.searchParams.append("sort[]", "downloads desc");
  search.searchParams.set("rows", "600");
  search.searchParams.set("page", "1");
  search.searchParams.set("output", "json");

  const found = await getJson(fetchImpl, search);
  const docs = ((found.response || {}).docs || []).filter((d) => LICENSE.test(String(d.licenseurl || "")));
  const films = [];
  for (const doc of docs) {
    if (films.length >= MAX_FILMS) break;
    await sleep(pause);
    let meta;
    try {
      meta = await getJson(fetchImpl, "https://archive.org/metadata/" + encodeURIComponent(doc.identifier), 2);
    } catch (e) {
      continue;
    }
    const file = pickVideo(meta.files);
    if (!file) continue;
    const year = Number(doc.year) || 0;
    const title = Array.isArray(doc.title) ? doc.title[0] : String(doc.title || "");
    const poster = (await tmdbPoster(fetchImpl, tmdb, title, year)) || "https://archive.org/services/img/" + doc.identifier;
    films.push({
      id: doc.identifier,
      title,
      year,
      creator: Array.isArray(doc.creator) ? doc.creator.join(", ") : String(doc.creator || ""),
      description: plain((meta.metadata || {}).description),
      poster,
      video: "https://archive.org/download/" + doc.identifier + "/" + encodeURIComponent(file),
      details: "https://archive.org/details/" + doc.identifier,
      license: String(doc.licenseurl || ""),
      downloads: Number(doc.downloads) || 0,
      tmdb: poster.startsWith("https://image.tmdb.org/")
    });
  }
  return { updated: new Date().toISOString(), count: films.length, films };
}

async function main() {
  const result = await build(fetch, { tmdbKey: process.env.TMDB_KEY || "" });
  if (result.count === 0) {
    console.error("Aucun film trouvé : le fichier n'est pas modifié.");
    process.exit(1);
  }
  await writeFile(new URL("../public/films.json", import.meta.url), JSON.stringify(result, null, 1) + "\n");
  console.log(result.count + " films enregistrés.");
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) main();

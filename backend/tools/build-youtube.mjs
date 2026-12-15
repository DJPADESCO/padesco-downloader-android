import { writeFile } from "node:fs/promises";
import { pathToFileURL } from "node:url";

const API = "https://www.googleapis.com/youtube/v3/";
const PAGES = 4;
const KEEP = 40;
const MIN_SECONDS = { film: 2400, anime: 600 };
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

export const CHANNELS = [
  { kind: "film", name: "Maverick Movies", id: "UC2u3R3pjOiPZu4LtTlKkxdw", lang: "en" },
  { kind: "film", name: "Popcornflix", handle: "@Popcornflix", lang: "en" },
  { kind: "film", name: "Netzkino", handle: "@Netzkino", lang: "de" },
  { kind: "film", name: "Cinéma Français", handle: "@CinemaFrancais", lang: "fr" },
  { kind: "film", name: "Nollywood5Star", handle: "@Nollywood5Star", lang: "en" },
  { kind: "anime", name: "Muse Asia", id: "UCGbshtvS9t-8CW11W7TooQg", lang: "en" },
  { kind: "anime", name: "Anime! on TMS Official Channel", id: "UCzGf0DdUJVrsbcWL3e_tK1Q", lang: "en" },
  { kind: "anime", name: "Ani-One Asia", handle: "@AniOneAsia", lang: "en" },
  { kind: "anime", name: "GUNDAM CHANNEL INTL", handle: "@GundamInfo", lang: "en" },
  { kind: "anime", name: "Crunchyroll FR", handle: "@CrunchyrollFR", lang: "fr" }
];

export class QuotaError extends Error {}

async function call(fetchImpl, key, path, params) {
  const url = new URL(API + path);
  for (const [k, v] of Object.entries(params)) url.searchParams.set(k, String(v));
  url.searchParams.set("key", key);
  const answer = await fetchImpl(url, { signal: AbortSignal.timeout(30000) });
  if (answer.ok) return await answer.json();
  let reason = "";
  try {
    const body = await answer.json();
    reason = String((((body.error || {}).errors || [])[0] || {}).reason || "");
  } catch (e) {
    reason = "";
  }
  if (answer.status === 403 && /quota|rateLimit/i.test(reason)) throw new QuotaError(reason);
  throw new Error("http " + answer.status + (reason ? " " + reason : ""));
}

export function seconds(iso) {
  const m = /^P(?:(\d+)D)?T?(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?$/.exec(String(iso || ""));
  if (!m) return 0;
  return (Number(m[1] || 0) * 86400) + (Number(m[2] || 0) * 3600) + (Number(m[3] || 0) * 60) + Number(m[4] || 0);
}

async function uploadsOf(fetchImpl, key, channel) {
  if (channel.id) return { id: channel.id, uploads: "UU" + channel.id.slice(2) };
  const data = await call(fetchImpl, key, "channels", { part: "id,contentDetails", forHandle: channel.handle });
  const item = (data.items || [])[0];
  if (!item) return null;
  return { id: item.id, uploads: item.contentDetails.relatedPlaylists.uploads };
}

async function recentIds(fetchImpl, key, uploads) {
  const ids = [];
  let token = "";
  for (let page = 0; page < PAGES; page++) {
    const params = { part: "contentDetails", playlistId: uploads, maxResults: 50 };
    if (token) params.pageToken = token;
    const data = await call(fetchImpl, key, "playlistItems", params);
    for (const item of data.items || []) ids.push(item.contentDetails.videoId);
    token = data.nextPageToken || "";
    if (!token) break;
  }
  return ids;
}

async function details(fetchImpl, key, ids) {
  const out = [];
  for (let i = 0; i < ids.length; i += 50) {
    const data = await call(fetchImpl, key, "videos", {
      part: "snippet,contentDetails,status",
      id: ids.slice(i, i + 50).join(","),
      maxResults: 50
    });
    out.push(...(data.items || []));
  }
  return out;
}

export async function build(fetchImpl = fetch, options = {}) {
  const key = options.key || "";
  const pause = options.pause === undefined ? 200 : options.pause;
  const channels = options.channels || CHANNELS;
  const log = options.log || (() => {});
  const videos = [];
  const seen = new Set();
  const done = [];
  for (const channel of channels) {
    await sleep(pause);
    let found;
    try {
      found = await uploadsOf(fetchImpl, key, channel);
    } catch (e) {
      if (e instanceof QuotaError) throw e;
      log(channel.name + " : erreur " + e.message);
      continue;
    }
    if (!found) {
      log(channel.name + " : chaîne introuvable, ignorée");
      continue;
    }
    let items;
    try {
      items = await details(fetchImpl, key, await recentIds(fetchImpl, key, found.uploads));
    } catch (e) {
      if (e instanceof QuotaError) throw e;
      log(channel.name + " : erreur " + e.message);
      continue;
    }
    const min = MIN_SECONDS[channel.kind] || 600;
    let kept = 0;
    for (const item of items) {
      if (kept >= KEEP) break;
      const status = item.status || {};
      const length = seconds((item.contentDetails || {}).duration);
      const live = (item.snippet || {}).liveBroadcastContent;
      if (status.privacyStatus !== "public" || status.embeddable !== true) continue;
      if (live && live !== "none") continue;
      if (length < min || seen.has(item.id)) continue;
      seen.add(item.id);
      kept += 1;
      videos.push({
        id: item.id,
        kind: channel.kind,
        channel: found.id,
        channelName: channel.name,
        lang: channel.lang,
        title: String((item.snippet || {}).title || "").slice(0, 160),
        seconds: length,
        published: String((item.snippet || {}).publishedAt || "").slice(0, 10),
        thumb: "https://i.ytimg.com/vi/" + item.id + "/hqdefault.jpg"
      });
    }
    done.push({ id: found.id, name: channel.name, kind: channel.kind, lang: channel.lang, count: kept });
    log(channel.name + " : " + kept + " vidéos");
  }
  return { updated: new Date().toISOString(), count: videos.length, channels: done, videos };
}

async function main() {
  const key = process.env.YOUTUBE_KEY || "";
  if (!key) {
    console.error("YOUTUBE_KEY est vide : rien n'est modifié.");
    process.exit(1);
  }
  let result;
  try {
    result = await build(fetch, { key, log: (line) => console.log(line) });
  } catch (e) {
    console.error(e instanceof QuotaError ? "Quota YouTube atteint : réessaie demain, le fichier n'est pas modifié." : "Erreur : " + e.message);
    process.exit(1);
  }
  if (result.count === 0) {
    console.error("Aucune vidéo trouvée : le fichier n'est pas modifié.");
    process.exit(1);
  }
  await writeFile(new URL("../public/youtube.json", import.meta.url), JSON.stringify(result, null, 1) + "\n");
  console.log(result.count + " vidéos enregistrées.");
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) main();

const REPO = "DJPADESCO/padesco-downloader-android";
const API = "https://api.github.com/repos/" + REPO + "/releases/latest";
const CACHE_KEY = "pdl-release";
const CACHE_MS = 10 * 60 * 1000;

const $ = (id) => document.getElementById(id);

function size(bytes) {
  const mb = bytes / 1048576;
  return (mb >= 10 ? Math.round(mb) : mb.toFixed(1)) + " Mo";
}

function dateFr(iso) {
  return new Date(iso).toLocaleDateString("fr-FR", { day: "numeric", month: "long", year: "numeric" });
}

async function detectAbi() {
  const ua = navigator.userAgent || "";
  const android = /Android/i.test(ua);
  let abi = null;
  if (navigator.userAgentData && navigator.userAgentData.getHighEntropyValues) {
    try {
      const h = await navigator.userAgentData.getHighEntropyValues(["architecture", "bitness"]);
      if (h.architecture === "arm") abi = h.bitness === "32" ? "armeabi-v7a" : "arm64-v8a";
      else if (h.architecture === "x86") abi = "universal";
    } catch (e) {}
  }
  if (!abi && android) {
    if (/armv7|armeabi/i.test(ua)) abi = "armeabi-v7a";
    else if (/x86/i.test(ua)) abi = "universal";
    else abi = "arm64-v8a";
  }
  return { android, abi: abi || "arm64-v8a" };
}

function choose(assets, abi) {
  const apks = assets.filter((a) => /\.apk$/i.test(a.name));
  const exact = apks.find((a) => a.name.toLowerCase() === "pdl-" + abi + ".apk");
  if (exact) return { asset: exact, light: true };
  const universal = apks.find((a) => /^pdl\.apk$/i.test(a.name)) || apks[0];
  return { asset: universal || null, light: false };
}

async function loadRelease() {
  try {
    const cached = JSON.parse(localStorage.getItem(CACHE_KEY) || "null");
    if (cached && Date.now() - cached.t < CACHE_MS) return cached.data;
  } catch (e) {}
  const res = await fetch(API, { headers: { Accept: "application/vnd.github+json" } });
  if (!res.ok) throw new Error("release");
  const data = await res.json();
  try {
    localStorage.setItem(CACHE_KEY, JSON.stringify({ t: Date.now(), data }));
  } catch (e) {}
  return data;
}

function fail() {
  $("download-label").textContent = "Voir les versions";
  $("download-sub").textContent = "Impossible de charger la version";
  const button = $("download");
  button.href = "https://github.com/" + REPO + "/releases/latest";
  button.removeAttribute("aria-disabled");
  $("release").innerHTML = '<p class="muted">La liste des versions est momentanément indisponible. Réessaie dans quelques minutes.</p>';
}

async function main() {
  const device = await detectAbi();
  if (!device.android) {
    $("device-note").textContent = "PDL est une application Android : ouvre ce site depuis ton téléphone pour l'installer.";
  }
  let release;
  try {
    release = await loadRelease();
  } catch (e) {
    fail();
    return;
  }
  const version = (release.tag_name || "").replace(/^v/, "");
  const pick = choose(release.assets || [], device.abi);
  const button = $("download");
  if (!pick.asset) {
    fail();
    return;
  }
  button.href = pick.asset.browser_download_url;
  button.removeAttribute("aria-disabled");
  $("download-label").textContent = "Télécharger PDL " + version;
  $("download-sub").textContent = size(pick.asset.size) + (pick.light ? " · adapté à ton téléphone" : " · version universelle");

  const rel = $("release");
  rel.innerHTML = "";
  const meta = document.createElement("div");
  meta.className = "meta";
  [["Version", version], ["Publiée le", dateFr(release.published_at)], ["Taille", size(pick.asset.size)]].forEach(([k, v]) => {
    const d = document.createElement("div");
    const s = document.createElement("span");
    s.textContent = k;
    const b = document.createElement("b");
    b.textContent = v;
    d.append(s, b);
    meta.append(d);
  });
  const again = document.createElement("a");
  again.className = "button";
  again.href = pick.asset.browser_download_url;
  const m = document.createElement("span");
  m.className = "button-main";
  m.textContent = "Télécharger";
  again.append(m);
  rel.append(meta, again);

  const list = (release.assets || []).filter((a) => /\.apk$/i.test(a.name));
  if (list.length > 1) {
    const ul = $("others-list");
    ul.innerHTML = "";
    list.forEach((a) => {
      const li = document.createElement("li");
      const link = document.createElement("a");
      link.href = a.browser_download_url;
      link.textContent = a.name + " · " + size(a.size);
      li.append(link);
      ul.append(li);
    });
    $("others").hidden = false;
  }
}

main();

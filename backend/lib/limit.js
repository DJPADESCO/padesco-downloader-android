const WINDOW_MS = 60000;
const MAX_PER_WINDOW = 40;
const seen = new Map();

export function allow(key, now = Date.now()) {
  if (seen.size > 5000) {
    for (const [k, v] of seen) if (now - v.start > WINDOW_MS) seen.delete(k);
  }
  const entry = seen.get(key);
  if (!entry || now - entry.start > WINDOW_MS) {
    seen.set(key, { start: now, count: 1 });
    return true;
  }
  entry.count += 1;
  return entry.count <= MAX_PER_WINDOW;
}

export function reset() {
  seen.clear();
}

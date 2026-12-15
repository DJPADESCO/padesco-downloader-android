import { send } from "../lib/http.js";
import { config } from "../lib/config.js";

export default function handler(req, res) {
  if (req.method !== "GET") return send(res, 405, { error: "method" });
  send(res, 200, config, "public, max-age=600, s-maxage=3600, stale-while-revalidate=86400");
}

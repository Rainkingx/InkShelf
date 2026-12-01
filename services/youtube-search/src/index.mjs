// ARC Beyond the Panels: bounded, official YouTube searches.
// No video downloads, analytics, user accounts, permanent catalogue or key in the client.
const DAY = 86400000;
const MAX_DAILY = 60;
const MAX_ROWS = 25;
const ID = /^[A-Za-z0-9_-]{11}$/;
const NAME = /^[\p{L}\p{N}\p{M} .,:!?'’&()[\]/_–—+#-]+$/u;
const TERMS = {series: "comic review story breakdown", event: "comic story explained", character: "comic character history"};

function reply(body, status = 200) {
  return Response.json(body, {status, headers: {"Cache-Control": "no-store", "X-Content-Type-Options": "nosniff"}});
}

export function parseSearch(url) {
  const p = url.searchParams;
  if ([...p.keys()].some(k => !["title","subject","year","issue","mode","related"].includes(k))) return null;
  for (const key of p.keys()) if (p.getAll(key).length !== 1) return null;
  const title = (p.get("title") || "").normalize("NFKC").trim().replace(/\s+/g, " ");
  const subject = p.get("subject") || "";
  const year = p.get("year") || "";
  const issue = p.get("issue") || "";
  const mode = p.get("mode") || "exact";
  const related = (p.get("related") || "").normalize("NFKC").trim().replace(/\s+/g, " ");
  if (title.length < 3 || title.length > 120 || !NAME.test(title) ||
      !Object.hasOwn(TERMS, subject) || !["exact", "broad"].includes(mode)) return null;
  if (year && !/^(19|20)\d{2}$/.test(year)) return null;
  if (issue && (!/^\d{1,5}$/.test(issue) || Number(issue) < 1 || subject !== "series")) return null;
  if (related && (mode !== "broad" || related.length < 5 || related.length > 80 || !NAME.test(related))) return null;
  const q = mode === "exact"
    ? [title, year, issue ? "#" + Number(issue) : "", subject === "series" ? "comic" : TERMS[subject]].filter(Boolean).join(" ")
    : [related || title, TERMS[subject]].join(" ");
  return q.slice(0, 220);
}

async function hash(value) {
  const data = new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(value.toLowerCase())));
  return [...data].map(x => x.toString(16).padStart(2, "0")).join("");
}

function pacificDay() {
  return new Intl.DateTimeFormat("en-CA", {timeZone: "America/Los_Angeles", year: "numeric", month: "2-digit", day: "2-digit"}).format(new Date());
}

// Public endpoint validates inputs before forwarding to the single global
// Durable Object. Cloudflare's regional per-IP limiter is only the first line
// of defence; the Durable Object's budget is authoritative across all regions.
export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method !== "GET") return reply({error:"method_not_allowed"}, 405);
    if (url.pathname === "/health") return reply({version:1, configured:Boolean(env.YOUTUBE_API_KEY)});
    if (url.pathname !== "/v1/search") return reply({error:"not_found"}, 404);
    const q = parseSearch(url);
    if (!q) return reply({error:"invalid_search"}, 400);
    if (!env.YOUTUBE_API_KEY) return reply({error:"not_configured"}, 503);
    const {success} = await env.SEARCH_LIMIT.limit({key: request.headers.get("CF-Connecting-IP") || "unknown"});
    if (!success) return reply({error:"rate_limited"}, 429);
    const stub = env.SEARCH_GATE.get(env.SEARCH_GATE.idFromName("global"));
    // No user IP, query history, request headers or user identifiers stored.
    return stub.fetch("https://internal/search", {method:"POST", body:JSON.stringify({q})});
  }
};

export class SearchGate {
  constructor(state, env) {
    this.state = state;
    this.env = env;
    this.sql = state.storage.sql;
    this.pending = new Map();
    this.sql.exec("CREATE TABLE IF NOT EXISTS results (id TEXT PRIMARY KEY, expires INTEGER NOT NULL, payload TEXT NOT NULL)");
    this.sql.exec("CREATE TABLE IF NOT EXISTS budget (day TEXT PRIMARY KEY, count INTEGER NOT NULL)");
  }

  async fetch(request) {
    try {
      const {q} = await request.json();
      const id = await hash(q);
      const now = Date.now();
      // Delete expired entries before use; alarm also removes idle entries.
      this.sql.exec("DELETE FROM results WHERE expires <= ?", now);
      const old = [...this.sql.exec("SELECT payload FROM results WHERE id = ?", id)][0];
      if (old) return reply(JSON.parse(old.payload));
      const inFlight = this.pending.get(id);
      if (inFlight) {
        const out = await inFlight;
        return reply(out.body, out.status);
      }
      const day = pacificDay();
      this.sql.exec("DELETE FROM budget WHERE day <> ?", day);
      const count = [...this.sql.exec("SELECT count FROM budget WHERE day = ?", day)][0]?.count || 0;
      if (count >= MAX_DAILY) return reply({error:"daily_quota"}, 429);
      // Synchronous SQL operations: no asynchronous yield between check and reservation.
      this.sql.exec("INSERT INTO budget(day,count) VALUES (?,1) ON CONFLICT(day) DO UPDATE SET count=count+1", day);
      const task = (async () => {
        if (!(await this.state.storage.getAlarm())) await this.state.storage.setAlarm(now + 60 * 60 * 1000);
        return this.search(q, id);
      })();
      this.pending.set(id, task);
      try {
        const out = await task;
        return reply(out.body, out.status);
      } finally {
        this.pending.delete(id);
      }
    } catch (_) {
      return reply({error:"temporarily_unavailable"}, 503);
    }
  }

  async search(q, id) {
    try {
      const url = new URL("https://www.googleapis.com/youtube/v3/search");
      for (const [k,v] of Object.entries({
        part:"snippet", type:"video", maxResults:String(MAX_ROWS), q,
        safeSearch:"moderate", relevanceLanguage:"en",
        fields:"items(id/videoId,snippet(channelTitle,title,publishedAt,thumbnails))"
      })) url.searchParams.set(k, v);
      const response = await fetch(url, {
        headers: {"X-Goog-Api-Key":this.env.YOUTUBE_API_KEY, "Accept":"application/json"},
        signal: AbortSignal.timeout(10000)
      });
      if (!response.ok) {
        // Do not forward Google's error body or secret.
        return {status:response.status === 403 || response.status === 429 ? 429 : 503, body:{error:"youtube_unavailable"}};
      }
      const data = await response.json();
      const videos = [];
      const seen = new Set();
      for (const row of (data.items || []).slice(0, MAX_ROWS)) {
        const videoId = row.id?.videoId;
        const s = row.snippet;
        if (!ID.test(videoId || "") || !s?.title || !s?.channelTitle || seen.has(videoId)) continue;
        seen.add(videoId);
        videos.push({id:videoId,title:s.title,channel:s.channelTitle,publishedAt:s.publishedAt || "",
          thumbnail:s.thumbnails?.medium?.url || s.thumbnails?.default?.url || null});
      }
      const body = {version:1, videos};
      const expires = Date.now() + (videos.length ? DAY : 60 * 60 * 1000);
      this.sql.exec("INSERT OR REPLACE INTO results(id,expires,payload) VALUES (?,?,?)", id, expires, JSON.stringify(body));
      return {status:200, body};
    } catch (_) {
      return {status:503, body:{error:"youtube_unavailable"}};
    }
  }

  async alarm() {
    this.sql.exec("DELETE FROM results WHERE expires <= ?", Date.now());
    this.sql.exec("DELETE FROM budget WHERE day <> ?", pacificDay());
    if ([...this.sql.exec("SELECT id FROM results LIMIT 1")].length) {
      await this.state.storage.setAlarm(Date.now() + 60 * 60 * 1000);
    }
  }
}

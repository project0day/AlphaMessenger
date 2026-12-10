// Blossom media server (BUD-01/02): blobs in Workers KV, streamed out by hash; the
// keeper's lists and the health map in a small D1 database (KV's daily writes stay
// for blobs). Reads are public by hash. Writes need the secret path /u/<UPLOAD_TOKEN>/
// AND a valid kind-24242 event: the app signs every blob with its own one-time key,
// so a pubkey allowlist cannot work.
import { schnorr } from "@noble/curves/secp256k1";
import { sha256 } from "@noble/hashes/sha256";
import { bytesToHex, hexToBytes } from "@noble/hashes/utils";
import { addToKeep, keepRound, healthRound, readHealth } from "./care.js";

// One KV value holds at most 25 MiB.
const MAX_BYTES = 25 * 1024 * 1024;
const HASH = /^[0-9a-f]{64}$/;
const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, HEAD, PUT, POST, DELETE, OPTIONS",
  "Access-Control-Allow-Headers": "Authorization, Content-Type, Content-Length, Range, X-SHA-256, X-Content-Type, X-Content-Length",
  "Access-Control-Expose-Headers": "Content-Length, Content-Range, Accept-Ranges, X-Reason",
  "Access-Control-Max-Age": "86400",
};

const reply = (status, body, extra = {}) =>
  new Response(body, { status, headers: { ...CORS, ...extra } });
const refuse = (status, reason) => reply(status, null, { "X-Reason": reason });
const json = (obj) => reply(200, JSON.stringify(obj), { "Content-Type": "application/json" });

// Secrets pasted in the dashboard often carry a stray space or newline.
const clean = (v) => String(v || "").replace(/\s+/g, "");


// Constant-time compare, so the token cannot be guessed byte by byte from timing.
function sameSecret(a, b) {
  if (typeof a !== "string" || typeof b !== "string" || a.length !== b.length) return false;
  let d = 0;
  for (let i = 0; i < a.length; i++) d |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return d === 0;
}

function tag(ev, name) {
  const t = ev.tags.find((x) => Array.isArray(x) && x[0] === name);
  return t ? t[1] : undefined;
}

// BUD-02 auth: returns null when valid, else the reason.
function checkAuth(header, action, hash) {
  if (!header || !header.startsWith("Nostr ")) return "missing auth";
  let ev;
  try {
    ev = JSON.parse(atob(header.slice(6).trim()));
  } catch {
    return "bad auth encoding";
  }
  if (!ev || ev.kind !== 24242 || !Array.isArray(ev.tags)) return "wrong auth kind";
  const now = Math.floor(Date.now() / 1000);
  if (typeof ev.created_at !== "number" || ev.created_at > now + 600) return "auth from the future";
  const exp = Number(tag(ev, "expiration"));
  if (!exp || exp < now) return "auth expired";
  if (tag(ev, "t") !== action) return "wrong auth action";
  if (!ev.tags.some((x) => x[0] === "x" && x[1] === hash)) return "auth not for this blob";
  const id = bytesToHex(sha256(new TextEncoder().encode(
    JSON.stringify([0, ev.pubkey, ev.created_at, ev.kind, ev.tags, ev.content]))));
  if (id !== ev.id) return "bad auth id";
  try {
    if (!schnorr.verify(hexToBytes(ev.sig), hexToBytes(ev.id), hexToBytes(ev.pubkey))) return "bad auth signature";
  } catch {
    return "bad auth signature";
  }
  return null;
}

async function upload(request, env) {
  const declared = Number(request.headers.get("Content-Length") || 0);
  if (declared > MAX_BYTES) return refuse(413, "blob too large");
  const body = new Uint8Array(await request.arrayBuffer());
  if (body.length === 0) return refuse(400, "empty blob");
  if (body.length > MAX_BYTES) return refuse(413, "blob too large");
  const hash = bytesToHex(new Uint8Array(await crypto.subtle.digest("SHA-256", body)));
  const why = checkAuth(request.headers.get("Authorization"), "upload", hash);
  if (why) return refuse(401, why);

  const type = request.headers.get("Content-Type") || "application/octet-stream";
  try {
    await putBlob(env, hash, body, type);
  } catch (e) {
    console.error("kv put", String(e?.message || e).slice(0, 120));
    return refuse(507, "storage full or busy");
  }
  return json({
    url: `${new URL(request.url).origin}/${hash}`,
    sha256: hash,
    size: body.length,
    type,
    uploaded: Math.floor(Date.now() / 1000),
  });
}

async function remove(request, env, hash) {
  const why = checkAuth(request.headers.get("Authorization"), "delete", hash);
  if (why) return refuse(401, why);
  await env.BLOBS.delete(hash);
  return reply(200, null);
}

/** A blob under its hash, its size and type alongside (HEAD and Content-Length need no read of it). */
function putBlob(env, hash, bytes, type = "application/octet-stream") {
  return env.BLOBS.put(hash, bytes, { metadata: { size: bytes.length, type } });
}

/** "bytes=a-b" within size: [start, end] inclusive, or null when it does not fit. */
function parseRange(header, size) {
  const m = /^bytes=(\d*)-(\d*)$/.exec(header || "");
  if (!m || (m[1] === "" && m[2] === "")) return null;
  let start, end;
  if (m[1] === "") { start = Math.max(0, size - Number(m[2])); end = size - 1; }
  else { start = Number(m[1]); end = m[2] === "" ? size - 1 : Math.min(Number(m[2]), size - 1); }
  return start <= end && start < size ? [start, end] : null;
}

/** Passes only bytes [start, end] of a stream on: chunks are cut, never copied. */
function slice(stream, start, end) {
  let at = 0;
  return stream.pipeThrough(new TransformStream({
    transform(chunk, out) {
      const from = Math.max(start - at, 0);
      const to = Math.min(end + 1 - at, chunk.length);
      at += chunk.length;
      if (from < to) out.enqueue(chunk.subarray(from, to));
    },
  }));
}

async function serve(request, env, hash) {
  const head = request.method === "HEAD";
  const { value, metadata } = await env.BLOBS.getWithMetadata(hash, { type: "stream" });
  if (!value) return refuse(404, "not found");
  const size = Number(metadata?.size) || 0;
  const out = {
    "Accept-Ranges": "bytes",
    "Cache-Control": "public, max-age=31536000, immutable",
    "Content-Type": metadata?.type || "application/octet-stream",
    "ETag": `"${hash}"`,
  };
  const asked = request.headers.get("Range");
  const range = asked && size ? parseRange(asked, size) : null;
  if (asked && size && !range) {
    await value.cancel();
    return reply(416, null, { ...out, "Content-Range": `bytes */${size}` });
  }
  if (range) {
    const [start, end] = range;
    out["Content-Range"] = `bytes ${start}-${end}/${size}`;
    out["Content-Length"] = String(end - start + 1);
    if (head) { await value.cancel(); return reply(206, null, out); }
    return reply(206, slice(value, start, end), out);
  }
  if (size) out["Content-Length"] = String(size);
  if (head) { await value.cancel(); return reply(200, null, out); }
  return reply(200, value, out);
}

// The store as the scheduled care sees it: small documents in D1, blobs in KV.
function bucket(env) {
  const db = env.META;
  return {
    get: async (key) => {
      const row = await db.prepare("SELECT v FROM doc WHERE k = ?").bind(key).first();
      return row ? new Response(row.v) : new Response(null, { status: 404 });
    },
    put: async (key, text) => {
      await db.prepare("INSERT INTO doc (k, v) VALUES (?1, ?2) ON CONFLICT(k) DO UPDATE SET v = excluded.v").bind(key, text).run();
      return { ok: true };
    },
    // One page of the stored blobs' names, and where the next starts.
    list: async (token) => {
      const page = await env.BLOBS.list({ limit: 1000, cursor: token || undefined });
      return { keys: page.keys.map((k) => k.name).filter((n) => HASH.test(n)), next: page.list_complete ? null : page.cursor };
    },
    putBlob: async (sha, bytes) => {
      try { await putBlob(env, sha, bytes); return { ok: true }; } catch { return { ok: false }; }
    },
  };
}

export default {
  async scheduled(event, env, ctx) {
    const store = bucket(env);
    ctx.waitUntil(event.cron === "17 */2 * * *" ? healthRound(store, env) : keepRound(store));
  },

  async fetch(request, env) {
    const m = request.method;
    if (m === "OPTIONS") return reply(204, null);
    let path = new URL(request.url).pathname;

    let writer = false;
    const priv = path.match(/^\/u\/([^/]+)(\/.*)?$/);
    if (priv) {
      if (!sameSecret(priv[1], clean(env.UPLOAD_TOKEN))) return refuse(404, "not found");
      writer = true;
      path = priv[2] || "/";
    }

    if (path === "/upload") {
      if (!writer) return refuse(401, "uploads are closed");
      if (m === "HEAD") return reply(200, null);
      if (m === "PUT") return upload(request, env);
      return refuse(405, "method not allowed");
    }

    const blob = path.match(/^\/([0-9a-f]{64})(\.[a-z0-9]{1,10})?$/);
    if (blob && HASH.test(blob[1])) {
      if (m === "GET" || m === "HEAD") return serve(request, env, blob[1]);
      if (m === "DELETE") return writer ? remove(request, env, blob[1]) : refuse(401, "deletes are closed");
      return refuse(405, "method not allowed");
    }

    // The owner's phone lists what must never be lost.
    if (path === "/keep") {
      if (!writer) return refuse(401, "closed");
      if (m !== "POST") return refuse(405, "method not allowed");
      const r = await addToKeep(request, bucket(env));
      return r.status === 200 ? json(r.body) : refuse(r.status, r.reason);
    }

    // The owner can run a round now instead of waiting for the schedule.
    if (writer && m === "POST" && (path === "/run/health" || path === "/run/keep")) {
      const store = bucket(env);
      if (path === "/run/health") await healthRound(store, env); else await keepRound(store);
      return json({ done: path.slice(5) });
    }

    // The latest health map, also published signed on relays (where the app reads it).
    if (path === "/health" && m === "GET") {
      const h = await readHealth(bucket(env));
      return h ? reply(200, h, { "Content-Type": "application/json", "Cache-Control": "public, max-age=600" }) : refuse(404, "not yet");
    }

    if (path === "/" && (m === "GET" || m === "HEAD")) return reply(200, "Blossom server", { "Content-Type": "text/plain" });
    return refuse(404, "not found");
  },
};

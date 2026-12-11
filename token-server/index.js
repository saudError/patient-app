const http = require("node:http");
const { URL } = require("node:url");
const { RtcTokenBuilder, RtcRole } = require("agora-token");

function sendJson(res, statusCode, payload) {
  res.writeHead(statusCode, {
    "Content-Type": "application/json; charset=utf-8",
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type, Authorization",
  });
  res.end(JSON.stringify(payload));
}

function readJsonBody(req) {
  return new Promise((resolve, reject) => {
    let raw = "";
    req.on("data", (chunk) => {
      raw += chunk;
      if (raw.length > 64 * 1024) {
        reject(new Error("Request body too large"));
      }
    });
    req.on("end", () => {
      if (!raw.trim()) return resolve({});
      try {
        resolve(JSON.parse(raw));
      } catch {
        reject(new Error("Invalid JSON body"));
      }
    });
    req.on("error", reject);
  });
}

function resolveUid(rawUid, role) {
  const parsed = Number.parseInt(String(rawUid ?? ""), 10);
  if (Number.isInteger(parsed) && parsed > 0) return parsed;
  return String(role || "").toLowerCase() === "doctor" ? 2002 : 1001;
}

async function handler(req, res) {
  if (req.method === "OPTIONS") {
    return sendJson(res, 204, {});
  }

  const parsedUrl = new URL(req.url || "/", `http://${req.headers.host || "localhost"}`);
  const path = parsedUrl.pathname.replace(/\/+$/, "") || "/";

  if (path === "/" || path === "/health") {
    return sendJson(res, 200, {
      ok: true,
      service: "homeocare-agora-token-server",
      configured: Boolean(process.env.AGORA_APP_ID && process.env.AGORA_APP_CERTIFICATE),
    });
  }

  if (path !== "/rtcToken" && path !== "/api/rtc-token") {
    return sendJson(res, 404, { error: "Not found" });
  }

  if (req.method !== "GET" && req.method !== "POST") {
    return sendJson(res, 405, { error: "Method not allowed" });
  }

  let body = {};
  if (req.method === "POST") {
    try {
      body = await readJsonBody(req);
    } catch (err) {
      return sendJson(res, 400, { error: err.message });
    }
  }

  const channelNameRaw =
    body.channelName ||
    parsedUrl.searchParams.get("channelName") ||
    (body.bookingId ? `hc_room_${String(body.bookingId).trim()}` : "");
  const channelName = String(channelNameRaw || "").trim();

  if (!channelName || channelName.length > 64 || !/^[a-zA-Z0-9_\-]+$/.test(channelName)) {
    return sendJson(res, 400, {
      error: "Valid channelName (1-64 alphanumeric, '_' or '-' chars) is required.",
    });
  }

  const appId = String(process.env.AGORA_APP_ID || "").trim();
  const appCertificate = String(process.env.AGORA_APP_CERTIFICATE || "").trim();
  if (!appId || !appCertificate) {
    return sendJson(res, 500, {
      error: "Server is missing AGORA_APP_ID or AGORA_APP_CERTIFICATE env vars.",
    });
  }

  const role = body.role || parsedUrl.searchParams.get("role") || "patient";
  const uid = resolveUid(body.uid ?? parsedUrl.searchParams.get("uid"), role);

  const ttlRaw = Number.parseInt(
    String(body.expirySeconds || parsedUrl.searchParams.get("expirySeconds") || "3600"),
    10
  );
  const ttlSeconds = Number.isInteger(ttlRaw) && ttlRaw >= 60 && ttlRaw <= 86400 ? ttlRaw : 3600;
  const privilegeExpiredTs = Math.floor(Date.now() / 1000) + ttlSeconds;

  const token = RtcTokenBuilder.buildTokenWithUid(
    appId,
    appCertificate,
    channelName,
    uid,
    RtcRole.PUBLISHER,
    privilegeExpiredTs,
    privilegeExpiredTs
  );

  return sendJson(res, 200, {
    token,
    appId,
    channelName,
    uid,
    expiresAt: privilegeExpiredTs,
  });
}

if (require.main === module) {
  const port = Number.parseInt(process.env.PORT || "8080", 10);
  http.createServer(handler).listen(port, () => {
    console.log(`HomeoCare Agora token server listening on port ${port}`);
  });
}

module.exports = handler;

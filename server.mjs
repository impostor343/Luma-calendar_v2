import http from "node:http";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const PORT = Number(process.env.PORT || process.env.DEFAULT_APP_PORT || 3000);

const ZIP_PATH = path.join(__dirname, "Luma_Redesigned.zip");
const APK_CANDIDATES = [
  path.join(__dirname, "app", "build", "outputs", "apk", "debug", "app-debug.apk"),
  path.join(__dirname, ".build-outputs", "app-debug.apk"),
];

function resolveApkPath() {
  for (const candidate of APK_CANDIDATES) {
    if (fs.existsSync(candidate)) return candidate;
  }
  return APK_CANDIDATES[0];
}

function fileStats(filePath) {
  try {
    const stat = fs.statSync(filePath);
    return {
      exists: true,
      sizeLabel: `${(stat.size / (1024 * 1024)).toFixed(2)} MB`,
      updatedLabel: stat.mtime.toISOString().slice(0, 10),
    };
  } catch {
    return { exists: false, sizeLabel: "Unavailable", updatedLabel: "" };
  }
}

function renderHtml() {
  const zip = fileStats(ZIP_PATH);
  const apk = fileStats(resolveApkPath());

  return `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>Luma — Your Life, Together</title>
  <meta name="description" content="Offline-first personal life management, calendar, college attendance, reviews, and Bytewise companion." />
  <meta property="og:title" content="Luma — Your Life, Together" />
  <meta property="og:description" content="Offline-first personal life management, calendar, college attendance, reviews, and Bytewise companion." />
  <style>
    :root {
      --bg: #F6F6F4;
      --surface: #FFFFFF;
      --surface-soft: #EDEDEA;
      --accent-soft: rgba(17, 24, 21, 0.06);
      --accent: #111815;
      --accent-secondary: #0F766E;
      --accent-hover: #222B27;
      --text: #101216;
      --muted: #666B73;
      --border: #E3E3DF;
      --radius: 20px;
    }
    * { box-sizing: border-box; }
    body {
      margin: 0;
      font-family: "Plus Jakarta Sans", -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
      background: var(--bg);
      color: var(--text);
      line-height: 1.55;
      min-height: 100vh;
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 32px 20px;
    }
    main {
      width: 100%;
      max-width: 720px;
      display: grid;
      gap: 14px;
    }
    .hero {
      background: var(--surface);
      border: 1px solid var(--border);
      border-radius: 20px;
      padding: 32px;
    }
    .eyebrow {
      font-size: 11px;
      font-weight: 700;
      letter-spacing: 0.22em;
      text-transform: uppercase;
      color: var(--accent-secondary);
      margin: 0 0 6px;
    }
    h1 {
      font-family: "Space Grotesk", -apple-system, BlinkMacSystemFont, sans-serif;
      font-size: 32px;
      font-weight: 700;
      letter-spacing: -0.03em;
      margin: 0 0 6px;
    }
    .subtitle {
      margin: 0 0 20px;
      color: var(--muted);
      font-size: 15px;
    }
    .note {
      background: var(--surface-soft);
      border: 1px solid var(--border);
      border-radius: 14px;
      padding: 14px 16px;
      font-size: 14px;
      color: var(--text);
      margin-bottom: 24px;
    }
    .actions {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
      gap: 12px;
    }
    .btn {
      display: flex;
      flex-direction: column;
      gap: 3px;
      text-decoration: none;
      padding: 15px 18px;
      border-radius: 14px;
      font-weight: 600;
      font-size: 15px;
      transition: background 0.16s ease, transform 0.16s ease;
    }
    .btn:active { transform: scale(0.965); }
    .btn-primary {
      background: var(--accent);
      color: #FFFFFF;
    }
    .btn-primary:hover { background: var(--accent-hover); }
    .btn-primary small { color: rgba(255, 255, 255, 0.78); font-weight: 400; font-size: 12px; font-family: "JetBrains Mono", ui-monospace, monospace; }
    .btn-secondary {
      background: var(--surface);
      color: var(--text);
      border: 1px solid var(--border);
    }
    .btn-secondary:hover { background: var(--surface-soft); }
    .btn-secondary small { color: var(--muted); font-weight: 400; font-size: 12px; font-family: "JetBrains Mono", ui-monospace, monospace; }
    .btn-disabled {
      pointer-events: none;
      opacity: 0.55;
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
      gap: 14px;
    }
    .card {
      background: var(--surface);
      border: 1px solid var(--border);
      border-radius: var(--radius);
      padding: 18px 20px;
    }
    .card h2 {
      font-family: "Space Grotesk", -apple-system, BlinkMacSystemFont, sans-serif;
      font-size: 15px;
      font-weight: 700;
      margin: 0 0 6px;
      color: var(--text);
    }
    .card p {
      margin: 0;
      font-size: 13px;
      color: var(--muted);
    }
  </style>
</head>
<body>
  <main>
    <section class="hero">
      <p class="eyebrow">Android Jetpack Compose</p>
      <h1>Luma</h1>
      <p class="subtitle">Your Life, Together — Architectural Minimalist Edition</p>
      <div class="note">
        Native offline Android application (<code>io.github.impostor343.luma</code>) styled with Architectural Porcelain &amp; True OLED Obsidian themes, 8 curated accent presets, Space Grotesk + Plus Jakarta Sans + JetBrains Mono typography, floating pill dock, and spring motion physics.
      </div>
      <div class="actions">
        <a class="btn btn-primary ${apk.exists ? "" : "btn-disabled"}" href="/download/luma-debug.apk" download>
          <span>Download Android APK</span>
          <small>${apk.exists ? `Debug build • ${apk.sizeLabel}` : "Build APK with ./gradlew assembleDebug"}</small>
        </a>
        <a class="btn btn-secondary ${zip.exists ? "" : "btn-disabled"}" href="/download/Luma_Redesigned.zip" download>
          <span>Download Source ZIP</span>
          <small>${zip.exists ? `Full Android project • ${zip.sizeLabel}` : "Source archive unavailable"}</small>
        </a>
      </div>
    </section>

    <section class="grid">
      <div class="card">
        <h2>Home &amp; Calendar</h2>
        <p>Sweep-gradient circular daily and monthly progress rings, tap-to-hop mascot, overdue-aware deadlines, sleep tracker, freestyle logs, and full schedule management.</p>
      </div>
      <div class="card">
        <h2>College &amp; Results</h2>
        <p>Attendance tracking, weekly timetable, internal marks bonus pool, SPI/CPI/CGPA results, and hardened AI timetable import.</p>
      </div>
      <div class="card">
        <h2>Reviews &amp; Bytewise</h2>
        <p>Movies and Series on a 0–10 rating scale with hardened AI JSON import, offline diary, alarms, widgets, and Bytewise curriculum sync.</p>
      </div>
    </section>
  </main>
</body>
</html>`;
}

function streamFile(req, res, filePath, contentType, downloadName) {
  if (!fs.existsSync(filePath)) {
    res.writeHead(404, { "Content-Type": "text/plain; charset=utf-8" });
    res.end(req.method === "HEAD" ? undefined : "File not found.");
    return;
  }
  const stat = fs.statSync(filePath);
  res.writeHead(200, {
    "Content-Type": contentType,
    "Content-Length": stat.size,
    "Content-Disposition": `attachment; filename="${downloadName}"`,
    "X-Content-Type-Options": "nosniff",
  });
  if (req.method === "HEAD") {
    res.end();
    return;
  }
  const stream = fs.createReadStream(filePath);
  stream.on("error", () => {
    if (!res.headersSent) {
      res.writeHead(500, { "Content-Type": "text/plain; charset=utf-8" });
    }
    res.end();
  });
  stream.pipe(res);
}

const server = http.createServer((req, res) => {
  const url = new URL(req.url || "/", `http://${req.headers.host || "localhost"}`);
  if (url.pathname === "/download/Luma_Redesigned.zip") {
    return streamFile(req, res, ZIP_PATH, "application/zip", "Luma_Redesigned.zip");
  }
  if (url.pathname === "/download/luma-debug.apk") {
    return streamFile(
      req,
      res,
      resolveApkPath(),
      "application/vnd.android.package-archive",
      "Luma-debug.apk"
    );
  }
  if (url.pathname === "/health") {
    res.writeHead(200, {
      "Content-Type": "application/json",
      "Cache-Control": "no-store",
    });
    res.end(req.method === "HEAD" ? undefined : JSON.stringify({ ok: true }));
    return;
  }
  const html = renderHtml();
  res.writeHead(200, {
    "Content-Type": "text/html; charset=utf-8",
    "Cache-Control": "no-store",
    "X-Content-Type-Options": "nosniff",
  });
  res.end(req.method === "HEAD" ? undefined : html);
});

server.on("error", (err) => {
  console.error("Server error:", err);
  process.exit(1);
});

server.listen(PORT, "0.0.0.0", () => {
  console.log(`Luma Android companion server running on http://0.0.0.0:${PORT}`);
});

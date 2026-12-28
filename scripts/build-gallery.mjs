#!/usr/bin/env node
/**
 * Builds a self-contained static HTML gallery from Roborazzi screen screenshots.
 *
 * Usage:
 *   node scripts/build-gallery.mjs
 *   node scripts/build-gallery.mjs --input app/build/outputs/gallery --output _site/gallery \
 *     --source app/src/debug/java/com/workoutrec/gallery/ScreenGallery.kt \
 *     --build 236 --sha abc1234 --repo atotmakov/workout_rec_mobile --run-id 12345
 */

import fs from "node:fs";
import path from "node:path";

const VARIANTS = [
  { id: "light", label: "Light (EN)" },
  { id: "dark", label: "Dark (EN)" },
  { id: "dark_ru", label: "Dark (RU)" },
];

function parseArgs(argv) {
  const args = {
    input: "app/build/outputs/gallery",
    output: "app/build/outputs/gallery",
    source: "app/src/debug/java/com/workoutrec/gallery/ScreenGallery.kt",
    build: "",
    sha: "",
    repo: "",
    runId: "",
  };
  for (let i = 0; i < argv.length; i++) {
    const key = argv[i];
    const value = argv[i + 1];
    if (key === "--input" && value) { args.input = value; i++; }
    else if (key === "--output" && value) { args.output = value; i++; }
    else if (key === "--source" && value) { args.source = value; i++; }
    else if (key === "--build" && value) { args.build = value; i++; }
    else if (key === "--sha" && value) { args.sha = value; i++; }
    else if (key === "--repo" && value) { args.repo = value; i++; }
    else if (key === "--run-id" && value) { args.runId = value; i++; }
  }
  return args;
}

/** Extracts active screen IDs in declaration order from ScreenGallery.kt. */
function readScreenIdsFromSource(sourcePath) {
  if (!sourcePath || !fs.existsSync(sourcePath)) return [];
  const text = fs.readFileSync(sourcePath, "utf8");
  const ids = [];
  const re = /GalleryScreen\(\s*"([^"]+)"/g;
  let match;
  while ((match = re.exec(text)) !== null) {
    ids.push(match[1]);
  }
  return ids;
}

/** Lists PNG stems from the first available variant directory in natural order. */
function scanScreenIds(inputDir, availableVariants) {
  for (const variant of availableVariants) {
    const dir = path.join(inputDir, variant.id);
    if (!fs.existsSync(dir)) continue;
    return fs.readdirSync(dir)
      .filter((f) => f.endsWith(".png"))
      .map((f) => f.slice(0, -4))
      .sort((a, b) => a.localeCompare(b, undefined, { numeric: true }));
  }
  return [];
}

function classifyGroup(id) {
  const numMatch = /^(\d+)/.exec(id);
  const num = numMatch ? Number.parseInt(numMatch[1], 10) : -1;
  if (num >= 1 && num <= 10) return "Setup";
  if ((num >= 11 && num <= 21) || num === 42) return "Today & Sync";
  if (num >= 22 && num <= 27) return "Logging";
  if (num >= 28 && num <= 32) return "History";
  if (num >= 50 && num <= 59) return "Exercises";
  if (num >= 60 && num <= 69) return "Money";
  return "Other";
}

function humanizeTitle(id) {
  const withoutPrefix = id.replace(/^\d+[a-z]?-/i, "");
  return withoutPrefix
    .split("-")
    .map((word) => {
      if (word === "api") return "API";
      if (word === "ru") return "RU";
      if (word === "en") return "EN";
      return word.charAt(0).toUpperCase() + word.slice(1);
    })
    .join(" ");
}

function copyVariantImages(inputDir, outputDir, variants, screenIds) {
  const sameDir = path.resolve(inputDir) === path.resolve(outputDir);
  for (const variant of variants) {
    const srcDir = path.join(inputDir, variant.id);
    if (!fs.existsSync(srcDir)) continue;
    const dstDir = path.join(outputDir, variant.id);
    if (!sameDir) fs.mkdirSync(dstDir, { recursive: true });
    for (const id of screenIds) {
      const srcFile = path.join(srcDir, `${id}.png`);
      if (!fs.existsSync(srcFile)) continue;
      if (!sameDir) {
        fs.copyFileSync(srcFile, path.join(dstDir, `${id}.png`));
      }
    }
  }
}

function escapeHtml(str) {
  return String(str)
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;");
}

function renderHtml(manifest) {
  const dataJson = JSON.stringify(manifest).replaceAll("</", "<\\/");
  const buildParts = [];
  if (manifest.build) {
    const releaseUrl = manifest.repo
      ? `https://github.com/${encodeURI(manifest.repo)}/releases/tag/build-${encodeURIComponent(manifest.build)}`
      : "";
    buildParts.push(
      releaseUrl
        ? `<a href="${escapeHtml(releaseUrl)}" target="_blank" rel="noopener">Build #${escapeHtml(manifest.build)}</a>`
        : `Build #${escapeHtml(manifest.build)}`,
    );
  }
  if (manifest.sha) {
    const shortSha = manifest.sha.slice(0, 7);
    const commitUrl = manifest.repo
      ? `https://github.com/${encodeURI(manifest.repo)}/commit/${encodeURIComponent(manifest.sha)}`
      : "";
    buildParts.push(
      commitUrl
        ? `<a href="${escapeHtml(commitUrl)}" target="_blank" rel="noopener"><code>${escapeHtml(shortSha)}</code></a>`
        : `<code>${escapeHtml(shortSha)}</code>`,
    );
  }
  if (manifest.runId && manifest.repo) {
    const runUrl = `https://github.com/${encodeURI(manifest.repo)}/actions/runs/${encodeURIComponent(manifest.runId)}`;
    buildParts.push(`<a href="${escapeHtml(runUrl)}" target="_blank" rel="noopener">CI run</a>`);
  }
  buildParts.push(`<span id="built-at">${escapeHtml(manifest.generatedAt)}</span>`);
  buildParts.push(`<span>${manifest.screens.length} screens</span>`);

  return `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Workout Rec — Screen Gallery</title>
  <style>
    :root {
      --bg: #f6f5f9;
      --surface: #ffffff;
      --surface-alt: #efedf5;
      --border: #dcd8e6;
      --fg: #1c1b1f;
      --muted: #5c5866;
      --accent: #6750a4;
      --accent-soft: #eaddff;
      --accent-fg: #21005d;
      --shadow: 0 2px 10px rgba(0, 0, 0, 0.06);
    }
    @media (prefers-color-scheme: dark) {
      :root {
        --bg: #121116;
        --surface: #1d1b22;
        --surface-alt: #282530;
        --border: #363242;
        --fg: #eceaf2;
        --muted: #a6a0b3;
        --accent: #d0bcff;
        --accent-soft: #4f378b;
        --accent-fg: #eaddff;
        --shadow: 0 2px 14px rgba(0, 0, 0, 0.35);
      }
    }
    * { box-sizing: border-box; }
    body {
      margin: 0;
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
      background: var(--bg);
      color: var(--fg);
      line-height: 1.45;
    }
    a { color: var(--accent); text-decoration: none; }
    a:hover { text-decoration: underline; }
    header {
      padding: 20px 24px 12px;
      border-bottom: 1px solid var(--border);
      background: var(--surface);
    }
    .header-top {
      max-width: 1440px;
      margin: 0 auto;
      display: flex;
      flex-wrap: wrap;
      align-items: baseline;
      justify-content: space-between;
      gap: 12px;
    }
    h1 {
      margin: 0;
      font-size: 1.35rem;
      display: flex;
      align-items: center;
      gap: 10px;
    }
    .home-link {
      font-size: 0.85rem;
      font-weight: 500;
      color: var(--muted);
    }
    .meta {
      display: flex;
      flex-wrap: wrap;
      gap: 8px 14px;
      font-size: 0.85rem;
      color: var(--muted);
    }
    .meta code {
      font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
      font-size: 0.82rem;
    }
    .toolbar-wrap {
      position: sticky;
      top: 0;
      z-index: 20;
      background: var(--surface);
      border-bottom: 1px solid var(--border);
      box-shadow: var(--shadow);
    }
    .toolbar {
      max-width: 1440px;
      margin: 0 auto;
      padding: 12px 24px;
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      gap: 10px 16px;
    }
    .segmented {
      display: inline-flex;
      background: var(--surface-alt);
      border: 1px solid var(--border);
      border-radius: 999px;
      padding: 3px;
      gap: 2px;
    }
    .segmented button {
      border: 0;
      background: transparent;
      color: var(--muted);
      font-size: 0.84rem;
      font-weight: 500;
      padding: 6px 12px;
      border-radius: 999px;
      cursor: pointer;
    }
    .segmented button.active {
      background: var(--accent);
      color: var(--bg);
    }
    .chips {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
    }
    .chip {
      border: 1px solid var(--border);
      background: var(--surface);
      color: var(--fg);
      font-size: 0.82rem;
      padding: 5px 11px;
      border-radius: 999px;
      cursor: pointer;
    }
    .chip.active {
      background: var(--accent-soft);
      color: var(--accent-fg);
      border-color: var(--accent);
      font-weight: 600;
    }
    .search {
      margin-left: auto;
      min-width: 210px;
      flex: 0 1 280px;
      padding: 7px 12px;
      border-radius: 10px;
      border: 1px solid var(--border);
      background: var(--bg);
      color: var(--fg);
      font-size: 0.88rem;
    }
    .search:focus { outline: 2px solid var(--accent); border-color: transparent; }
    main {
      max-width: 1440px;
      margin: 0 auto;
      padding: 20px 24px 64px;
    }
    .section-heading {
      margin: 28px 0 12px;
      font-size: 0.9rem;
      letter-spacing: 0.06em;
      text-transform: uppercase;
      color: var(--muted);
      display: flex;
      align-items: center;
      gap: 10px;
    }
    .section-heading:first-child { margin-top: 4px; }
    .section-heading::after {
      content: "";
      flex: 1;
      height: 1px;
      background: var(--border);
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(auto-fill, minmax(230px, 1fr));
      gap: 18px;
    }
    .grid.compare {
      grid-template-columns: repeat(auto-fill, minmax(410px, 1fr));
    }
    .card {
      background: var(--surface);
      border: 1px solid var(--border);
      border-radius: 16px;
      overflow: hidden;
      box-shadow: var(--shadow);
      display: flex;
      flex-direction: column;
      transition: transform 0.12s ease, border-color 0.12s ease;
    }
    .card:hover { border-color: var(--accent); }
    .card.highlight {
      border-color: var(--accent);
      box-shadow: 0 0 0 3px var(--accent-soft);
    }
    .card-head {
      padding: 10px 12px 8px;
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 6px;
      border-bottom: 1px solid var(--border);
    }
    .id-btn {
      font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
      font-size: 0.78rem;
      font-weight: 600;
      background: var(--accent-soft);
      color: var(--accent-fg);
      border: 0;
      border-radius: 6px;
      padding: 3px 7px;
      cursor: pointer;
      text-align: left;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
      max-width: 100%;
    }
    .id-btn:hover { filter: brightness(0.95); }
    .link-btn {
      border: 0;
      background: transparent;
      color: var(--muted);
      cursor: pointer;
      font-size: 0.85rem;
      padding: 3px 6px;
      border-radius: 6px;
      flex-shrink: 0;
    }
    .link-btn:hover { background: var(--surface-alt); color: var(--fg); }
    .card-title {
      padding: 6px 12px 8px;
      font-size: 0.84rem;
      color: var(--muted);
    }
    .shots {
      padding: 0 10px 10px;
      display: flex;
      gap: 8px;
      justify-content: center;
    }
    .shot-wrap {
      flex: 1;
      min-width: 0;
      display: flex;
      flex-direction: column;
      gap: 4px;
    }
    .shot-label {
      font-size: 0.72rem;
      color: var(--muted);
      text-align: center;
      text-transform: uppercase;
      letter-spacing: 0.04em;
    }
    .shot-img {
      width: 100%;
      height: auto;
      display: block;
      border-radius: 10px;
      border: 1px solid var(--border);
      cursor: zoom-in;
      background: var(--surface-alt);
    }
    .empty {
      padding: 48px 16px;
      text-align: center;
      color: var(--muted);
    }
    /* Lightbox */
    .lightbox {
      position: fixed;
      inset: 0;
      z-index: 100;
      background: rgba(10, 10, 14, 0.88);
      display: none;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      padding: 16px;
      gap: 12px;
    }
    .lightbox.open { display: flex; }
    .lb-bar {
      width: 100%;
      max-width: 960px;
      display: flex;
      flex-wrap: wrap;
      align-items: center;
      justify-content: space-between;
      gap: 10px;
      color: #f3f1f8;
    }
    .lb-info { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
    .lb-controls { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; }
    .lb-btn {
      border: 1px solid rgba(255, 255, 255, 0.22);
      background: rgba(255, 255, 255, 0.1);
      color: #fff;
      font-size: 0.84rem;
      padding: 6px 11px;
      border-radius: 8px;
      cursor: pointer;
    }
    .lb-btn:hover { background: rgba(255, 255, 255, 0.2); }
    .lb-btn.active { background: #d0bcff; color: #21005d; border-color: #d0bcff; font-weight: 600; }
    .lb-stage {
      flex: 1;
      min-height: 0;
      width: 100%;
      display: flex;
      align-items: center;
      justify-content: center;
      gap: 16px;
    }
    .lb-stage img {
      max-height: calc(100vh - 110px);
      max-width: 90vw;
      object-fit: contain;
      border-radius: 12px;
      box-shadow: 0 8px 36px rgba(0, 0, 0, 0.55);
    }
    .lb-stage.compare img { max-width: 44vw; }
    .toast {
      position: fixed;
      bottom: 20px;
      left: 50%;
      transform: translateX(-50%) translateY(16px);
      background: #1c1b1f;
      color: #fff;
      padding: 8px 16px;
      border-radius: 999px;
      font-size: 0.85rem;
      opacity: 0;
      pointer-events: none;
      transition: opacity 0.15s ease, transform 0.15s ease;
      z-index: 200;
    }
    .toast.show { opacity: 1; transform: translateX(-50%) translateY(0); }
    @media (max-width: 600px) {
      header, .toolbar, main { padding-left: 14px; padding-right: 14px; }
      .search { width: 100%; flex: 1 1 100%; margin-left: 0; }
      .grid.compare { grid-template-columns: 1fr; }
    }
  </style>
</head>
<body>
  <header>
    <div class="header-top">
      <h1>
        Workout Rec — Screen Gallery
        <a class="home-link" href="../">← Home</a>
      </h1>
      <div class="meta">${buildParts.join(" · ")}</div>
    </div>
  </header>

  <div class="toolbar-wrap">
    <div class="toolbar">
      <div class="segmented" id="variant-switcher" role="tablist" aria-label="Theme and language"></div>
      <div class="chips" id="group-chips" role="group" aria-label="Screen sections"></div>
      <input class="search" id="search" type="search" placeholder="Search ID or name (press /)" autocomplete="off">
    </div>
  </div>

  <main id="gallery-root"></main>

  <div class="lightbox" id="lightbox" aria-modal="true" role="dialog">
    <div class="lb-bar">
      <div class="lb-info">
        <button class="id-btn" id="lb-id" title="Copy screen ID"></button>
        <span id="lb-title"></span>
      </div>
      <div class="lb-controls">
        <span id="lb-variants"></span>
        <button class="lb-btn" id="lb-prev" title="Previous (←)">←</button>
        <button class="lb-btn" id="lb-next" title="Next (→)">→</button>
        <button class="lb-btn" id="lb-close" title="Close (Esc)">✕</button>
      </div>
    </div>
    <div class="lb-stage" id="lb-stage"></div>
  </div>

  <div class="toast" id="toast" role="status" aria-live="polite"></div>

  <script>
    const MANIFEST = ${dataJson};
    const COMPARE_ID = "compare";
    const params = new URLSearchParams(location.search);

    const state = {
      variant: params.get("variant") || (MANIFEST.variants[0] ? MANIFEST.variants[0].id : "light"),
      group: params.get("group") || "All",
      query: params.get("q") || "",
      lightboxId: null,
    };

    const availableVariantIds = new Set(MANIFEST.variants.map((v) => v.id));
    const canCompare = availableVariantIds.has("light") && availableVariantIds.has("dark");
    if (state.variant !== COMPARE_ID && !availableVariantIds.has(state.variant)) {
      state.variant = MANIFEST.variants[0]?.id || "light";
    }
    if (state.variant === COMPARE_ID && !canCompare) {
      state.variant = MANIFEST.variants[0]?.id || "light";
    }

    const variantOptions = [
      ...MANIFEST.variants,
      ...(canCompare ? [{ id: COMPARE_ID, label: "Light + Dark" }] : []),
    ];

    const groups = ["All", ...Array.from(new Set(MANIFEST.screens.map((s) => s.group)))];
    const searchEl = document.getElementById("search");
    searchEl.value = state.query;

    const builtAtEl = document.getElementById("built-at");
    if (builtAtEl && MANIFEST.generatedAt) {
      const d = new Date(MANIFEST.generatedAt);
      if (!Number.isNaN(d.getTime())) {
        builtAtEl.textContent = "Built " + d.toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" });
      }
    }

    let toastTimer = null;
    function showToast(msg) {
      const el = document.getElementById("toast");
      el.textContent = msg;
      el.classList.add("show");
      clearTimeout(toastTimer);
      toastTimer = setTimeout(() => el.classList.remove("show"), 1600);
    }

    async function copyText(text, label) {
      try {
        await navigator.clipboard.writeText(text);
        showToast(label || ("Copied " + text));
      } catch {
        const tmp = document.createElement("textarea");
        tmp.value = text;
        document.body.appendChild(tmp);
        tmp.select();
        document.execCommand("copy");
        tmp.remove();
        showToast(label || ("Copied " + text));
      }
    }

    function filteredScreens() {
      const q = state.query.trim().toLowerCase();
      return MANIFEST.screens.filter((s) => {
        if (state.group !== "All" && s.group !== state.group) return false;
        if (!q) return true;
        return s.id.toLowerCase().includes(q) || s.title.toLowerCase().includes(q) || s.group.toLowerCase().includes(q);
      });
    }

    function syncUrl() {
      const next = new URLSearchParams();
      if (state.variant !== (MANIFEST.variants[0]?.id || "light")) next.set("variant", state.variant);
      if (state.group !== "All") next.set("group", state.group);
      if (state.query.trim()) next.set("q", state.query.trim());
      const qs = next.toString();
      const target = location.pathname + (qs ? "?" + qs : "") + location.hash;
      history.replaceState(null, "", target);
    }

    function renderToolbar() {
      const sw = document.getElementById("variant-switcher");
      sw.innerHTML = "";
      for (const opt of variantOptions) {
        const btn = document.createElement("button");
        btn.textContent = opt.label;
        btn.className = opt.id === state.variant ? "active" : "";
        btn.onclick = () => {
          state.variant = opt.id;
          syncUrl();
          renderToolbar();
          renderGallery();
          if (state.lightboxId) renderLightbox();
        };
        sw.appendChild(btn);
      }

      const chips = document.getElementById("group-chips");
      chips.innerHTML = "";
      for (const g of groups) {
        const count = g === "All"
          ? MANIFEST.screens.length
          : MANIFEST.screens.filter((s) => s.group === g).length;
        const btn = document.createElement("button");
        btn.textContent = g + " (" + count + ")";
        btn.className = "chip" + (g === state.group ? " active" : "");
        btn.onclick = () => {
          state.group = g;
          syncUrl();
          renderToolbar();
          renderGallery();
        };
        chips.appendChild(btn);
      }
    }

    function makeShot(screen, variantId, showLabel) {
      const wrap = document.createElement("div");
      wrap.className = "shot-wrap";
      if (showLabel) {
        const lbl = document.createElement("div");
        lbl.className = "shot-label";
        lbl.textContent = variantId;
        wrap.appendChild(lbl);
      }
      const img = document.createElement("img");
      img.className = "shot-img";
      img.loading = "lazy";
      img.src = variantId + "/" + encodeURIComponent(screen.id) + ".png";
      img.alt = screen.id + " (" + variantId + ")";
      img.onclick = () => openLightbox(screen.id);
      wrap.appendChild(img);
      return wrap;
    }

    function renderGallery() {
      const root = document.getElementById("gallery-root");
      root.innerHTML = "";
      const list = filteredScreens();
      if (!list.length) {
        const empty = document.createElement("div");
        empty.className = "empty";
        empty.textContent = "No screens match the current filter.";
        root.appendChild(empty);
        return;
      }

      const byGroup = new Map();
      for (const s of list) {
        if (!byGroup.has(s.group)) byGroup.set(s.group, []);
        byGroup.get(s.group).push(s);
      }

      const targetHash = decodeURIComponent(location.hash.replace(/^#/, ""));
      for (const [group, screens] of byGroup) {
        const h2 = document.createElement("h2");
        h2.className = "section-heading";
        h2.textContent = group + " · " + screens.length;
        root.appendChild(h2);

        const grid = document.createElement("div");
        grid.className = "grid" + (state.variant === COMPARE_ID ? " compare" : "");
        for (const s of screens) {
          const card = document.createElement("article");
          card.className = "card" + (s.id === targetHash ? " highlight" : "");
          card.id = s.id;

          const head = document.createElement("div");
          head.className = "card-head";

          const idBtn = document.createElement("button");
          idBtn.className = "id-btn";
          idBtn.textContent = s.id;
          idBtn.title = "Click to copy screen ID";
          idBtn.onclick = () => copyText(s.id, "Copied ID: " + s.id);
          head.appendChild(idBtn);

          const linkBtn = document.createElement("button");
          linkBtn.className = "link-btn";
          linkBtn.textContent = "#";
          linkBtn.title = "Copy direct link to this screen";
          linkBtn.onclick = () => {
            history.replaceState(null, "", location.pathname + location.search + "#" + encodeURIComponent(s.id));
            copyText(location.href, "Copied link to " + s.id);
            document.querySelectorAll(".card.highlight").forEach((el) => el.classList.remove("highlight"));
            card.classList.add("highlight");
          };
          head.appendChild(linkBtn);
          card.appendChild(head);

          const title = document.createElement("div");
          title.className = "card-title";
          title.textContent = s.title;
          card.appendChild(title);

          const shots = document.createElement("div");
          shots.className = "shots";
          if (state.variant === COMPARE_ID) {
            shots.appendChild(makeShot(s, "light", true));
            shots.appendChild(makeShot(s, "dark", true));
          } else {
            shots.appendChild(makeShot(s, state.variant, false));
          }
          card.appendChild(shots);
          grid.appendChild(card);
        }
        root.appendChild(grid);
      }
    }

    function openLightbox(id) {
      state.lightboxId = id;
      document.getElementById("lightbox").classList.add("open");
      renderLightbox();
    }

    function closeLightbox() {
      state.lightboxId = null;
      document.getElementById("lightbox").classList.remove("open");
    }

    function stepLightbox(delta) {
      const list = filteredScreens();
      const idx = list.findIndex((s) => s.id === state.lightboxId);
      if (idx < 0 || !list.length) return;
      const next = list[(idx + delta + list.length) % list.length];
      state.lightboxId = next.id;
      renderLightbox();
    }

    function renderLightbox() {
      const list = filteredScreens();
      const screen = list.find((s) => s.id === state.lightboxId);
      if (!screen) { closeLightbox(); return; }

      const idEl = document.getElementById("lb-id");
      idEl.textContent = screen.id;
      idEl.onclick = () => copyText(screen.id, "Copied ID: " + screen.id);
      document.getElementById("lb-title").textContent = screen.title + " · " + screen.group;

      const varsEl = document.getElementById("lb-variants");
      varsEl.innerHTML = "";
      for (const opt of variantOptions) {
        const b = document.createElement("button");
        b.className = "lb-btn" + (opt.id === state.variant ? " active" : "");
        b.textContent = opt.label;
        b.onclick = () => {
          state.variant = opt.id;
          syncUrl();
          renderToolbar();
          renderGallery();
          renderLightbox();
        };
        varsEl.appendChild(b);
      }

      const stage = document.getElementById("lb-stage");
      stage.className = "lb-stage" + (state.variant === COMPARE_ID ? " compare" : "");
      stage.innerHTML = "";
      const variantsToShow = state.variant === COMPARE_ID ? ["light", "dark"] : [state.variant];
      for (const v of variantsToShow) {
        const img = document.createElement("img");
        img.src = v + "/" + encodeURIComponent(screen.id) + ".png";
        img.alt = screen.id + " (" + v + ")";
        stage.appendChild(img);
      }
    }

    document.getElementById("lb-prev").onclick = () => stepLightbox(-1);
    document.getElementById("lb-next").onclick = () => stepLightbox(1);
    document.getElementById("lb-close").onclick = closeLightbox;
    document.getElementById("lightbox").addEventListener("click", (e) => {
      if (e.target.id === "lightbox" || e.target.id === "lb-stage") closeLightbox();
    });

    searchEl.addEventListener("input", () => {
      state.query = searchEl.value;
      syncUrl();
      renderGallery();
    });

    document.addEventListener("keydown", (e) => {
      if (state.lightboxId) {
        if (e.key === "Escape") closeLightbox();
        else if (e.key === "ArrowLeft") stepLightbox(-1);
        else if (e.key === "ArrowRight") stepLightbox(1);
        return;
      }
      if (e.key === "/" && document.activeElement !== searchEl) {
        e.preventDefault();
        searchEl.focus();
      }
    });

    renderToolbar();
    renderGallery();
    if (location.hash) {
      const target = document.getElementById(decodeURIComponent(location.hash.slice(1)));
      if (target) target.scrollIntoView({ behavior: "smooth", block: "center" });
    }
  </script>
</body>
</html>
`;
}

function main() {
  const args = parseArgs(process.argv.slice(2));
  const availableVariants = VARIANTS.filter((v) => fs.existsSync(path.join(args.input, v.id)));
  if (availableVariants.length === 0) {
    console.error(`No variant directories (${VARIANTS.map((v) => v.id).join(", ")}) found in ${args.input}`);
    process.exit(1);
  }

  const fromSource = readScreenIdsFromSource(args.source);
  const onDisk = scanScreenIds(args.input, availableVariants);
  const onDiskSet = new Set(onDisk);

  // Preserve ScreenGallery.kt declaration order, keeping only screens present on disk
  // so stale PNGs from removed screens never leak in from local builds.
  const screenIds = fromSource.length > 0
    ? fromSource.filter((id) => onDiskSet.has(id))
    : onDisk;

  if (screenIds.length === 0) {
    console.error(`No PNG screenshots found in ${args.input}`);
    process.exit(1);
  }

  fs.mkdirSync(args.output, { recursive: true });
  copyVariantImages(args.input, args.output, availableVariants, screenIds);

  const manifest = {
    build: args.build,
    sha: args.sha,
    repo: args.repo,
    runId: args.runId,
    generatedAt: new Date().toISOString(),
    variants: availableVariants,
    screens: screenIds.map((id) => ({
      id,
      group: classifyGroup(id),
      title: humanizeTitle(id),
    })),
  };

  fs.writeFileSync(path.join(args.output, "manifest.json"), JSON.stringify(manifest, null, 2) + "\n", "utf8");
  fs.writeFileSync(path.join(args.output, "index.html"), renderHtml(manifest), "utf8");
  console.log(`Built gallery (${manifest.screens.length} screens, ${availableVariants.length} variants) -> ${path.join(args.output, "index.html")}`);
}

main();

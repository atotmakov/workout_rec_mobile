import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { execFileSync } from "node:child_process";

test("build-gallery generates valid HTML, manifest, and copies only active screens", () => {
  const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "workout-rec-gallery-"));
  try {
    const input = path.join(tmp, "in");
    const output = path.join(tmp, "out");
    for (const v of ["light", "dark", "dark_ru"]) {
      fs.mkdirSync(path.join(input, v), { recursive: true });
      fs.writeFileSync(path.join(input, v, "01-welcome.png"), "png");
      fs.writeFileSync(path.join(input, v, "26-logging-in-progress.png"), "png");
      fs.writeFileSync(path.join(input, v, "99-stale-removed.png"), "png");
    }
    const source = path.join(tmp, "ScreenGallery.kt");
    fs.writeFileSync(
      source,
      'GalleryScreen("01-welcome") {}\nGalleryScreen("26-logging-in-progress") {}\n',
    );

    execFileSync(process.execPath, [
      "scripts/build-gallery.mjs",
      "--input", input,
      "--output", output,
      "--source", source,
      "--build", "236",
      "--sha", "abcdef1234567",
      "--repo", "atotmakov/workout_rec_mobile",
      "--run-id", "999",
    ]);

    const manifest = JSON.parse(fs.readFileSync(path.join(output, "manifest.json"), "utf8"));
    assert.deepEqual(manifest.screens.map((s) => s.id), ["01-welcome", "26-logging-in-progress"]);
    assert.deepEqual(manifest.screens.map((s) => s.group), ["Setup", "Logging"]);
    assert.deepEqual(manifest.variants.map((v) => v.id), ["light", "dark", "dark_ru"]);

    // Copied active PNGs exist, stale PNG was not copied.
    assert.ok(fs.existsSync(path.join(output, "light", "26-logging-in-progress.png")));
    assert.ok(fs.existsSync(path.join(output, "dark_ru", "01-welcome.png")));
    assert.ok(!fs.existsSync(path.join(output, "light", "99-stale-removed.png")));

    // Embedded JS parses cleanly with zero syntax errors.
    const html = fs.readFileSync(path.join(output, "index.html"), "utf8");
    const match = html.match(/<script>([\s\S]*?)<\/script>/);
    assert.ok(match, "expected inline <script>");
    new Function(match[1]);
    assert.match(html, /Build #236/);
    assert.match(html, /26-logging-in-progress/);
  } finally {
    fs.rmSync(tmp, { recursive: true, force: true });
  }
});

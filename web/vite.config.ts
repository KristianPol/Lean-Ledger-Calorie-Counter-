import { defineConfig } from "vite";
import { readdirSync, readFileSync, writeFileSync } from "node:fs";

// Writes the build id and the list of built files into sw.js, so each build installs as a new version.
const serviceWorker = () => ({
  name: "sw-build",
  closeBundle() {
    const files = readdirSync("dist/assets").map(f => `./assets/${f}`);
    const sw = readFileSync("dist/sw.js", "utf8")
      .replace("__BUILD__", String(Date.now())).replace("__FILES__", JSON.stringify(files));
    writeFileSync("dist/sw.js", sw);
  },
});

// The policy files live in the repo root, one level above web/, and are shown inside the app.
export default defineConfig({ base: "./", plugins: [serviceWorker()], server: { fs: { allow: [".."] } } });

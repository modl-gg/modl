import { readdirSync, readFileSync } from "node:fs";
import { createRequire } from "node:module";
import path from "node:path";
import type { Plugin } from "vite";
import pdfjs from "pdfjs-dist/package.json" with { type: "json" };

const packageDir = path.dirname(createRequire(import.meta.url).resolve("pdfjs-dist/package.json"));

const SERVED_BELOW = `assets/pdfjs-${pdfjs.version}/`;
const WASM_FILES = /^(?:.+_nowasm_fallback\.js|LICENSE_(?:PDFJS_)?(?:JBIG2|OPENJPEG))$/;

function filesIn(folder: string, wanted: RegExp): string[] {
  return readdirSync(path.join(packageDir, folder)).filter((name) => wanted.test(name)).map((name) => `${folder}/${name}`);
}

const FILES: ReadonlySet<string> = new Set([...filesIn("cmaps", /./), ...filesIn("wasm", WASM_FILES)]);

export function pdfViewerAssets(): Plugin {
  return {
    name: "modl-pdf-viewer-assets",
    generateBundle() {
      if (this.environment.name !== "client") return;
      for (const file of FILES) {
        this.emitFile({ type: "asset", fileName: `${SERVED_BELOW}${file}`, source: readFileSync(path.join(packageDir, file)) });
      }
    },
    configureServer(server) {
      server.middlewares.use(`/${SERVED_BELOW}`, (request, response, next) => {
        const file = (request.url ?? "").replace(/^\//, "").replace(/\?.*$/, "");
        if (!FILES.has(file)) {
          next();
          return;
        }
        response.setHeader("Content-Type", file.endsWith(".js") ? "text/javascript" : "application/octet-stream");
        response.end(readFileSync(path.join(packageDir, file)));
      });
    },
  };
}

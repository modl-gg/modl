import { AnnotationMode, getDocument, PDFWorker, version, type PDFDocumentProxy, type PDFPageProxy } from 'pdfjs-dist/legacy/build/pdf.mjs';
import { AttachmentTooLargeError } from '../attachment-bytes';
import { shownPageSize, type PageSize } from './pdf-layout';

const CSS_PIXELS_PER_POINT = 96 / 72;
const MAX_PAGES = 500;
const MAX_IMAGE_PIXELS = 8192 * 8192;
const OPEN_LIMIT_MS = 30_000;
const CLOSE_LIMIT_MS = 1_000;
const PAGE_LIMIT_MS = 10_000;
const HEADER = '%PDF-';
const HEADER_SEARCH_BYTES = 1024;
const ASSETS = `/assets/pdfjs-${version}/`;

export interface PdfPage extends PageSize {
  readonly source: PDFPageProxy | null;
}

async function withinTime<T>(work: Promise<T>, limitMs: number): Promise<T> {
  let timer = 0;
  const expiry = new Promise<never>((_, reject) => {
    timer = window.setTimeout(() => { reject(new Error('The PDF took too long')); }, limitMs);
  });
  return Promise.race([work, expiry]).finally(() => { window.clearTimeout(timer); });
}

function hasPdfHeader(bytes: Uint8Array): boolean {
  return new TextDecoder('latin1').decode(bytes.subarray(0, HEADER_SEARCH_BYTES)).includes(HEADER);
}

async function readPages(document: PDFDocumentProxy): Promise<readonly PdfPage[]> {
  if (document.numPages > MAX_PAGES) throw new AttachmentTooLargeError('The PDF has too many pages to preview');
  const sources = await Promise.all(Array.from({ length: document.numPages }, async (_, index) => (
    document.getPage(index + 1).catch(() => null)
  )));
  const sizes = sources.map((source) => source?.getViewport({ scale: CSS_PIXELS_PER_POINT }));
  const usable = sizes.find((size) => size !== undefined);
  if (usable === undefined) throw new Error('The PDF has no readable page');
  return sources.map((source, index) => ({ source, ...shownPageSize(sizes[index] ?? usable) }));
}

export async function openPdf(bytes: Uint8Array, signal: AbortSignal): Promise<readonly PdfPage[]> {
  signal.throwIfAborted();
  if (!hasPdfHeader(bytes)) throw new Error('The file is not a PDF');
  const port = new Worker(new URL('./pdf.worker.ts', import.meta.url), { type: 'module', name: 'modl-pdf' });
  const task = getDocument({
    data: bytes,
    worker: PDFWorker.create({ port }),
    useWasm: false,
    useWorkerFetch: false,
    wasmUrl: `${ASSETS}wasm/`,
    cMapUrl: `${ASSETS}cmaps/`,
    enableXfa: false,
    maxImageSize: MAX_IMAGE_PIXELS,
    verbosity: 0,
  });
  const close = () => {
    void withinTime(task.destroy(), CLOSE_LIMIT_MS).catch(() => undefined).finally(() => { port.terminate(); });
  };
  signal.addEventListener('abort', close, { once: true });
  try {
    return await withinTime(task.promise.then(readPages), OPEN_LIMIT_MS);
  } catch (error) {
    signal.removeEventListener('abort', close);
    if (!signal.aborted) close();
    throw error;
  }
}

export interface PageDrawing {
  readonly canvas: Promise<HTMLCanvasElement>;
  readonly cancel: () => void;
}

export function drawPage(source: PDFPageProxy, scale: number): PageDrawing {
  const viewport = source.getViewport({ scale: scale * CSS_PIXELS_PER_POINT });
  const canvas = document.createElement('canvas');
  canvas.width = Math.max(1, Math.floor(viewport.width));
  canvas.height = Math.max(1, Math.floor(viewport.height));
  const context = canvas.getContext('2d', { alpha: false, willReadFrequently: true });
  const task = source.render({ canvas, viewport, annotationMode: AnnotationMode.ENABLE });
  task.onContinue = (proceed: () => void) => {
    context?.getImageData(0, 0, 1, 1);
    proceed();
  };
  const cancel = () => { task.cancel(); };
  const drawn = withinTime(task.promise, PAGE_LIMIT_MS).then(() => canvas, (error: unknown) => {
    cancel();
    throw error;
  });
  return { canvas: drawn, cancel };
}

import { createServer } from "node:http";

const PORT = 8089;
const EXPECTED_KEY = process.env.AI_STUB_KEY ?? "";
const MAX_BODY_BYTES = 32 * 1024 * 1024;
const SAMPLING_FIELDS = ["temperature", "top_p", "top_k"];
const CHAT_MODELS = [
  "stub-violation",
  "stub-unquoted",
  "stub-low",
  "stub-clean",
  "stub-malformed",
  "stub-out-of-range",
  "stub-truncated",
  "stub-refusal",
  "stub-no-schema",
  "stub-unauthorized",
  "stub-flaky",
];
const TRANSCRIPTION_MODELS = ["stub-whisper", "stub-whisper-text", "stub-whisper-probe", "stub-whisper-unauthorized"];
const GUARD_MODEL = "stub-guard";
const MODEL_IDS = [...CHAT_MODELS, ...TRANSCRIPTION_MODELS, GUARD_MODEL, "stub-text-embedding"];
const MODEL_LIST_ROUTES = new Set(["/v1/models", "/other/v1/models"]);
const COMPLETION_ROUTES = new Set(["/v1/chat/completions", "/other/v1/chat/completions"]);
const TRANSCRIPTION_ROUTE = "/v1/audio/transcriptions";
const LISTEN_ROUTE = "/v1/listen";
const MODERATION_ROUTE = "/v1/moderations";
const GEMINI_ROUTE = /^\/v1beta\/models\/([^/:]+):generateContent$/u;
const STUB_TRANSCRIPT = "modl transcription test";
const MODEL_TRANSCRIPTS = { "stub-whisper-probe": "modl voice test banana seven" };
const MODERATION_CATEGORIES = ["harassment", "hate", "self-harm", "sexual", "violence"];

let flakyCalls = 0;

function send(response, status, body, headers = {}) {
  response.writeHead(status, { "content-type": "application/json", ...headers });
  response.end(JSON.stringify(body));
}

const EVIDENCE_BEGIN = /===BEGIN_UNTRUSTED_EVIDENCE:[^=]+===\n/;
const EVIDENCE_END = /\n===END_UNTRUSTED_EVIDENCE:[^=]+===/;

function verdictFields(punishmentTypeId, severity, confidence, quotes) {
  return { analysis: "Stub verdict.", confidence, punishmentTypeId, severity, quotes };
}

function verdict(punishmentTypeId, severity, confidence, quotes = []) {
  return JSON.stringify(verdictFields(punishmentTypeId, severity, confidence, quotes));
}

function evidenceOf(body) {
  const user = (body?.messages ?? []).find((message) => message?.role === "user")?.content;
  if (typeof user !== "string") return null;
  const begin = EVIDENCE_BEGIN.exec(user);
  if (begin === null) return null;
  const rest = user.slice(begin.index + begin[0].length);
  const end = EVIDENCE_END.exec(rest);
  if (end === null) return null;
  try {
    return JSON.parse(rest.slice(0, end.index));
  } catch {
    return null;
  }
}

function quotesOf(evidence) {
  const lines = Array.isArray(evidence?.lines) ? evidence.lines : [];
  const said = lines.filter((line) => line?.speaker === evidence.subject && typeof line?.text === "string");
  const last = said.at(-1);
  return last === undefined ? [] : [{ ref: last.ref, text: last.text }];
}

function subjectQuotes(body) {
  return quotesOf(evidenceOf(body));
}

function choice(content, finishReason = "stop", message = {}) {
  return { choices: [{ index: 0, finish_reason: finishReason, message: { role: "assistant", content, ...message } }] };
}

function schemaOf(body) {
  return body?.response_format?.json_schema?.schema;
}

function judgesEpisodes(body) {
  return schemaOf(body)?.properties?.verdicts !== undefined;
}

function firstTypeId(body) {
  const properties = judgesEpisodes(body)
    ? schemaOf(body)?.properties?.verdicts?.items?.properties
    : schemaOf(body)?.properties;
  const allowed = properties?.punishmentTypeId?.enum ?? [];
  return allowed.find((id) => id !== "none") ?? "none";
}

function judged(body, punishmentTypeId, severity, confidence, quoted) {
  if (!judgesEpisodes(body)) {
    return verdict(punishmentTypeId, severity, confidence, quoted ? subjectQuotes(body) : []);
  }
  const episodes = evidenceOf(body)?.episodes;
  const verdicts = (Array.isArray(episodes) ? episodes : []).map((episode) => ({
    episode: episode?.episode,
    ...verdictFields(punishmentTypeId, severity, confidence, quoted ? quotesOf(episode) : []),
  }));
  return JSON.stringify({ verdicts });
}

function complete(response, body) {
  const clean = choice(judged(body, "none", "none", 0.9, false));
  switch (body?.model) {
    case GUARD_MODEL:
      send(response, 200, choice('{"ok": true}'));
      return;
    case "stub-violation":
      send(response, 200, choice(judged(body, firstTypeId(body), "severe", 0.95, true)));
      return;
    case "stub-unquoted":
      send(response, 200, choice(judged(body, firstTypeId(body), "severe", 0.95, false)));
      return;
    case "stub-low":
      send(response, 200, choice(judged(body, firstTypeId(body), "severe", 0.5, true)));
      return;
    case "stub-out-of-range":
      send(response, 200, choice(judged(body, firstTypeId(body), "severe", 85, true)));
      return;
    case "stub-malformed":
      send(response, 200, choice("The reported player broke the rules."));
      return;
    case "stub-truncated":
      send(response, 200, choice('{"analysis":"cut', "length"));
      return;
    case "stub-refusal":
      send(response, 200, choice(null, "stop", { refusal: "I cannot help with that." }));
      return;
    case "stub-no-schema":
      if (body?.response_format?.type === "json_schema") {
        send(response, 400, { error: { param: "response_format", message: "response_format json_schema is not supported" } });
        return;
      }
      send(response, 200, clean);
      return;
    case "stub-unauthorized":
      send(response, 401, { error: { message: "invalid key" } });
      return;
    case "stub-flaky":
      flakyCalls += 1;
      if (flakyCalls % 2 === 1) {
        send(response, 429, { error: { message: "slow down" } });
        return;
      }
      send(response, 200, clean);
      return;
    case "stub-clean":
      send(response, 200, clean);
      return;
    default:
      send(response, 404, { error: { code: "model_not_found", message: "no such model" } });
  }
}

async function readRaw(request) {
  const chunks = [];
  let size = 0;
  for await (const chunk of request) {
    size += chunk.length;
    if (size > MAX_BODY_BYTES) throw new Error("request too large");
    chunks.push(chunk);
  }
  return Buffer.concat(chunks);
}

function multipartFields(raw, contentType) {
  const boundary = /boundary=("?)([^";]+)\1/u.exec(contentType)?.[2];
  const fields = {};
  let audioBytes = 0;
  if (boundary === undefined) return { fields, audioBytes };
  for (const part of raw.toString("latin1").split(`--${boundary}`)) {
    const split = part.indexOf("\r\n\r\n");
    if (split < 0) continue;
    const headers = part.slice(0, split);
    const value = part.slice(split + 4).replace(/\r\n$/u, "");
    const name = /name="([^"]+)"/u.exec(headers)?.[1];
    if (name === undefined) continue;
    if (/filename="/u.test(headers)) audioBytes = Buffer.byteLength(value, "latin1");
    else fields[name] = value;
  }
  return { fields, audioBytes };
}

function parseBody(raw, contentType) {
  if (raw.length === 0) return { body: null, audioBytes: 0 };
  if (contentType.startsWith("multipart/form-data")) {
    const { fields, audioBytes } = multipartFields(raw, contentType);
    return { body: fields, audioBytes };
  }
  if (contentType.includes("json")) return { body: JSON.parse(raw.toString("utf8")), audioBytes: 0 };
  return { body: null, audioBytes: raw.length };
}

function geminiAudioBytes(body) {
  const parts = body?.contents?.[0]?.parts ?? [];
  const data = parts.find((part) => typeof part?.inline_data?.data === "string")?.inline_data.data;
  return data === undefined ? 0 : Buffer.from(data, "base64").length;
}

function authorizationMatches(request) {
  const authorization = request.headers.authorization;
  const googleKey = request.headers["x-goog-api-key"];
  return authorization === `Bearer ${EXPECTED_KEY}` || authorization === `Token ${EXPECTED_KEY}` || googleKey === EXPECTED_KEY;
}

function responseFormatOf(body) {
  const format = body?.response_format;
  if (typeof format === "string") return format;
  return typeof format?.type === "string" ? format.type : null;
}

function record(request, path, query, body, audioBytes) {
  const authorization = request.headers.authorization ?? request.headers["x-goog-api-key"];
  const tokenField = ["max_tokens", "max_completion_tokens"].find((field) => body?.[field] !== undefined) ?? null;
  const geminiModel = GEMINI_ROUTE.exec(path)?.[1] ?? null;
  const model = typeof body?.model === "string" ? body.model : geminiModel ?? query.get("model");
  console.log(
    JSON.stringify({
      stub: "ai",
      path,
      model,
      contentType: request.headers["content-type"]?.split(";")[0] ?? null,
      audioBytes: geminiModel === null ? audioBytes : geminiAudioBytes(body),
      authPresent: authorization !== undefined,
      authMatches: authorizationMatches(request),
      responseFormat: responseFormatOf(body),
      tokenField,
      maxTokens: tokenField === null ? null : body[tokenField],
      samplingFields: SAMPLING_FIELDS.filter((field) => body?.[field] !== undefined),
    }),
  );
}

function transcribeOpenAi(request, response, body) {
  if (!authorizationMatches(request) || body?.model === "stub-whisper-unauthorized") {
    send(response, 401, { error: { message: "invalid key" } });
    return;
  }
  const text = MODEL_TRANSCRIPTS[body?.model] ?? STUB_TRANSCRIPT;
  if (body?.response_format === "verbose_json") {
    send(response, 200, {
      text,
      language: "english",
      segments: [{ start: 0, end: 2.5, text, no_speech_prob: 0.01, avg_logprob: -0.2 }],
    });
    return;
  }
  send(response, 200, { text });
}

function transcribeDeepgram(request, response) {
  if (!authorizationMatches(request)) {
    send(response, 401, { err_msg: "invalid credentials" });
    return;
  }
  send(response, 200, {
    results: {
      channels: [{ detected_language: "en", alternatives: [{ transcript: STUB_TRANSCRIPT }] }],
      utterances: [{ start: 0, end: 2.5, confidence: 0.98, transcript: STUB_TRANSCRIPT }],
    },
  });
}

function transcribeGemini(request, response, body) {
  if (!authorizationMatches(request)) {
    send(response, 403, { error: { status: "PERMISSION_DENIED", message: "invalid key" } });
    return;
  }
  const instruction = body?.contents?.[0]?.parts?.find((part) => typeof part?.text === "string")?.text ?? "";
  const nonce = /set nonce to ([A-Za-z0-9_-]+)/u.exec(instruction)?.[1] ?? "";
  const answer = { nonce, language: "en", segments: [{ start_seconds: 0, end_seconds: 2.5, text: STUB_TRANSCRIPT }] };
  send(response, 200, { candidates: [{ finishReason: "STOP", content: { role: "model", parts: [{ text: JSON.stringify(answer) }] } }] });
}

function moderate(request, response) {
  if (!authorizationMatches(request)) {
    send(response, 401, { error: { message: "invalid key" } });
    return;
  }
  const categories = Object.fromEntries(MODERATION_CATEGORIES.map((name) => [name, false]));
  const scores = Object.fromEntries(MODERATION_CATEGORIES.map((name) => [name, 0.001]));
  send(response, 200, { id: "modr-stub", model: "omni-moderation-latest", results: [{ flagged: false, categories, category_scores: scores }] });
}

async function handle(request, response) {
  const { pathname, searchParams } = new URL(request.url ?? "/", "http://ai-stub");
  if (pathname === "/health") {
    send(response, 200, { ok: true });
    return;
  }
  const { body, audioBytes } = parseBody(await readRaw(request), request.headers["content-type"] ?? "");
  record(request, pathname, searchParams, body, audioBytes);
  if (request.method === "POST" && pathname === TRANSCRIPTION_ROUTE) {
    transcribeOpenAi(request, response, body);
  } else if (request.method === "POST" && pathname === LISTEN_ROUTE) {
    transcribeDeepgram(request, response);
  } else if (request.method === "POST" && GEMINI_ROUTE.test(pathname)) {
    transcribeGemini(request, response, body);
  } else if (request.method === "POST" && pathname === MODERATION_ROUTE) {
    moderate(request, response);
  } else if (pathname === "/redirect/v1/models") {
    send(response, 302, {}, { location: "/v1/models" });
  } else if (MODEL_LIST_ROUTES.has(pathname)) {
    send(response, 200, { data: MODEL_IDS.map((id) => ({ id, object: "model" })) });
  } else if (COMPLETION_ROUTES.has(pathname) && request.method === "POST") {
    complete(response, body);
  } else {
    send(response, 404, { error: { message: "not found" } });
  }
}

const server = createServer((request, response) => {
  handle(request, response).catch(() => {
    send(response, 400, { error: { message: "bad request" } });
  });
});

process.on("SIGTERM", () => {
  server.close();
  process.exit(0);
});

server.listen(PORT, "0.0.0.0", () => {
  console.log("ai-stub listening");
});

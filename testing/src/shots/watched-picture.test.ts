import assert from "node:assert/strict";
import test from "node:test";
import { PageLog, watchedPicture, type Attempt, type Look } from "./watched-picture";

interface Scene {
  looks: readonly (string | { blockers: string[] })[];
  whileWatched?: (log: PageLog, watches: number) => void;
}

async function attempt(scene: Scene): Promise<{ result: Attempt; pictures: number }> {
  const log = new PageLog();
  let looks = 0;
  let watches = 0;
  let pictures = 0;
  const result = await watchedPicture({
    log,
    look: async () => {
      const seen = scene.looks[Math.min(looks, scene.looks.length - 1)] ?? "";
      looks += 1;
      const look: Look = typeof seen === "string" ? { ready: true, picture: Buffer.from(seen) } : { ready: false, blockers: seen.blockers };
      return Promise.resolve(look);
    },
    looksSame: async (before, after) => Promise.resolve(before.toString().trim() === after.toString().trim()),
    watch: async () => {
      watches += 1;
      scene.whileWatched?.(log, watches);
      return Promise.resolve();
    },
    onPicture: () => { pictures += 1; },
  });
  return { result, pictures };
}

await test("a page that stays the same while it is watched keeps its picture without problems", async () => {
  assert.deepEqual(await attempt({ looks: ["tickets"] }), { result: { outcome: "taken", picture: Buffer.from("tickets"), problems: [] }, pictures: 1 });
});

await test("an error after the picture is a problem of that screen", async () => {
  const { result } = await attempt({
    looks: ["tickets"],
    whileWatched: (log) => {
      log.pageError("late throw");
      log.consoleMessage("error", "late console error");
      log.response(503, "http://127.0.0.1:18130/v1/panel/tickets");
      log.response(404, "http://127.0.0.1:18130/assets/late.js");
    },
  });
  assert.equal(result.outcome, "taken");
  assert.deepEqual(result.problems, [
    "page error: late throw", "console error: late console error", "HTTP 503 from /v1/panel/tickets", "HTTP 404 from /assets/late.js",
  ]);
});

await test("a warning, a blocked outside request, and an expected API answer are no problems", async () => {
  const { result } = await attempt({
    looks: ["tickets"],
    whileWatched: (log) => {
      log.consoleMessage("warning", "slow");
      log.consoleMessage("error", "Failed to load resource: the server responded with a status of 404");
      log.consoleMessage("error", "net::ERR_BLOCKED_BY_CLIENT");
      log.response(404, "http://127.0.0.1:18130/v1/panel/tickets/none");
    },
  });
  assert.deepEqual(result.problems, []);
});

await test("content that changes after the picture is taken again and watched again", async () => {
  const { result, pictures } = await attempt({
    looks: ["loading", "tickets"],
    whileWatched: (log, watches) => { if (watches === 2) log.pageError("after the second picture"); },
  });
  assert.deepEqual(result, { outcome: "taken", picture: Buffer.from("tickets"), problems: ["page error: after the second picture"] });
  assert.equal(pictures, 2);
});

await test("a difference that cannot be seen is no change", async () => {
  assert.deepEqual(await attempt({ looks: ["tickets", "tickets "] }), { result: { outcome: "taken", picture: Buffer.from("tickets"), problems: [] }, pictures: 1 });
});

await test("a page that never keeps its picture is reported without one", async () => {
  const { result, pictures } = await attempt({ looks: ["a", "b", "c", "d", "e"] });
  assert.deepEqual(result, { outcome: "unready", problems: ["the page kept changing after its picture, so no picture was kept"] });
  assert.equal(pictures, 4);
});

await test("a page that is not ready, at first or again after a change, names what it waits for", async () => {
  const blocked = { blockers: ["a request to /v1/panel/tickets"] };
  assert.deepEqual((await attempt({ looks: [blocked] })).result, { outcome: "unready", problems: ["the page was not ready, so no picture was kept: a request to /v1/panel/tickets"] });
  assert.deepEqual((await attempt({ looks: ["tickets", blocked] })).result, {
    outcome: "unready", problems: ["the page changed after its picture and was not ready again, so no picture was kept: a request to /v1/panel/tickets"],
  });
});

await test("a rate limit after the picture asks for a new attempt", async () => {
  const { result } = await attempt({ looks: ["tickets"], whileWatched: (log) => { log.response(429, "http://127.0.0.1:18130/v1/panel/tickets"); } });
  assert.equal(result.outcome, "rate-limited");
});

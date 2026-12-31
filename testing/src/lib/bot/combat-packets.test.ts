import assert from "node:assert/strict";
import { EventEmitter } from "node:events";
import test from "node:test";
import { CombatPackets, type CombatBot } from "./combat-packets";

const OWN_ID = 7;
const AT_REST = { x: 0, y: 0, z: 0 };
const PLAIN_HIT = { x: 0.4, y: 0.36, z: 0 };

function bot(version: string): { bot: CombatBot; velocity: () => object; events: EventEmitter; sent: object[] } {
  const events = new EventEmitter();
  let velocity = AT_REST;
  const sent: object[] = [];
  let sprinting = false;
  return {
    events,
    velocity: () => velocity,
    sent,
    bot: {
      registry: { isNewerOrEqualTo: (other) => version.localeCompare(other, "en", { numeric: true }) >= 0 },
      entity: { id: OWN_ID, velocity: { set: (x, y, z) => { velocity = { x, y, z }; } } },
      _client: {
        on: (event, listener) => events.on(event, listener),
        write: (name, params) => sent.push({ name, ...params }),
      },
      getControlState: () => sprinting,
      setControlState: (_control, state) => {
        sprinting = state;
      },
    },
  };
}

await test("a hit pushes the bot at the speed the server sent", () => {
  const { bot: fighter, velocity, events } = bot("1.21.11");
  new CombatPackets(fighter).receivePushes();
  events.emit("entity_velocity", { entityId: OWN_ID + 1, velocity: PLAIN_HIT });
  assert.deepEqual(velocity(), AT_REST);
  events.emit("entity_velocity", { entityId: OWN_ID, velocity: PLAIN_HIT });
  assert.deepEqual(velocity(), PLAIN_HIT);
});

await test("the server hears about every sprint once, by name", () => {
  const { bot: fighter, sent } = bot("1.21.11");
  const packets = new CombatPackets(fighter);
  for (const sprinting of [true, true, false]) packets.sprint(sprinting);
  const action = { name: "entity_action", entityId: OWN_ID, jumpBoost: 0 };
  assert.deepEqual(sent, [{ ...action, actionId: "start_sprinting" }, { ...action, actionId: "stop_sprinting" }]);
});

await test("each version only gets the corrections that mineflayer misses there", () => {
  for (const [version, pushes, sprints] of [["1.21.5", 0, 0], ["1.21.8", 0, 1], ["1.21.9", 1, 1]] as const) {
    const { bot: fighter, events, sent } = bot(version);
    const packets = new CombatPackets(fighter);
    packets.receivePushes();
    packets.sprint(true);
    assert.equal(events.listenerCount("entity_velocity"), pushes, version);
    assert.equal(sent.length, sprints, version);
  }
});

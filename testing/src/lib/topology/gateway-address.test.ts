import assert from "node:assert/strict";
import test from "node:test";
import { z } from "zod";
import { HARNESS_SLOTS } from "../docker/host-slot";
import { LINES } from "../server/lines";
import { TOPOLOGY_NAMES, type LineName, type TopologyName, type UpOptions } from "../environment/state";
import { BOT_GATEWAY_SERVICE, botGatewayService } from "./bot-gateway";
import { addressedServices, CONTAINER_PORTS, topologySubnet } from "./compose";
import { TOPOLOGIES } from "./index";

const GATEWAY_LINES = LINES.filter((line) => line.paper.botGateway !== null);
const BOT_PORT = 31702;

function options(topology: TopologyName, line: LineName): UpOptions {
  return {
    topology,
    fresh: false,
    presetAdminEmail: null,
    remoteBackend: "jar",
    proxyPacketEvents: false,
    line,
    java: null,
    fabricLoader: null,
    deferSetup: true,
    updateFixture: false,
    realClient: false,
    voice: "none",
  };
}

const addressed = z.object({ networks: z.object({ default: z.object({ ipv4_address: z.string() }) }) });
const gatewayShape = z.object({ command: z.array(z.string()), ports: z.array(z.string()) });

function addressOf(service: unknown): string {
  return addressed.parse(service).networks.default.ipv4_address;
}

function argumentAfter(command: readonly string[], flag: string): string {
  const value = command[command.indexOf(flag) + 1];
  if (value === undefined) throw new Error(`${flag} has no value`);
  return value;
}

await test("there is a line whose bots join through the gateway", () => {
  assert.ok(GATEWAY_LINES.length > 0);
});

await test("every topology gets its own subnet in every slot", () => {
  const subnets = TOPOLOGY_NAMES.flatMap((topology) => Array.from({ length: HARNESS_SLOTS }, (_, slot) => topologySubnet(topology, slot)));
  assert.equal(new Set(subnets).size, subnets.length);
});

await test("the gateway targets the entry server's own address in every slot and topology, whatever starts first", () => {
  for (const line of GATEWAY_LINES) {
    for (const topology of TOPOLOGY_NAMES) {
      if (line.unavailable[topology] !== undefined) continue;
      const definition = TOPOLOGIES[topology];
      const specs = definition.servers(options(topology, line.name));
      const entry = specs.find((spec) => spec.name === definition.roles.entry);
      if (entry === undefined) throw new Error(`${topology} has no entry server`);
      const services = Object.fromEntries(specs.map((spec) => [spec.service, { image: spec.name }]));
      for (let slot = 0; slot < HARNESS_SLOTS; slot++) {
        const subnet = topologySubnet(topology, slot);
        const rendered = addressedServices(subnet, services, {
          entryService: entry.service,
          service: (backendHost) => botGatewayService(
            { container: "gateway", backendHost, backendPort: CONTAINER_PORTS.game, listenPort: CONTAINER_PORTS.game, hostPort: BOT_PORT },
            line.paper.minecraftVersion,
            undefined,
          ),
        });
        const gateway = gatewayShape.parse(rendered[BOT_GATEWAY_SERVICE]);
        const entryAddress = addressOf(rendered[entry.service]);
        const where = `${line.name} ${topology} slot ${String(slot)}`;
        assert.equal(argumentAfter(gateway.command, "--backend-address"), `${entryAddress}:${String(CONTAINER_PORTS.game)}`, where);
        assert.ok(entryAddress.startsWith(`${subnet}.`), where);
        assert.deepEqual(gateway.ports, [`127.0.0.1:${String(BOT_PORT)}:${String(CONTAINER_PORTS.game)}`], where);
        const addresses = Object.values(rendered).map(addressOf);
        assert.equal(new Set(addresses).size, addresses.length, where);
      }
    }
  }
});

await test("a gateway whose entry service is missing from the compose file is refused", () => {
  assert.throws(
    () => addressedServices(topologySubnet("remote", 0), { modl: {} }, { entryService: "paper", service: () => ({}) }),
    /entry service paper is not in this compose file/,
  );
});

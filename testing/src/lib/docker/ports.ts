import { createSocket } from "node:dgram";
import { connect } from "node:net";

const PROBE_TIMEOUT_MS = 600;

export type PortProtocol = "tcp" | "udp";

export interface HostPort {
  port: number;
  protocol: PortProtocol;
}

export function tcpPorts(ports: readonly (number | undefined)[]): HostPort[] {
  return ports.filter((port): port is number => port !== undefined).map((port) => ({ port, protocol: "tcp" }));
}

export function udpPorts(ports: readonly (number | undefined)[]): HostPort[] {
  return ports.filter((port): port is number => port !== undefined).map((port) => ({ port, protocol: "udp" }));
}

export function hostPortText(hostPort: HostPort): string {
  return hostPort.protocol === "tcp" ? String(hostPort.port) : `${String(hostPort.port)}/udp`;
}

export async function udpPortInUse(port: number): Promise<boolean> {
  return new Promise((resolve) => {
    const socket = createSocket("udp4");
    socket.once("error", () => {
      socket.close();
      resolve(true);
    });
    socket.bind(port, "127.0.0.1", () => {
      socket.close();
      resolve(false);
    });
  });
}

async function hostPortInUse(hostPort: HostPort): Promise<boolean> {
  return hostPort.protocol === "tcp" ? portInUse(hostPort.port) : udpPortInUse(hostPort.port);
}

export async function portInUse(port: number): Promise<boolean> {
  return new Promise((resolve) => {
    const socket = connect({ host: "127.0.0.1", port });
    socket.setTimeout(PROBE_TIMEOUT_MS);
    socket.once("connect", () => {
      socket.destroy();
      resolve(true);
    });
    socket.once("timeout", () => {
      socket.destroy();
      resolve(false);
    });
    socket.once("error", () => resolve(false));
  });
}

export async function busyPorts(ports: readonly HostPort[]): Promise<HostPort[]> {
  const checks = await Promise.all(ports.map(async (port) => ((await hostPortInUse(port)) ? port : null)));
  return checks.filter((port): port is HostPort => port !== null);
}

const LOWEST_PORT = 1025;
const HIGHEST_PORT = 65535;

export function* candidatePorts(preferred: number, reserved: ReadonlySet<number>): Generator<number> {
  const span = Math.max(preferred - LOWEST_PORT, HIGHEST_PORT - preferred);
  for (let distance = 0; distance <= span; distance += 1) {
    for (const candidate of distance === 0 ? [preferred] : [preferred + distance, preferred - distance]) {
      if (candidate >= LOWEST_PORT && candidate <= HIGHEST_PORT && !reserved.has(candidate)) yield candidate;
    }
  }
}

export async function nearestFreePort(preferred: number, reserved: ReadonlySet<number>): Promise<number> {
  for (const candidate of candidatePorts(preferred, reserved)) {
    if (!(await portInUse(candidate))) return candidate;
  }
  throw new Error(`no free port from ${String(LOWEST_PORT)} to ${String(HIGHEST_PORT)} outside the ${String(reserved.size)} reserved ones`);
}

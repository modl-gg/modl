import { connect } from "node:net";

const PROBE_TIMEOUT_MS = 600;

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

export async function busyPorts(ports: readonly number[]): Promise<number[]> {
  const checks = await Promise.all(ports.map(async (port) => ((await portInUse(port)) ? port : null)));
  return checks.filter((port): port is number => port !== null);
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

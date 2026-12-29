import type { PortHolder } from "./docker";
import type { HostPort } from "./ports";

function holds(holder: PortHolder, port: HostPort): boolean {
  return holder.port.port === port.port && holder.port.protocol === port.protocol;
}

export function foreignPorts(busy: readonly HostPort[], holders: readonly PortHolder[], project: string): HostPort[] {
  return busy.filter((port) => {
    const held = holders.filter((holder) => holds(holder, port));
    return held.length === 0 || held.some((holder) => holder.project !== project);
  });
}

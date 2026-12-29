import type { EffectData, ItemStackData } from '../format/replay-model.ts';
import type { EquipmentState, ReplayTimeline } from './replay-timeline.ts';
import type { ArmorSlotsView, EffectView, ItemStackView, ReplayPlayerInfo } from './replay-player.ts';

const NO_ENTITY = -1;
const EMPTY_ARMOR: ArmorSlotsView = { head: null, chest: null, legs: null, feet: null };

function view(stack: ItemStackData | null | undefined, slot: number): ItemStackView | null {
  if (stack === null || stack === undefined) return null;
  return { slot, item: stack.item, count: stack.count, enchanted: stack.enchanted };
}

function inventorySlot(menuSlot: number): number | null {
  if (menuSlot >= 36 && menuSlot <= 44) return menuSlot - 36;
  if (menuSlot >= 9 && menuSlot <= 35) return menuSlot;
  return null;
}

function effects(list: readonly EffectData[] | undefined): EffectView[] {
  return (list ?? []).map((effect) => ({ effect: effect.effect, amplifier: effect.amplifier }));
}

function armorOf(equipment: EquipmentState): ArmorSlotsView {
  return {
    head: view(equipment.head, 39),
    chest: view(equipment.chest, 38),
    legs: view(equipment.legs, 37),
    feet: view(equipment.feet, 36),
  };
}

export class PlayerSnapshots {
  private readonly timeline: ReplayTimeline;
  private readonly hardcore: boolean;

  constructor(timeline: ReplayTimeline, hardcore: boolean) {
    this.timeline = timeline;
    this.hardcore = hardcore;
  }

  at(time: number): ReplayPlayerInfo[] {
    const result: ReplayPlayerInfo[] = [];
    const uuids = new Set<string>([...this.timeline.players.keys(), ...this.timeline.playerUuids()]);
    for (const uuid of uuids) {
      const info = this.timeline.playerInfo(uuid, time);
      const track = this.timeline.playerTrack(uuid, time);
      const entityId = track?.id ?? NO_ENTITY;
      const identity = {
        entityId,
        uuid,
        name: this.timeline.playerName(uuid, time) ?? uuid,
        skin: info?.skin ?? null,
        slim: info?.slim ?? false,
        present: track?.present(time) ?? false,
        hardcore: this.hardcore,
      };
      const equipment = track?.equipment.at(time) ?? {};
      if (this.timeline.isTarget(entityId, uuid)) {
        const target = this.timeline.targetAt(time);
        const inventory: ItemStackView[] = [];
        for (const [menuSlot, stack] of target.inventory) {
          const slot = inventorySlot(menuSlot);
          const stackView = slot === null ? null : view(stack, slot);
          if (stackView !== null) inventory.push(stackView);
        }
        inventory.sort((left, right) => left.slot - right.slot);
        const selected = target.selectedSlot;
        const targetEquipment = this.timeline.targetEquipment(time);
        result.push({
          ...identity,
          isTarget: true,
          health: target.health,
          maxHealth: target.maxHealth,
          absorption: target.absorption,
          food: target.food,
          saturation: target.saturation,
          armor: target.armor,
          xpLevel: target.xpLevel,
          xpProgress: target.xpProgress,
          selectedSlot: selected,
          inventory,
          mainHand: selected === null ? view(equipment.mainhand, 0) : view(target.inventory.get(36 + selected), selected),
          offhand: view(targetEquipment.offhand ?? equipment.offhand, 40),
          armorSlots: target.inventory.size > 0 ? armorOf(targetEquipment) : armorOf(equipment),
          effects: effects(track?.effects.at(time)),
          gamemode: target.gameMode ?? info?.gameMode ?? null,
        });
        continue;
      }
      const metadataHealth = track?.metadata.at(time)?.health;
      result.push({
        ...identity,
        isTarget: false,
        health: metadataHealth ?? null,
        maxHealth: null,
        absorption: null,
        food: null,
        saturation: null,
        armor: null,
        xpLevel: null,
        xpProgress: null,
        selectedSlot: null,
        inventory: [],
        mainHand: view(equipment.mainhand, 0),
        offhand: view(equipment.offhand, 40),
        armorSlots: track === null ? EMPTY_ARMOR : armorOf(equipment),
        effects: effects(track?.effects.at(time)),
        gamemode: info?.gameMode ?? null,
      });
    }
    return result.sort((left, right) => Number(right.isTarget) - Number(left.isTarget) || left.name.localeCompare(right.name));
  }
}

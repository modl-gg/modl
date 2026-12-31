import { sameStaffName } from './staff-name-key.ts';

export interface AssigneeChoice {
  readonly name: string;
  readonly minecraftUuid: string;
}

export function assigneeChoices(own: AssigneeChoice, staff: readonly AssigneeChoice[], assigned: readonly string[]): AssigneeChoice[] {
  const choices: AssigneeChoice[] = [];
  for (const choice of [own, ...staff, ...assigned.map((name) => ({ name, minecraftUuid: '' }))]) {
    if (choice.name !== '' && !choices.some(({ name }) => sameStaffName(name, choice.name))) choices.push(choice);
  }
  return choices;
}

export function matchingChoices(choices: readonly AssigneeChoice[], query: string): readonly AssigneeChoice[] {
  const wanted = query.trim().toLowerCase();
  return choices.filter(({ name }) => name.toLowerCase().includes(wanted));
}

export function withAssigneeToggled(assigned: readonly string[], name: string): string[] {
  const others = assigned.filter((assignee) => !sameStaffName(assignee, name));
  return others.length === assigned.length ? [...assigned, name] : others;
}

export function isAssigned(assigned: readonly string[], name: string): boolean {
  return assigned.some((assignee) => sameStaffName(assignee, name));
}

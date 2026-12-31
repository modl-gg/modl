const GROUP_GAP_MS = 7 * 60_000;

interface GroupedMessage {
  readonly sender: string;
  readonly senderType: string;
  readonly staff: boolean;
  readonly created: number;
  readonly closedAs: string | undefined;
}

export interface MessageGroup<Message> {
  readonly first: Message;
  readonly following: readonly Message[];
}

function continues(previous: GroupedMessage, message: GroupedMessage): boolean {
  return message.closedAs === undefined
    && message.sender === previous.sender
    && message.senderType === previous.senderType
    && message.staff === previous.staff
    && message.created - previous.created < GROUP_GAP_MS;
}

export function groupMessages<Message extends GroupedMessage>(messages: readonly Message[]): MessageGroup<Message>[] {
  const groups: { first: Message; following: Message[] }[] = [];
  for (const message of messages) {
    const group = groups.at(-1);
    if (group !== undefined && continues(group.following.at(-1) ?? group.first, message)) group.following.push(message);
    else groups.push({ first: message, following: [] });
  }
  return groups;
}

const IMPLICIT_TLS_PORT = 465;

export interface MailServerIdentity {
  readonly host: string;
  readonly port: number;
  readonly username: string;
  readonly starttls: boolean;
}

export interface StoredMailPassword {
  readonly settings: MailServerIdentity | null;
  readonly passwordSet: boolean;
}

function encryptsConnection(server: MailServerIdentity): boolean {
  return server.port === IMPLICIT_TLS_PORT || server.starttls;
}

function hostKey(server: MailServerIdentity): string {
  return server.host.trim().toLowerCase();
}

function usernameOf(server: MailServerIdentity): string {
  return server.username.trim();
}

export function mayReuseStoredPassword(candidate: MailServerIdentity, stored: MailServerIdentity): boolean {
  return hostKey(candidate) === hostKey(stored)
    && candidate.port === stored.port
    && usernameOf(candidate) === usernameOf(stored)
    && (encryptsConnection(candidate) || !encryptsConnection(stored));
}

export function needsPasswordEntry(candidate: MailServerIdentity, stored: StoredMailPassword): boolean {
  if (usernameOf(candidate) === '' || !stored.passwordSet) return false;
  return stored.settings === null || !mayReuseStoredPassword(candidate, stored.settings);
}

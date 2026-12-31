# Email and Sign-in

## Email (SMTP)

Optional. Without it, login codes, email change and approval codes, sign-in method confirmation codes, and invitation links are printed to the console (Minecraft console, `docker compose logs modl`, or the jar's terminal), and players reach tickets and appeals only through the private link they get when they create one.

Set it in Panel > Settings > General > Email, which checks the connection and login before saving and can send a test email. Or set `embedded.smtp` (plugin) or `MODL_SMTP_*` ([Configuration](Configuration)); the panel then shows it read-only. Port 465 uses implicit TLS; other ports use STARTTLS unless `starttls` is false. A failed send of the codes and links above falls back to the console; ticket and appeal verification codes for players are only emailed.

Players who left an email address get staff replies by email, and the whole conversation when their ticket or appeal is closed. One that no staff member replied to closes without an email, unless it is an appeal that was approved or rejected. One network can have 50 ticket and appeal verification codes sent in 24 hours, with higher shared limits for the wider IPv6 ranges around it (250 per /48, 5,000 per /32).

## Sign-in methods

| Method | Notes |
|---|---|
| Email code (default) | 6 digits, valid 5 minutes, one new code per minute. A code takes 5 wrong tries. One network gets 20 wrong codes per address in 24 hours; after 200 wrong codes in 24 hours from anywhere, no codes are sent to that address for the rest of the window. |
| Email and password | 12 to 128 characters, stored with Argon2id. One network gets 5 wrong passwords per account in 15 minutes, and an account gets 50 in an hour; once that hour's budget is spent, a network that signed in to that account in the last 30 days still gets one try per 15 minutes. |
| Passkey | Needs HTTPS or `localhost`, and a Panel URL with a domain name (not an IP address); offered only when the panel is opened at its Panel URL, whose domain it is bound to. Sign-in picks the passkey from your device, no email needed. Up to 20 per account. |
| `/modl panel` in game | One-time link, 2 minutes, for a Minecraft account you linked yourself with `/modl link` or that the owner assigned to you. Refused on offline-mode servers without proxy forwarding unless `panel_login.allow_offline_mode: true`. |

The limits per network, also the one for ticket and appeal codes, do not apply behind a reverse proxy on a local or private address while `trust-proxy-headers` is off, because every visitor then shares the proxy's address. A proxy on a public address without trusted headers counts as one network, so its visitors share those limits.

The owner picks email code or password for everyone in Settings > Staff > Sign-in (password only once the owner has set one in Settings > Account > Security); passkeys and `/modl panel` work with either. Sessions last 14 days and can be signed out in Settings > Account > Security.

Changing your email needs a code from your authenticator app, or else your current password, or else a code sent to your current address (printed to the console without SMTP), then a code sent to the new address.

Adding a sign-in method (passkey, password, authenticator app, or linked Minecraft account) or removing a passkey needs the same proof when the session is older than 15 minutes or was opened with `/modl panel`: a code from your authenticator app, or else your current password, or else a code sent to your current address. Changing a password from such a session needs the current password.

## Two-factor

- Anyone can add an authenticator app (TOTP) in Settings > Account > Security and gets 10 single-use recovery codes.
- With TOTP set up, every sign-in except a passkey asks for a code.
- The owner can require two-factor (authenticator or passkey) for all staff in Settings > Staff > Sign-in; staff without one must add it at their next sign-in.
- In Settings > Staff > Members, the owner sees who has no two-factor (or no password, with password sign-in), and can open a staff member to create a 1-hour password reset link (with password sign-in) or reset their two-factor authentication. Using the link or resetting two-factor signs that member out everywhere and unlinks their Minecraft account. Neither works on the owner's own account.

## Owner locked out

There is no recovery flow; keep recovery codes and a second sign-in method. Without SMTP, email codes still appear in the console. Otherwise change the owner email (`embedded.admin-email` or `MODL_ADMIN_EMAIL`) and restart; modl prints an owner sign-in code for that email ([First Run](First-Run)). The previous owner loses access unless they are also a staff member.

## In-game staff 2FA

Separate from panel two-factor: with `staff_2fa.enabled: true` in `config.yml`, staff run `/verify` and confirm the link in the panel before staff commands work. A confirmation lasts 7 days for that IP: joining again from it within that time verifies staff on join (`Auto-verified via trusted IP.`), and from any other IP they see `You must verify your identity before using staff commands. Use /verify`.

Backups contain password hashes and authenticator secrets; protect them like the database.

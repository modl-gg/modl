import { MOD_LOADER_NAMES, MOD_LOADERS, PROXY_FORWARDING_MODS } from "../server/mod-targets";
import type { MinecraftKind } from "../environment/state";
import { escapeRegExp } from "../util";

export const IMPORT_SOURCE_NAMES = ["LiteBans", "AdvancedBan", "LibertyBans", "BanManager", "BanSystem", "Vanilla and EssentialsX"] as const;

export const IMPORT_SOURCE = `(?:${IMPORT_SOURCE_NAMES.join("|")})`;

const MOD_PLATFORMS = MOD_LOADERS.map((loader) => MOD_LOADER_NAMES[loader]);
const CORE_PLATFORMS = ["Spigot", "Velocity", "BungeeCord", ...MOD_PLATFORMS];
const MEMBER_PLATFORMS = ["Spigot", ...MOD_PLATFORMS];
const FORWARDING_MODS = [...new Set(MOD_LOADERS.flatMap((loader) => PROXY_FORWARDING_MODS[loader].detected))].map(escapeRegExp);

export const ConsolePatterns = {
  paperReady: /Done \([\d.,]+s\)! For help/,
  velocityReady: /Done \([\d.,]+s\)!/,
  bungeecordReady: /Listening on \/\S+:\d+/,
  pluginBooted: new RegExp(`modl is running \\((?:${CORE_PLATFORMS.join("|")})\\)\\.`),
  memberBooted: new RegExp(`modl is running \\((?:${MEMBER_PLATFORMS.join("|")}), behind-proxy mode\\)\\.`),
  bukkitReloadComplete: /Reload complete\./,
  modlReloadComplete: /Reload complete\./,
  teleported: /Teleported \S+ to/,
  commandWhileStarting: /Connection to panel failed\. Please try again in a moment\./,
  modlVersionReply: /modl v\S+ - Moderation and Support Management System/,
  pluginFailed: /Error occurred while enabling modl|Could not load (?:plugin )?'[^']*modl[^']*'|Could not execute entrypoint stage '\w+' due to errors, provided by 'modl'|modl is not running: /i,
  missingPacketEvents: /modl is not running: PacketEvents is not installed, but modl needs PacketEvents \S+ or newer\./,
  packetEventsRemedy: /Install PacketEvents \S+ or newer and restart the server\./,
  panelPortInUse: /Port (\d+) is already in use, so the built-in panel cannot start/,
  panelPortIsGamePort: /embedded\.port is (\d+), the port players join on, so the built-in panel would take it/,
  embeddedNeedsJava: /modl is not running: The built-in panel needs Java (\d+) or newer\. Update Java or use mode: remote\./,
  panelStopTimeout: /The built-in panel did not stop within \d+ seconds\./,
  panelSilent: /The built-in panel stopped answering\. Restarting it\.\.\./,
  panelRestartFailed: /The built-in panel did not start again after it stopped answering/,
  panelGaveUp: /The built-in panel stopped answering again after \d+ restarts within an hour\. Restart the Minecraft server to bring it back\./,
  panelLeftBehind: /The built-in panel still has not stopped after \d+ seconds\. modl leaves it behind\./,
  outOfMemoryRestart: /modl ran out of memory and starts again in \d+ seconds/,
  outOfMemoryStopped: /modl ran out of memory again after \d+ restarts within an hour and stops\. Give it more memory with -Xmx and start it again\./,
  panelStarted: /The built-in panel is listening on port (\d+)/,
  gameHostPortHint: /This server runs on a game host(?: \(its game port is \d+\))?, which only forwards the ports it allocates to the server\. Add an allocation for port \d+ in the host panel's Network tab, or set embedded\.port in \S+ to an extra port it already allocated\./,
  memberWaitsForKey:
    /\[network\] This server has no server key yet \(remote\.api-key in \S+ is empty\), so modl stays idle\. Players can still join; the proxy enforces bans and mutes\. Create a key in Panel > Settings > General > Minecraft servers > Add server, choose Behind a proxy, paste it into remote\.api-key, and run \/modlserver reload\./,
  memberStartFailed: /modl failed to start in behind-proxy mode/,
  memberFoundKey: /\[network\] Found a server key in remote\.api-key; connecting to the modl server at \S+\./,
  panelUnreachable: /This server could not open the panel at \S+\. If you cannot open it in your browser either, the port is not forwarded to this server or the tunnel is down; see \S+\. Some networks cannot reach their own public address, so if the page opens for you, ignore this\./,
  panelLoopbackUnreachable:
    /This server could not open the panel at \S+\. Nothing answers at that address on this machine; start the panel, or the proxy in front of it, or fix the Panel URL\./,
  storageMoveStopped:
    /Moving the uploaded files to (?:S3|local) storage stopped(?: with errors\.|\.|: \d+ file\(s\) could not be copied \(.*\)\. The files are still served from both places\.) Open Panel > Settings > System > Storage to retry\./,
  storageMoved:
    /Moved the uploaded files to (?:S3|local) storage \(\d+ copied, \d+ already there\)\. The old copies were kept and deletes still reach them; remove them in Panel > Settings > System > Storage once you no longer need them\./,
  storageOldCopiesRemoved: /Removed the old copies in (?:S3|local) storage \(\d+ file\(s\)\)\./,
  storageOldCopiesNotRemoved:
    /Could not remove the old copies in (?:S3|local) storage: .+\. Open Panel > Settings > System > Storage to try again\.|Removing the old copies of the uploaded files failed\. Open Panel > Settings > System > Storage to try again\./,
  storagePanelChoiceKept:
    /MODL_STORAGE selects (?:S3|local) storage, but files uploaded earlier are still in the storage chosen in the panel\. They stay readable from there; to move them, remove MODL_STORAGE, move the files in Panel > Settings > System > Storage, then set it again\./,
  storageVersioningUnknown:
    /modl cannot read the versioning state of the S3 bucket \S+; deleted files may remain as old versions\. Allow s3:GetBucketVersioning for the modl keys\./,
  storageNotOwned: /This modl installation cannot use the storage for uploaded files: .+\./,
  voiceClipsRemovedEarly: /Voice clips are being removed early: storage is full \([\d.]+ (?:B|KB|MB|GB) of [\d.]+ (?:B|KB|MB|GB)\)\./,
  tunnelConnected: /Cloudflare Tunnel connected: https:\/\/\S+/,
  tunnelNotConnected:
    /Cloudflare Tunnel is not connected after 1 minute\. Check the tunnel token \(MODL_TUNNEL_TOKEN or connection\.yml embedded\.tunnel\.token\) and that this host allows outbound connections to Cloudflare on port 7844; modl keeps retrying\./,
  tunnelCannotStart: /Cloudflare Tunnel cannot start: .+\. (?:modl keeps retrying\.|Run cloudflared yourself instead, see \S+\.)/,
  panelOtherService: /\S+ answers, but not with this panel: the address or port points at another server or service\. Fix the Panel URL or the port forwarding; see \S+\./,
  serverLibrariesDownload:
    /Downloading modl server \S+ libraries from Maven Central: \d+ files, [\d.]+ MB\.|Downloading modl server libraries: \d+ of \d+ files, [\d.]+ of [\d.]+ MB\./,
  panelArchiveDownload:
    /Downloading the built-in panel \(modl-embedded-\S+\.zip, [\d.]+ MB\) from \S+\.|Downloading the built-in panel: [\d.]+ of [\d.]+ MB\./,
  panelArchiveMismatch: /\S+modl-embedded-\S+\.zip does not match this modl plugin jar \(/,
  serverLibrariesInstalled: /Installed modl server \S+ libraries to \S+(?: \(downloaded \d+ files, [\d.]+ MB, in \d+s\))?/,
  setupCode: /(?:Setup|Owner sign-in) code: ([A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4})\. Open (.+?\/setup) and enter it \(valid 1 hour\)\./,
  setupCodeFile: /The code is also saved in (\S+)\./,
  setupConfigFallback: /If this console is unreliable, stop the server, set /,
  memberModeDetected: new RegExp(`Proxy forwarding is enabled on this server \\((?:\\S+\\.yml \\S+|${FORWARDING_MODS.join("|")})\\), so \\S+ was created with mode: behind-proxy\\.`),
  networkProxyCommandRunning: /\[network\] Running \/(\S+) for (\S+) console/,
  networkProxyCommandRefused: /\[network\] Refused \/(\S+) from (\S+) console: this command does not run for another server's console\./,
  statWipeExecuted: /Executed (\d+) stat-wipe command\(s\) for (\w+) \(punishment: ([\w-]+)\)/,
  statWipeCommandRefused: /Stat-wipe command '.+' is unknown or was refused; check stat-wipe-commands in server-features\.yml/,
  statWipeNotDone:
    /\[stat-wipe\] (?:Failed for \S+; it stays pending without keeping the player out|Failed to acknowledge for \S+: |Skipped a stat wipe with an invalid player id|Ignored a stat wipe for an invalid player id from the modl network)|Refused a stat wipe(?: with an invalid punishment id|: the player name is not safe to put in a console command)/,
  realtimeHandshakeTimeout: /\[Realtime\] No answer from the backend within \d+s; reconnecting/,
  realtimeEnded:
    /\[Realtime\] The modl server ended live updates \([^)]+\); this server falls back to periodic sync until the plugin restarts\./,
  commandTaskRefused: /Refused a command task because all \d+ async command threads and \d+ queue slots are busy\./,
  syncRefreshFailed: /Failed to refresh punishment types: |(?:Staff permissions|Punishment types) refresh could not start: /,
  moderationReconcilerStopTimeout: /\[server-features\] The moderation reconciler did not stop within \d+ seconds/,
  configFileRejected:
    /\[config\] Leaving \S+ untouched, it is not valid YAML|\[(?:config|server-features)\] Failed to (?:re)?load \S+\.yml: |\[StaffMode\] Failed to load \S+\.yml: /,
  configValueIgnored:
    /\S+ in config\.yml must be (?:true or false; using (?:true|false)|auto, enabled, or disabled; using auto|a list of command names; it is treated as empty|a section; (?:the defaults apply|chat and command logging keep their defaults))\./,
  guiSlotIgnored:
    /Skipping (?:punish|report) GUI (?:slot \d+: the menu has the slots 1 to \d+|entry '.*': a slot is a number from 1 to \d+|(?:slot \d+|'info'): expected a mapping but got \w+)|(?:punish|report) GUI slot \d+: ordinal '.*' is not a number/,
  guiSectionsLeft: /Could not move .+ out of config\.yml safely; leaving config\.yml as it is\./,
  localeValueIgnored: /\S+ in .+ has the wrong form \(a section where a text belongs, or the reverse\); using the bundled text\./,
  serverFeaturesValueIgnored:
    /\S+ in server-features\.yml must be (?:true or false|a number|a name|a list of commands|a section); using .+\.|stat-wipe-commands in server-features\.yml has a blank entry; it is ignored\./,
  statWipeRelog: /Your statistics are being reset pursuant to a recently expired ban/,
  networkUnknownServerName: /\[network\] .+ is not a server name in the proxy config/,
  networkRefusedStaffAction: /\[network\] Refused a staff action from /,
  backendListening: /modl \S+ listening on (\S+)/,
  remoteUnavailable: /Failed to connect to the modl server at/,
  backendLinkLost: /Lost the connection to the modl server at \S+; reconnecting\./,
  backendLinkRestored: /Connected to the modl server at \S+\./,
  remoteKeyRejected: /The modl server at \S+ rejected the API key/,
  memberKeyRejected:
    /The modl server at \S+ rejected the API key, retrying in \d+s\. Check remote\.api-key in \S+; create a server key in Panel > Settings > General > Minecraft servers > Add server\./,
  memberPlayersCanJoin: /Players can still join; the proxy enforces bans and mutes\. Staff tools on this server stay off until it connects\./,
  memberNoHub: /\[network\] The modl server at \S+ does not run a network hub; staff tools on this server stay off until it is updated\./,
  memberRealtimeDisabled:
    /\[network\] Realtime is disabled on the modl server at \S+ \(modl\.realtime\.ws\.enabled=false\); staff tools on this server stay off\./,
  memberDegraded: /\[network\] Staff tools on this server stay off: /,
  memberNetworkConnected: /\[network\] Connected to the modl network at \S+(?: as \S+)?\./,
  memberNetworkLost: /\[network\] Lost the connection to the modl network; keeping the current staff state and reconnecting\./,
  memberWebsocketBlocked:
    /\[network\] The modl server at \S+ accepted the key but its websocket could not be opened \(.+\)\. If a reverse proxy sits in front of the panel, allow websocket upgrades \(see https:\/\/github\.com\/modl-gg\/modl\/wiki\/HTTPS-and-Reverse-Proxy\)\./,
  memberKeyRevoked: /\[network\] The modl server rejected the server key; retrying\. Check remote\.api-key in \S+\./,
  memberSessionReplaced:
    /\[network\] Another server connected to the modl network(?: as \S+)? with this server key, so this server was disconnected; reconnecting in \d+ seconds\. Give every server its own key \(Panel > Settings > General > Minecraft servers > Add server\)\./,
  memberServerNameMismatch:
    /\[network\] This server's key is named \S+, but server-name in server-features\.yml is \S+\. The modl network knows this server as \S+; use a key named after this server's name in the proxy config and set server-name to the same name\./,
  keylessLookupLimitReached:
    /proxycheck\.io without a key reached its limit of \d+ lookups today for this server's address\. New player addresses stay unknown, so they cannot carry alt bans, until tomorrow \(UTC\)\. A free proxycheck\.io key raises the limit: Panel > Settings > Moderation > Player addresses\./,
  loginInvalidName:
    /Refused the login of [0-9a-f-]{36}: its player name does not follow the Minecraft name rule /,
  joinedWithoutLoginCheck:
    /\S+ joined without passing modl's login check, so modl disconnected them; another plugin allowed a login that was refused before modl checked their bans\./,
  playerAddressesNotForwarded:
    /Players are connecting from [a-z ]+ addresses, so their real IPs are not being forwarded\. modl will not link accounts by these addresses\./,
  dateFormatFallback:
    /locale_config\.date_format '.*' has (?:an unterminated quote|the unknown pattern letter '[A-Za-z]'|a field wider than \d+ letters|more than three 'X' letters); using .+\./,
  timezoneFallback: /locale_config\.timezone '.*' is not a known time zone; using the server time zone\./,
  plainHttpNotice:
    /remote\.url \S+ sends the API key without encryption to a public address\. Use https:\/\/ \(see https:\/\/github\.com\/modl-gg\/modl\/wiki\/HTTPS-and-Reverse-Proxy\)\./,
  databaseLockWait: /Another modl server is using this database; waiting up to \d+ seconds for it to stop\./,
  databaseLockLost: /modl lost its database lock and stopped serving to protect your data\. Restart the server\./,
  databaseUnreachableWait: /modl cannot reach its database \(.+\); waiting up to \d+ seconds for it to answer\./,
  databaseUnreachableStopped:
    /modl could not reach its database for \d+ seconds and stopped serving to protect your data\. Restart the server once the database answers\./,
  databaseServerOld: /\S+ [\d.]+ is older than [\d.]+, which modl is tested with; upgrade the database server\./,
  databaseRetainedLockLost:
    /The stopped modl server still has open database connections and lost its database lock\. Restart the server before another modl server uses this database\./,
  databaseDiskFull:
    /The disk that holds the modl database is full, so modl cannot save changes\. Free some disk space; modl saves again once there is room\./,
  databaseDurability:
    /The database is in \S+ journal mode instead of WAL; restart modl to repair it\.|The database is not syncing every commit to disk \(synchronous=\w+\)\.|The database session is not in strict SQL mode, so it could silently shorten or change values\.|The database setting \w+ is \S+; set it to \w+ so a crash cannot lose acknowledged moderation actions\./,
  restoreUploadsPending:
    /A restore of .+ stopped before it finished replacing the uploaded files, so the database and the uploaded files may not match\. Stop modl and run the same restore again, or delete .+ to keep both as they are\./,
  databaseNotIncremental:
    /The database file does not return freed space to the disk\. Restore it from a nightly backup with `restore --input` to convert it\./,
  settingsUnreadable:
    /The stored \S+ settings cannot be read by this version of modl, so they show their defaults and cannot be changed\. Start the modl version that saved them, or restore a backup\./,
  sqliteNativeAccessWarning:
    /WARNING: (?:A restricted method in java\.lang\.System has been called|java\.lang\.System::load has been called by org\.sqlite\.SQLiteJDBCLoader in an unnamed module.*|Use --enable-native-access=ALL-UNNAMED to avoid a warning for callers in this module|Restricted methods will be blocked in a future release unless native access is enabled)/,
  importUnreadablePlayer: new RegExp(`${IMPORT_SOURCE} import could not read player \\S+: `),
  replayLink: /\/replay\?id=([A-Za-z0-9_-]+)/,
  anticheatTicketFailed: /\[anticheat\] (?:Failed to create|Error creating) report ticket: /,
  voiceIntegrationAttached: /Voice chat integration: (?:Simple Voice Chat|Plasmo Voice)(?: \S+)? \((?:mutes|evidence)(?:, (?:mutes|evidence))*\)$/m,
  voiceIntegrationFailed: /Voice chat integration failed: (?:Simple Voice Chat|Plasmo Voice)(?: \S+)? is not supported \(.+\)\./,
  moderationStateClipped:
    /\[network\] More than \d+ players are frozen or in staff mode; this modl server passes on only the first \d+ of each until it is updated/,
  mutedCommandsNotAllSent: /\[network\] Some commands in muted_commands in config\.yml are not blocked on the other servers\./,
  mutesNotAllSent: /\[network\] Too many online players are muted to send every mute to the other servers\./,
  rateLimitedCommandsUnseen:
    /\[network\] Velocity passes a player's commands that come within \d+ ms of each other straight to the server, .+ Set forward-commands-if-rate-limited = false in velocity\.toml/,
  voiceRuntimeWarnings:
    /\[voice\] (?:Could not apply the voice settings from the panel: |Could not detach a voice chat integration: )/,
  voiceClipNotDelivered:
    /\[voice\] (?:Could not capture the voice of .+|Voice clip upload failed for .+|A network voice capture failed(?:: .+)?|Could not attach a late voice clip to ticket \S+: .+)$/m,
  plasmoEncryptionUnavailable: /Plasmo Voice encryption is unavailable; voice evidence is off on this server\./,
  replayNotDelivered: /\[replay\] (?:No replay of .+ was captured: |Replay upload failed for .+: |Could not attach a late replay to ticket \S+: |The replay of .+ was not (?:uploaded: |captured: the replay uploader is not connected))/,
  staffCustodySetAside:
    /\[staff-mode\] The custody record of [0-9a-f-]{36} (?:is not marked in their saved player data, which keeps its own inventory|cannot be read and is not marked in their saved player data(?: \(.+\))?); nothing was restored and the record is kept as \S+\.kept/,
  staffModeRefused:
    /\[staff-mode\] Staff mode did not start for [0-9a-f-]{36} because (?:their inventory kept changing while it was saved|their player data is still marked as in custody)/,
  staffModeSaveUnfinished: /\[staff-mode\] Saving (?:staff custody in )?.+ did not finish before shutdown/,
  staffModeReturnsSkipped: /\[staff-mode\] Skipped \d+ unreadable lines in \S+/,
} as const;

export const HostedImportEndpoints = {
  state: "/v1/panel/setup/import",
  upload: "/v1/panel/setup/import/upload",
  uploadChunk: (importId: string, offset: number) =>
    `/v1/panel/setup/import/upload?importId=${encodeURIComponent(importId)}&offset=${offset}`,
  uploadComplete: "/v1/panel/setup/import/upload/complete",
  download: "/v1/panel/setup/import/download",
  preview: "/v1/panel/setup/import/preview",
  staff: "/v1/panel/setup/import/staff",
  start: "/v1/panel/setup/import/start",
  report: "/v1/panel/setup/import/report",
} as const;

export const HostedImportStatuses = {
  none: "HOSTED_IMPORT_STATUS_NONE",
  receiving: "HOSTED_IMPORT_STATUS_RECEIVING",
  verifying: "HOSTED_IMPORT_STATUS_VERIFYING",
  review: "HOSTED_IMPORT_STATUS_REVIEW",
  applying: "HOSTED_IMPORT_STATUS_APPLYING",
  paused: "HOSTED_IMPORT_STATUS_PAUSED",
  completed: "HOSTED_IMPORT_STATUS_COMPLETED",
  failed: "HOSTED_IMPORT_STATUS_FAILED",
} as const;

export const HostedImportIssueCodes = {
  fileSkippedByExport: "HOSTED_IMPORT_ISSUE_CODE_FILE_SKIPPED_BY_EXPORT",
  fileCaseConflict: "HOSTED_IMPORT_ISSUE_CODE_FILE_CASE_CONFLICT",
  webhookDisabled: "HOSTED_IMPORT_ISSUE_CODE_WEBHOOK_DISABLED",
  aiDisabled: "HOSTED_IMPORT_ISSUE_CODE_AI_DISABLED",
  commandRedacted: "HOSTED_IMPORT_ISSUE_CODE_COMMAND_REDACTED",
  punishmentWithoutData: "HOSTED_IMPORT_ISSUE_CODE_PUNISHMENT_WITHOUT_DATA",
  punishmentRollbackEnds: "HOSTED_IMPORT_ISSUE_CODE_PUNISHMENT_ROLLBACK_ENDS",
  roleRenamed: "HOSTED_IMPORT_ISSUE_CODE_ROLE_RENAMED",
  settingUnreadable: "HOSTED_IMPORT_ISSUE_CODE_SETTING_UNREADABLE",
} as const;

export const HostedImportPhases = {
  players: "HOSTED_IMPORT_PHASE_PLAYERS",
} as const;

export const HostedImportRetentions = {
  keepHistory: "HOSTED_IMPORT_RETENTION_KEEP_HISTORY",
} as const;

export const HostedImportErrors = {
  linkNotAllowed: "IMPORT_LINK_NOT_ALLOWED",
  uploadOffset: "IMPORT_UPLOAD_OFFSET",
  active: "IMPORT_ACTIVE",
} as const;

export const HostedImportBlockers = {
  alreadyImported: "HOSTED_IMPORT_BLOCKER_ALREADY_IMPORTED",
} as const;

export const HostedImportReasons = {
  archiveUnreadable: /^HOSTED_IMPORT_REASON_ARCHIVE_(?:NOT_ZIP|DAMAGED|INCOMPLETE)$/,
  archiveChecksum: /^HOSTED_IMPORT_REASON_ARCHIVE_CHECKSUM$/,
  archiveFormat: /^HOSTED_IMPORT_REASON_ARCHIVE_FORMAT$/,
} as const;

export const LiveModerationMessages = {
  limited: /Live moderation is limited: .+ budget at 90%\. Only reports are analyzed until .+\./,
  paused: /Live moderation paused escalations: budget used up until .+\. Flags are counted, not ticketed\./,
  dropped: /Live moderation dropped \d+ chat lines in the last minute: the queue is full\./,
  screeningLimited: /Live moderation screening is at its daily limit until .+\. Only rules apply\./,
  ticketLimit: /Live moderation reached its daily AutoMod ticket limit \(\d+\)\./,
  demoted: /Live moderation demoted .+ to flag: (?:agreement fell below 90%|fewer than 50 episodes were decided in the last 30 days with the current rules and models)\./,
  voiceBehind: /Live voice moderation fell back to watched players: transcription is behind\./,
  settingsFailed: /\[live\] Could not apply the live moderation settings from the panel: /,
  rulesFetchFailed: /Could not load the live moderation chat rules from the panel; modl keeps retrying\./,
  rulesRefused:
    /Could not use the live moderation chat rules from the panel: .+\. Chat keeps the rules it had until the rules are saved again or modl is updated\./,
} as const;

export const VoiceReportEndpoints = {
  minecraftTickets: "/v1/minecraft/tickets",
  transcriptionSettings: "/v1/panel/settings/transcription",
  transcriptionConnection: (provider: string) => `/v1/panel/settings/transcription/connections/${encodeURIComponent(provider)}`,
  transcriptionTest: "/v1/panel/settings/transcription/test",
  aiModerationDataFlow: "/v1/panel/settings/ai-moderation/data-flow",
  transcript: (clipId: string) => `/v1/panel/voice-clips/${encodeURIComponent(clipId)}/transcript`,
  transcribe: (clipId: string) => `/v1/panel/voice-clips/${encodeURIComponent(clipId)}/transcribe`,
} as const;

export const ReportTranscriptionModes = {
  off: "REPORT_TRANSCRIPTION_MODE_OFF",
  onOpen: "REPORT_TRANSCRIPTION_MODE_ON_OPEN",
  auto: "REPORT_TRANSCRIPTION_MODE_AUTO",
} as const;

export const TranscriptStatuses = {
  notRequested: "TRANSCRIPT_STATUS_NOT_REQUESTED",
  queued: "TRANSCRIPT_STATUS_QUEUED",
  running: "TRANSCRIPT_STATUS_RUNNING",
  done: "TRANSCRIPT_STATUS_DONE",
} as const;

export const TranscriptionMessages = {
  paused: /Transcription is paused: (?:no transcription provider is ready|the report transcription budget is used up|the transcription provider keeps failing|the transcription provider refused the connection)\. Reports keep their audio and wait for transcription\./,
} as const;

export const ImportMessages = {
  localConsoleOnly: /Run this command in this server's own console\./,
  liteBansMissing: /LiteBans is not running on this server\. Install and enable it here/,
  sourceMissing: new RegExp(`No ${IMPORT_SOURCE} data was found on this server\\. Run this on the server that has it`),
  sourceLocked: new RegExp(`${IMPORT_SOURCE} is running and keeps its database file open\\. Remove its jar`),
  previewReady: /To start, run within 60 seconds: \/modl import [a-z]+ confirm/,
  previewCounts: new RegExp(`${IMPORT_SOURCE} records: bans (\\d+), mutes (\\d+), warnings (\\d+), kicks (\\d+), notes (\\d+), players (\\d+)\\.`),
  previewWithoutAccount: /Not imported: punishments without a player account \((\d+)\)\./,
  previewScoped: /IP-wide punishments: (\d+), server-scoped: (\d+)\./,
  detected: /Found here: ([a-z, ]+)\. Supported: [a-z, ]+\./,
  busyHere: /An import check or import is already running here\./,
  choicesRequired: /Both choices are required: \/modl import [a-z]+ confirm/,
  started: new RegExp(`${IMPORT_SOURCE} import started \\((?:widen|skip), (?:keep|standard)\\)\\.`),
  processingStarted: /modl received the export and is importing it\./,
  completed: new RegExp(`${IMPORT_SOURCE} import completed(?: with problems)?\\. Players imported: \\d+`),
  statusDetails: new RegExp(`${IMPORT_SOURCE} import started from .+ \\(.+\\) with (?:widen|skip) and (?:keep|standard)\\.`),
  sourceReconnectFailed: new RegExp(`The connection to ${IMPORT_SOURCE} kept from the preview was lost and could not be opened again: `),
} as const;

export const HostedImportMessages = {
  started: /Importing data from modl\.gg\. Bans and mutes take effect as they are imported\./,
  resumed: /Resuming the import from modl\.gg after a restart\./,
  waiting: /The import from modl\.gg is waiting: .+\. modl keeps trying for up to (?:1 minute|\d+ minutes)\./,
  paused: /The import from modl\.gg paused: .+\. Open \S+ to (?:resume it|abandon it|finish it with the imported data)\./,
  finished: /The import from modl\.gg finished: (\d+) players?, (\d+) punishments?, (\d+) tickets?, and (\d+) files?\. See the report at \S+\./,
} as const;

export const NetworkLimits = { proxyCommandWindowMs: 1000 } as const;

export const ProxyCommandMessages = {
  disabled: /\/proxycmd is disabled for this server's key\. The owner can allow it in Panel > Settings > General > Minecraft servers; until then, run the command in the proxy console\./,
  disabledNotice: /\[network\] \/proxycmd is disabled for this server's key; enable it in Panel > Settings > General > Minecraft servers\./,
  sent: /Sent to the proxy: (.+)/,
  refused: /The proxy refused (.+)\. \/proxycmd runs only modl commands, except those that need the proxy's own console\./,
  forwarded: /Sent (.+) to the proxy; its answer appears in this server's console\./,
} as const;

export const ServerKeyErrors = {
  scope: "SERVER_KEY_SCOPE",
} as const;

export const UpdateMessages = {
  available: /modl \S+ is available \(this server runs \S+\)\. /,
  backingUp: /Backing up the database before updating modl from \S+ to \S+/,
  backedUp: /Backed up the database to \S+/,
  withoutBackup: /Updating modl from \S+ to \S+ without a pre-update backup/,
  restoring: /Restoring the database from \S+, the backup made before updating modl from \S+ to \S+/,
  rolledBack: /The update from modl \S+ to \S+ did not finish, so modl returned to \S+/,
  updated: /Updated modl from \S+ to \S+/,
  didNotStart: /modl \S+ did not start(?::| \()|modl made no progress while starting the update; stopping it/,
  launcherReturning: /The update to modl \S+ did not start; returning to modl \S+|The downloaded modl \S+ is unusable \(.+\); returning to modl \S+/,
  launcherRestartRefused: /modl asked to restart for an update, but \S+ holds none/,
  launcherCleanupFailed: /modl could not remove the earlier update files in /,
  launcherLost: /modl lost the connection to its launcher \(.+\) and stops/,
  unrecoverable: /The update from modl \S+ to \S+ did not finish and may have changed the database, and no pre-update backup exists, so modl cannot return to \S+ by itself\. Replace this modl with modl \S+ /,
  backupFailed: /The backup before updating modl from \S+ to \S+ failed: .+Nothing was changed\./,
  cannotStart: /modl cannot start: /,
  downgradeRefused: /This database was last used by modl \S+, which is newer than this modl \S+/,
  refusedServer: /Refused a \S+ server running modl \S+: this modl server is \S+/,
  prepared: /Prepared modl \S+\. The built-in panel restarts to finish the update\./,
  restarting: /Restarting the built-in panel to finish the update\.\.\./,
  restarted: /The built-in panel restarted\. Players can join again\./,
  returning: /modl \S+ did not start \(.+\)\. Returning to modl \S+\./,
  deferred: /The update to modl \S+ cannot be prepared \(.+\)\. Starting modl \S+; modl tries the update again on the next start\./,
  installedUpdateRuns:
    /modl \S+, installed with Update now, runs in place of this modl \S+\. To go back to \S+, stop modl and move .+ away\./,
  downloadsAgain: /\S+ (?:is damaged|does not verify) \(.+\)\. modl downloads it again\./,
  cannotRunOnPlugin: /The installed update cannot run on this plugin: /,
  importRefused: /modl is installing an update\. Try again when the update finishes\./,
  restartRefused: /The built-in panel asked to restart for an update, but no staged update was found\.|The staged update could not be read: /,
  restartRemedy: /Restart the Minecraft server to finish or roll back the update\./,
} as const;

export const ServerUpdateMessages = {
  ready: /modl \S+ is ready\. Restart this (?:server|proxy) to finish the update\./,
  downloading: /modl \S+ is being downloaded for this server\. Restart this (?:server|proxy) once it is ready\./,
  updated: /This server now runs modl \S+ \(before: \S+\)\./,
  cannotInstall: /modl \S+ cannot be installed on this server: .+/,
  didNotStart: /modl \S+ did not start \(.+\)\. Restart this (?:server|proxy) to return to modl \S+\./,
  keptStopping: /modl is not running: modl \S+ stopped \d+ times before it was ready\./,
  returned: /modl \S+ did not start on this server, so modl \S+ is back\. Reason: .+/,
  cancelled: /The update to modl \S+ was cancelled\. Restart this (?:server|proxy) to return to modl \S+\./,
  notPutBack: /modl \S+ could not be put back: .+/,
  notWritten: /modl could not write .+ \(.+\), so it may lose track of its last update\./,
  panelFollows: /The modl server is updated next\. modl reconnects on its own afterwards\./,
  putBack:
    /modl \S+ was put back on this server, so modl \S+ is not installed again until you press Try again in Panel > Settings > System > Updates\./,
} as const;

export const DatabaseMoveMessages = {
  restartingPanel: /Restarting the built-in panel to finish moving the database\.\.\./,
  restartRemedy: /Restart the Minecraft server to finish moving the database\./,
  restartsOnto: /modl copied its data to .+ and restarts on it now\./,
  exits: /modl copied its data to .+ and exits now; its container restart policy starts it again on the new database\./,
  waitsForRestart: /modl copied its data to .+\. Restart modl to finish the move; changes are paused until then\./,
  adopted: /modl now uses .+\. The previous database was kept unchanged\./,
  fellBack: /modl could not reach .+ \(.*\), so it keeps using .+\. Fix the connection, then move again in Panel > Settings > System > Storage > Database\./,
  waitingForTarget: /Waiting up to \d+ seconds for .+ to answer\./,
  stopped: /Moving the database to .+ stopped: .+\. modl keeps using .+\. Open Panel > Settings > System > Storage > Database to try again\./,
  panelChoiceRetired:
    /The database is set by MODL_DATABASE_URL or connection\.yml, so modl no longer uses the one chosen in the panel\. Its choice was kept as .+\./,
  importRefused: /modl is moving to another database\. Try again when the move finishes\./,
  copyMissing: /.+ does not hold the copy modl made \((?!it does not hold).+\), so modl keeps using .+\. Move again in Panel > Settings > System > Storage > Database\./,
  reopened: /modl reopened this database, which was moved to .+ at \S+\. Remove MODL_DATABASE_REOPEN again\./,
} as const;

export const DatabaseMoveEndpoints = {
  settings: "/v1/panel/settings/database",
  test: "/v1/panel/settings/database/test",
  move: "/v1/panel/settings/database/move",
} as const;

export const DatabaseMoveEnums = {
  postgresql: "DATABASE_KIND_POSTGRESQL",
  sqlite: "DATABASE_KIND_SQLITE",
  restartInPlace: "DATABASE_RESTART_MODE_IN_PLACE",
} as const;

export const CompatibilityMessages = {
  mismatch: /This plugin is modl \S+, but the modl server at \S+ runs .+\./,
  pluginOlder: /Update the modl plugin to (?:\d+\.\d+\.x|\d+\.\d+\.\d+-[0-9A-Za-z.]+) on this server and restart it\./,
  serverOlder: /Update the modl server to (?:\d+\.\d+\.x|\d+\.\d+\.\d+-[0-9A-Za-z.]+)\. modl reconnects on its own afterwards\./,
  unknown: /Run the same MAJOR\.MINOR version of modl on both sides\./,
  acceptedAgain: /The modl server accepts this plugin again\./,
  playerRefusal: /being updated/i,
} as const;

export const UpdateErrors = {
  checkDisabled: "UPDATE_CHECK_DISABLED",
  notInstallable: "UPDATE_NOT_INSTALLABLE",
} as const;

export const UpdateEnums = {
  embedded: "DEPLOYMENT_KIND_EMBEDDED",
  jar: "DEPLOYMENT_KIND_JAR",
  docker: "DEPLOYMENT_KIND_DOCKER",
  available: "INSTALL_AVAILABILITY_AVAILABLE",
  dockerInstall: "INSTALL_AVAILABILITY_DOCKER",
  withServers: "INSTALL_AVAILABILITY_WITH_SERVERS",
  installFailed: "INSTALL_PHASE_FAILED",
  backupDirectory: "INSTALL_FAILURE_BACKUP_DIRECTORY",
} as const;

export const ServerUpdateStatuses = {
  current: "SERVER_UPDATE_STATUS_CURRENT",
  ready: "SERVER_UPDATE_STATUS_READY",
  restart: "SERVER_UPDATE_STATUS_RESTART",
  blocked: "SERVER_UPDATE_STATUS_BLOCKED",
  failed: "SERVER_UPDATE_STATUS_FAILED",
} as const;

export const ServerUpdateProblems = {
  turnedOff: "SERVER_UPDATE_PROBLEM_TURNED_OFF",
  startFailed: "SERVER_UPDATE_PROBLEM_START_FAILED",
} as const;

export const ServerRolloutPhases = {
  preparing: "SERVER_ROLLOUT_PHASE_PREPARING",
  restarting: "SERVER_ROLLOUT_PHASE_RESTARTING",
} as const;

export const PANEL_STALL_TIMEOUT_MS = 180_000;

export const EMBEDDED_STARTUP_PROGRESS = new RegExp(
  [ConsolePatterns.panelArchiveDownload, ConsolePatterns.serverLibrariesDownload, ConsolePatterns.serverLibrariesInstalled, ConsolePatterns.panelStarted]
    .map((pattern) => pattern.source)
    .join("|"),
);

export const StartupFailurePatterns = {
  separator: /\[modl\]:? ={20,}\s*$/m,
  reason: /modl is not running: /,
  remedy: /(?:Edit \S+|Fix the problem|Check the errors above|Install PacketEvents \S+ or newer) and restart the (?:server|proxy)\b/,
  coreFailure: /\[modl\]:? modl failed to (?:start|load)(?: in behind-proxy mode)?\s*$/m,
  consequence: /Players cannot join until this is fixed\./,
  commandRefusal: /The moderation system on this server is not running\. Please try again later\./,
  statusWithoutBackend: /modl is not connected to its server, so only the plugin part is shown\./,
} as const;

export const CONFIG_REJECTED = /\[modl\]:? connection\.yml: /;

const READY_PATTERNS: Record<MinecraftKind, RegExp> = {
  paper: ConsolePatterns.paperReady,
  velocity: ConsolePatterns.velocityReady,
  bungeecord: ConsolePatterns.bungeecordReady,
};

const STOP_COMMANDS: Record<MinecraftKind, string> = { paper: "stop", velocity: "end", bungeecord: "end" };

export function readyPattern(kind: MinecraftKind): RegExp {
  return READY_PATTERNS[kind];
}

export function stopCommand(kind: MinecraftKind): string {
  return STOP_COMMANDS[kind];
}

export function punishmentIssued(type: string, target: string): RegExp {
  return new RegExp(`(?:Successfully )?issued ${escapeRegExp(type)} for ${escapeRegExp(target)}`, "i");
}

export function replayCaptured(player: string): RegExp {
  return new RegExp(`Replay (?:successfully )?captured for ${escapeRegExp(player)}`, "i");
}

export const PunishmentActionButtons = {
  modifyCommand: /"(\/[^"\s]+ modify [A-Za-z0-9]+)"/,
  modifyMenuTitle: /Modify Punishment/,
} as const;

export const PACKETEVENTS_REQUIRED_REFUSAL = /PacketEvents \d+\.\d+\.\d+ or newer/;

export const HotbarItems = {
  vanish: /^Vanish: (?:ON|OFF)$/,
  freezeTarget: /^Freeze Target$/,
} as const;

export const StaffMessages = {
  frozen: /You have been frozen/i,
  unfrozen: /You have been unfrozen/i,
  staffModeEnabled: /Staff mode enabled/i,
  staffModeDisabled: /Staff mode disabled/i,
  targeting: /Now targeting|Connecting to/i,
  vanishToggled: /You are now vanished|You are no longer vanished/i,
  staffListVanishTag: /\[V\]/,
} as const;

export function quitAnnouncement(player: string): RegExp {
  return new RegExp(`^${escapeRegExp(player)} left the game`);
}

export function presenceAnnouncement(player: string): RegExp {
  return new RegExp(`^${escapeRegExp(player)} (?:joined the game|left the game|has made the advancement|has completed the challenge|has reached the goal|has just earned the achievement)`);
}

export function frozeBroadcast(target: string): RegExp {
  return new RegExp(`: froze ${escapeRegExp(target)}\\]`);
}

export const PARDON_SUCCESS = /Pardoned (?:punishment #[A-Za-z0-9]+|\S+: \d+ \([^)]+\))\./;

export const REPORT_TICKET_ID = /Ticket ID:\s*([A-Za-z0-9_-]+)/;

export function reportAlert(reporter: string, reported: string): RegExp {
  return new RegExp(`${escapeRegExp(reporter)}(?: on [^:\\]]+)?: reported ${escapeRegExp(reported)}\\b.*\\((?:Chat|Gameplay)\\)`);
}

export const ReplayRecordingMessages = {
  started: (player: string) => new RegExp(`\\bRecording ${escapeRegExp(player)}\\b`),
  stopped: (player: string) => new RegExp(`Stopped recording ${escapeRegExp(player)}\\b`),
  recording: (player: string) => new RegExp(`${escapeRegExp(player)} is being recorded \\(([^)]+)\\) for (\\d[\\dydhms ]*)`),
  notRecording: (player: string) => new RegExp(`${escapeRegExp(player)} is not being recorded\\b`),
  memory: /Replay memory: \d+\.\d of \d+\.\d MB, recordings: \d+/,
  answer: /\bRecording \S+|Stopped recording \S+| is being recorded \(| is not being recorded|Could not change the recording of |is not connected to modl\.|is already being recorded| is kept \(| left the server|Could not read the recording status of |Replay recording is not available|Player not found\./,
  staffOrigin: "/replay record",
} as const;

export const REPLAY_CAPTURE_FAILED =
  /Failed to capture replay|No active recording| left the server|is not connected to modl\.|Replay recording is not available/i;

export const LOGIN_CODE_LINE = /Login code for (\S+): (\d{6})\b/;

export function loginCodeIn(line: string, email: string): string | null {
  const match = LOGIN_CODE_LINE.exec(line);
  return match?.[1]?.toLowerCase() === email.toLowerCase() && match[2] !== undefined ? match[2] : null;
}

export function findLoginCode(lines: readonly string[], email: string): string | null {
  for (const line of [...lines].reverse()) {
    const code = loginCodeIn(line, email);
    if (code !== null) return code;
  }
  return null;
}

export const VoiceScopes = {
  chat: "VOICE_SCOPE_CHAT",
  chatAndVoice: "VOICE_SCOPE_CHAT_AND_VOICE",
  voice: "VOICE_SCOPE_VOICE",
} as const;

export const UNSTARTED_PUNISHMENT_STATUS = "Unstarted";

export const PlayerNotices = {
  banned: /You (?:are|have been)\s+(?:(?:temporarily|permanently)\s+)?banned for:[\s\S]*Appeal at \S* using ID #\S+/,
  connectionFailed: /Connection to panel failed\. Please try again in a moment\./,
  muted: /You (?:are|have been) (?:temporarily |permanently )?muted/i,
  warned: /You have received a warning from /,
  voiceMuted: /You are muted in voice chat/,
  voiceProcessingNotice: /Voice chat on this server can be recorded and transcribed for moderation\./,
} as const;

export function appealCodeIn(kickMessage: string, punishmentId: string): string | null {
  return new RegExp(`Appeal code for #${punishmentId}: ([2-9A-HJKMNP-Z]{6})(?![2-9A-Z])`).exec(kickMessage)?.[1] ?? null;
}

export const VoiceClipLines = {
  buffered: (player: string) => new RegExp(`The voice of ${player} is buffered\\.`),
  notBuffered: (player: string) => new RegExp(`The voice of ${player} is not buffered\\.`),
  exempt: (player: string) => new RegExp(`${player} is exempt from voice evidence\\.`),
  evidenceOff: (player: string) => new RegExp(`Voice evidence is off for ${player}\\.`),
  state: (player: string) => new RegExp(`(?:The voice of ${player} is (?:not )?buffered|${player} is exempt from voice evidence|Voice evidence is off for ${player}|Could not find out whether the voice of ${player} is buffered)`),
  ticketCreated: (player: string) => new RegExp(`Voice of ${player} saved to ticket ([A-Za-z0-9_-]+)\\.`),
  attached: (player: string, ticket: string) => new RegExp(`Voice of ${player} attached to ticket ${ticket}\\.`),
  nothingCaptured: (player: string) => new RegExp(`No voice of ${player} was captured\\.`),
  panelUnreachable: /The panel cannot be reached right now/,
  outcome: (player: string) => new RegExp(`(?:Voice of ${player} (?:saved to|attached to) ticket|No voice of ${player} was captured|Could not capture voice: |The panel cannot be reached right now)`),
} as const;

export const VoiceTrackRoles = {
  target: "VOICE_TRACK_ROLE_TARGET",
  reporter: "VOICE_TRACK_ROLE_REPORTER",
  context: "VOICE_TRACK_ROLE_CONTEXT",
} as const;

export const MEDIA_KIND_VOICE = "MEDIA_KIND_VOICE";
export const MEDIA_KIND_REPLAY = "MEDIA_KIND_REPLAY";
export const VOICE_STAFF_CAPTURE_AUDIT = /Started a voice capture of /;

export const CommandSourceMessages = {
  commandBlocksOff: /Command blocks cannot run modl commands\./,
  executeAsOff: /modl commands do not run through \/execute as another player or entity\./,
  noPermission: /You don't have permission to use this command\./,
  unrecognized: /modl commands cannot run from here\./,
  executorUnreadable: /Command blocks cannot run modl commands on this Paper build: the target of \/execute as cannot be read\./,
  consoleInputUnrecognized:
    /modl cannot recognize commands typed in this server's console, so (?:console-only commands such as \/modl import(?:, and \/modlserver reload from the console,)?|\/modlserver reload from the console) (?:are|is) refused until modl is updated\./,
  signCommandsUnrecognized:
    /modl cannot recognize sign commands on this server, so players can run modl commands only by typing them until modl is updated\./,
  configRejected:
    /command_sources(?:\.(?:command_blocks|execute_as) in config\.yml must be true or false; using (?:true|false)| in config\.yml must be a section; command blocks and \/execute as stay off)\./,
} as const;

function snbtString(value: string): string {
  return value.replaceAll("\\", "\\\\").replaceAll('"', '\\"');
}

export const CommandBlockCommands = {
  forceload: (x: number, z: number) => `forceload add ${x} ${z}`,
  unforceload: (x: number, z: number) => `forceload remove ${x} ${z}`,
  place: (x: number, y: number, z: number, command: string) =>
    `setblock ${x} ${y} ${z} command_block{Command:"${snbtString(command)}"}`,
  power: (x: number, y: number, z: number) => `setblock ${x} ${y} ${z} redstone_block`,
  clear: (x: number, y: number, z: number) => `setblock ${x} ${y} ${z} air`,
  lastOutput: (x: number, y: number, z: number) => `data get block ${x} ${y} ${z} LastOutput`,
  blockDataReply: /has the following block data: |Found no elements matching /,
  executeAs: (player: string, command: string) => `execute as ${player} run ${command}`,
} as const;

function signSide(command: string): string {
  return `{messages:[{text:"modl",click_event:{action:"run_command",command:"${snbtString(command)}"}},{text:""},{text:""},{text:""}]}`;
}

export const SignCommands = {
  platform: (x: number, y: number, z: number) => `fill ${x - 1} ${y - 1} ${z} ${x + 1} ${y - 1} ${z + 2} stone`,
  clearPlatform: (x: number, y: number, z: number) => `fill ${x - 1} ${y - 1} ${z} ${x + 1} ${y - 1} ${z + 2} air`,
  place: (x: number, y: number, z: number, command: string) =>
    `setblock ${x} ${y} ${z} oak_sign{is_waxed:1b,allow_op_features:1b,front_text:${signSide(command)},back_text:${signSide(command)}}`,
  standBeside: (player: string, x: number, y: number, z: number) => `tp ${player} ${x + 0.5} ${y} ${z + 2.5} 180 0`,
} as const;

export function publicPunishmentNotice(player: string, outcome: "banned" | "muted" | "kicked"): RegExp {
  return new RegExp(`${escapeRegExp(player)} has been ${outcome}\\.`);
}

export function warnSuccess(player: string): RegExp {
  return new RegExp(`Warned ${escapeRegExp(player)} for: `);
}

export const PlayerCommands = {
  link: (code: string) => `/modl link ${code}`,
  panelLogin: "/modl panel",
  standing: "/standing",
  report: (target: string) => `/report ${target}`,
  voiceClipCapture: (target: string, reason: string) => `/voiceclip capture ${target} ${reason}`,
  reportWithoutTarget: "/report",
  punish: (target: string) => `/punish ${target}`,
  mute: (target: string, reason: string) => `/mute ${target} ${reason}`,
  staffMode: "/staffmode",
  staffMenu: "/staffmenu",
  target: (player: string) => `/target ${player}`,
  freeze: (player: string) => `/freeze ${player}`,
  switchServer: (server: string) => `/server ${server}`,
} as const;

export const PaperReloadRaceAnchors = {
  threadName: "Paper Async Command Builder Thread Pool",
  frameClass: "net.minecraft.commands.Commands",
  frameMethodPrefix: "lambda$sendCommands$",
} as const;

export const PaperProblems = {
  reloadCommandTreeRace: new RegExp(
    `${escapeRegExp(PaperReloadRaceAnchors.threadName)}[\\s\\S]*ConcurrentModificationException[\\s\\S]*`
      + `${escapeRegExp(`${PaperReloadRaceAnchors.frameClass}.${PaperReloadRaceAnchors.frameMethodPrefix}`)}\\d+\\(`,
  ),
} as const;

const VIA_CLASSES_GONE = "The plugin classloader for ViaVersion has thrown a zip file error";

export const ViaVersionProblems = {
  droppedAfterReload: (player: string) => new RegExp(`(?:^|: )${escapeRegExp(player)} lost connection: .*${VIA_CLASSES_GONE}`),
  anyDropAfterReload: new RegExp(` lost connection: .*${VIA_CLASSES_GONE}`),
  closedWithoutReason: (player: string) => new RegExp(`(?:^|: )${escapeRegExp(player)} lost connection: Disconnected$`),
  kickedAfterReload: new RegExp(VIA_CLASSES_GONE),
} as const;

export const VoicePluginProblems = {
  svcReloadWarning: /\[voicechat\] Simple Voice Chat does not support reloads! Expect that things will break!/,
} as const;

export const CommandErrorMessages = {
  missingArgument: (root: string) => new RegExp(`Missing argument \\S+\\. Usage: /${escapeRegExp(root)}\\b`),
  unknownSubcommand: (input: string) => new RegExp(`No command matches /${escapeRegExp(input)}\\. Did you mean:`),
  tooManyArguments: (input: string) => new RegExp(`Too many arguments\\. Unexpected input: ${escapeRegExp(input)}`),
  punishmentNotFound: (id: string) => new RegExp(`Punishment #${escapeRegExp(id)} not found\\.`),
  serverParser: /Unknown or incomplete command|Incorrect argument for command|Expected whitespace to end one argument|<--\[HERE\]/,
} as const;

export const ConsoleCommands = {
  ban: (player: string, reason: string) => `ban ${player} ${reason}`,
  publicBan: (player: string, reason: string) => `ban ${player} -public ${reason}`,
  silentPublicBan: (player: string, reason: string) => `ban ${player} -s -public ${reason}`,
  voiceClipStatus: (player: string) => `voiceclip status ${player}`,
  voiceClipAttach: (ticket: string, player: string, reason: string) => `voiceclip attach ${ticket} ${player} ${reason}`,
  banWithoutTarget: "ban",
  unknownModlSubcommand: "modl hlep",
  modlHelpWithExtraInput: (extra: string) => `modl help 1 ${extra}`,
  inspectPunishment: (id: string) => `inspect #${id}`,
  statWipeBan: (player: string, duration: string, reason: string) => `ban ${player} ${duration} -stat-wipe ${reason}`,
  mute: (player: string, reason: string) => `mute ${player} ${reason}`,
  tempMute: (player: string, duration: string, reason: string) => `mute ${player} ${duration} ${reason}`,
  punish: (player: string, type: string, reason: string) => `punish ${player} ${type} ${reason}`,
  unmute: (player: string) => `unmute ${player}`,
  warn: (player: string, reason: string) => `warn ${player} ${reason}`,
  alts: (player: string, page: number) => (page <= 1 ? `alts ${player} -p` : `alts ${player} -p ${page}`),
  replayCapture: (player: string) => `replay capture ${player}`,
  replayRecord: (player: string) => `replay record ${player}`,
  replayStop: (player: string) => `replay stop ${player}`,
  replayStatus: (player: string) => `replay status ${player}`,
  freeze: (player: string) => `freeze ${player}`,
  staffList: "stafflist",
  importPreview: "modl import litebans",
  importConfirm: (choices: string) => `modl import litebans confirm ${choices}`.trimEnd(),
  importSources: "modl import",
  importSourcePreview: (source: string) => `modl import ${source}`,
  importSourceConfirm: (source: string, choices: string) => `modl import ${source} confirm ${choices}`,
  importStatus: "modl import status",
  importCancel: "modl import cancel",
  proxyImport: "proxycmd modl import litebans",
  proxyModlVersion: "proxycmd modl",
  proxyModlStatus: "proxycmd modl status",
  reload: "bukkit:reload confirm",
  modlVersion: "modl",
  modlStatus: "modl status",
  modlReload: "modl reload",
  reloadServerFeatures: "modlserver reload",
  velocityPlayerList: "glist all",
} as const;

export const Endpoints = {
  health: "/actuator/health",
  panelHealth: "/v1/health",
  realtime: "/v1/realtime/ws",
  publicTickets: "/v1/public/tickets",
  publicMediaPresign: "/v1/public/media/presign",
  quickResponses: "/v1/panel/settings/quick-responses",
  setupStatus: "/v1/public/setup/status",
  setupClaim: "/v1/public/setup/claim",
  setupSignIn: "/v1/public/setup/sign-in",
  setupState: "/v1/panel/setup",
  setupStep: (step: string) => `/v1/panel/setup/steps/${encodeURIComponent(step)}`,
  setupPublicUrlCheck: "/v1/panel/setup/public-url/check",
  connectedServers: "/v1/panel/servers/connected",
  updates: "/v1/panel/updates",
  updatesCheck: "/v1/panel/updates/check",
  updatesDismiss: "/v1/panel/updates/dismiss",
  updatesInstall: "/v1/panel/updates/install",
  updatesRolloutCancel: "/v1/panel/updates/rollout/cancel",
  updatesRolloutContinue: "/v1/panel/updates/rollout/continue",
  updatesRolloutRetry: "/v1/panel/updates/rollout/retry",
  serverKeys: "/v1/panel/settings/server-keys",
  serverKey: (id: string) => `/v1/panel/settings/server-keys/${encodeURIComponent(id)}`,
  minecraftStartup: "/v2/minecraft/startup",
  minecraftCompatibility: "/v2/minecraft/compatibility",
  minecraftSyncV3: "/v3/minecraft/players/sync",
  publicAppeals: "/v1/public/appeals",
  publicAppealCodes: "/v1/public/appeals/codes",
  minecraftLoginCheck: "/v3/minecraft/players/login-check",
  minecraftJoin: "/v3/minecraft/players/join",
  minecraftVoiceClipUpload: "/v3/minecraft/voice-clips/upload",
  minecraftVoiceClipConfirm: (clipId: string) => `/v3/minecraft/voice-clips/${encodeURIComponent(clipId)}/confirm`,
  minecraftVoiceSegments: "/v3/minecraft/voice/segments",
  minecraftTicketEvidence: (ticketId: string) => `/v3/minecraft/tickets/${encodeURIComponent(ticketId)}/evidence`,
  minecraftDisconnect: "/v3/minecraft/players/disconnect",
  generalSettings: "/v1/panel/settings/general",
  playerAddressSettings: "/v1/panel/settings/player-addresses",
  webhookSettings: "/v1/panel/settings/webhooks",
  dataRetentionSettings: "/v1/panel/settings/data-retention",
  panelStaff: "/v1/panel/staff",
  panelPlayer: (uuid: string) => `/v1/panel/players/${encodeURIComponent(uuid)}`,
  minecraftCommandLogs: (uuid: string) => `/v1/minecraft/players/${encodeURIComponent(uuid)}/command-logs`,
  minecraftLinkedAccounts: (uuid: string) => `/v1/minecraft/players/${encodeURIComponent(uuid)}/linked-accounts`,
  mailSettings: "/v1/panel/settings/mail",
  mailTest: "/v1/panel/settings/mail/test",
  staffInvite: "/v1/panel/staff/invite",
  staffUsername: (email: string) => `/v1/panel/staff/${encodeURIComponent(email)}/username`,
  minecraftTicketClaim: (ticketId: string) => `/v1/minecraft/tickets/${encodeURIComponent(ticketId)}/claim`,
  sendEmailCode: "/v1/panel/auth/send-email-code",
  verifyEmailCode: "/v1/panel/auth/verify-email-code",
  profile: "/v1/panel/auth/me",
  ownProfile: "/v1/panel/auth/profile",
  ownPassword: "/v1/panel/auth/password",
  passwordLogin: "/v1/panel/auth/password/login",
  passwordReset: "/v1/panel/auth/password/reset",
  secondFactor: "/v1/panel/auth/sign-in/second-factor",
  security: "/v1/panel/auth/security",
  totp: "/v1/panel/auth/totp",
  totpConfirm: "/v1/panel/auth/totp/confirm",
  totpDisable: "/v1/panel/auth/totp/disable",
  passkeys: "/v1/panel/auth/webauthn/credentials",
  passkey: (id: string) => `/v1/panel/auth/webauthn/credentials/${encodeURIComponent(id)}`,
  logout: "/v1/panel/auth/logout",
  signInSettings: "/v1/panel/settings/sign-in",
  publicSettings: "/v1/public/settings",
  staffSecurity: "/v1/panel/staff-security",
  staffPasswordReset: (staffId: string) => `/v1/panel/staff-security/${encodeURIComponent(staffId)}/password-reset`,
  staffSecondFactorReset: (staffId: string) => `/v1/panel/staff-security/${encodeURIComponent(staffId)}/second-factor`,
  staffMember: (staffId: string) => `/v1/panel/staff/${encodeURIComponent(staffId)}`,
  invitationInspect: "/v1/public/staff/invitations/inspect",
  invitationAccept: "/v1/public/staff/invitations/accept",
  consumeLoginLink: "/v1/panel/auth/link",
  minecraftLink: "/v1/panel/account/minecraft-link",
  revealApiKey: "/v1/panel/settings/api-keys/panel/reveal",
  ticket: (id: string) => `/v1/panel/tickets/${encodeURIComponent(id)}`,
  importLatest: "/v1/minecraft/migration/jobs/latest",
  importFile: (id: string) => `/v1/minecraft/migration/jobs/${encodeURIComponent(id)}/file`,
  minecraftPlayer: (uuid: string) => `/v1/minecraft/players/${encodeURIComponent(uuid)}?punishmentLimit=50`,
  panelReplay: (id: string) => `/v1/panel/replays/${encodeURIComponent(id)}`,
  panelReplayFile: (id: string) => `/v1/panel/replays/${encodeURIComponent(id)}/file`,
  replayShares: (id: string) => `/v1/panel/replays/${encodeURIComponent(id)}/shares`,
  replayShare: (id: string, shareId: string) => `/v1/panel/replays/${encodeURIComponent(id)}/shares/${encodeURIComponent(shareId)}`,
  sharedReplay: (token: string) => `/v1/public/replays/shared/${encodeURIComponent(token)}`,
  sharedReplayFile: (token: string) => `/v1/public/replays/shared/${encodeURIComponent(token)}/file`,
  replaySettings: "/v1/panel/settings/replays",
  voiceChatSettings: "/v1/panel/settings/voice-chat",
  voiceChatDataFlow: "/v1/panel/settings/voice-chat/data-flow",
  voiceClip: (id: string) => `/v1/panel/voice-clips/${encodeURIComponent(id)}`,
  playerVoiceLogs: (uuid: string) => `/v1/panel/players/${encodeURIComponent(uuid)}/voice-logs`,
  playerVoiceExempt: (uuid: string) => `/v1/panel/players/${encodeURIComponent(uuid)}/voice-exempt`,
  auditLogs: "/v1/panel/logs?limit=100",
  punishmentTypes: "/v1/panel/settings/punishment-types",
  punishmentDefaults: "/v1/panel/settings/punishment-types/defaults",
  punishmentType: (ordinal: number) => `/v1/panel/settings/punishment-types/${ordinal}`,
  storageObject: (key: string) => `/v1/storage/objects/${key}`,
} as const;

export const LOGIN_LINK_URL = /https?:\/\/[^\s"'\\]+\/auth\/link#token=([A-Za-z0-9._~-]+)/;

export const LOGIN_LINK_TEXT = /^Open the panel$/;

export const ACCOUNT_LINKED = /^Your Minecraft account is now linked to your panel account\.$/;

export const SETUP_PAGE = "/setup";

export type SetupCodeKind = "setup" | "owner";

const OWNER_SIGN_IN_CODE = /owner sign-in code: /i;

export function setupCodeKind(text: string): SetupCodeKind {
  return OWNER_SIGN_IN_CODE.test(text) ? "owner" : "setup";
}

export const SETUP_CODE_FILE_NAME = "setup-code.txt";

export const PLUGIN_DATA_FOLDER_NAME = "data";

export const SetupCodeFiles = {
  plugin: `plugins/modl/${SETUP_CODE_FILE_NAME}`,
  standalone: SETUP_CODE_FILE_NAME,
} as const;

export const DataDirectories = {
  plugin: `plugins/modl/${PLUGIN_DATA_FOLDER_NAME}`,
  standalone: ".",
} as const;

export const SETUP_CODE_FILE_CODE = /code: ([A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4})/;
export const SETUP_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
export const SETUP_CODE_ATTEMPTS_PER_IP = 5;

export const SetupPhases = {
  unclaimed: "SETUP_PHASE_UNCLAIMED",
  ownerSignIn: "SETUP_PHASE_OWNER_SIGN_IN",
  ready: "SETUP_PHASE_READY",
} as const;

export type SetupPhase = (typeof SetupPhases)[keyof typeof SetupPhases];

export function isSetupPhase(value: string): value is SetupPhase {
  return Object.values(SetupPhases).some((phase) => phase === value);
}

export const SetupHosts = { plugin: "SETUP_HOST_PLUGIN", standalone: "SETUP_HOST_STANDALONE" } as const;

export const SettingsErrors = { serverNameManaged: "SERVER_NAME_MANAGED_BY_CONFIG", acknowledgementRequired: "ACKNOWLEDGEMENT_REQUIRED" } as const;

export const AuthErrors = { unauthenticated: "UNAUTHENTICATED" } as const;

export const SetupErrors = {
  codeInvalid: "SETUP_CODE_INVALID",
  codeLocked: "SETUP_CODE_LOCKED",
  codeExpired: "SETUP_CODE_EXPIRED",
  alreadyClaimed: "SETUP_ALREADY_CLAIMED",
  signInNotAvailable: "SETUP_SIGN_IN_NOT_AVAILABLE",
  stepNotSkippable: "SETUP_STEP_NOT_SKIPPABLE",
  stepOutOfOrder: "SETUP_STEP_OUT_OF_ORDER",
} as const;

export interface ReplaySettings {
  enabled: boolean;
  recordEveryPlayer: boolean;
  recordOnAnticheatFlag: boolean;
  anticheatIntegration: boolean;
  windowSeconds: number;
  radiusBlocks: number;
  memoryBudgetMb: number;
  anticheatName: string;
}

export const RECORD_EVERY_PLAYER: ReplaySettings = {
  enabled: true,
  recordEveryPlayer: true,
  recordOnAnticheatFlag: true,
  anticheatIntegration: false,
  windowSeconds: 60,
  radiusBlocks: 64,
  memoryBudgetMb: 64,
  anticheatName: "Anticheat",
};

export const ReplayErrors = {
  shareNotFound: "REPLAY_SHARE_NOT_FOUND",
  notChosen: "SETUP_REPLAYS_NOT_CHOSEN",
} as const;

export const MediaShareExpiries = { sevenDays: "MEDIA_SHARE_EXPIRY_SEVEN_DAYS" } as const;

export const REPLAY_FILE_MAGIC = "MODL";

export const SetupStepStatuses = {
  pending: "SETUP_STEP_STATUS_PENDING",
  done: "SETUP_STEP_STATUS_DONE",
} as const;

export const PublicUrlVerdicts = {
  reachable: "PUBLIC_URL_VERDICT_REACHABLE",
  unreachable: "PUBLIC_URL_VERDICT_UNREACHABLE",
  otherService: "PUBLIC_URL_VERDICT_OTHER_SERVICE",
  invalid: "PUBLIC_URL_VERDICT_INVALID",
} as const;

export const MailTestOutcomes = { connectFailed: "MAIL_TEST_OUTCOME_CONNECT_FAILED" } as const;

export const ConnectedPlatforms = {
  spigot: "SPIGOT",
  fabric: "FABRIC",
  neoforge: "NEOFORGE",
  forge: "FORGE",
  velocity: "VELOCITY",
  bungeecord: "BUNGEECORD",
} as const;

export type ConnectedPlatform = (typeof ConnectedPlatforms)[keyof typeof ConnectedPlatforms];

const PROXY_PLATFORMS: Record<Exclude<MinecraftKind, "paper">, ConnectedPlatform> = { velocity: ConnectedPlatforms.velocity, bungeecord: ConnectedPlatforms.bungeecord };

export function connectedPlatform(kind: MinecraftKind, gameServer: ConnectedPlatform): ConnectedPlatform {
  return kind === "paper" ? gameServer : PROXY_PLATFORMS[kind];
}

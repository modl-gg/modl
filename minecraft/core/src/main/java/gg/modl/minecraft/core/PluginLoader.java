package gg.modl.minecraft.core;

import org.jspecify.annotations.Nullable;
import revxrsal.commands.annotation.Command;
import revxrsal.commands.Lamp;
import revxrsal.commands.annotation.dynamic.Annotations;
import revxrsal.commands.annotation.list.AnnotationList;
import revxrsal.commands.command.CommandActor;
import revxrsal.commands.annotation.Named;
import revxrsal.commands.parameter.ParameterType;
import revxrsal.commands.parameter.StringParameterType;
import gg.modl.minecraft.api.PunishmentTypeClassifiers;
import gg.modl.minecraft.api.RegistryPunishmentTypeClassifier;
import gg.modl.minecraft.core.boot.BackendSession;
import gg.modl.minecraft.core.boot.CoreAvailability;
import gg.modl.minecraft.core.connection.PanelUrl;
import gg.modl.minecraft.core.evidence.EvidenceCaptureCoordinator;
import gg.modl.minecraft.core.voice.capture.VoiceCaptureLimiter;
import gg.modl.minecraft.core.chat.CommandInterceptService;
import gg.modl.minecraft.core.chat.CommandMatcher;
import gg.modl.minecraft.core.chat.PrivateMessageMatcher;
import gg.modl.minecraft.core.chat.ConfiguredRedaction;
import gg.modl.minecraft.core.chat.live.LiveChatRules;
import gg.modl.minecraft.core.config.ConfigManager;
import gg.modl.minecraft.core.config.ConfigurationReload;
import gg.modl.minecraft.core.config.RuntimeConfigSource;
import gg.modl.minecraft.core.cache.Cache;
import gg.modl.minecraft.core.cache.CachedProfile;
import gg.modl.minecraft.core.cache.CachedProfileRegistry;
import gg.modl.minecraft.core.mute.ChatMuteRoster;
import gg.modl.minecraft.core.mute.LedgerChatMuteFeed;
import gg.modl.minecraft.core.mute.MuteLedger;
import gg.modl.minecraft.core.mute.MuteLedgers;
import gg.modl.minecraft.core.voice.LedgerVoiceRosterFeed;
import gg.modl.minecraft.core.voice.VoiceMuteRoster;
import gg.modl.minecraft.core.command.staff.AltsCommand;
import gg.modl.minecraft.core.command.staff.ChatCommand;
import gg.modl.minecraft.core.command.staff.ChatLogsCommand;
import gg.modl.minecraft.core.command.staff.CommandLogsCommand;
import gg.modl.minecraft.core.command.staff.FreezeCommand;
import gg.modl.minecraft.core.command.staff.HistoryCommand;
import gg.modl.minecraft.core.command.staff.InspectCommand;
import gg.modl.minecraft.core.command.staff.InterceptNetworkChatCommand;
import gg.modl.minecraft.core.command.staff.LocalChatCommand;
import gg.modl.minecraft.core.command.modl.ModlHelpCommand;
import gg.modl.minecraft.core.command.modl.ModlPanelCommand;
import gg.modl.minecraft.core.command.modl.ModlImportCommand;
import gg.modl.minecraft.core.command.modl.ModlStatusCommand;
import gg.modl.minecraft.core.command.modl.ModlReloadCommand;
import gg.modl.minecraft.core.command.staff.NotesCommand;
import gg.modl.minecraft.core.command.punishment.PunishmentActionCommand;
import gg.modl.minecraft.core.command.staff.ReportsCommand;
import gg.modl.minecraft.core.command.staff.StaffChatCommand;
import gg.modl.minecraft.core.command.staff.StaffChatToggle;
import gg.modl.minecraft.core.command.staff.StaffCommand;
import gg.modl.minecraft.core.command.staff.StaffListCommand;
import gg.modl.minecraft.core.command.staff.StaffModeCommand;
import gg.modl.minecraft.core.command.staff.ReplayCommand;
import gg.modl.minecraft.core.command.staff.TargetCommand;
import gg.modl.minecraft.core.command.staff.VoiceClipCommand;
import gg.modl.minecraft.core.command.CommandOriginPolicy;
import gg.modl.minecraft.core.command.CommandRoots;
import gg.modl.minecraft.core.command.CommandSourceSettings;
import gg.modl.minecraft.core.command.ConfiguredCommandAliases;
import gg.modl.minecraft.core.command.ConsumeRemaining;
import gg.modl.minecraft.core.command.NetworkConsoleRun;
import gg.modl.minecraft.core.command.CommandSuggestions;
import gg.modl.minecraft.core.command.PlayerQuerySuggestions;
import gg.modl.minecraft.core.command.error.CommandErrorLocalization;
import gg.modl.minecraft.core.command.player.ApplyCommand;
import gg.modl.minecraft.core.command.player.BugReportCommand;
import gg.modl.minecraft.core.command.player.ChatReportCommand;
import gg.modl.minecraft.core.command.player.ClaimTicketCommand;
import gg.modl.minecraft.core.command.player.HackReportCommand;
import gg.modl.minecraft.core.command.player.ReportCommand;
import gg.modl.minecraft.core.command.player.SupportCommand;
import gg.modl.minecraft.core.ticket.TicketService;
import gg.modl.minecraft.core.command.staff.VanishCommand;
import gg.modl.minecraft.core.command.staff.VerifyCommand;
import gg.modl.minecraft.core.command.staff.WatchPlayerCommand;
import gg.modl.minecraft.core.command.player.IAmMutedCommand;
import gg.modl.minecraft.core.command.player.StandingCommand;
import gg.modl.minecraft.core.command.punishment.BanCommand;
import gg.modl.minecraft.core.command.punishment.BlacklistCommand;
import gg.modl.minecraft.core.command.punishment.KickCommand;
import gg.modl.minecraft.core.command.punishment.MuteCommand;
import gg.modl.minecraft.core.command.punishment.PardonCommand;
import gg.modl.minecraft.core.command.punishment.PunishCommand;
import gg.modl.minecraft.core.command.punishment.UnbanCommand;
import gg.modl.minecraft.core.command.punishment.UnmuteCommand;
import gg.modl.minecraft.core.command.punishment.WarnCommand;
import gg.modl.minecraft.core.chat.ChatInputManager;
import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.network.CommandRootRegistry;
import gg.modl.minecraft.core.network.LocalMemberActionSender;
import gg.modl.minecraft.core.network.MemberActionExecutor;
import gg.modl.minecraft.core.network.ModerationPublisher;
import gg.modl.minecraft.core.network.ModerationSessionService;
import gg.modl.minecraft.core.network.ModlConsoleCommandResult;
import gg.modl.minecraft.core.network.NetworkAvailability;
import gg.modl.minecraft.core.network.SwitchableNetworkAvailability;
import gg.modl.minecraft.core.staff.action.FreezeActions;
import gg.modl.minecraft.core.staff.action.HackReportActions;
import gg.modl.minecraft.core.staff.action.InspectActions;
import gg.modl.minecraft.core.staff.action.StaffActionContext;
import gg.modl.minecraft.core.staff.action.StaffActionGate;
import gg.modl.minecraft.core.staff.action.StaffMenuActions;
import gg.modl.minecraft.core.staff.action.StaffModeActions;
import gg.modl.minecraft.core.staff.action.StaffSessionRevocation;
import gg.modl.minecraft.core.staff.action.TargetActions;
import gg.modl.minecraft.core.staff.action.VanishActions;
import gg.modl.minecraft.core.chat.ChatCommandLogPolicy;
import gg.modl.minecraft.core.chat.ChatCommandLogService;
import gg.modl.minecraft.core.chat.ChatManagementService;
import gg.modl.minecraft.core.chat.ChatMessageCache;
import gg.modl.minecraft.core.chat.NetworkChatInterceptService;
import gg.modl.minecraft.core.staff.Staff2faService;
import gg.modl.minecraft.core.chat.StaffChatService;
import gg.modl.minecraft.core.selfupdate.UpdateNotice;
import gg.modl.minecraft.core.menu.item.SkinTextureCache;
import gg.modl.minecraft.core.util.Java8Collections;
import gg.modl.minecraft.core.imports.ImportSourceCatalog;
import gg.modl.minecraft.core.imports.Imports;
import gg.modl.minecraft.core.imports.source.SourceContext;
import gg.modl.minecraft.core.imports.sql.DriverLibraries;
import gg.modl.minecraft.core.imports.sql.JdbcConnections;
import gg.modl.minecraft.core.locale.DateFormatter;
import gg.modl.minecraft.core.staff.StaffAudiences;
import gg.modl.minecraft.core.staff.StaffPermissionService;
import gg.modl.minecraft.core.chat.ChatService;
import gg.modl.minecraft.core.integration.mojang.MojangProfiles;
import gg.modl.minecraft.core.login.Admissions;
import gg.modl.minecraft.core.login.ForwardedAddressNotice;
import gg.modl.minecraft.core.login.LoginSkins;
import gg.modl.minecraft.core.player.PlayerLookupService;
import gg.modl.minecraft.core.player.PlayerName;
import gg.modl.minecraft.core.command.PlayerTargets;
import gg.modl.minecraft.core.locale.ConfiguredLocale;
import gg.modl.minecraft.core.punishment.PunishmentTypeParser;
import gg.modl.minecraft.core.punishment.PunishmentActionMessageService;
import gg.modl.minecraft.core.punishment.PunishmentMessageService;
import gg.modl.minecraft.core.punishment.PunishmentTypeCacheManager;
import lombok.AccessLevel;
import lombok.Getter;
import gg.modl.minecraft.core.command.AsyncCommandExecutor;
import gg.modl.minecraft.core.command.CommandAccessPolicy;

import gg.modl.redaction.CredentialCommandRedactor;
import java.lang.annotation.Annotation;
import java.lang.reflect.Type;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import gg.modl.minecraft.core.sync.SyncService;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.minecraft.core.util.TeardownStack;

public class PluginLoader {
    private static final String TARGET_ALIAS_KEY = "target";

    @Getter private final Lamp<? extends CommandActor> lamp;
    @Getter private final HttpClientHolder httpClientHolder;
    @Getter private final CachedProfileRegistry cachedProfileRegistry;
    @Getter private final VoiceMuteRoster voiceMuteRoster;
    @Getter private final ChatMuteRoster chatMuteRoster = new ChatMuteRoster();
    @Getter private final Cache cache;
    @Getter private final LocaleManager localeManager;
    @Getter private final Admissions admissions = new Admissions();
    @Getter private final LoginSkins loginSkins;
    @Getter private final ForwardedAddressNotice forwardedAddressNotice;
    @Getter private final AsyncCommandExecutor asyncCommandExecutor;
    @Getter private final PluginLogger logger;
    @Getter private final ConfigManager configManager;
    @Getter private final Staff2faService staff2faService;
    @Getter private final ChatCommandLogService chatCommandLogService;
    @Getter private final CommandInterceptService commandInterceptService;
    @Getter private final LiveChatRules liveChatRules = new LiveChatRules();
    @Getter private final ModerationSessionService moderation;
    @Getter private final ModerationPublisher moderationPublisher;
    @Getter private final SwitchableNetworkAvailability networkAvailability;
    @Getter private final MemberActionExecutor memberActionExecutor;
    @Getter private final LocalMemberActionSender localMemberActionSender;
    @Getter private final boolean debugMode;
    @Getter private final PunishmentMessageService punishmentMessageService;
    @Getter private final PunishmentTypeCacheManager punishmentTypeCacheManager;
    @Getter private final ChatService chatService;
    @Getter private final StaffPermissionService staffPermissionService;
    @Getter private final StaffAudiences staffAudiences;
    @Getter private final PanelUrl panelUrl;
    @Getter(AccessLevel.PACKAGE)
    private final Platform platform;
    @Getter(AccessLevel.PACKAGE)
    private final ConnectedImportBackend importBackend;
    @Getter(AccessLevel.PACKAGE)
    private final PluginServices pluginServices;
    private final Path dataDirectory;
    private final ConfiguredCommandAliases commandAliases;
    private final CommandOriginPolicy commandOriginPolicy;
    private final Imports imports;
    private final PluginConfiguration.UpdateCheckerConfig updateCheckerConfig;
    private final UpdateNotice updateNotice;
    private final RegistryPunishmentTypeClassifier punishmentTypeClassifier;
    private final CommandRootRegistry.Builder commandRoots;
    private final TeardownStack teardown;
    private volatile Runnable punishmentTypeRefresh = () -> {};
    private boolean connected;

    public static PluginLoader create(Platform platform, Path dataDirectory, ChatMessageCache chatMessageCache,
                                      CoreAvailability availability, DriverLibraries driverLibraries, boolean debugMode,
                                      boolean queryMojang) {
        TeardownStack teardown = new TeardownStack(platform.getLogger());
        try {
            return new PluginLoader(teardown, platform, dataDirectory, chatMessageCache, availability, driverLibraries,
                    debugMode, queryMojang);
        } catch (RuntimeException | Error failure) {
            teardown.unwind();
            throw failure;
        }
    }

    private PluginLoader(TeardownStack teardown, Platform platform, Path dataDirectory, ChatMessageCache chatMessageCache,
                         CoreAvailability availability, DriverLibraries driverLibraries, boolean debugMode,
                         boolean queryMojang) {
        this.teardown = teardown;
        teardown.pushFinal("stop the shared lookup executors", PluginLoader::shutdownSharedExecutors);
        this.platform = platform;
        this.dataDirectory = dataDirectory;
        this.panelUrl = PanelUrl.unresolved();
        this.debugMode = debugMode;
        this.asyncCommandExecutor = new AsyncCommandExecutor(platform.getLogger());
        teardown.push("stop the async command executor", asyncCommandExecutor::shutdown);
        PluginLogger startupLogger = platform.getLogger();
        MuteLedgers muteLedgers = MuteLedgers.started(failure -> startupLogger.warning("A mute change could not be applied: " + failure));
        teardown.push("stop the mute expiry clock", muteLedgers::close);
        voiceMuteRoster = new VoiceMuteRoster(failure ->
                startupLogger.warning("[voice] A mute change could not be applied to voice chat: " + failure));
        cachedProfileRegistry = new CachedProfileRegistry(muteLedgers);
        teardown.push("stop feeding the voice mute roster", muteLedgers.listen(new LedgerVoiceRosterFeed(voiceMuteRoster,
                PluginLoader.ledgerLookup(cachedProfileRegistry))));
        teardown.push("stop feeding the chat mute roster", muteLedgers.listen(new LedgerChatMuteFeed(chatMuteRoster,
                PluginLoader.ledgerLookup(cachedProfileRegistry))));
        cache = new Cache(cachedProfileRegistry);

        this.configManager = new ConfigManager(dataDirectory, platform.getLogger());
        cache.setPunishmentTypeItems(configManager.getPunishmentTypeItems());
        this.httpClientHolder = new HttpClientHolder();
        this.logger = platform.getLogger();
        this.loginSkins = new LoginSkins(uuid -> MojangProfiles.client().get(uuid));
        this.forwardedAddressNotice = new ForwardedAddressNotice(logger);

        RuntimeConfigSource runtimeConfigSource = configManager.getRuntimeConfigSource();
        Map<String, Object> configYml = runtimeConfigSource.root();
        String configuredLocale = PluginConfiguration.readLocaleFromConfig(configYml, logger);

        this.localeManager = ConfiguredLocale.load(dataDirectory, configuredLocale, logger);
        applyLocaleConfig(configYml, logger);
        this.punishmentMessageService = new PunishmentMessageService(this.localeManager, panelUrl);

        this.importBackend = new ConnectedImportBackend(httpClientHolder);
        JdbcConnections importConnections = new JdbcConnections(driverLibraries, Imports.nativeFolder(dataDirectory.toAbsolutePath()));
        teardown.push("release the import database drivers", importConnections::close);
        this.imports = createImports(importConnections);
        teardown.push("stop the import", imports::shutdown);

        this.staff2faService = new Staff2faService(cachedProfileRegistry, configManager.getStaff2faConfig());
        this.chatCommandLogService = new ChatCommandLogService();

        this.commandAliases = new ConfiguredCommandAliases(PluginConfiguration.loadCommandAliases(configYml, logger));
        this.localeManager.setCommandNames(commandAliases::nameOf);
        PunishmentActionMessageService punishmentActionMessageService = new PunishmentActionMessageService(
                platform, this.localeManager, commandAliases.primaryAlias("punishment_action"));

        this.updateCheckerConfig = PluginConfiguration.loadUpdateCheckerConfig(configYml, logger);
        this.updateNotice = new UpdateNotice(logger);

        PlayerLookupService playerLookup = new PlayerLookupService(platform, httpClientHolder,
                asyncCommandExecutor::executeOrReject, queryMojang);
        this.moderation = new ModerationSessionService();
        applyStaffModeSettings();
        PlayerTargets playerTargets = new PlayerTargets(playerLookup, platform, this.localeManager, moderation);

        StaffChatService staffChatService = new StaffChatService(cachedProfileRegistry);
        ChatManagementService chatManagementService = new ChatManagementService(cache.getCooldowns());
        NetworkChatInterceptService networkChatInterceptService = new NetworkChatInterceptService(cachedProfileRegistry);
        this.commandInterceptService = new CommandInterceptService(cache, moderation, this.localeManager,
                this.punishmentMessageService, CommandMatcher.none(), liveChatRules);
        this.commandOriginPolicy = new CommandOriginPolicy(CommandSourceSettings.NONE);
        applyChatAndCommandSettings(configYml);
        this.moderationPublisher = ModerationPublisher.start(moderation::snapshot, logger);
        teardown.push("stop the moderation publisher", moderationPublisher::stop);
        moderation.addChangeListener(moderationPublisher::changed);
        this.networkAvailability = new SwitchableNetworkAvailability(
                platform.hostsNetworkMembers() ? NetworkAvailability.NOWHERE : NetworkAvailability.EVERYWHERE);
        ChatInputManager chatInputManager = new ChatInputManager(platform, this.localeManager);

        StaffActionGate staffActionGate = new StaffActionGate(availability, cache, this.localeManager,
                this.staff2faService, commandOriginPolicy);
        StaffActionContext staffActions = new StaffActionContext(platform, cache, this.localeManager, moderation);
        StaffModeActions staffModeActions = new StaffModeActions(staffActions,
                () -> configManager.getStaffModeSettings().isVanishOnEnable());
        TargetActions targetActions = new TargetActions(staffActions, staffModeActions);
        VanishActions vanishActions = new VanishActions(staffActions);
        StaffSessionRevocation staffSessionRevocation = new StaffSessionRevocation(staffActions, staffActionGate,
                staffModeActions, vanishActions);
        this.staffPermissionService = new StaffPermissionService(httpClientHolder, cache, logger, debugMode,
                staffSessionRevocation::endUnauthorizedSessions);

        ConfigurationReload configurationReload = new ConfigurationReload(asyncCommandExecutor::executeOrReject,
                this.localeManager, () -> punishmentTypeRefresh.run(), this::reloadRuntimeConfiguration);
        EvidenceCaptureCoordinator evidenceCaptures = new EvidenceCaptureCoordinator(
                (ticketId, kind, mediaIds) -> httpClientHolder.getClient().attachEvidence(ticketId, kind, mediaIds),
                platform.getLogger());
        teardown.push("stop waiting for report evidence", evidenceCaptures::close);
        this.punishmentTypeCacheManager = new PunishmentTypeCacheManager();
        this.pluginServices = new PluginServices(cache, this.localeManager, this.staff2faService,
                staffActionGate, targetActions, chatInputManager,
                this.punishmentMessageService, punishmentActionMessageService, punishmentTypeCacheManager, panelUrl,
                configManager, configurationReload, evidenceCaptures, new VoiceCaptureLimiter(System::currentTimeMillis));
        PluginServices.install(pluginServices);
        teardown.pushFinal("uninstall the plugin services", () -> PluginServices.uninstall(pluginServices));
        platform.setStaffAudience(pluginServices);
        this.staffAudiences = new StaffAudiences(pluginServices, cache);

        CommandAccessPolicy accessPolicy = new CommandAccessPolicy(staffActionGate);
        this.commandRoots = CommandRootRegistry.builder(commandAliases);

        this.lamp = platform.buildLamp(builder -> {
            CommandErrorLocalization.install(builder, localeManager, logger, platform::describeCommandErrors);
            builder.annotationReplacer(Command.class, (element, annotation) ->
                remapCommandAnnotation(annotation, commandAliases));
            accessPolicy.install(builder);
            new CommandSuggestions(accessPolicy).install(builder);
            builder.suggestionProviders(suggestionProviders -> suggestionProviders.addProviderFactoryLast((type, annotations, lamp) -> {
                if (type == PlayerName.class) return PlayerQuerySuggestions.onlinePlayerNames(platform, moderation);

                if (!(type instanceof Class) || type != String.class) {
                    return null;
                }

                Named named = annotations.get(Named.class);
                if (named != null && ModlImportCommand.SOURCE_PARAMETER.equals(named.value())) {
                    return context -> imports.detectedSources();
                }
                if (named == null || !"player".equals(named.value())) {
                    return null;
                }

                return PlayerQuerySuggestions.onlinePlayerNames(platform, moderation);
            }));
            builder.parameterTypes(types -> {
                types.addParameterTypeFactory(new ParameterType.Factory<CommandActor>() {
                    @Override
                    public <T> @Nullable ParameterType<CommandActor, T> create(Type type, AnnotationList annotations, Lamp<CommandActor> lamp) {
                        if (!(type instanceof Class) || type != String.class) return null;
                        if (!annotations.contains(ConsumeRemaining.class)) return null;
                        @SuppressWarnings("unchecked")
                        ParameterType<CommandActor, T> greedyString = (ParameterType<CommandActor, T>) StringParameterType.greedy();
                        return greedyString;
                    }
                });
                types.addParameterType(PlayerName.class, (input, context) -> {
                    accessPolicy.requireRunning();
                    PlayerName name = PlayerName.parse(input.readString());
                    if (name == null) throw CommandAccessPolicy.deny(localeManager.text("general.player_not_found"));
                    return name;
                });
            });
        });
        teardown.push("unregister the commands", () -> platform.unregisterCommands(lamp));

        RegistryPunishmentTypeClassifier classifier = new RegistryPunishmentTypeClassifier();
        this.punishmentTypeClassifier = classifier;
        PunishmentTypeClassifiers.install(classifier);
        teardown.pushFinal("uninstall the punishment type classifier",
                () -> PunishmentTypeClassifiers.uninstall(classifier));
        registerIfEnabled(new PunishCommand(httpClientHolder, platform, cache, this.localeManager,
                playerTargets, staffActionGate, punishmentTypeCacheManager));

        registerIfEnabled(new ModlHelpCommand(accessPolicy, lamp, cache, this.localeManager,
                commandAliases, punishmentTypeCacheManager));
        registerIfEnabled(new ModlImportCommand(imports));
        registerIfEnabled(new ModlStatusCommand(platform, httpClientHolder, availability, panelUrl,
                this.localeManager));
        registerIfEnabled(new ModlReloadCommand(configurationReload));
        registerIfEnabled(new ModlPanelCommand(platform, httpClientHolder, this.localeManager,
                configManager, this.staffPermissionService));
        registerIfEnabled(new BanCommand(httpClientHolder, platform, cache, this.localeManager,
                playerTargets));
        registerIfEnabled(new MuteCommand(httpClientHolder, platform, cache, this.localeManager,
                playerTargets));
        registerIfEnabled(new KickCommand(httpClientHolder, platform, cache, this.localeManager,
                playerTargets));
        registerIfEnabled(new BlacklistCommand(httpClientHolder, platform, cache, this.localeManager,
                playerTargets));
        registerIfEnabled(new PardonCommand(httpClientHolder, platform, cache, this.localeManager));
        registerIfEnabled(new UnbanCommand(httpClientHolder, platform, cache, this.localeManager));
        registerIfEnabled(new UnmuteCommand(httpClientHolder, platform, cache, this.localeManager));
        registerIfEnabled(new WarnCommand(httpClientHolder, platform, cache, this.localeManager,
                staffAudiences, playerTargets));
        registerIfEnabled(new WatchPlayerCommand(httpClientHolder, platform, this.localeManager,
                playerTargets, commandAliases.nameOf(WatchPlayerCommand.ALIAS_KEY)));
        registerIfEnabled(new VoiceClipCommand(httpClientHolder, platform, this.localeManager,
                playerTargets, commandAliases.nameOf(VoiceClipCommand.ALIAS_KEY)));
        registerIfEnabled(new IAmMutedCommand(platform, cache, this.localeManager, playerTargets));
        registerIfEnabled(new StandingCommand(httpClientHolder, platform, this.localeManager, configManager, cache));

        TicketService ticketService = new TicketService(cache.getCooldowns(), httpClientHolder, platform,
                this.localeManager);
        pluginServices.setTicketService(ticketService);
        registerIfEnabled(new ReportCommand(asyncCommandExecutor, platform, httpClientHolder,
                this.localeManager, chatMessageCache, ticketService, configManager, playerTargets));
        registerIfEnabled(new ChatReportCommand(platform, this.localeManager, chatMessageCache,
                ticketService, playerTargets));
        HackReportActions hackReportActions = new HackReportActions(staffActions, ticketService, PluginServices::replay,
                evidenceCaptures);
        registerIfEnabled(new HackReportCommand(hackReportActions, playerTargets));
        registerIfEnabled(new ApplyCommand(ticketService));
        registerIfEnabled(new BugReportCommand(ticketService));
        registerIfEnabled(new SupportCommand(ticketService));
        registerIfEnabled(new ClaimTicketCommand(platform, httpClientHolder, this.localeManager, ticketService, cache));

        InspectActions inspectActions = new InspectActions(staffActions, httpClientHolder);
        InspectCommand inspectCommand = new InspectCommand(httpClientHolder, platform, cache, this.localeManager, panelUrl,
                this.punishmentTypeCacheManager, inspectActions);
        registerIfEnabled(inspectCommand);
        StaffMenuActions staffMenuActions = new StaffMenuActions(staffActions, asyncCommandExecutor, httpClientHolder,
                panelUrl);
        registerIfEnabled(new StaffCommand(staffMenuActions));
        HistoryCommand historyCommand = new HistoryCommand(httpClientHolder, platform, cache, this.localeManager, this.punishmentTypeCacheManager);
        registerIfEnabled(historyCommand);
        registerIfEnabled(new AltsCommand(httpClientHolder, platform, cache, this.localeManager));
        registerIfEnabled(new NotesCommand(httpClientHolder, platform, cache, this.localeManager));
        registerIfEnabled(new ReportsCommand(httpClientHolder, platform, cache, this.localeManager, panelUrl,
                staffActionGate));
        registerIfEnabled(new PunishmentActionCommand(httpClientHolder, platform, cache, this.localeManager, panelUrl));

        this.chatService = new ChatService(platform, cache, this.localeManager, chatMessageCache,
                staffChatService, configManager.getStaffChatConfig(), chatManagementService,
                moderation, chatCommandLogService, networkChatInterceptService, this.punishmentMessageService,
                staffActionGate, chatInputManager, liveChatRules);

        StaffChatToggle staffChatToggle = new StaffChatToggle(staffChatService, configManager.getStaffChatConfig(),
                this.localeManager);
        registerIfEnabled(new StaffChatCommand(platform, cache, this.localeManager,
                configManager.getStaffChatConfig(), staffChatToggle));
        registerIfEnabled(new LocalChatCommand(platform, chatService, this.localeManager, staffChatService));
        registerIfEnabled(new ChatCommand(platform, cache, this.localeManager, staffChatToggle,
                chatManagementService, configManager.getChatManagementConfig()));
        registerIfEnabled(new StaffListCommand(platform, cache, this.localeManager, moderation, httpClientHolder, panelUrl));
        registerIfEnabled(new VerifyCommand(platform, this.localeManager, staff2faService, httpClientHolder));
        registerIfEnabled(new InterceptNetworkChatCommand(networkChatInterceptService, this.localeManager));
        registerIfEnabled(new ChatLogsCommand(httpClientHolder, chatCommandLogService, this.localeManager));
        registerIfEnabled(new CommandLogsCommand(httpClientHolder, chatCommandLogService, this.localeManager));
        FreezeActions freezeActions = new FreezeActions(staffActions, networkAvailability);
        registerIfEnabled(new FreezeCommand(freezeActions, playerTargets));
        registerIfEnabled(new StaffModeCommand(staffModeActions));
        registerIfEnabled(new VanishCommand(vanishActions));
        registerIfEnabled(new TargetCommand(targetActions, this.localeManager, playerTargets));
        registerIfEnabled(new ReplayCommand(platform, this.localeManager, panelUrl));

        CommandRootRegistry registeredRoots = commandRoots.build();
        registeredRoots.aliases().forEach(asyncCommandExecutor::registerAsyncAlias);
        platform.finalizeLampRegistration(lamp);

        this.memberActionExecutor = MemberActionExecutor.builder()
                .asyncExecutor(asyncCommandExecutor::executeOrReject)
                .platform(platform)
                .localeManager(this.localeManager)
                .moderation(moderation)
                .commandRoots(registeredRoots)
                .gate(staffActionGate)
                .consoleCommands(this::dispatchModlConsoleCommand)
                .logger(logger)
                .freezeActions(freezeActions)
                .vanishActions(vanishActions)
                .targetActions(targetActions)
                .staffMenuActions(staffMenuActions)
                .inspectActions(inspectActions)
                .hackReportActions(hackReportActions)
                .staffModeActions(staffModeActions)
                .build();
        this.localMemberActionSender = new LocalMemberActionSender(memberActionExecutor, platform::getServerName);
    }

    private static Collection<Annotation> remapCommandAnnotation(Command annotation, ConfiguredCommandAliases commandAliases) {
        String[] remappedValues = commandAliases.resolveCommandValues(annotation.value());
        if (Arrays.equals(annotation.value(), remappedValues)) return Collections.singletonList(annotation);
        if (remappedValues.length == 0) throw new IllegalStateException("Every alias of " + Arrays.toString(annotation.value())
                + " is disabled while its command class is registered for another root; declare one root per command class");
        return Collections.singletonList(Annotations.create(Command.class, "value", remappedValues));
    }

    private void registerIfEnabled(Object command) {
        String[] roots = CommandRoots.declaredBy(command.getClass());
        if (!commandAliases.anyEnabled(roots)) return;
        lamp.register(command);
        commandRoots.registered(roots);
    }

    @Nullable String targetCommand() {
        return commandAliases.primaryAlias(TARGET_ALIAS_KEY);
    }

    public ModlConsoleCommandResult dispatchModlConsoleCommand(String commandLine) {
        NetworkConsoleRun run = new NetworkConsoleRun();
        dispatchAs(lamp, platform.networkConsoleActor(lamp, run), commandLine);
        return run.isRefused() ? ModlConsoleCommandResult.REFUSED : ModlConsoleCommandResult.RAN;
    }

    @SuppressWarnings("unchecked")
    private static <A extends CommandActor> void dispatchAs(Lamp<A> lamp, CommandActor actor, String commandLine) {
        lamp.dispatch((A) actor, commandLine);
    }

    private Imports createImports(JdbcConnections connections) {
        Path dataFolder = dataDirectory.toAbsolutePath();
        Path pluginsFolder = dataFolder.getParent();
        SourceContext context = SourceContext.builder()
                .pluginsFolder(pluginsFolder != null ? pluginsFolder : dataFolder)
                .serverRoot(Paths.get("").toAbsolutePath())
                .offlineUuids(platform::assignsOfflineUuids)
                .scratch(Imports.scratchFolder(dataFolder))
                .connections(connections)
                .pluginEnabled(platform::isPluginEnabled)
                .clock(System::currentTimeMillis)
                .logger(logger)
                .build();
        return Imports.builder()
                .sources(ImportSourceCatalog.of(context))
                .backend(importBackend)
                .localeManager(localeManager)
                .console(message -> platform.runOnMainThread(() -> platform.log(message)))
                .logger(logger)
                .dataFolder(dataDirectory)
                .serverName(this::importingServerName)
                .build();
    }

    private String importingServerName() {
        String name = platform.getServerName();
        return name == null || name.trim().isEmpty() ? PluginConfiguration.defaultServerName() : name;
    }

    private void applyLocaleConfig(Map<String, Object> config, PluginLogger logger) {
        Map<String, Object> localeConfig = PluginConfiguration.localeConfig(config, logger);
        this.localeManager.setConfigValues(localeConfig);
        this.localeManager.applyDateFormat(DateFormatter.configured(stringOrNull(localeConfig.get("date_format")),
                stringOrNull(localeConfig.get("timezone")), logger));
    }

    private static @Nullable String stringOrNull(@Nullable Object value) {
        return value instanceof String ? (String) value : null;
    }

    public synchronized BackendServices connect(BackendSession session, Consumer<BackendServices> wiring) {
        if (connected) throw new IllegalStateException("modl is already connected to its server");
        BackendServices services = BackendServices.create(this, session);
        try {
            wiring.accept(services);
            services.start();
        } catch (RuntimeException | Error failure) {
            services.shutdown();
            throw failure;
        }
        connected = true;
        teardown.push("disconnect from the modl server", services::shutdown);
        teardown.push("stop the import", imports::shutdown);
        imports.resumeInterrupted();
        updateNotice.announceOnce(session.getStartup(), updateCheckerConfig.enabled, updateCheckerConfig.install);
        return services;
    }

    void loadServerState(SyncService syncService) {
        syncService.addPunishmentTypesListener(types -> PunishmentTypeParser.populate(punishmentTypeClassifier, types));
        syncService.addPunishmentTypesListener(punishmentTypeCacheManager::update);
        punishmentTypeRefresh = syncService::refreshPunishmentTypesNow;
        syncService.refreshPunishmentTypesNow();
        syncService.refreshStaffPermissionsNow();
    }

    public void shutdown() {
        teardown.unwind();
    }

    private static void shutdownSharedExecutors() {
        MojangProfiles.shutdown();
        SkinTextureCache.shutdown();
        Java8Collections.shutdown();
    }

    private void reloadRuntimeConfiguration() {
        configManager.reloadAll();
        cache.setPunishmentTypeItems(configManager.getPunishmentTypeItems());
        Map<String, Object> freshConfig = configManager.getRuntimeConfigSource().root();
        applyChatAndCommandSettings(freshConfig);
        applyStaffModeSettings();
    }

    private void applyStaffModeSettings() {
        moderation.hideVanishedDeaths(configManager.getStaffModeSettings().isHideVanishedDeaths());
    }

    private void applyChatAndCommandSettings(Map<String, Object> config) {
        CredentialCommandRedactor redactor = ConfiguredRedaction.redactor(
                commandAliases, PluginConfiguration.loadRedactedCommands(config, logger), platform::commandNames);
        chatCommandLogService.setCommandRedactor(redactor);
        PrivateMessageMatcher privateMessages = PrivateMessageMatcher.of(
                PluginConfiguration.loadPrivateMessageCommands(config, logger), platform::commandNames);
        chatCommandLogService.setPrivateMessages(privateMessages);
        commandInterceptService.setPrivateMessages(privateMessages);
        PluginConfiguration.LoggingConfig logging = PluginConfiguration.loadLoggingConfig(config, logger);
        chatCommandLogService.setPolicy(new ChatCommandLogPolicy(logging.chat, logging.commands,
                commandMatcher(logging.neverLoggedCommands)));
        List<String> mutedCommands = PluginConfiguration.loadMutedCommands(config, logger);
        commandInterceptService.setMutedCommands(commandMatcher(mutedCommands));
        chatMuteRoster.useMutedCommands(mutedCommands);
        CommandSourceSettings commandSources = PluginConfiguration.loadCommandSources(config, logger);
        commandOriginPolicy.apply(commandSources);
        announceCommandBlockLimitation(commandSources);
    }

    private void announceCommandBlockLimitation(CommandSourceSettings commandSources) {
        if (!commandSources.isCommandBlocks()) return;
        String limitation = platform.commandBlockLimitation();
        if (limitation != null) logger.warning(limitation);
    }

    private CommandMatcher commandMatcher(Collection<String> commands) {
        return CommandMatcher.of(commands, platform::commandNames);
    }

    private static Function<UUID, @Nullable MuteLedger> ledgerLookup(CachedProfileRegistry registry) {
        return player -> {
            CachedProfile profile = registry.getProfile(player);
            return profile == null ? null : profile.mutes();
        };
    }
}


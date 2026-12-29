package gg.modl.minecraft.core;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.request.PlayerNameRequest;
import gg.modl.minecraft.api.http.response.PlayerNameResponse;
import gg.modl.minecraft.core.imports.sql.LoadedDriverLibraries;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import gg.modl.minecraft.core.boot.CoreState;
import gg.modl.minecraft.core.boot.TestBackendSessions;
import gg.modl.minecraft.core.command.CommandOrigin;
import gg.modl.minecraft.api.http.response.PunishmentTypesResponse;
import gg.modl.minecraft.core.chat.ChatMessageCache;
import gg.modl.minecraft.core.sync.SyncService;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.support.TempConfigs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import revxrsal.commands.Lamp;
import revxrsal.commands.brigadier.BrigadierConverter;
import revxrsal.commands.brigadier.BrigadierParser;
import revxrsal.commands.brigadier.types.ArgumentTypes;
import revxrsal.commands.command.CommandActor;
import revxrsal.commands.command.ExecutableCommand;
import revxrsal.commands.node.ParameterNode;
import gg.modl.minecraft.core.command.AsyncCommandExecutor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;
import static java.util.Collections.singletonList;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class PluginLoaderCommandsTest {
    private static final List<String> CORE_ROOTS = Arrays.asList("ban", "mute", "kick", "pardon", "unban", "unmute",
            "history", "report", "modl", "staffchat");

    @TempDir
    Path dataDirectory;

    private final AtomicReference<CoreState> state = new AtomicReference<>(CoreState.STARTING);
    private final FakeCommandActor console = FakeCommandActor.console();

    @Test
    void everyRegisteredCommandMergesIntoOneBrigadierTree() {
        withLoadedCommands(lamp -> {
            BrigadierTree tree = new BrigadierTree();

            assertDoesNotThrow(() -> tree.addAll(lamp));
            assertTrue(tree.rootNames().containsAll(CORE_ROOTS), "missing roots in " + tree.rootNames());
        });
    }

    @Test
    void configuredAliasesRouteEachPardonRootToItsOwnHandler() throws IOException {
        TempConfigs.write(dataDirectory.resolve("config.yml"),
                "commands:",
                "  unban: \"ub\"",
                "  unmute: \"\"");

        withLoadedCommands(lamp -> assertEquals(
                mapOf("pardon", singletonList("pardon"), "ub", singletonList("unban")),
                handlersByRoot(lamp, Arrays.asList("pardon", "ub", "unban", "unmute"))));
    }

    @Test
    void aCommandBeforeTheCoreIsReadyRepliesWithTheConnectingMessageWithoutReachingTheServer() {
        state.set(CoreState.STARTING);

        withLoadedCommands(lamp -> assertTrue(replyTo(lamp, "ban Steve").contains("Connection to panel failed"),
                console.messages().toString()));
    }

    @Test
    void aCommandAfterTheCoreFailedRepliesWithTheNotRunningMessage() {
        state.set(CoreState.UNAVAILABLE);

        withLoadedCommands(lamp -> assertTrue(replyTo(lamp, "ban Steve").contains("is not running"),
                console.messages().toString()));
    }

    @Test
    void theSameRegisteredCommandRunsOnceTheCoreIsReady() {
        withLoadedCommands(lamp -> {
            assertTrue(replyTo(lamp, "modl").contains("Connection to panel failed"));
            console.messages().clear();

            state.set(CoreState.RUNNING);
            lamp.dispatch(console, "modl");

            assertFalse(console.messages().isEmpty());
            assertFalse(console.messages().stream().anyMatch(line ->
                    line.contains("Connection to panel failed") || line.contains("is not running")),
                    console.messages().toString());
        });
    }

    @Test
    void anUnknownLocalePreparesTheCoreInEnglishInsteadOfFailingIt() throws IOException {
        TempConfigs.write(dataDirectory.resolve("config.yml"), "locale: \"xx_XX\"");
        FakePlatform platform = new FakePlatform();

        withLoader(platform, loader -> {
            assertFalse(loader.getLamp().registry().commands().isEmpty());
            assertTrue(platform.recordingLogger().warnings().contains("Unknown locale xx_XX, using en_US"),
                    platform.recordingLogger().warnings().toString());
        });
    }

    @Test
    void everyRegisteredRootAliasIsDispatchedOffTheProxyChatThread() throws IOException {
        TempConfigs.write(dataDirectory.resolve("config.yml"),
                "commands:",
                "  modl: \"modl|panel\"",
                "  unmute: \"\"");

        withLoader(loader -> {
            AsyncCommandExecutor async = loader.getAsyncCommandExecutor();
            for (String alias : Arrays.asList("modl", "panel", "ban", "report", "staffchat")) {
                assertTrue(async.isAsyncCommand(alias), alias);
            }
            assertFalse(async.isAsyncCommand("unmute"));
        });
    }

    @Test
    void aPlayerLookupTheServerHasNotAnsweredLeavesTheCommandThreadFree() {
        state.set(CoreState.RUNNING);
        PendingLookups lookups = new PendingLookups();
        FakePlatform platform = new FakePlatform();

        withLoader(platform, loader -> {
            loader.getHttpClientHolder().connect(lookups);

            assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
                platform.lamp().dispatch(console, "ban Steve");
                platform.lamp().dispatch(console, "freeze Alex");
            });

            assertEquals(Arrays.asList("Steve", "Alex"), lookups.names);
            assertEquals(Collections.emptyList(), console.messages());
        });
    }

    @Test
    void aPlayerWhoIsNotStaffIsDeniedFreezeBeforeAnyLookup() {
        state.set(CoreState.RUNNING);
        PendingLookups lookups = new PendingLookups();
        FakeCommandActor player = new FakeCommandActor(UUID.randomUUID(), "Player");
        FakePlatform platform = new FakePlatform();

        withLoader(platform, loader -> {
            loader.getHttpClientHolder().connect(lookups);

            platform.lamp().dispatch(player, "freeze Steve");

            assertEquals(singletonList(loader.getLocaleManager().text("general.no_permission").legacyText()), player.messages());
            assertEquals(Collections.emptyList(), lookups.names);
        });
    }

    @Test
    void reportingAPlayerWhoIsNotOnlineAsksTheServerNothing() {
        state.set(CoreState.RUNNING);
        PendingLookups lookups = new PendingLookups();
        UUID reporterUuid = UUID.randomUUID();
        FakePlatform platform = new FakePlatform().register(new AbstractPlayer(reporterUuid, "Reporter", true));
        FakeCommandActor reporter = new FakeCommandActor(reporterUuid, "Reporter");

        withLoader(platform, loader -> {
            loader.getHttpClientHolder().connect(lookups);

            platform.lamp().dispatch(reporter, "report Steve");

            assertEquals(singletonList(loader.getLocaleManager().text("messages.player_not_online").legacyText()),
                    reporter.messages());
            assertEquals(Collections.emptyList(), lookups.names);
        });
    }

    @Test
    void playerNameSuggestionsThroughBrigadierMatchTheTypedName() {
        state.set(CoreState.RUNNING);
        FakePlatform platform = new FakePlatform()
                .register(new AbstractPlayer(UUID.randomUUID(), "ModlOwner", true))
                .register(new AbstractPlayer(UUID.randomUUID(), "Target", true))
                .register(new AbstractPlayer(UUID.randomUUID(), "tom", true));

        withLoader(platform, loader -> {
            BrigadierTree tree = new BrigadierTree();
            tree.addAll(platform.lamp());

            assertEquals(Arrays.asList("Target", "tom"), tree.suggestions("ban T", console));
            assertEquals(singletonList("Target"), tree.suggestions("ban ta", console));
            assertEquals(Arrays.asList("ModlOwner", "Target", "tom"), tree.suggestions("ban ", console));
        });
    }

    @Test
    void everyDocumentedInspectFormPassesBrigadierParsing() {
        withLoadedCommands(lamp -> {
            BrigadierTree tree = new BrigadierTree();
            tree.addAll(lamp);

            for (String input : Arrays.asList("inspect Target", "inspect Target -p", "inspect QPGGDOOF")) {
                assertTrue(tree.parsesToACommand(input, console), input + " does not reach modl through Brigadier");
            }
        });
    }

    @Test
    void aPlayerWhoCannotRunACommandIsOfferedNoArgumentsForIt() {
        state.set(CoreState.RUNNING);
        UUID playerUuid = UUID.randomUUID();
        FakePlatform platform = new FakePlatform()
                .register(new AbstractPlayer(playerUuid, "PlayerBot", true))
                .register(new AbstractPlayer(UUID.randomUUID(), "Target", true));
        FakeCommandActor player = new FakeCommandActor(playerUuid, "PlayerBot");

        withLoader(platform, loader -> {
            BrigadierTree tree = new BrigadierTree();
            tree.addAll(platform.lamp());

            assertEquals(Collections.emptyList(), tree.suggestions("ban ", player));
            assertEquals(singletonList("Target"), tree.suggestions("report T", player));
        });
    }

    @Test
    void connectingResolvesThePanelUrlAndTheHttpClientTheCommandsAlreadyHold() {
        withLoader(loader -> {
            loader.connect(TestBackendSessions.unreachable(), services -> { });

            assertEquals("https://panel.example.test", loader.getPanelUrl().get());
            assertDoesNotThrow(() -> loader.getHttpClientHolder().getClient());
        });
    }

    @Test
    void aPunishmentTypesRefreshReplacesTheListThePunishMenuReads() {
        withLoader(loader -> {
            loader.connect(TestBackendSessions.unreachable(), services -> { });
            SyncService syncService = mock(SyncService.class);
            loader.loadServerState(syncService);
            ArgumentCaptor<SyncService.PunishmentTypesRefreshListener> listeners =
                    ArgumentCaptor.forClass(SyncService.PunishmentTypesRefreshListener.class);
            verify(syncService, atLeastOnce()).addPunishmentTypesListener(listeners.capture());
            List<PunishmentTypesResponse.PunishmentTypeData> refreshed = singletonList(
                    new PunishmentTypesResponse.PunishmentTypeData("Chat Abuse", "GAMEPLAY", "", "", null, null,
                            null, null, null, null, null, null, 12, 12, true, null, false));

            for (SyncService.PunishmentTypesRefreshListener listener : listeners.getAllValues())
                listener.onPunishmentTypesRefreshed(refreshed);

            assertEquals(refreshed, loader.getPunishmentTypeCacheManager().types());
        });
    }

    @Test
    void aConfigurationReloadAsksForThePunishmentTypesAgainOnceTheServerIsKnown() {
        withLoader(loader -> {
            loader.connect(TestBackendSessions.unreachable(), services -> { });
            SyncService syncService = mock(SyncService.class);
            loader.loadServerState(syncService);

            PluginServices.configurationReload().reload(console::reply).join();

            verify(syncService, times(2)).refreshPunishmentTypesNow();
        });
    }

    @Test
    void theTargetCommandAndTheMessagesFollowTheConfiguredNames() throws IOException {
        TempConfigs.write(dataDirectory.resolve("config.yml"),
                "commands:",
                "  target: \"follow|target\"",
                "  modl: \"panel\"");
        TempConfigs.write(Files.createDirectories(dataDirectory.resolve("locale")).resolve("en_US.yml"),
                "general:",
                "  no_permission: \"Ask in /{command_modl} or /{command_pardon}\"");

        withLoader(loader -> {
            assertEquals("follow", loader.targetCommand());
            assertEquals("Ask in /panel or /pardon", loader.getLocaleManager().text("general.no_permission").plainText());
        });
    }

    @Test
    void aFailedConnectionUnwindsItsServicesButKeepsTheCommandsRegistered() {
        withLoader(loader -> {
            int commands = loader.getLamp().registry().commands().size();
            IllegalStateException wiringFailure = new IllegalStateException("listener registration failed");

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> loader.connect(TestBackendSessions.unreachable(), services -> {
                        throw wiringFailure;
                    }));

            assertSame(wiringFailure, thrown);
            assertEquals(commands, loader.getLamp().registry().commands().size());
        });
    }

    @Test
    void commandRedactionFollowsAliasesAndTheConfigurationReload() throws IOException {
        Path config = dataDirectory.resolve("config.yml");
        TempConfigs.write(config, "commands:", "  modl: \"modl|panel\"", "redacted_commands:", "  - \"pin\"");
        FakePlatform platform = new FakePlatform();
        state.set(CoreState.RUNNING);

        withLoader(platform, loader -> {
            assertEquals("/panel link [REDACTED]", capturedCommand(loader, "/panel link ABCD-1234"));
            assertEquals("/pin [REDACTED]", capturedCommand(loader, "/pin 1234"));

            assertDoesNotThrow(() -> TempConfigs.write(config,
                    "commands:", "  modl: \"modl|panel\"", "redacted_commands:", "  - \"vault\""));
            PluginServices.configurationReload().reload(console::reply).join();

            assertEquals("/vault [REDACTED]", capturedCommand(loader, "/vault 9876"));
            assertEquals("/panel link [REDACTED]", capturedCommand(loader, "/panel link ABCD-1234"));
        });
    }

    @Test
    void commandBlocksAndExecuteAsFollowTheirSwitchesThroughTheConfigurationReload() {
        Path config = dataDirectory.resolve("config.yml");
        FakePlatform platform = new FakePlatform();
        state.set(CoreState.RUNNING);

        withLoader(platform, loader -> {
            String helpFooter = loader.getLocaleManager().text("help.version_footer", mapOf("command", "modl")).legacyText();
            FakeCommandActor blockedBlock = commandBlock();
            FakeCommandActor blockedExecuteAs = executedAsByConsole();
            platform.lamp().dispatch(blockedBlock, "modl");
            platform.lamp().dispatch(blockedExecuteAs, "modl");

            assertTrue(blockedBlock.messages().contains(loader.getLocaleManager().text("command_sources.command_blocks_off").legacyText()),
                    blockedBlock.messages().toString());
            assertTrue(blockedExecuteAs.messages().contains(loader.getLocaleManager().text("command_sources.execute_as_off").legacyText()),
                    blockedExecuteAs.messages().toString());

            assertDoesNotThrow(() -> TempConfigs.write(config,
                    "command_sources:", "  command_blocks: true", "  execute_as: true"));
            PluginServices.configurationReload().reload(console::reply).join();
            FakeCommandActor allowedBlock = commandBlock();
            FakeCommandActor allowedExecuteAs = executedAsByConsole();
            platform.lamp().dispatch(allowedBlock, "modl");
            platform.lamp().dispatch(allowedExecuteAs, "modl");

            assertTrue(allowedBlock.messages().contains(helpFooter), allowedBlock.messages().toString());
            assertTrue(allowedExecuteAs.messages().contains(helpFooter), allowedExecuteAs.messages().toString());
        });
    }

    @Test
    void aPlatformCommandBlockLimitationIsWarnedOnlyWhileCommandBlocksAreOn() {
        Path config = dataDirectory.resolve("config.yml");
        String limitation = "command block targets cannot be read";
        FakePlatform platform = new FakePlatform().withCommandBlockLimitation(limitation);
        state.set(CoreState.RUNNING);

        withLoader(platform, loader -> {
            assertFalse(platform.recordingLogger().warnings().contains(limitation), platform.recordingLogger().warnings().toString());

            assertDoesNotThrow(() -> TempConfigs.write(config, "command_sources:", "  command_blocks: true"));
            PluginServices.configurationReload().reload(console::reply).join();

            assertTrue(platform.recordingLogger().warnings().contains(limitation), platform.recordingLogger().warnings().toString());
        });
    }

    private static FakeCommandActor commandBlock() {
        return new FakeCommandActor(CommandOrigin.commandBlock(), "@");
    }

    private static FakeCommandActor executedAsByConsole() {
        return new FakeCommandActor(CommandOrigin.executedAs(CommandOrigin.serverConsole(), UUID.randomUUID()), "Player");
    }

    private static final class PendingLookups extends FakeModlHttpClient {
        private final List<String> names = new CopyOnWriteArrayList<>();

        @Override
        public CompletableFuture<PlayerNameResponse> getPlayer(PlayerNameRequest request) {
            names.add(request.getMinecraftUsername());
            return new CompletableFuture<>();
        }
    }

    private static String capturedCommand(PluginLoader loader, String command) {
        loader.getChatCommandLogService().addCommand("player-uuid", "Player", command, "lobby");
        return loader.getChatCommandLogService().drainCommandBuffer().get(0).getCommand();
    }

    private String replyTo(Lamp<CommandActor> lamp, String input) {
        lamp.dispatch(console, input);
        return String.join("\n", console.messages());
    }

    private void withLoadedCommands(Consumer<Lamp<CommandActor>> assertions) {
        FakePlatform platform = new FakePlatform();
        withLoader(platform, loader -> assertions.accept(platform.lamp()));
    }

    private void withLoader(Consumer<PluginLoader> assertions) {
        withLoader(new FakePlatform(), assertions);
    }

    private void withLoader(FakePlatform platform, Consumer<PluginLoader> assertions) {
        PluginLoader loader = PluginLoader.create(platform, dataDirectory, new ChatMessageCache(), state::get, new LoadedDriverLibraries(),
                false, false);
        try {
            assertions.accept(loader);
        } finally {
            loader.shutdown();
        }
    }

    private static Map<String, List<String>> handlersByRoot(Lamp<CommandActor> lamp, Collection<String> roots) {
        Map<String, List<String>> handlers = new TreeMap<>();
        for (ExecutableCommand<CommandActor> command : lamp.registry()) {
            String root = command.firstNode().name();
            if (!roots.contains(root)) continue;
            handlers.computeIfAbsent(root, ignored -> new ArrayList<>()).add(command.function().method().getName());
        }
        return handlers;
    }

    private static final class BrigadierTree implements BrigadierConverter<CommandActor, Object> {
        private final ArgumentTypes<CommandActor> argumentTypes = ArgumentTypes.<CommandActor>builder().build();
        private final RootCommandNode<Object> root = new RootCommandNode<>();

        void addAll(Lamp<CommandActor> lamp) {
            BrigadierParser<Object, CommandActor> parser = new BrigadierParser<>(this);
            for (ExecutableCommand<CommandActor> command : lamp.registry()) {
                BrigadierParser.addChild(root, parser.createNode(command));
            }
        }

        Set<String> rootNames() {
            Set<String> names = new HashSet<>();
            for (CommandNode<Object> child : root.getChildren()) names.add(child.getName());
            return names;
        }

        @Override
        public ArgumentType<?> getArgumentType(ParameterNode<CommandActor, ?> parameter) {
            return argumentTypes.type(parameter);
        }

        List<String> suggestions(String input, CommandActor actor) {
            CommandDispatcher<Object> dispatcher = new CommandDispatcher<>(root);
            List<String> texts = new ArrayList<>();
            for (Suggestion suggestion : dispatcher.getCompletionSuggestions(dispatcher.parse(input, actor)).join().getList()) {
                texts.add(suggestion.getText());
            }
            return texts;
        }

        boolean parsesToACommand(String input, CommandActor actor) {
            ParseResults<Object> results = new CommandDispatcher<>(root).parse(input, actor);
            return !results.getReader().canRead() && results.getContext().getCommand() != null;
        }

        @Override
        public CommandActor createActor(Object sender, Lamp<CommandActor> lamp) {
            return (CommandActor) sender;
        }
    }
}

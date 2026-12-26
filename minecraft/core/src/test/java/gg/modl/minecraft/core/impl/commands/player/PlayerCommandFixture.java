package gg.modl.minecraft.core.impl.commands.player;

import gg.modl.minecraft.api.AbstractPlayer;
import gg.modl.minecraft.api.http.request.CreateTicketRequest;
import gg.modl.minecraft.api.http.response.CreateTicketResponse;
import gg.modl.minecraft.core.HttpClientHolder;
import gg.modl.minecraft.core.TestHttpClients;
import gg.modl.minecraft.core.command.PlayerTargets;
import gg.modl.minecraft.core.player.PlayerLookupService;
import gg.modl.minecraft.core.player.PlayerName;
import gg.modl.minecraft.core.service.TicketService;
import gg.modl.minecraft.core.staff.action.StaffActionFixture;
import gg.modl.minecraft.core.support.FakeCommandActor;
import gg.modl.minecraft.core.support.FakeModlHttpClient;
import gg.modl.minecraft.core.support.FakePlatform;
import gg.modl.minecraft.core.util.ApiFailures;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class PlayerCommandFixture {
    static final PlayerName TARGET_NAME = PlayerName.parse("Target");
    static final PlayerName SENDER_NAME = PlayerName.parse("Sender");

    final StaffActionFixture staff;
    final FakePlatform platform;
    final AbstractPlayer sender;
    final AbstractPlayer target;
    final FakeCommandActor actor;
    final List<CreateTicketRequest> filedTickets = new ArrayList<>();
    final HttpClientHolder httpClient = TestHttpClients.connected(new FakeModlHttpClient() {
        @Override
        public CompletableFuture<CreateTicketResponse> createTicket(CreateTicketRequest request) {
            filedTickets.add(request);
            return CompletableFuture.completedFuture(new CreateTicketResponse("123456", null, true, null));
        }
    });
    final PlayerTargets targets;
    final TicketService tickets;

    PlayerCommandFixture() {
        this(new FakePlatform());
    }

    PlayerCommandFixture(FakePlatform platform) {
        this.platform = platform;
        this.staff = new StaffActionFixture(platform);
        this.sender = staff.player("Sender");
        this.target = staff.player("Target");
        this.actor = new FakeCommandActor(sender.getUuid(), sender.getUsername());
        this.targets = new PlayerTargets(new PlayerLookupService(platform, httpClient, Runnable::run, false), platform,
                staff.locale, staff.moderation);
        this.tickets = new TicketService(staff.cache.getCooldowns(), httpClient, platform, staff.locale);
    }

    void vanishTarget() {
        staff.moderation.setVanished(target.getUuid(), true);
    }

    void enterStaffMode() {
        staff.moderation.enterStaffMode(sender.getUuid(), false);
    }

    void assertAnsweredNotOnline() {
        assertEquals(Collections.singletonList(ApiFailures.PLAYER_NOT_ONLINE_KEY), actor.messages());
        assertEquals(Collections.emptyList(), platform.sentTexts());
        assertEquals(Collections.emptyList(), filedTickets);
    }
}

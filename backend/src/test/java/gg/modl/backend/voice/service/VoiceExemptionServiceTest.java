package gg.modl.backend.voice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.log.service.AuditActors;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.support.ImmediateUnitOfWork;
import gg.modl.backend.voice.repository.VoiceExemptionRepository;
import java.time.Clock;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class VoiceExemptionServiceTest {
    private static final String ON_LOBBY = "00000000-0000-0000-0000-000000000001";
    private static final String ELSEWHERE = "00000000-0000-0000-0000-000000000002";

    private final VoiceExemptionRepository repository = mock(VoiceExemptionRepository.class);
    private final PlayerPlacements placements = mock(PlayerPlacements.class);
    private final VoiceExemptionService service = new VoiceExemptionService(repository, mock(AuditActors.class),
        mock(PanelActionAuditor.class), new ImmediateUnitOfWork(), Clock.systemUTC(), placements);

    @BeforeEach
    void setUp() {
        when(placements.placedOn(ON_LOBBY, "lobby")).thenReturn(true);
        when(repository.findExemptAmong(anyCollection())).thenAnswer(invocation -> {
            Collection<String> asked = invocation.getArgument(0);
            Set<String> exempt = new HashSet<>(asked);
            exempt.retainAll(List.of(ON_LOBBY, ELSEWHERE));
            return exempt;
        });
    }

    @Test
    void aMemberLearnsOnlyAboutThePlayersPlacedOnItAndHearsWhichItMustAskAgain() {
        VoiceExemptionService.Answer answer = service.answerFor(
            new MinecraftCredential(ServerKeyScope.BEHIND_PROXY, "key-1", "lobby"), List.of(ON_LOBBY, ELSEWHERE));

        assertThat(answer.exempt()).containsExactly(ON_LOBBY);
        assertThat(answer.unanswered()).containsExactly(ELSEWHERE);
    }

    @Test
    void aFullCredentialLearnsAboutEveryPlayerItAsks() {
        VoiceExemptionService.Answer answer = service.answerFor(MinecraftCredential.instanceKey(), List.of(ON_LOBBY, ELSEWHERE));

        assertThat(answer.exempt()).containsExactly(ON_LOBBY, ELSEWHERE);
        assertThat(answer.unanswered()).isEmpty();
    }
}

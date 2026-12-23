package gg.modl.backend.voice.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import gg.modl.backend.infrastructure.rest.RequestAttribute;
import gg.modl.backend.instance.MinecraftCredential;
import gg.modl.backend.network.NetworkVoiceRoster;
import gg.modl.backend.serverkey.ServerKeyScope;
import gg.modl.backend.voice.service.VoiceExemptionService;
import gg.modl.backend.voice.service.VoiceStaffCaptureService;
import gg.modl.proto.modl.v1.VoiceExemptionAnswer;
import gg.modl.proto.modl.v1.VoiceExemptionQuery;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class MinecraftVoiceControllerTest {
    private static final String ON_LOBBY = "00000000-0000-0000-0000-000000000001";
    private static final String ELSEWHERE = "00000000-0000-0000-0000-000000000002";

    private final VoiceExemptionService exemptions = mock(VoiceExemptionService.class);
    private final NetworkVoiceRoster placements = mock(NetworkVoiceRoster.class);
    private final MinecraftVoiceController controller = new MinecraftVoiceController(exemptions,
        mock(VoiceStaffCaptureService.class), placements);

    @BeforeEach
    void setUp() {
        when(placements.placedOn(ON_LOBBY, "lobby")).thenReturn(true);
        when(exemptions.answer(anyCollection(), any())).thenCallRealMethod();
        when(exemptions.exemptAmong(anyCollection())).thenAnswer(invocation -> {
            Collection<String> asked = invocation.getArgument(0);
            Set<String> exempt = new HashSet<>(asked);
            exempt.retainAll(List.of(ON_LOBBY, ELSEWHERE));
            return exempt;
        });
    }

    @Test
    void aMemberLearnsOnlyAboutThePlayersPlacedOnItAndHearsWhichItMustAskAgain() {
        VoiceExemptionAnswer answer = controller.exemptions(query(), request(
            new MinecraftCredential(ServerKeyScope.BEHIND_PROXY, "key-1", "lobby")));

        assertThat(answer.getExemptUuidsList()).containsExactly(ON_LOBBY);
        assertThat(answer.getUnplacedUuidsList()).containsExactly(ELSEWHERE);
    }

    @Test
    void aFullCredentialLearnsAboutEveryPlayerItAsks() {
        VoiceExemptionAnswer answer = controller.exemptions(query(), request(MinecraftCredential.instanceKey()));

        assertThat(answer.getExemptUuidsList()).containsExactly(ON_LOBBY, ELSEWHERE);
        assertThat(answer.getUnplacedUuidsList()).isEmpty();
    }

    private static VoiceExemptionQuery query() {
        return VoiceExemptionQuery.newBuilder().addPlayerUuids(ON_LOBBY).addPlayerUuids(ELSEWHERE).build();
    }

    private static MockHttpServletRequest request(MinecraftCredential credential) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(RequestAttribute.MINECRAFT_CREDENTIAL, credential);
        return request;
    }
}

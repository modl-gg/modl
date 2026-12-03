package gg.modl.minecraft.api.http.request;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class CreateTicketRequestTest {

    @Test
    void aLongServerNameIsCutToTheCreatedServerLimit() {
        StringBuilder serverName = new StringBuilder();
        for (int i = 0; i < 70; i++) serverName.append('s');

        CreateTicketRequest request = CreateTicketRequest.builder().type("player")
                .createdServer(serverName.toString()).build();

        assertEquals(TicketLimits.CREATED_SERVER, request.getCreatedServer().length());
    }

    @Test
    void aShortServerNameIsKept() {
        CreateTicketRequest request = CreateTicketRequest.builder().type("player").createdServer("lobby").build();

        assertEquals("lobby", request.getCreatedServer());
    }

    @Test
    void noServerNameStaysAbsent() {
        CreateTicketRequest request = CreateTicketRequest.builder().type("player").createdServer(null).build();

        assertNull(request.getCreatedServer());
    }
}

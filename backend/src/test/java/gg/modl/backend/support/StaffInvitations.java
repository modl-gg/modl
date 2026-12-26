package gg.modl.backend.support;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import java.io.IOException;
import java.net.URLDecoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.stream.StreamSupport;

public final class StaffInvitations {
    private static final String TOKEN_PARAMETER = "token=";

    private StaffInvitations() {
    }

    public static String inviteAndAccept(ApiClient api, String email, String role) throws IOException, InterruptedException {
        HttpResponse<String> invited = api.panelPost("/v1/panel/staff/invite", Map.of("email", email, "role", role));
        JsonHelper.assertSuccess(invited);
        JsonArray links = JsonHelper.parseArrayField(invited.body(), "inviteLinks");
        assertTrue(links != null && !links.isEmpty(), () -> "The invitation returned no link: " + invited.body());
        String url = links.get(0).getAsJsonObject().get("url").getAsString();
        String token = URLDecoder.decode(url.substring(url.indexOf(TOKEN_PARAMETER) + TOKEN_PARAMETER.length()),
            StandardCharsets.UTF_8);
        JsonHelper.assertSuccess(api.publicPost("/v1/public/staff/invitations/accept", Map.of("token", token, "username", usernameOf(email))));
        return staffId(api, email);
    }

    private static String usernameOf(String email) {
        return email.substring(0, email.indexOf('@')).replace('-', '_');
    }

    private static String staffId(ApiClient api, String email) throws IOException, InterruptedException {
        JsonArray staff = JsonHelper.parseArrayField(api.panelGet("/v1/panel/staff").body(), "staff");
        return StreamSupport.stream(staff.spliterator(), false)
            .map(JsonElement::getAsJsonObject)
            .filter(member -> member.has("id") && member.has("email") && email.equalsIgnoreCase(member.get("email").getAsString()))
            .map(member -> member.get("id").getAsString())
            .findFirst()
            .orElseThrow(() -> new AssertionError("The accepted invitation left no staff member"));
    }
}

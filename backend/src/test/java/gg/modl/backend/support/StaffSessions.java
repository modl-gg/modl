package gg.modl.backend.support;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.regex.Pattern;

public final class StaffSessions {
    private static final String SESSION_COOKIE = "MODL_SESSION=";

    private StaffSessions() {
    }

    public static ApiClient joinAndSignIn(ApiClient owner, String email, String role) throws IOException, InterruptedException {
        StaffInvitations.inviteAndAccept(owner, email, role);
        return signIn(owner, email);
    }

    public static ApiClient signIn(ApiClient api, String email) throws IOException, InterruptedException {
        return sessionOf(api, api.publicPost("/v1/panel/auth/verify-email-code",
            Map.of("email", email, "code", loginCode(api, email))));
    }

    private static String loginCode(ApiClient api, String email) throws IOException, InterruptedException {
        try (CapturedOperatorNotices notices = new CapturedOperatorNotices()) {
            JsonHelper.assertStatus(api.publicPost("/v1/panel/auth/send-email-code", Map.of("email", email)), 200);
            return notices.awaitMatch(Pattern.compile("Login code for " + Pattern.quote(email) + ": (\\S+)")).group(1);
        }
    }

    private static ApiClient sessionOf(ApiClient api, HttpResponse<String> verified) {
        JsonHelper.assertStatus(verified, 200);
        String cookie = verified.headers().allValues("Set-Cookie").stream()
            .filter(value -> value.startsWith(SESSION_COOKIE))
            .findFirst()
            .orElseThrow();
        return api.withSession(cookie.substring(SESSION_COOKIE.length(), cookie.indexOf(';')),
            JsonHelper.parseObject(verified.body()).get("sessionKey").getAsString());
    }
}

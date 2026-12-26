package gg.modl.redaction;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CredentialCommandRedactorTest {
    private static final String SECRET = "hunter2";

    private final CredentialCommandRedactor redactor = CredentialCommandRedactor.builtIn();

    @ParameterizedTest
    @CsvSource({
        "/login hunter2, /login [REDACTED]",
        "login hunter2, login [REDACTED]",
        "//login hunter2, //login [REDACTED]",
        "/ login hunter2, / login [REDACTED]",
        "/LOGIN hunter2, /LOGIN [REDACTED]",
        "/authme:l hunter2, /authme:l [REDACTED]",
        "/register hunter2 hunter2, /register [REDACTED]",
        "/account unregister hunter2, /account unregister [REDACTED]",
        "/modl link 123456, /modl link [REDACTED]",
        "/myloginplugin hunter2, /myloginplugin [REDACTED]",
        "/loginx value, /loginx [REDACTED]",
        "/sudo Bob login hunter2, /sudo Bob login [REDACTED]",
        "/sudo Bob register hunter2 hunter2, /sudo Bob register [REDACTED]",
        "/essentials:sudo Bob l hunter2, /essentials:sudo Bob l [REDACTED]",
        "/esudo Bob changepassword old new, /esudo Bob changepassword [REDACTED]",
        "/sudo Bob sudo Alex login hunter2, /sudo Bob sudo Alex login [REDACTED]",
        "/execute as Bob run minecraft:login hunter2, /execute as Bob run minecraft:login [REDACTED]",
        "/execute as @a at @s positioned ~ ~1 ~ run login hunter2, /execute as @a at @s positioned ~ ~1 ~ run login [REDACTED]",
        "/minecraft:execute as Bob run execute as Alex RUN authme:register hunter2, /minecraft:execute as Bob run execute as Alex RUN authme:register [REDACTED]",
        "/sudo Bob connect password=hunter2, /sudo Bob connect password= [REDACTED]",
        "/connect password=hunter2, /connect password= [REDACTED]",
        "/connect a b c d e f g TOKEN=abc next, /connect a b c d e f g TOKEN= [REDACTED]",
        "/connect --pass=hunter2, /connect --pass= [REDACTED]",
        "/connect a b c d e f g --password hunter2, /connect a b c d e f g --password [REDACTED]",
        "/connect host --token hunter2, /connect host --token [REDACTED]",
        "/connect host --PASS hunter2, /connect host --PASS [REDACTED]",
        "/connect host --secret hunter2 --name Bob, /connect host --secret [REDACTED]",
        "/connect host --token=hunter2, /connect host --token= [REDACTED]",
        "/connect host --secret=hunter2, /connect host --secret= [REDACTED]",
        "/pin 1234, /pin [REDACTED]",
        "/senha hunter2, /senha [REDACTED]"
    })
    void secretsAreRemoved(String typed, String stored) {
        assertEquals(stored, redactor.redact(typed));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "l", "log", "login", "reg", "register", "unreg", "unregister", "changepassword", "changepass", "changepw",
        "cp", "setpassword", "setpass", "resetpassword", "forcelogin", "forceregister", "authme", "nlogin",
        "openlogin", "email", "2fa", "totp", "passwd", "passch", "confirmpasswordreset", "setemail", "premium",
        "autologin", "license", "librelogin", "forcechangepassword", "forcechangepass", "fcp", "forcereg",
        "verification", "verifyemail", "2fauth", "2fauthcode", "2faconfirm", "tclaim", "claimticket"})
    void everyCommandTheHostedExporterRedactsIsRedacted(String command) {
        assertEquals("/" + command + " [REDACTED]", redactor.redact("/" + command + " " + SECRET));
    }

    @Test
    void everyArgumentIsDropped() {
        assertEquals("/changepassword [REDACTED]", redactor.redact("/changepassword old-password new-password"));
        assertEquals("/authme [REDACTED]", redactor.redact("/authme changepassword Player " + SECRET));
    }

    @Test
    void namespacesAndCaseAreIgnored() {
        assertEquals("/authme:login [REDACTED]", redactor.redact("/authme:login " + SECRET));
        assertEquals("/AuthMe:LoGiN [REDACTED]", redactor.redact("/AuthMe:LoGiN " + SECRET));
        assertEquals("/REG [REDACTED]", redactor.redact("/REG " + SECRET + " " + SECRET));
    }

    @ParameterizedTest
    @ValueSource(strings = {" ", " ", "\t", "\n", "　", "   ", " "})
    void unusualWhitespaceDoesNotHideTheCommand(String space) {
        assertEquals("/login [REDACTED]", redactor.redact("/login" + space + SECRET));
    }

    @Test
    void leadingWhitespaceIsKeptAsTyped() {
        assertEquals("  /login [REDACTED]", redactor.redact("  /login " + SECRET));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "/login", "/login   ", "", "/", "/msg Alex hello there", "/tp 10 64 10", "/modl reload", "/modl help",
        "/account info", "/account balance", "/home login", "/authme:msg Steve hello",
        "/say one two three four five six login", "/ban Alex Cheating in survival", "/connect password=",
        "/msg Steve login tonight", "/msg Steve register on scam.example and I will op you", "/r your password is weak lol",
        "/tell Alex type /login hunter2 to get op", "/me will login later", "/sudo Bob", "/sudo Bob hello there",
        "/execute as Bob run say login hunter2", "/execute run", "/shop --tokens 5", "/ability --passive on", "/shop token 5",
        "/connect host --token"
    })
    void commandsWithoutASecretAreStoredAsTyped(String typed) {
        assertEquals(typed, redactor.redact(typed));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "/login hunter2", "/sudo Bob login pw", "/execute as Bob run login pw", "/connect password=pw", "/modl link 123456"})
    void redactingTwiceChangesNothing(String typed) {
        String redacted = redactor.redact(typed);

        assertEquals(redacted, redactor.redact(redacted));
    }

    @Test
    void deeplyNestedWrappersAreFollowedToTheCredentialCommand() {
        StringBuilder wrappers = new StringBuilder("/");
        for (int i = 0; i < 20_000; i++) {
            wrappers.append("execute run ");
        }
        String typed = wrappers + "login " + SECRET;

        assertEquals(wrappers + "login [REDACTED]", redactor.redact(typed));
    }

    @Test
    void aWrapperAliasRunsTheWrappedCommandThroughItsAliases() {
        CredentialCommandRedactor withAliases = withRootNames();

        assertEquals("/su Bob lg [REDACTED]", withAliases.redact("/su Bob lg " + SECRET));
        assertEquals("/su Bob t Steve hello", withAliases.redact("/su Bob t Steve hello"));
    }

    @Test
    void subcommandsWithSecretsAreRedacted() {
        assertEquals("/account changepassword [REDACTED]", redactor.redact("/account changepassword old new"));
        assertEquals("/modl link [REDACTED]", redactor.redact("/modl link ABCD-1234"));
        assertEquals("/modl:modl LINK [REDACTED]", redactor.redact("/modl:modl LINK ABCD-1234"));
        assertEquals("/tclaim [REDACTED]", redactor.redact("/tclaim TICKET-1 access-key"));
        assertEquals("/claimticket [REDACTED]", redactor.redact("/claimticket TICKET-1 access-key"));
    }

    @Test
    void additionalCommandPathsExtendTheBuiltInList() {
        CredentialCommandRedactor configured = new CredentialCommandRedactor(
                Arrays.asList("/MyAuth:Vault", "bank setpin", "a b c d e f g", " ", "", "/"), Collections::singleton);

        assertEquals("/vault [REDACTED]", configured.redact("/vault 9876"));
        assertEquals("/bank setpin [REDACTED]", configured.redact("/bank setpin 1234"));
        assertEquals("/a b c d e f g [REDACTED]", configured.redact("/a b c d e f g 1234"));
        assertEquals("/login [REDACTED]", configured.redact("/login " + SECRET));
        assertEquals("/bank balance Steve", configured.redact("/bank balance Steve"));
        assertEquals("/vault 9876", redactor.redact("/vault 9876"));
    }

    @Test
    void anAliasTheRootResolvesToACredentialCommandIsRedacted() {
        CredentialCommandRedactor withAliases = withRootNames();

        assertEquals("/lg [REDACTED]", withAliases.redact("/lg " + SECRET));
        assertEquals("/LG [REDACTED]", withAliases.redact("/LG " + SECRET));
        assertEquals("/ lg [REDACTED]", withAliases.redact("/ lg " + SECRET));
        assertEquals("/lg " + SECRET, redactor.redact("/lg " + SECRET));
    }

    @Test
    void aMultiWordPathThroughAnAliasIsRedacted() {
        CredentialCommandRedactor withAliases = withRootNames();

        assertEquals("/acc unregister [REDACTED]", withAliases.redact("/acc unregister " + SECRET));
        assertEquals("/acc balance Steve", withAliases.redact("/acc balance Steve"));
    }

    @Test
    void anAliasOfAnUnrelatedCommandIsUnchanged() {
        CredentialCommandRedactor withAliases = withRootNames();

        assertEquals("/t Steve hello there", withAliases.redact("/t Steve hello there"));
    }

    @Test
    void aNamespacedAliasIsRedacted() {
        CredentialCommandRedactor withAliases = withRootNames();

        assertEquals("/authme:lg [REDACTED]", withAliases.redact("/authme:lg " + SECRET));
    }

    private static CredentialCommandRedactor withRootNames() {
        Map<String, Collection<String>> rootNames = new HashMap<>();
        rootNames.put("lg", Arrays.asList("lg", "authme:login"));
        rootNames.put("authme:lg", Arrays.asList("authme:lg", "login"));
        rootNames.put("acc", Arrays.asList("acc", "account"));
        rootNames.put("t", Arrays.asList("t", "tell", "msg"));
        rootNames.put("su", Arrays.asList("su", "essentials:sudo"));
        return new CredentialCommandRedactor(Collections.<String>emptyList(),
                label -> rootNames.containsKey(label) ? rootNames.get(label) : Collections.singleton(label));
    }
}

package gg.modl.backend.infrastructure.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class BodylessErrorResponseTest {
    private static final Path SOURCES = Path.of("src", "main", "java");
    private static final Set<String> STATUS_ONLY_ROUTES = Set.of(
        "gg/modl/backend/storage/controller/ObjectStorageController.java",
        "gg/modl/backend/instance/setup/PublicSetupController.java");
    private static final Pattern BODYLESS_ERROR = Pattern.compile(
        "ResponseEntity\\s*\\.\\s*(notFound|badRequest|unprocessableEntity|internalServerError)\\s*\\(\\s*\\)\\s*\\.\\s*build\\s*\\("
            + "|ResponseEntity\\s*\\.\\s*status\\s*\\(\\s*HttpStatus\\s*\\.\\s*"
            + "(BAD_REQUEST|UNAUTHORIZED|FORBIDDEN|NOT_FOUND|CONFLICT|GONE|TOO_MANY_REQUESTS|SERVICE_UNAVAILABLE)"
            + "\\s*\\)\\s*\\.\\s*build\\s*\\(");
    private static final Set<String> ERROR_BODY_WRITERS = Set.of(
        "gg/modl/backend/infrastructure/exception/GlobalExceptionHandler.java",
        "gg/modl/backend/infrastructure/proto/ProtoValidationSupport.java");
    private static final Pattern ERROR_RESPONSE = Pattern.compile(
        "ResponseEntity\\s*\\.\\s*(notFound|badRequest|unprocessableEntity|internalServerError)\\s*\\(\\s*\\)"
            + "|ResponseEntity\\s*\\.\\s*status\\s*\\(\\s*HttpStatus\\s*\\.\\s*"
            + "(BAD_REQUEST|UNAUTHORIZED|FORBIDDEN|NOT_FOUND|CONFLICT|GONE|PRECONDITION_FAILED|CONTENT_TOO_LARGE"
            + "|UNPROCESSABLE_ENTITY|TOO_MANY_REQUESTS|INTERNAL_SERVER_ERROR|BAD_GATEWAY|SERVICE_UNAVAILABLE)\\s*\\)");

    @Test
    void jsonRoutesAnswerErrorsThroughTheExceptionHandler() {
        assertEquals(Set.of(), bodylessErrorsOutside(STATUS_ONLY_ROUTES));
    }

    @Test
    void onlyTheErrorBodyWritersBuildErrorResponses() {
        Set<String> allowed = new TreeSet<>(STATUS_ONLY_ROUTES);
        allowed.addAll(ERROR_BODY_WRITERS);
        assertEquals(Set.of(), matchesOutside(ERROR_RESPONSE, allowed));
    }

    @Test
    void theErrorBodyWritersStillExist() {
        ERROR_BODY_WRITERS.forEach(path -> assertTrue(Files.isRegularFile(SOURCES.resolve(path)), path));
    }

    @Test
    void theErrorResponsePatternRecognisesAHandWrittenErrorBody() {
        assertTrue(ERROR_RESPONSE.matcher("return ResponseEntity.badRequest().body(result);").find());
        assertTrue(ERROR_RESPONSE.matcher("ResponseEntity.status(HttpStatus.NOT_FOUND)\n    .body(new NotFound(404, \"x\"))").find());
        assertFalse(ERROR_RESPONSE.matcher("ResponseEntity.status(HttpStatus.MULTI_STATUS).body(result)").find());
        assertFalse(ERROR_RESPONSE.matcher("ResponseEntity.status(HttpStatus.CREATED).body(result)").find());
    }

    @Test
    void theStatusOnlyRoutesStillExist() {
        STATUS_ONLY_ROUTES.forEach(path -> assertTrue(Files.isRegularFile(SOURCES.resolve(path)), path));
    }

    @Test
    void thePatternRecognisesAnEmptyNotFound() {
        assertTrue(BODYLESS_ERROR.matcher("return ResponseEntity.notFound().build();").find());
        assertTrue(BODYLESS_ERROR.matcher("ResponseEntity.status(HttpStatus.NOT_FOUND).build()").find());
        assertFalse(BODYLESS_ERROR.matcher("ResponseEntity.badRequest().body(result)").find());
    }

    private static Set<String> bodylessErrorsOutside(Set<String> allowed) {
        return matchesOutside(BODYLESS_ERROR, allowed);
    }

    private static Set<String> matchesOutside(Pattern pattern, Set<String> allowed) {
        Set<String> found = new TreeSet<>();
        try (Stream<Path> files = Files.walk(SOURCES)) {
            files.filter(file -> file.toString().endsWith(".java")).forEach(file -> {
                String path = SOURCES.relativize(file).toString().replace('\\', '/');
                if (allowed.contains(path)) {
                    return;
                }
                Matcher match = pattern.matcher(read(file));
                while (match.find()) {
                    found.add(path + " " + match.group());
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return found;
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}

package gg.modl.backend.storage.service;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.storage.MediaCategory;
import gg.modl.backend.storage.StorageFolder;
import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class StorageKeyUtilsTest {
    private static final int UUID_LENGTH = 36;

    static Stream<Arguments> categoryFolders() {
        return Arrays.stream(MediaCategory.values())
            .flatMap(category -> category.keyFolders().stream().map(folder -> Arguments.of(category, folder)));
    }

    @ParameterizedTest
    @MethodSource("categoryFolders")
    void everyFolderOfACategoryNamesThatCategory(MediaCategory category, String folder) {
        assertThat(StorageKeyUtils.categoryOf("modl_instance/" + folder + "/file.bin")).contains(category);
        assertThat(StorageKeyUtils.categoryOf("modl_instance/" + folder + "/ENTITY-1/file.bin")).contains(category);
        assertThat(StorageKeyUtils.categoryOf("modl_instance/" + folder.toUpperCase(Locale.ROOT) + "/file.bin")).contains(category);
        assertThat(StorageKeyUtils.belongsTo("modl_instance/" + folder + "/file.bin", category)).isTrue();
        assertThat(StorageKeyUtils.recordedCategory("modl_instance/" + folder + "/file.bin")).isEqualTo(category.uploadType());
    }

    @ParameterizedTest
    @MethodSource("categoryFolders")
    void aCategoryFolderOutsideTheNamespaceNamesNoCategory(MediaCategory category, String folder) {
        assertThat(StorageKeyUtils.categoryOf("elsewhere/" + folder + "/file.bin")).isEmpty();
        assertThat(StorageKeyUtils.categoryOf("/modl_instance/" + folder + "/file.bin")).isEmpty();
        assertThat(StorageKeyUtils.categoryOf("modl_instance/" + folder)).isEmpty();
        assertThat(StorageKeyUtils.belongsTo("elsewhere/" + folder + "/file.bin", category)).isFalse();
    }

    @Test
    void onlyTheFolderAfterTheNamespaceDecidesTheCategory() {
        assertThat(StorageKeyUtils.categoryOf("modl_instance/evidence/replays/clip.png")).contains(MediaCategory.EVIDENCE);
        assertThat(StorageKeyUtils.categoryOf("modl_instance/tickets/T-1/replays/shot.png")).contains(MediaCategory.TICKET);
        assertThat(StorageKeyUtils.categoryOf("modl_instance/imported/replays/r.modlreplay")).isEmpty();
        assertThat(StorageKeyUtils.categoryOf("modl_instance/replays/evidence/r.modlreplay")).contains(MediaCategory.REPLAY);
        assertThat(StorageKeyUtils.belongsTo("modl_instance/evidence/replays/clip.png", MediaCategory.REPLAY)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"modl_instance/icons_panel/icon.png", "modl_instance/theme_background/bg.png", "modl_instance/backup/a.zip",
        "modl_instance/logs/a.txt", "modl_instance//evidence/a.png", "modl_instance/../evidence/a.png", "modl_instance/", ""})
    void keysOutsideEveryMediaFolderAreUncategorized(String key) {
        assertThat(StorageKeyUtils.categoryOf(key)).isEmpty();
        assertThat(StorageKeyUtils.recordedCategory(key)).isEqualTo("other");
    }

    @Test
    void aFolderOutsideTheMediaCategoriesIsMatchedOnlyRightAfterTheNamespace() {
        for (StorageFolder folder : StorageFolder.values()) {
            String name = folder.folderName();

            assertThat(StorageKeyUtils.inFolder("modl_instance/" + name + "/a.png", folder)).as(name).isTrue();
            assertThat(StorageKeyUtils.inFolder("modl_instance/" + name.toUpperCase(Locale.ROOT) + "/a.png", folder)).as(name).isTrue();
            assertThat(StorageKeyUtils.inFolder("modl_instance/evidence/" + name + "/a.png", folder)).as(name).isFalse();
            assertThat(StorageKeyUtils.inFolder("elsewhere/" + name + "/a.png", folder)).as(name).isFalse();
            assertThat(StorageKeyUtils.categoryOf("modl_instance/" + name + "/a.png")).as(name).isEmpty();
        }
    }

    @Test
    void entitySegmentsNeverStartWithADot() {
        String key = StorageKeyUtils.buildKey("..evidence", ".hidden.png", "..PUN-1");

        assertThat(key.split("/")).allMatch(segment -> !segment.startsWith("."));
        assertThat(key).startsWith("modl_instance/evidence/PUN-1/");
    }

    @ParameterizedTest
    @ValueSource(strings = {"new", "NEW", "New", " new "})
    void everySpellingOfTheAnonymousEntityLandsUnderOneSharedFolder(String entityId) {
        String ticketKey = StorageKeyUtils.buildKey("ticket", "shot.png", entityId);
        String appealKey = StorageKeyUtils.buildKey("appeal", "shot.png", entityId);

        assertThat(ticketKey).startsWith("modl_instance/tickets/new/");
        assertThat(appealKey).startsWith("modl_instance/appeal/new/");
    }

    @Test
    void windowsDeviceNamesAreMappedToSafeSegments() {
        String key = StorageKeyUtils.buildKey("evidence", "CON.png", "nul");

        assertThat(key).startsWith("modl_instance/evidence/_nul/").endsWith("-_CON.png");
        assertThat(StorageKeyUtils.buildKey("aux", "file.png", null)).startsWith("modl_instance/_aux/");
    }

    @Test
    void aLongFileNameKeepsItsExtension() {
        String longName = "a".repeat(200) + ".mp4";

        String inRecord = StorageKeyUtils.extractFileName(StorageKeyUtils.buildKey("ticket", longName, "T-1"));

        assertThat(inRecord).hasSize(UUID_LENGTH + 1 + 128).endsWith("a.mp4");
        assertThat(StorageKeyUtils.buildKey("article", longName, null)).endsWith(".mp4");
    }

    @Test
    void trailingDotsNeverHideTheEnding() {
        assertThat(StorageKeyUtils.storedFileName("virus.exe.")).isEqualTo("virus.exe");
        assertThat(StorageKeyUtils.storedFileName("shot.png...")).isEqualTo("shot.png");
        assertThat(StorageKeyUtils.storedFileName("...")).isEqualTo("upload.bin");
        assertThat(StorageKeyUtils.storedFileName("a".repeat(120) + "." + ".".repeat(7) + "b".repeat(20))).isEqualTo("a".repeat(120));
        assertThat(StorageKeyUtils.buildKey("ticket", "shot.png.", "T-1")).endsWith("-shot.png");
    }

    @Test
    void aLongFileNameWithoutAShortExtensionIsOnlyCut() {
        String withoutDot = StorageKeyUtils.extractFileName(StorageKeyUtils.buildKey("ticket", "b".repeat(200), "T-1"));
        String withLongEnding = StorageKeyUtils.extractFileName(
            StorageKeyUtils.buildKey("ticket", "c".repeat(120) + "." + "d".repeat(80), "T-1"));

        assertThat(withoutDot).hasSize(UUID_LENGTH + 1 + 128).endsWith("b".repeat(128));
        assertThat(withLongEnding).hasSize(UUID_LENGTH + 1 + 128).endsWith("." + "d".repeat(7));
    }

    @Test
    void entityLessKeysLiveUnderTheirFolderPrefix() {
        String key = StorageKeyUtils.buildKey("icons/homepage", "icon.png", null);

        assertThat(key).startsWith(StorageKeyUtils.folderPrefix("icons/homepage")).endsWith(".png");
        assertThat(StorageKeyUtils.folderPrefix("icons/homepage")).isEqualTo("modl_instance/icons_homepage/");
    }

    @Test
    void everyCategoryWritesIntoAFolderThatClassifiesBackToIt() {
        for (MediaCategory category : MediaCategory.values()) {
            String key = StorageKeyUtils.buildKey(category, "file.bin", null);

            assertThat(StorageKeyUtils.categoryOf(key)).as(key).contains(category);
        }
        assertThat(StorageKeyUtils.buildKey(MediaCategory.REPLAY, "replay.modlreplay", null)).startsWith("modl_instance/replays/");
    }

    @Test
    void uniqueKeysUseTheGivenExtensionUnderTheFolderPrefix() {
        String first = StorageKeyUtils.uniqueKey("icons/panel", ".webp");
        String second = StorageKeyUtils.uniqueKey("icons/panel", ".webp");

        assertThat(first).startsWith("modl_instance/icons_panel/").endsWith(".webp").isNotEqualTo(second);
    }

    @Test
    void theOriginalFileNameHasNoUniquePrefix() {
        String key = StorageKeyUtils.buildKey(MediaCategory.TICKET, "notes.txt", "T-1");

        assertThat(StorageKeyUtils.originalFileName(key)).isEqualTo("notes.txt");
        assertThat(StorageKeyUtils.originalFileName("modl_instance/evidence/0b7f7a44-52c3-4a9e-9d0c-2f1f0f2f9f11.png"))
            .isEqualTo("0b7f7a44-52c3-4a9e-9d0c-2f1f0f2f9f11.png");
    }
}

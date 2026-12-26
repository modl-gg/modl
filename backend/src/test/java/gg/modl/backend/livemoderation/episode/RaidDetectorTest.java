package gg.modl.backend.livemoderation.episode;

import static org.assertj.core.api.Assertions.assertThat;

import gg.modl.backend.livemoderation.settings.LiveRaidPolicy;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class RaidDetectorTest {
    private static final Instant START = Instant.parse("2026-12-01T12:00:00Z");
    private static final LiveRaidPolicy POLICY = LiveRaidPolicy.DEFAULTS;

    private final RaidDetector detector = new RaidDetector();

    @Test
    void aShareOfFlaggedPlayersAboveTheFloorIsOneRaidHeldForTenMinutes() {
        for (int player = 0; player < 4; player++) {
            assertThat(detector.flagged("lobby", "p" + player, START, 40, POLICY)).isEmpty();
        }

        assertThat(detector.flagged("lobby", "p4", START, 40, POLICY)).hasValueSatisfying(raid -> {
            assertThat(raid.kind()).isEqualTo(RaidDetector.RaidKind.FLAGGED_SHARE);
            assertThat(raid.players()).isEqualTo(5);
        });
        assertThat(detector.flagged("lobby", "p5", START.plusSeconds(1), 40, POLICY)).isEmpty();
        assertThat(detector.inRaid("lobby", START.plus(RaidDetector.RAID_HOLD).minusSeconds(1))).isTrue();
        assertThat(detector.inRaid("lobby", START.plus(RaidDetector.RAID_HOLD))).isFalse();
    }

    @Test
    void aNewServerIsStillWatchedWhenManyServersWereFlagged() {
        for (int server = 0; server < RaidDetector.MAX_SERVERS; server++) {
            detector.flagged("server-" + server, "p1", START, 10, POLICY);
        }
        for (int player = 0; player < 4; player++) {
            detector.flagged("lobby", "p" + player, START, 40, POLICY);
        }

        assertThat(detector.flagged("lobby", "p4", START, 40, POLICY)).isPresent();
    }

    @Test
    void theSameFlaggedPlayerCountsOnce() {
        for (int repeat = 0; repeat < 10; repeat++) {
            assertThat(detector.flagged("lobby", "p1", START, 10, POLICY)).isEmpty();
        }
    }

    @Test
    void aLargeServerNeedsItsShareOfPlayers() {
        for (int player = 0; player < 9; player++) {
            assertThat(detector.flagged("lobby", "p" + player, START, 200, POLICY)).isEmpty();
        }

        assertThat(detector.flagged("lobby", "p9", START, 200, POLICY)).isPresent();
    }

    @Test
    void flagsOutsideTheWindowDoNotCount() {
        for (int player = 0; player < 4; player++) {
            detector.flagged("lobby", "p" + player, START, 10, POLICY);
        }

        assertThat(detector.flagged("lobby", "p4", START.plusSeconds(POLICY.flaggedWindowSeconds() + 1L), 10, POLICY)).isEmpty();
    }

    @Test
    void aRepeatedLongLineFromThreePlayersIsARaid() {
        String line = "join my server now at example";

        assertThat(detector.line("lobby", "p1", line, true, START, POLICY)).isEmpty();
        assertThat(detector.line("lobby", "p2", line, true, START, POLICY)).isEmpty();
        assertThat(detector.line("lobby", "p3", line, true, START, POLICY))
            .hasValueSatisfying(raid -> assertThat(raid.kind()).isEqualTo(RaidDetector.RaidKind.REPEATED_LINE));
    }

    @Test
    void shortOrNonQualifyingLinesAreIgnored() {
        for (int player = 0; player < 5; player++) {
            assertThat(detector.line("lobby", "p" + player, "gg", true, START, POLICY)).isEmpty();
            assertThat(detector.line("lobby", "p" + player, "a long harmless line here", false, START, POLICY)).isEmpty();
        }
    }

    @Test
    void serversAreJudgedApart() {
        String line = "join my server now at example";
        detector.line("lobby", "p1", line, true, START, POLICY);
        detector.line("survival", "p2", line, true, START, POLICY);

        assertThat(detector.line("hub", "p3", line, true, START, POLICY)).isEmpty();
    }

    @Test
    void aRaidEscalatesOnceAndCollapsesTheRestOfItsParticipantsUntilItsHoldEnds() {
        assertThat(detector.collapse("lobby", "p0", List.of(), false, START)).isEqualTo(RaidDetector.Collapse.NONE);
        for (int player = 0; player < 5; player++) {
            detector.flagged("lobby", "p" + player, START, 40, POLICY);
        }

        assertThat(detector.collapse("lobby", "p0", List.of(), false, START)).isEqualTo(RaidDetector.Collapse.LEAD);
        assertThat(detector.collapse("lobby", "p1", List.of(), false, START.plusSeconds(5))).isEqualTo(RaidDetector.Collapse.WAITING);
        detector.settled("lobby", "p0", true);
        assertThat(detector.collapse("lobby", "p1", List.of(), false, START.plusSeconds(5))).isEqualTo(RaidDetector.Collapse.COLLAPSED);
        assertThat(detector.collapse("hub", "p1", List.of(), false, START)).isEqualTo(RaidDetector.Collapse.NONE);
        assertThat(detector.collapse("lobby", "p1", List.of(), false, START.plus(RaidDetector.RAID_HOLD)))
            .isEqualTo(RaidDetector.Collapse.NONE);
    }

    @Test
    void aLeadWithoutATicketFreesTheRaidForTheNextPlayerUpToThreeTimes() {
        startRaid();
        for (int lead = 0; lead < RaidDetector.MAX_LEADS; lead++) {
            assertThat(detector.collapse("lobby", "p" + lead, List.of(), false, START)).isEqualTo(RaidDetector.Collapse.LEAD);
            detector.settled("lobby", "p" + lead, false);
        }

        assertThat(detector.collapse("lobby", "p3", List.of(), false, START)).isEqualTo(RaidDetector.Collapse.COLLAPSED);
    }

    @Test
    void onlyTheLeadOfTheActiveRaidSettlesIt() {
        startRaid();
        assertThat(detector.collapse("lobby", "p0", List.of(), false, START)).isEqualTo(RaidDetector.Collapse.LEAD);
        detector.settled("lobby", "p1", true);
        assertThat(detector.collapse("lobby", "p1", List.of(), false, START)).isEqualTo(RaidDetector.Collapse.WAITING);

        detector.clear();
        startRaid();
        detector.settled("lobby", "p0", true);
        assertThat(detector.collapse("lobby", "p1", List.of(), false, START)).isEqualTo(RaidDetector.Collapse.LEAD);
    }

    @Test
    void aPlayerWhoJoinsWhileTheShareIsMetBelongsToTheRaidWithoutExtendingIt() {
        startRaid();

        assertThat(detector.flagged("lobby", "late", START.plusSeconds(30), 40, POLICY)).isEmpty();

        assertThat(detector.collapse("lobby", "late", List.of(), false, START.plusSeconds(31))).isEqualTo(RaidDetector.Collapse.LEAD);
        assertThat(detector.inRaid("lobby", START.plus(RaidDetector.RAID_HOLD))).isFalse();
    }

    @Test
    void aPlayerFlaggedAfterTheShareFellIsOutsideTheRaid() {
        startRaid();
        Instant quiet = START.plusSeconds(POLICY.flaggedWindowSeconds() + 1L);

        assertThat(detector.flagged("lobby", "late", quiet, 40, POLICY)).isEmpty();

        assertThat(detector.collapse("lobby", "late", List.of(), false, quiet)).isEqualTo(RaidDetector.Collapse.NONE);
    }

    @Test
    void aPlayerOutsideTheRaidAndAnExemptCandidateAreNeverCollapsed() {
        for (int player = 0; player < 5; player++) {
            detector.flagged("lobby", "p" + player, START, 40, POLICY);
        }

        assertThat(detector.collapse("lobby", "p0", List.of(), false, START)).isEqualTo(RaidDetector.Collapse.LEAD);
        assertThat(detector.collapse("lobby", "bystander", List.of("you are all terrible"), false, START))
            .isEqualTo(RaidDetector.Collapse.NONE);
        assertThat(detector.collapse("lobby", "p2", List.of(), true, START)).isEqualTo(RaidDetector.Collapse.NONE);
    }

    @Test
    void aRepeatedLineRaidCollapsesAnyoneWhoSendsThatLine() {
        String line = "join my server now at example";
        for (int player = 0; player < 4; player++) {
            detector.line("lobby", "p" + player, line, true, START, POLICY);
        }

        assertThat(detector.collapse("lobby", "p0", List.of(RaidDetector.normalized(line)), false, START))
            .isEqualTo(RaidDetector.Collapse.LEAD);
        detector.settled("lobby", "p0", true);
        assertThat(detector.collapse("lobby", "newcomer", List.of(RaidDetector.normalized("Join  my server NOW at example")), false, START))
            .isEqualTo(RaidDetector.Collapse.COLLAPSED);
        assertThat(detector.collapse("lobby", "newcomer", List.of("something else"), false, START))
            .isEqualTo(RaidDetector.Collapse.NONE);
    }

    @Test
    void playersWhoRepeatALineDuringAHeldRaidJoinItWithoutASecondAlert() {
        for (int player = 0; player < 5; player++) {
            detector.flagged("lobby", "p" + player, START, 40, POLICY);
        }
        assertThat(detector.collapse("lobby", "p0", List.of(), false, START)).isEqualTo(RaidDetector.Collapse.LEAD);
        detector.settled("lobby", "p0", true);
        String line = RaidDetector.normalized("join the raid server right now everyone");

        for (int raider = 0; raider < 3; raider++) {
            assertThat(detector.line("lobby", "r" + raider, line, true, START.plusSeconds(60), POLICY)).isEmpty();
        }

        assertThat(detector.collapse("lobby", "r0", List.of(), false, START.plusSeconds(80))).isEqualTo(RaidDetector.Collapse.COLLAPSED);
        assertThat(detector.collapse("lobby", "late", List.of(line), false, START.plusSeconds(80)))
            .isEqualTo(RaidDetector.Collapse.COLLAPSED);
        assertThat(detector.collapse("lobby", "bystander", List.of("you are all terrible"), false, START.plusSeconds(80)))
            .isEqualTo(RaidDetector.Collapse.NONE);
    }

    @Test
    void aLineRepeatedByTooFewPlayersDuringAHeldRaidStaysOutsideIt() {
        for (int player = 0; player < 5; player++) {
            detector.flagged("lobby", "p" + player, START, 40, POLICY);
        }
        String line = RaidDetector.normalized("join the raid server right now everyone");
        detector.line("lobby", "r0", line, true, START, POLICY);
        detector.line("lobby", "r1", line, true, START, POLICY);

        assertThat(detector.collapse("lobby", "r0", List.of(line), false, START)).isEqualTo(RaidDetector.Collapse.NONE);
    }

    @Test
    void clearingEndsTheHoldSoTheNextRaidAlertsAgain() {
        for (int player = 0; player < 5; player++) {
            detector.flagged("lobby", "p" + player, START, 40, POLICY);
        }
        detector.clear();

        for (int player = 5; player < 9; player++) {
            assertThat(detector.flagged("lobby", "p" + player, START.plusSeconds(1), 40, POLICY)).isEmpty();
        }
        assertThat(detector.flagged("lobby", "p9", START.plusSeconds(1), 40, POLICY)).isPresent();
    }

    @Test
    void cleanRepeatedLinesNeverStartARaid() {
        for (int player = 0; player < 20; player++) {
            assertThat(detector.line("lobby", "p" + player, "hello everyone how are you", false, START, POLICY)).isEmpty();
        }
    }

    private void startRaid() {
        for (int player = 0; player < 5; player++) {
            detector.flagged("lobby", "p" + player, START, 40, POLICY);
        }
    }
}

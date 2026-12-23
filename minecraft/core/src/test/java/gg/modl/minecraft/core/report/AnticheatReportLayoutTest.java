package gg.modl.minecraft.core.report;

import gg.modl.minecraft.core.impl.menus.util.ReportRenderUtil;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class AnticheatReportLayoutTest {
    @Test
    void theTriggerWrittenIntoTheHeadIsReadBack() {
        String content = AnticheatReportLayout.head("Steve", "GRIM Reach (VL: 5)") + "**Recent violations:**\n```\nline\n```";

        assertEquals("Trigger: GRIM Reach (VL: 5)", AnticheatReportLayout.triggerLine(content));
        assertEquals("Trigger: GRIM Reach (VL: 5)", ReportRenderUtil.extractReportDetails(content, "subject"));
    }

    @Test
    void aPlayerReportHasNoTriggerAndShowsItsFirstLine() {
        String content = "**Flying** around spawn\nsecond line";

        assertNull(AnticheatReportLayout.triggerLine(content));
        assertEquals("Flying around spawn", ReportRenderUtil.extractReportDetails(content, "subject"));
    }
}

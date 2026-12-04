package gg.modl.minecraft.core.packet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

public final class PacketInterceptionPolicy {
    public static final String CONFIG_KEY = "proxy.packet_interception";
    public static final String PACKETEVENTS_PLUGIN_ID = "packetevents";

    private PacketInterceptionPolicy() {}

    public static PacketInterceptionDecision decide(PacketInterceptionMode mode, ProxyPluginRegistry registry) {
        String packetEventsVersion = registry.versionOf(PACKETEVENTS_PLUGIN_ID);
        if (packetEventsVersion == null) {
            return PacketInterceptionDecision.unavailable("PacketEvents is not installed on this proxy, so proxy "
                    + "menus and secure-chat enforcement are off. Install PacketEvents to turn them on");
        }
        if (!PacketEventsVersion.isSupported(packetEventsVersion)) {
            return PacketInterceptionDecision.disabled(PacketEventsVersion.unsupportedReason(packetEventsVersion)
                    + ", so proxy menus and secure-chat enforcement are off. Update PacketEvents to turn them on",
                    Collections.<PipelineConflict>emptyList());
        }

        List<PipelineConflict> conflicts = detectConflicts(registry);

        if (mode == PacketInterceptionMode.DISABLED) {
            return PacketInterceptionDecision.disabled("'" + CONFIG_KEY + "' is set to disabled", conflicts);
        }
        if (conflicts.isEmpty()) {
            return PacketInterceptionDecision.enabled("no conflicting packet-rewriting plugin was detected");
        }
        if (mode == PacketInterceptionMode.ENABLED) {
            return PacketInterceptionDecision.overridden("'" + CONFIG_KEY + "' is set to enabled, overriding the "
                    + names(conflicts) + " conflict. Players will hang during login unless you "
                    + remediations(conflicts), conflicts);
        }
        return PacketInterceptionDecision.disabled("packet rewriting by " + names(conflicts) + " is incompatible "
                + "with modl's, so proxy menus and secure-chat enforcement are off. To turn them back on, "
                + remediations(conflicts) + ", then set '" + CONFIG_KEY + ": enabled'", conflicts);
    }

    private static List<PipelineConflict> detectConflicts(ProxyPluginRegistry registry) {
        List<PipelineConflict> conflicts = new ArrayList<>();
        for (PipelineConflict conflict : PipelineConflict.known()) {
            if (registry.isPresent(conflict.getPluginId())) conflicts.add(conflict);
        }
        return Collections.unmodifiableList(conflicts);
    }

    private static String names(List<PipelineConflict> conflicts) {
        return join(conflicts, PipelineConflict::getDisplayName);
    }

    private static String remediations(List<PipelineConflict> conflicts) {
        return join(conflicts, PipelineConflict::getRemediation);
    }

    private static String join(List<PipelineConflict> conflicts, Function<PipelineConflict, String> part) {
        List<String> parts = new ArrayList<>(conflicts.size());
        for (PipelineConflict conflict : conflicts) parts.add(part.apply(conflict));
        return joinWithSerialComma(parts);
    }

    static String joinWithSerialComma(List<String> items) {
        StringBuilder joined = new StringBuilder();
        int last = items.size() - 1;
        for (int index = 0; index <= last; index++) {
            if (index > 0) joined.append(separatorBefore(index, last));
            joined.append(items.get(index));
        }
        return joined.toString();
    }

    private static String separatorBefore(int index, int last) {
        if (index < last) return ", ";
        return last == 1 ? " and " : ", and ";
    }
}

package gg.modl.minecraft.core.selfupdate;

import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.plugin.PluginUpdateTarget;

public interface UpdateExchange {
    PluginUpdateReport report();

    void answered(PluginUpdateTarget target);

    void pushed(PluginUpdateTarget target);

    void linkLost();

    Runnable onReportChanged(Runnable listener);
}

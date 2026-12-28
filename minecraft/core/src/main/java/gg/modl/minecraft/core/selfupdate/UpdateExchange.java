package gg.modl.minecraft.core.selfupdate;

import gg.modl.update.PluginUpdateReport;
import gg.modl.update.PluginUpdateTarget;

public interface UpdateExchange {
    PluginUpdateReport report();

    void answered(PluginUpdateTarget target);

    void pushed(PluginUpdateTarget target);

    void linkLost();

    Runnable onReportChanged(Runnable listener);
}

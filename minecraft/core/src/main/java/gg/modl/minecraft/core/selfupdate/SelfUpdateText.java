package gg.modl.minecraft.core.selfupdate;

import gg.modl.minecraft.core.connection.PanelLocations;
import gg.modl.update.plugin.PluginUpdate;
import gg.modl.update.plugin.PluginUpdateReport;
import gg.modl.update.version.ReleaseVersion;

import java.nio.file.Path;

final class SelfUpdateText {
    static final String UP_TO_DATE = "up to date";

    private final String restart;

    SelfUpdateText(boolean proxy) {
        this.restart = proxy ? "Restart this proxy" : "Restart this server";
    }

    String ready(ReleaseVersion next) {
        return "modl " + next + " is ready. " + restart + " to finish the update.";
    }

    String downloading(ReleaseVersion next) {
        return "modl " + next + " is being downloaded for this server. " + restart + " once it is ready.";
    }

    String updated(PluginUpdate update) {
        return "This server now runs modl " + update.to() + " (before: " + update.from() + ").";
    }

    String blocked(ReleaseVersion next, String reason) {
        return "modl " + next + " cannot be installed on this server: " + withoutPeriod(reason) + ".";
    }

    String didNotStart(PluginUpdate update, String reason) {
        return "modl " + update.to() + " did not start (" + withoutPeriod(reason) + "). " + returnTo(update.from());
    }

    String keptStopping(PluginUpdate update) {
        return "modl " + update.to() + " stopped " + PluginUpdate.MAX_STARTS + " times before it was ready.";
    }

    String cancelled(PluginUpdate update) {
        return "The update to modl " + update.to() + " was cancelled. " + returnTo(update.from());
    }

    String returnTo(ReleaseVersion previous) {
        return restart + " to return to modl " + previous + ".";
    }

    String returned(ReleaseVersion failed, ReleaseVersion running, String reason) {
        return "modl " + failed + " did not start on this server, so modl " + running + " is back. Reason: " + withoutPeriod(reason) + ".";
    }

    String putBack(ReleaseVersion refused, ReleaseVersion running) {
        return "modl " + running + " was put back on this server, so modl " + refused + " is not installed again until you press"
                + " Try again in " + PanelLocations.UPDATES + ".";
    }

    String notPutBack(ReleaseVersion previous, String reason) {
        return "modl " + previous + " could not be put back: " + withoutPeriod(reason) + ".";
    }

    String staysBecauseOfThePanel(PluginUpdate returning) {
        return notPutBack(returning.from(), "the data of the panel on this server already belongs to modl " + returning.to());
    }

    String notWritten(Path file, String reason) {
        return "modl could not write " + file + " (" + withoutPeriod(reason) + "), so it may lose track of its last update.";
    }

    String panelFollows() {
        return "The modl server is updated next. modl reconnects on its own afterwards.";
    }

    String status(PluginUpdateReport report) {
        switch (report.status()) {
            case CURRENT:
                return UP_TO_DATE;
            case DOWNLOADING:
                return "downloading modl " + report.version();
            case READY:
                return "modl " + report.version() + " is ready and waits for the other servers";
            case RESTART:
                return "restart to change to modl " + report.version();
            case BLOCKED:
            case FAILED:
            case OTHER:
                return "modl " + report.version() + " is not installed (" + report.problem() + ")";
        }
        throw new IllegalStateException("Unhandled status " + report.status());
    }

    private static String withoutPeriod(String reason) {
        return reason.endsWith(".") ? reason.substring(0, reason.length() - 1) : reason;
    }
}

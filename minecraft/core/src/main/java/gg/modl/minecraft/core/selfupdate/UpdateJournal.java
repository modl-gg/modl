package gg.modl.minecraft.core.selfupdate;

import gg.modl.update.plugin.PluginStart;
import gg.modl.update.plugin.PluginUpdate;
import gg.modl.update.plugin.PluginUpdateRecord;
import gg.modl.update.state.PluginUpdateFiles;
import gg.modl.update.state.UpdateStateException;
import gg.modl.update.version.ReleaseVersion;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.time.Instant;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

final class UpdateJournal {
    private final PluginUpdateFiles files;
    private final Consumer<IOException> onUnwritten;
    private PluginUpdateRecord known = PluginUpdateRecord.EMPTY;
    private boolean written = true;

    UpdateJournal(PluginUpdateFiles files, Consumer<IOException> onUnwritten) {
        this.files = files;
        this.onUnwritten = onUnwritten;
    }

    synchronized PluginStart recordStart(ReleaseVersion running, Instant now) throws UpdateStateException {
        try {
            PluginStart start = files.recordStart(running, now);
            known = start.record();
            return start;
        } catch (UpdateStateException damaged) {
            throw damaged;
        } catch (IOException unwritable) {
            PluginStart start = files.read().startedBy(running, now);
            keep(start.record(), unwritable);
            return start;
        }
    }

    synchronized PluginUpdateRecord read() throws UpdateStateException {
        if (written) known = files.read();
        return known;
    }

    synchronized PluginUpdateRecord change(UnaryOperator<PluginUpdateRecord> change) throws IOException {
        PluginUpdateRecord latest = known;
        known = files.change(written ? change : recorded -> change.apply(latest));
        written = true;
        return known;
    }

    @Nullable PluginUpdate changeCurrent(UnaryOperator<PluginUpdate> change) throws IOException {
        return change(record -> record.changingCurrent(change)).current();
    }

    synchronized PluginUpdateRecord decide(UnaryOperator<PluginUpdateRecord> decision) {
        try {
            return change(decision);
        } catch (IOException unwritable) {
            PluginUpdateRecord decided = decision.apply(known);
            keep(decided, unwritable);
            return decided;
        }
    }

    void decideCurrent(UnaryOperator<PluginUpdate> decision) {
        decide(record -> record.changingCurrent(decision));
    }

    synchronized boolean settle() {
        if (!written) decide(UnaryOperator.identity());
        return written;
    }

    boolean discardDamaged() throws IOException {
        return files.discardDamaged();
    }

    private void keep(PluginUpdateRecord record, IOException unwritable) {
        known = record;
        written = false;
        onUnwritten.accept(unwritable);
    }
}

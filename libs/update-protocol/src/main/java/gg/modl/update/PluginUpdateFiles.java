package gg.modl.update;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.function.UnaryOperator;

public final class PluginUpdateFiles {
    private final UpdateFiles files;

    public PluginUpdateFiles(UpdateFiles files) {
        this.files = files;
    }

    public PluginUpdateRecord read() throws UpdateStateException {
        Path file = files.pluginUpdateFile();
        JsonFields fields = files.read(file);
        if (fields == null) {
            return PluginUpdateRecord.EMPTY;
        }
        try {
            return PluginUpdateRecord.fromJson(fields);
        } catch (InvalidJsonFieldException | RuntimeException e) {
            throw new UpdateStateException(file, "is damaged (" + e.getMessage() + ")", e);
        }
    }

    public PluginStart recordStart(ReleaseVersion running, Instant now) throws IOException {
        return files.locked(() -> {
            PluginUpdateRecord recorded = read();
            PluginStart start = recorded.startedBy(running, now);
            write(recorded, start.record());
            return start;
        });
    }

    public PluginUpdateRecord change(UnaryOperator<PluginUpdateRecord> change) throws IOException {
        return files.locked(() -> {
            PluginUpdateRecord recorded = read();
            PluginUpdateRecord changed = change.apply(recorded);
            write(recorded, changed);
            return changed;
        });
    }

    public @Nullable PluginUpdate changeCurrent(UnaryOperator<PluginUpdate> change) throws IOException {
        return change(recorded -> recorded.changingCurrent(change)).current();
    }

    public boolean discardDamaged() throws IOException {
        return files.locked(() -> {
            if (!Files.isReadable(files.pluginUpdateFile()) || isWrittenByNewerModl()) {
                return false;
            }
            UpdateFiles.deleteDurably(files.pluginUpdateFile());
            return true;
        });
    }

    private boolean isWrittenByNewerModl() {
        try {
            JsonFields fields = files.read(files.pluginUpdateFile());
            return fields != null && StateFormat.isLater(fields, PluginUpdateRecord.FORMAT);
        } catch (UpdateStateException damaged) {
            return false;
        }
    }

    private void write(PluginUpdateRecord recorded, PluginUpdateRecord changed) throws IOException {
        if (changed.equals(PluginUpdateRecord.EMPTY)) {
            UpdateFiles.deleteDurably(files.pluginUpdateFile());
        } else if (!changed.equals(recorded)) {
            files.writeAtomically(files.pluginUpdateFile(), Json.write(changed.toJson()));
        }
    }
}

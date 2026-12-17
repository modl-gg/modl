package gg.modl.minecraft.features;

import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.features.locale.FeaturesLocaleManager;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public final class FeaturesReloadPresenter {
    private final FeaturesLocaleManager localeManager;
    private final FeaturesReloader reloader;

    public FeaturesReloadPresenter(FeaturesLocaleManager localeManager, FeaturesReloader reloader) {
        this.localeManager = localeManager;
        this.reloader = reloader;
    }

    public void reload(Consumer<ChatText> output) {
        output.accept(localeManager.text("command.modlserver.reloading"));
        reloader.reload(result -> {
            for (ChatText message : describe(result)) {
                output.accept(message);
            }
        });
    }

    public ChatText usage() {
        return localeManager.text("command.modlserver.usage");
    }

    public ChatText noPermission() {
        return localeManager.text("command.modlserver.no_permission");
    }

    private List<ChatText> describe(FeaturesReloadResult result) {
        List<ChatText> messages = new ArrayList<>();
        messages.add(result.isSuccessful()
                ? localeManager.text("command.modlserver.reloaded")
                : localeManager.text("command.modlserver.reload_failed",
                        mapOf("files", result.describeFailures())));
        if (result.needsRestart()) {
            messages.add(localeManager.text("command.modlserver.restart_required",
                    mapOf("keys", result.describeRestartRequired())));
        }
        return messages;
    }
}

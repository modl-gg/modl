package gg.modl.minecraft.core.voice;

import gg.modl.minecraft.core.locale.LocaleManager;
import gg.modl.minecraft.core.text.ChatText;
import gg.modl.minecraft.core.text.TextClick;

import java.util.Optional;
import java.util.function.Supplier;

import static gg.modl.minecraft.core.util.Java8Collections.mapOf;

public final class LocaleVoiceTexts implements VoiceTexts {
    static final String MUTED_NOTICE = "voice.muted_notice";
    static final String PROCESSING_NOTICE = "voice.processing_notice";
    static final String PROCESSING_NOTICE_UNLINKED = "voice.processing_notice_unlinked";
    static final String PROCESSING_PAGE = "/privacy/moderation";

    private final Supplier<LocaleManager> locale;
    private final Supplier<Optional<String>> panelUrl;

    public LocaleVoiceTexts(Supplier<LocaleManager> locale, Supplier<Optional<String>> panelUrl) {
        this.locale = locale;
        this.panelUrl = panelUrl;
    }

    @Override
    public ChatText mutedNotice(long remainingMillis) {
        LocaleManager messages = locale.get();
        ChatText suffix = remainingMillis <= 0 || remainingMillis == Long.MAX_VALUE ? ChatText.empty()
                : messages.text("punishment_words.for_duration", mapOf("duration", messages.formatDuration(remainingMillis)));
        return messages.text(MUTED_NOTICE, mapOf("for_duration", suffix));
    }

    @Override
    public ChatText processingNotice() {
        Optional<String> page = panelUrl.get().map(LocaleVoiceTexts::processingPage);
        if (!page.isPresent()) return locale.get().text(PROCESSING_NOTICE_UNLINKED);
        ChatText link = ChatText.value(page.get()).onClick(TextClick.openUrl(page.get()));
        return locale.get().text(PROCESSING_NOTICE, mapOf("url", link));
    }

    static String processingPage(String panelUrl) {
        String base = panelUrl.endsWith("/") ? panelUrl.substring(0, panelUrl.length() - 1) : panelUrl;
        return base + PROCESSING_PAGE;
    }
}

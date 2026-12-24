package gg.modl.minecraft.core.network.link;

import gg.modl.minecraft.core.network.ModerationPages;
import gg.modl.minecraft.core.network.ModerationSnapshot;
import gg.modl.minecraft.core.util.PluginLogger;
import gg.modl.proto.modl.v1.ModerationStateEvent;
import gg.modl.proto.modl.v1.RealtimeEnvelope;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

final class ModerationStateSender {
    private final Predicate<RealtimeEnvelope> sender;
    private final BooleanSupplier pagesAccepted;
    private final PluginLogger logger;
    private @Nullable ModerationSnapshot latest;
    private boolean clippingNoticed;

    ModerationStateSender(Predicate<RealtimeEnvelope> sender, BooleanSupplier pagesAccepted, PluginLogger logger) {
        this.sender = sender;
        this.pagesAccepted = pagesAccepted;
        this.logger = logger;
    }

    synchronized void publish(ModerationSnapshot snapshot) {
        latest = snapshot;
        send(snapshot);
    }

    synchronized void resend() {
        ModerationSnapshot snapshot = latest;
        if (snapshot != null) send(snapshot);
    }

    private void send(ModerationSnapshot snapshot) {
        List<ModerationStateEvent> pages = ModerationStateProtos.pages(snapshot);
        if (pages.size() == 1) {
            send(pages.get(0));
            return;
        }
        if (!pagesAccepted.getAsBoolean()) {
            if (send(ModerationStateProtos.unpaged(pages.get(0)))) noticeClipping();
            return;
        }
        for (ModerationStateEvent page : pages) {
            if (!send(page)) return;
        }
    }

    private boolean send(ModerationStateEvent event) {
        return sender.test(RealtimeEnvelope.newBuilder().setModerationState(event).build());
    }

    private void noticeClipping() {
        if (clippingNoticed) return;
        clippingNoticed = true;
        logger.warning("[network] More than " + ModerationPages.PAGE_ENTRIES + " players are frozen or in staff mode; this modl server "
                + "passes on only the first " + ModerationPages.PAGE_ENTRIES + " of each until it is updated");
    }
}

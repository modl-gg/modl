package gg.modl.backend.ai.capability;

import gg.modl.backend.database.UnitOfWork;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.settings.service.SettingsDocumentService.RawSettingsState;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public final class UsageLedger {
    private static final SettingsCodec<UsageLedgerDocument> CODEC =
        SettingsCodec.of(UsageLedgerDocument.class, () -> UsageLedgerDocument.EMPTY);

    private final String type;
    private final SettingsDocumentService documents;
    private final UnitOfWork unitOfWork;

    public UsageLedger(SettingsType type, SettingsDocumentService documents, UnitOfWork unitOfWork) {
        this.type = type.id();
        this.documents = documents;
        this.unitOfWork = unitOfWork;
    }

    public Optional<UsageRefusal> tryCharge(String pool, UsageUnit unit, List<UsageCeiling> ceilings, Instant now) {
        return unitOfWork.write(() -> {
            RawSettingsState read = documents.getRawState(type);
            UsageLedgerDocument ledger = CODEC.decode(read.data());
            Optional<UsageRefusal> refusal = ledger.refusal(pool, unit, ceilings, now);
            if (refusal.isEmpty()) {
                documents.updateFrom(type, read, data -> CODEC.encode(ledger.charged(pool, unit, now)));
            }
            return refusal;
        });
    }

    public void refund(String pool, UsageUnit unit, Instant chargedAt) {
        unitOfWork.write(() -> {
            RawSettingsState read = documents.getRawState(type);
            UsageLedgerDocument ledger = CODEC.decode(read.data());
            documents.updateFrom(type, read, data -> CODEC.encode(ledger.refunded(pool, unit, chargedAt)));
        });
    }

    public long used(String pool, UsageMetric metric, UsageWindow window, Instant now) {
        return CODEC.decode(documents.getRawState(type).data()).pool(pool).used(metric, window, now);
    }
}

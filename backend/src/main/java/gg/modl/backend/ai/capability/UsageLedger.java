package gg.modl.backend.ai.capability;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.settings.service.SettingsDocumentService.RawSettingsState;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public final class UsageLedger {
    private static final String POOLS = "pools";
    private static final SettingsCodec<UsageLedgerDocument> CODEC =
        SettingsCodec.withoutDefaults(UsageLedgerDocument.class, () -> UsageLedgerDocument.EMPTY);

    private final String type;
    private final SettingsDocumentService documents;
    private final UnitOfWork unitOfWork;
    private final EarlierFormat earlierFormat;

    public UsageLedger(UsageBudgetDocument budget, SettingsDocumentService documents, UnitOfWork unitOfWork) {
        this(budget, documents, unitOfWork, EarlierFormat.NONE);
    }

    public UsageLedger(UsageBudgetDocument budget, SettingsDocumentService documents, UnitOfWork unitOfWork,
                       EarlierFormat earlierFormat) {
        this.type = budget.settingsType().id();
        this.documents = documents;
        this.unitOfWork = unitOfWork;
        this.earlierFormat = earlierFormat;
    }

    public Optional<UsageRefusal> tryCharge(String pool, UsageUnit unit, List<UsageCeiling> ceilings, Instant now) {
        return unitOfWork.write(() -> {
            RawSettingsState read = documents.getRawState(type);
            UsageLedgerDocument ledger = decode(read.data());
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
            UsageLedgerDocument ledger = decode(read.data());
            documents.updateFrom(type, read, data -> CODEC.encode(ledger.refunded(pool, unit, chargedAt)));
        });
    }

    public UsageLedgerDocument read() {
        return decode(documents.getRawState(type).data());
    }

    private UsageLedgerDocument decode(@Nullable Object data) {
        if (data instanceof Map<?, ?> document && !document.isEmpty() && !document.containsKey(POOLS)) {
            return earlierFormat.read(document);
        }
        return CODEC.decode(data);
    }

    @FunctionalInterface
    public interface EarlierFormat {
        EarlierFormat NONE = document -> UsageLedgerDocument.EMPTY;

        UsageLedgerDocument read(Map<?, ?> document);
    }
}

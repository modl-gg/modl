package gg.modl.backend.iplookup.settings;

import gg.modl.backend.database.unit.UnitOfWork;
import gg.modl.backend.settings.data.SettingsType;
import gg.modl.backend.settings.service.CachedSettingsDocument;
import gg.modl.backend.settings.service.SettingsCodec;
import gg.modl.backend.settings.service.SettingsDocumentService;
import gg.modl.backend.settings.service.SettingsWrite;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import org.springframework.stereotype.Component;

@Component
public class PlayerAddressSettingsStore {

    private final CachedSettingsDocument<PlayerAddressSettings> settings;
    private final CachedSettingsDocument<AddressForwardingNotice> notice;
    private final UnitOfWork unitOfWork;

    public PlayerAddressSettingsStore(SettingsDocumentService documents, UnitOfWork unitOfWork) {
        this.unitOfWork = unitOfWork;
        this.settings = new CachedSettingsDocument<>(SettingsType.PLAYER_ADDRESSES,
            SettingsCodec.withoutDefaults(PlayerAddressSettings.class, () -> PlayerAddressSettings.EMPTY), documents, unitOfWork);
        this.notice = new CachedSettingsDocument<>(SettingsType.ADDRESS_FORWARDING,
            SettingsCodec.withoutDefaults(AddressForwardingNotice.class, () -> AddressForwardingNotice.NONE), documents, unitOfWork);
    }

    public PlayerAddressSettings current() {
        return settings.current();
    }

    public PlayerAddressSettings update(UnaryOperator<PlayerAddressSettings> change) {
        return settings.update(change);
    }

    public PlayerAddressSettings update(UnaryOperator<PlayerAddressSettings> change,
                                        Consumer<SettingsWrite<PlayerAddressSettings>> inTheSameUnit) {
        return unitOfWork.write(() -> {
            SettingsWrite<PlayerAddressSettings> written = settings.change(change);
            inTheSameUnit.accept(written);
            return written.after().data();
        });
    }

    public AddressForwardingNotice notice() {
        return notice.current();
    }

    public AddressForwardingNotice updateNotice(UnaryOperator<AddressForwardingNotice> change) {
        return notice.update(change);
    }
}

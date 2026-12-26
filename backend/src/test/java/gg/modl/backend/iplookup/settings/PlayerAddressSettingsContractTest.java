package gg.modl.backend.iplookup.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import gg.modl.backend.instance.InstanceTestKit;
import gg.modl.backend.iplookup.model.IpLookupProvider;
import gg.modl.backend.log.service.PanelActionAuditor;
import gg.modl.backend.support.sql.DialectTarget;
import gg.modl.backend.support.sql.RetryInjection;
import gg.modl.backend.support.sql.SqlContractTest;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.io.TempDir;

class PlayerAddressSettingsContractTest {
    private static final String OWNER = "owner@example.com";

    @TempDir
    Path dataDirectory;

    @SqlContractTest
    void theProviderAndTheLimitAreSavedTogetherOrNotAtAll(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            PlayerAddressSettingsService service = service(kit);

            assertThatThrownBy(() -> service.update(kit.server(), OWNER, Optional.of("proxycheck_nokey"), Optional.of(1)))
                .hasFieldOrPropertyWithValue("machineCode", PlayerAddressSettingsService.LIMIT_INVALID);

            assertThat(service.view().provider()).isNull();
            assertThat(service(kit).view().choicePending()).isTrue();

            PlayerAddressSettingsView saved =
                service.update(kit.server(), OWNER, Optional.of("proxycheck_nokey"), Optional.of(25));

            assertThat(saved.provider()).isEqualTo(IpLookupProvider.PROXYCHECK_KEYLESS);
            assertThat(saved.sharedAccountLimit()).isEqualTo(25);
            assertThat(service(kit).view()).isEqualTo(saved);
        }
    }

    @SqlContractTest
    void settingsReadInsideAChangeThatRollsBackAreForgotten(DialectTarget target) {
        try (InstanceTestKit kit = InstanceTestKit.start(target, dataDirectory, new RetryInjection())) {
            PlayerAddressSettingsStore store = new PlayerAddressSettingsStore(kit.documents(), kit.unitOfWork());
            Runnable rolledBack = () -> {
                store.update(current -> current.withSharedAccountLimit(25));
                assertThat(store.current().effectiveSharedAccountLimit()).isEqualTo(25);
                throw new IllegalStateException("rolled back");
            };

            assertThatThrownBy(() -> kit.unitOfWork().write(rolledBack)).hasMessage("rolled back");

            assertThat(store.current()).isEqualTo(PlayerAddressSettings.EMPTY);
        }
    }

    private static PlayerAddressSettingsService service(InstanceTestKit kit) {
        return new PlayerAddressSettingsService(new PlayerAddressSettingsStore(kit.documents(), kit.unitOfWork()),
            mock(PanelActionAuditor.class), kit.unitOfWork(), kit.clock());
    }
}

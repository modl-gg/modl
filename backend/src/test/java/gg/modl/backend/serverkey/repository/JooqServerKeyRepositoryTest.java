package gg.modl.backend.serverkey.repository;

import static gg.modl.backend.database.jooq.Tables.SERVER_KEYS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import gg.modl.backend.database.InsertIfAbsent;
import gg.modl.backend.database.jooq.tables.records.ServerKeysRecord;
import gg.modl.backend.serverkey.ServerKey;
import gg.modl.backend.serverkey.ServerKeyScope;
import java.time.Instant;
import org.jooq.DSLContext;
import org.jooq.Result;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.jooq.tools.jdbc.MockConnection;
import org.jooq.tools.jdbc.MockResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

class JooqServerKeyRepositoryTest {
    private final Logger logger = (Logger) LoggerFactory.getLogger(JooqServerKeyRepository.class);
    private final ListAppender<ILoggingEvent> logged = new ListAppender<>();

    @BeforeEach
    void startListening() {
        logged.start();
        logger.addAppender(logged);
    }

    @AfterEach
    void stopListening() {
        logger.detachAppender(logged);
    }

    @Test
    void aKeyWithAnUnknownScopeIsSkippedAndNamedOnceWithoutItsKey() {
        JooqServerKeyRepository repository = new JooqServerKeyRepository(
            storing(row("k1", "Later", "FROM_A_LATER_VERSION"), row("k2", "Lobby", "BEHIND_PROXY")), mock(InsertIfAbsent.class));

        assertThat(repository.findAll()).extracting(ServerKey::id, ServerKey::scope)
            .containsExactly(tuple("k2", ServerKeyScope.BEHIND_PROXY));
        assertThat(repository.findAll()).hasSize(1);

        assertThat(logged.list).extracting(ILoggingEvent::getFormattedMessage).containsExactly(
            "Ignoring the server key Later (k1): this modl version does not know its scope FROM_A_LATER_VERSION");
    }

    private static DSLContext storing(ServerKeysRecord... rows) {
        DSLContext results = DSL.using(SQLDialect.SQLITE);
        Result<ServerKeysRecord> stored = results.newResult(SERVER_KEYS);
        for (ServerKeysRecord row : rows) {
            stored.add(row);
        }
        return DSL.using(new MockConnection(query -> new MockResult[] {new MockResult(rows.length, stored)}), SQLDialect.SQLITE);
    }

    private static ServerKeysRecord row(String id, String name, String scope) {
        ServerKeysRecord row = new ServerKeysRecord();
        row.setId(id);
        row.setName(name);
        row.setNameLower(name);
        row.setScope(scope);
        row.setAllowProxyCommands(false);
        row.setKeyHash("hash-of-" + id);
        row.setKeyHint("hint-of-" + id);
        row.setCreatedAt(Instant.EPOCH);
        return row;
    }
}

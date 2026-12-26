package com.quantumclk.erp.pms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.quantumclk.erp.events.NewEvent;
import com.quantumclk.erp.events.OutboxWriter;

/** pms-service skeleton (2.3-M2 slice 1, ADR-009): starts, is secured, has its shared tables in schema pms. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestSupport.class)
class PmsSkeletonTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;
    @Autowired OutboxWriter outbox;

    @Test
    void healthIsOpen() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void apiNeedsAStaffToken() throws Exception {
        mvc.perform(get("/api/v1/rooms").header("X-Correlation-Id", "trace-7"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Correlation-Id", "trace-7"))
                .andExpect(jsonPath("$.code").value("AUTH_REQUIRED"))
                .andExpect(jsonPath("$.correlationId").value("trace-7"));
    }

    @Test
    void sharedTablesAreInSchemaPmsAndModuleSchemasExist() {
        assertThat(jdbc.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'pms' ORDER BY table_name", String.class))
                .contains("audit_event", "idempotency_key", "outbox_event", "processed_event");
        assertThat(jdbc.queryForList("SELECT schema_name FROM information_schema.schemata", String.class))
                .contains("pms", "rooms");
    }

    @Test
    void auditIsAppendOnly() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO pms.audit_event (id, occurred_at, actor_label, action, entity_type) VALUES (?, now(), 'test', 'TEST', 'room')", id);
        assertThatThrownBy(() -> jdbc.update("UPDATE pms.audit_event SET action = 'CHANGED' WHERE id = ?", id))
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM pms.audit_event WHERE id = ?", id))
                .hasMessageContaining("append-only");
    }

    @Test
    void eventsAreWrittenToTheOutboxInSchemaPms() {
        // Counted by its own id: the test container is shared, so other tests' events may be in the table too.
        UUID id = new TransactionTemplate(txManager).execute(s -> outbox.write(new NewEvent(
                "rooms.events", "room_type", "t1", "SkeletonTestEvent", 1, Map.of("activeRooms", 0), "c1")));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pms.outbox_event WHERE id = ?", Integer.class, id)).isEqualTo(1);
        jdbc.update("DELETE FROM pms.outbox_event WHERE id = ?", id);
    }
}

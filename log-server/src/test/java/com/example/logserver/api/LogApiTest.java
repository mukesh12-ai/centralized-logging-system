package com.example.logserver.api;

import com.example.logserver.model.LogRecord;
import com.example.logserver.repo.FileLogRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Flux;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LogApiTest {

    private FileLogRepository repo;
    private LogApi api;

    @BeforeEach
    void setup() {
        repo = mock(FileLogRepository.class);
        api = new LogApi(repo);
    }

    // ✅ Correct LogRecord builder (matches the EXACT field order)
    private LogRecord sample(String user, String sev, String service, boolean blocked) {
        return new LogRecord(
                Instant.now().toString(),     // timestamp
                "login.audit",                // event.category
                "linux",                      // event.source.type
                user,                         // username
                "host1",                      // hostname
                sev,                          // severity
                service,                      // service
                "message",                    // raw.message
                blocked                       // is.blacklisted
        );
    }

    // ---------------------------------------------------------
    // ✅ Test: ingest() calls repo.append() and updates counters
    // ---------------------------------------------------------
    @Test
    void testIngestAppendsAndCounts() {
        LogRecord rec = sample("mukesh", "INFO", "linux_login", false);

        api.ingest(rec).block();

        // verify append()
        ArgumentCaptor<LogRecord> cap = ArgumentCaptor.forClass(LogRecord.class);
        verify(repo, times(1)).append(cap.capture());

        LogRecord saved = cap.getValue();
        assertEquals("mukesh", saved.username());
        assertEquals("INFO", saved.severity());

        // verify metrics
        Map<String, Object> m = api.metrics().block();
        assertEquals(1L, m.get("total.logs.received"));
    }



    // ---------------------------------------------------------
    // ✅ Test: limit
    // ---------------------------------------------------------
    @Test
    void testLimitWorks() {
        LogRecord r1 = sample("a", "INFO", "svc", false);
        LogRecord r2 = sample("b", "INFO", "svc", false);

        when(repo.query(any())).thenReturn(Flux.just(r1, r2));

        List<LogRecord> out = api.logs(
                null,
                null,
                null,
                null,
                1,
                "timestamp"
        ).collectList().block();

        assertEquals(1, out.size());
    }

    // ---------------------------------------------------------
    // ✅ Test: metrics calculations
    // ---------------------------------------------------------
    @Test
    void testMetrics() {

        api.ingest(sample("u1", "INFO",  "svc", false)).block();
        api.ingest(sample("u2", "ERROR", "svc", true)).block();

        Map<String, Object> m = api.metrics().block();

        assertEquals(2L, m.get("total.logs.received"));

        Map<String, Long> sev = (Map<String, Long>) m.get("logs.by.severity");
        assertEquals(1L, sev.get("INFO"));
        assertEquals(1L, sev.get("ERROR"));

        Map<String, Long> cat = (Map<String, Long>) m.get("logs.by.event.category");
        assertEquals(2L, cat.get("login.audit"));
    }
}

package com.example.logclient.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class LogGeneratorServiceTest {

    LogGeneratorService service;

    @BeforeEach
    void init() throws Exception {
        service = new LogGeneratorService();

        // Inject @Value fields (simulating Spring)
        setField("osType", "linux");
        setField("categoriesCsv", "login.audit,logout.audit");
        setField("instanceId", "client-1");
        setField("collectorHost", "localhost");
        setField("collectorPort", 9000);
        setField("collectorHttpUrl", "http://localhost:8082/ingest-tcp");
        setField("minInterval", 1000L);
        setField("maxInterval", 2000L);

        // Manually initialize the category counters
        Map<String, AtomicLong> byCat = getField("byCategory");
        byCat.put("login.audit", new AtomicLong());
        byCat.put("logout.audit", new AtomicLong());
    }

    private void setField(String name, Object value) throws Exception {
        Field f = LogGeneratorService.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(service, value);
    }

    @SuppressWarnings("unchecked")
    private <T> T getField(String name) throws Exception {
        Field f = LogGeneratorService.class.getDeclaredField(name);
        f.setAccessible(true);
        return (T) f.get(service);
    }

    @Test
    void testGenerateJsonStructure() {
        List<String> categories = List.of("login.audit", "logout.audit");

        String json = invokeGenerate(categories);

        assertNotNull(json);
        assertTrue(json.contains("\"timestamp\""));
        assertTrue(json.contains("\"event.category\""));
        assertTrue(json.contains("\"username\""));
        assertTrue(json.contains("\"hostname\""));
        assertTrue(json.contains("\"severity\""));
        assertTrue(json.contains("\"message\""));
        assertTrue(json.contains("\"client.instance\""));
    }

    @Test
    void testCountersIncrease() {
        List<String> categories = List.of("login.audit", "logout.audit");

        long beforeTotal = service.getTotalGenerated();

        invokeGenerate(categories);
        invokeGenerate(categories);

        long afterTotal = service.getTotalGenerated();
        assertEquals(beforeTotal + 2, afterTotal);

        Map<String, Long> cat = service.getByCategory();
        assertTrue(cat.get("login.audit") >= 0);
        assertTrue(cat.get("logout.audit") >= 0);
    }

    // Helper to invoke private generate() without running reactive loops
    private String invokeGenerate(List<String> categories) {
        try {
            var m = LogGeneratorService.class.getDeclaredMethod("generate", List.class);
            m.setAccessible(true);
            return (String) m.invoke(service, categories);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}

package com.example.logserver.api;

import com.example.logserver.model.LogRecord;
import com.example.logserver.repo.FileLogRepository;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.Comparator;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

@RestController
public class LogApi {

    private final FileLogRepository repo;

    private final AtomicLong total = new AtomicLong();

    private final Map<String, AtomicLong> byCategory =
            new java.util.concurrent.ConcurrentHashMap<>();

    private final Map<String, AtomicLong> bySeverity =
            new java.util.concurrent.ConcurrentHashMap<>();

    public LogApi(FileLogRepository repo) {
        this.repo = repo;
    }

    // -------------------------------------------------------
    // ✅ Ingest API
    // -------------------------------------------------------
    @PostMapping(path = "/ingest", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Mono<Void> ingest(@RequestBody LogRecord r) {

        repo.append(r);
        total.incrementAndGet();

        // Safe, normalized values
        String category = (r.eventCategory() != null ? r.eventCategory() : "unknown");
        String severity = (r.severity() != null ? r.severity().toUpperCase() : "INFO");

        byCategory.computeIfAbsent(category, k -> new AtomicLong()).incrementAndGet();
        bySeverity.computeIfAbsent(severity, k -> new AtomicLong()).incrementAndGet();

        return Mono.empty();
    }

    // -------------------------------------------------------
    // ✅ Query logs with filters + proper timestamp sorting
    // -------------------------------------------------------
    @GetMapping("/logs")
    public Flux<LogRecord> logs(
            @RequestParam(value = "service", required = false) String service,
            @RequestParam(value = "level", required = false) String level,
            @RequestParam(value = "username", required = false) String username,
            @RequestParam(value = "is.blacklisted", required = false) Boolean isBlacklisted,
            @RequestParam(value = "limit", required = false, defaultValue = "100") int limit,
            @RequestParam(value = "sort", required = false, defaultValue = "timestamp") String sort
    ) {

        Predicate<LogRecord> filter = r -> true;

        if (StringUtils.hasText(service))
            filter = filter.and(r -> service.equalsIgnoreCase(r.service()));

        if (StringUtils.hasText(level))
            filter = filter.and(r -> level.equalsIgnoreCase(r.severity()));

        if (StringUtils.hasText(username))
            filter = filter.and(r -> username.equalsIgnoreCase(r.username()));

        if (isBlacklisted != null)
            filter = filter.and(r -> r.isBlacklisted() == isBlacklisted);

        // ✅ Proper timestamp sorting (Instant.parse)
        Comparator<LogRecord> comp = Comparator.comparing(
                r -> {
                    try {
                        return Instant.parse(r.timestamp());
                    } catch (Exception e) {
                        return Instant.EPOCH;
                    }
                },
                Comparator.nullsLast(Comparator.naturalOrder())
        );

        return repo.query(filter)
                .sort(comp)
                .take(limit);
    }

    // -------------------------------------------------------
    // ✅ Metrics API
    // -------------------------------------------------------
    @GetMapping("/metrics")
    public Mono<Map<String, Object>> metrics() {
        Map<String, Object> m = new java.util.HashMap<>();

        m.put("total.logs.received", total.get());

        m.put("logs.by.event.category",
                byCategory.entrySet().stream()
                        .collect(java.util.stream.Collectors.toMap(
                                Map.Entry::getKey,
                                e -> e.getValue().get()
                        ))
        );

        m.put("logs.by.severity",
                bySeverity.entrySet().stream()
                        .collect(java.util.stream.Collectors.toMap(
                                Map.Entry::getKey,
                                e -> e.getValue().get()
                        ))
        );

        return Mono.just(m);
    }
}

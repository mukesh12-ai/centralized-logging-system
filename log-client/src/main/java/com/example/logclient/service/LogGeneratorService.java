package com.example.logclient.service;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger; import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value; import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux; import reactor.core.publisher.Sinks;
import reactor.netty.Connection; import reactor.netty.tcp.TcpClient;
import org.springframework.web.reactive.function.client.WebClient;
import jakarta.annotation.PostConstruct; import jakarta.annotation.PreDestroy;
import java.time.Duration; import java.time.Instant; import java.util.*;
import java.util.concurrent.ThreadLocalRandom; import java.util.concurrent.atomic.AtomicLong;

@Service
public class LogGeneratorService {
    private static final Logger log = LoggerFactory.getLogger(LogGeneratorService.class);
    private final ObjectMapper mapper = new ObjectMapper();
    private final WebClient webClient = WebClient.builder().build();
    @Value("${collector.tcp.host}") private String collectorHost;
    @Value("${collector.tcp.port}") private int collectorPort;
    @Value("${collector.http.url}") private String collectorHttpUrl;
    @Value("${client.os.type}") private String osType;
    @Value("${client.categories}") private String categoriesCsv;
    @Value("${client.instance}") private String instanceId;
    @Value("${client.interval.min.millis}") private long minInterval;
    @Value("${client.interval.max.millis}") private long maxInterval;

    private Connection tcpConnection;
    private final AtomicLong totalGenerated = new AtomicLong();
    private final Map<String, AtomicLong> byCategory = new HashMap<>();
    private final Sinks.Many<String> sink = Sinks.many().unicast().onBackpressureBuffer();

    @PostConstruct
    public void start() {
        try {
            tcpConnection = TcpClient.create().host(collectorHost).port(collectorPort).connectNow(Duration.ofSeconds(5));
            log.info("Connected to collector TCP {}:{}", collectorHost, collectorPort);
        } catch (Exception e) { log.warn("TCP connect failed, using HTTP fallback: {}", e.toString()); tcpConnection = null; }
        List<String> categories = Arrays.stream(categoriesCsv.split(",")).map(String::trim).filter(s->!s.isEmpty()).toList();
        categories.forEach(c -> byCategory.put(c, new AtomicLong()));
        Flux.interval(Duration.ofMillis(minInterval))
            .onBackpressureDrop()
            .map(i -> generate(categories))
            .flatMap(msg -> {
                long delay = ThreadLocalRandom.current().nextLong(minInterval, Math.max(minInterval+1, maxInterval));
                return Flux.just(msg).delayElements(Duration.ofMillis(delay - minInterval));
            })
            .subscribe(s -> sink.tryEmitNext(s));
        sink.asFlux()
            .onBackpressureBuffer(1000, d -> log.warn("Client buffer full, dropping"))
            .publishOn(reactor.core.scheduler.Schedulers.boundedElastic())
            .subscribe(this::send);
    }

    private String generate(List<String> categories) {
        String category = categories.get(ThreadLocalRandom.current().nextInt(categories.size()));
        String hostname = osType.equalsIgnoreCase("windows") ? "WIN-" + UUID.randomUUID().toString().substring(0,6).toUpperCase()
                : "linux-" + UUID.randomUUID().toString().substring(0,6);
        String username = List.of("root","admin","mukesh","john","service","guest").get(ThreadLocalRandom.current().nextInt(6));
        String severity = List.of("INFO","WARN","ERROR").get(ThreadLocalRandom.current().nextInt(3));
        Map<String,Object> obj = new LinkedHashMap<>();
        obj.put("timestamp", Instant.now().toString());
        obj.put("event.category", category);
        obj.put("event.source.type", osType);
        obj.put("username", username);
        obj.put("hostname", hostname);
        obj.put("severity", severity);
        obj.put("service", osType + "_" + category.replace('.','_'));
        obj.put("message", osType.equals("windows")
                ? "<134> "+hostname+" Microsoft-Windows-Security-Auditing: simulated event for "+username
                : "<86> "+hostname+" sudo: pam_unix(sudo:session): simulated event for "+username);
        obj.put("client.instance", instanceId);
        totalGenerated.incrementAndGet();
        byCategory.get(category).incrementAndGet();
        try { return mapper.writeValueAsString(obj) + "\n"; } catch (Exception e) { return "{}\n"; }
    }

    private void send(String line) {
        try {
            if (tcpConnection != null && !tcpConnection.isDisposed()) {
                tcpConnection.outbound().sendString(Flux.just(line)).then().subscribe();
            } else {
                webClient.post().uri(collectorHttpUrl).bodyValue(line).retrieve().bodyToMono(Void.class).subscribe();
            }
        } catch (Exception e) { log.error("Send failed: {}", e.toString()); }
    }
    @PreDestroy public void stop() { if (tcpConnection!=null) tcpConnection.disposeNow(); }
    public long getTotalGenerated(){ return totalGenerated.get(); }
    public Map<String, Long> getByCategory(){ Map<String,Long> m=new HashMap<>(); byCategory.forEach((k,v)->m.put(k,v.get())); return m; }
}

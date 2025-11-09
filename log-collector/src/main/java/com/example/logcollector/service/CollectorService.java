package com.example.logcollector.service;
import com.fasterxml.jackson.databind.JsonNode; import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger; import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value; import org.springframework.http.MediaType;
import org.springframework.stereotype.Service; import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux; import reactor.core.publisher.Mono; import reactor.core.publisher.Sinks;
import reactor.netty.DisposableServer; import reactor.netty.tcp.TcpServer;
import jakarta.annotation.PostConstruct; import jakarta.annotation.PreDestroy;
import java.nio.charset.StandardCharsets; import java.time.Instant; import java.util.*;
import java.util.concurrent.ConcurrentHashMap; import java.util.concurrent.atomic.AtomicLong;

@Service
public class CollectorService {
    private static final Logger log = LoggerFactory.getLogger(CollectorService.class);
    private final ObjectMapper mapper = new ObjectMapper();
    private final WebClient web = WebClient.builder().build();
    @Value("${collector.tcp.port}") private int tcpPort;
    @Value("${central.ingest.url}") private String ingestUrl;
    @Value("${blacklist.entries}") private String blacklistCsv;
    private DisposableServer tcpServer;
    private final Sinks.Many<String> queue =
            Sinks.many()
                    .unicast()
                    .onBackpressureBuffer();
    private final AtomicLong total = new AtomicLong();
    private final Map<String, AtomicLong> byCategory = new ConcurrentHashMap<>();
    private final Map<String, AtomicLong> bySeverity = new ConcurrentHashMap<>();

    @PostConstruct public void start(){
        tcpServer = TcpServer.create().port(tcpPort).handle((in,out)->
            out.sendString(in.receive().asString(StandardCharsets.UTF_8).doOnNext(line -> queue.tryEmitNext(line)).thenMany(Flux.empty()))
        ).bindNow();
        queue.asFlux()
            .publishOn(reactor.core.scheduler.Schedulers.newBoundedElastic(8, 1000, "collector-workers"))
            .flatMap(this::process, 16)
            .onErrorContinue((e,o)-> log.error("processing error: {}", e.toString()))
            .subscribe();
    }
    public Mono<Void> acceptHttpLine(String line){ queue.tryEmitNext(line); return Mono.empty(); }

    private Mono<Void> process(String line){
        try{
            JsonNode n = mapper.readTree(line);
            String category = get(n,"event.category","unknown");
            String severity = get(n,"severity","INFO");
            byCategory.computeIfAbsent(category,k->new AtomicLong()).incrementAndGet();
            bySeverity.computeIfAbsent(severity,k->new AtomicLong()).incrementAndGet();
            total.incrementAndGet();
            String username = get(n,"username","");
            String hostname = get(n,"hostname","");
            Set<String> bl = new HashSet<>(Arrays.asList(blacklistCsv.split(",")));
            boolean blacklisted = bl.contains(username) || bl.contains(hostname);
            Map<String,Object> out = new LinkedHashMap<>();
            out.put("timestamp", Optional.ofNullable(get(n,"timestamp",null)).orElse(Instant.now().toString()));
            out.put("event.category", category);
            out.put("event.source.type", get(n,"event.source.type","unknown"));
            out.put("username", username);
            out.put("hostname", hostname);
            out.put("severity", severity);
            out.put("service", get(n,"service",""));
            out.put("raw.message", get(n,"message",""));
            out.put("is.blacklisted", blacklisted);
            return web.post().uri(ingestUrl).contentType(MediaType.APPLICATION_JSON).bodyValue(out).retrieve().bodyToMono(Void.class).onErrorResume(e->Mono.empty());
        }catch(Exception e){ log.error("parse failed: {}", e.toString()); return Mono.empty(); }
    }
    private String get(JsonNode n, String path, String def){
        JsonNode cur=n; for(String p : path.split("\\.")){ if(cur==null) return def; cur=cur.get(p); }
        return cur!=null && !cur.isNull()? cur.asText() : def;
    }
    @PreDestroy public void stop(){ if(tcpServer!=null) tcpServer.disposeNow(); }
    public long getTotal(){ return total.get(); }
    public Map<String,Long> getByCategory(){ Map<String,Long> m=new HashMap<>(); byCategory.forEach((k,v)->m.put(k,v.get())); return m; }
    public Map<String,Long> getBySeverity(){ Map<String,Long> m=new HashMap<>(); bySeverity.forEach((k,v)->m.put(k,v.get())); return m; }
}

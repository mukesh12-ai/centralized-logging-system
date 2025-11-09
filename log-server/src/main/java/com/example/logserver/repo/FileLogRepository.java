package com.example.logserver.repo;
import com.example.logserver.model.LogRecord;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value; import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import jakarta.annotation.PostConstruct;
import java.io.*; import java.nio.charset.StandardCharsets; import java.nio.file.*; import java.util.function.Predicate;

@Repository
public class FileLogRepository {
    private final ObjectMapper mapper = new ObjectMapper();
    @Value("${storage.dir}") private String storageDir;
    @Value("${storage.file}") private String storageFile;
    private Path logPath;
    private final Sinks.Many<LogRecord> queue =
            Sinks.many().unicast().onBackpressureBuffer();

    @PostConstruct
    public void init() throws IOException {
        Files.createDirectories(Path.of(storageDir));
        logPath = Path.of(storageDir, storageFile);

        if (!Files.exists(logPath))
            Files.createFile(logPath);

        queue.asFlux()
                .publishOn(reactor.core.scheduler.Schedulers.newBoundedElastic(8, 1000, "log-writers"))
                .flatMap(lr -> Mono.fromCallable(() -> {
                    var json = mapper.writeValueAsString(lr) + System.lineSeparator();
                    Files.writeString(logPath, json, StandardCharsets.UTF_8, StandardOpenOption.APPEND);
                    return true;
                }))
                .onErrorContinue((e, o) -> System.err.println("write failed: " + e))
                .subscribe();
    }
    public void append(LogRecord rec){ queue.tryEmitNext(rec); }
    public Flux<LogRecord> query(Predicate<LogRecord> filter){
        return Flux.using(
            () -> Files.newBufferedReader(logPath, StandardCharsets.UTF_8),
            reader -> Flux.fromStream(reader.lines())
                .map(line -> { try { return mapper.readValue(line, LogRecord.class); } catch (Exception e){ return null; }})
                .filter(rec -> rec != null).filter(filter),
            reader -> { try { reader.close(); } catch (IOException ignored) {} }
        );
    }
}

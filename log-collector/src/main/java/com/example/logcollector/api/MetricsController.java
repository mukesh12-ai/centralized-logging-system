package com.example.logcollector.api;
import com.example.logcollector.service.CollectorService;
import org.springframework.web.bind.annotation.*; import java.util.*;
@RestController
public class MetricsController {
    private final CollectorService svc;
    public MetricsController(CollectorService svc){ this.svc = svc; }
    @GetMapping("/metrics")
    public Map<String,Object> metrics(){
        Map<String,Object> m = new HashMap<>();
        m.put("total.logs.received", svc.getTotal());
        m.put("logs.by.event.category", svc.getByCategory());
        m.put("logs.by.severity", svc.getBySeverity());
        return m;
    }
    @PostMapping(path="/ingest-tcp-fallback", consumes="text/plain")
    public void httpFallback(@RequestBody String line){ svc.acceptHttpLine(line); }
}

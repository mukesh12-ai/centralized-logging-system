package com.example.logclient.api;
import com.example.logclient.service.LogGeneratorService;
import org.springframework.web.bind.annotation.GetMapping; import org.springframework.web.bind.annotation.RestController;
import java.util.*;
@RestController
public class MetricsController {
    private final LogGeneratorService generator;
    public MetricsController(LogGeneratorService generator){ this.generator = generator; }
    @GetMapping("/metrics")
    public Map<String,Object> metrics(){
        Map<String,Object> m = new HashMap<>();
        m.put("total.logs.generated", generator.getTotalGenerated());
        m.put("logs.by.event.category", generator.getByCategory());
        return m;
    }
}

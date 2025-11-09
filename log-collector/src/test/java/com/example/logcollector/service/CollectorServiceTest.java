package com.example.logcollector.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class CollectorServiceTest {

    private CollectorService service;
    private WebClient mockWebClient;
    private WebClient.RequestBodyUriSpec mockRequest;
    private WebClient.RequestBodySpec mockBody;
    private WebClient.RequestHeadersSpec mockHeaders;
    private WebClient.ResponseSpec mockResponse;

    @BeforeEach
    void setup() throws Exception {
        service = new CollectorService();

        // ---------- MOCK WEBCLIENT ----------
        mockWebClient = Mockito.mock(WebClient.class);
        mockRequest = Mockito.mock(WebClient.RequestBodyUriSpec.class);
        mockBody = Mockito.mock(WebClient.RequestBodySpec.class);
        mockHeaders = Mockito.mock(WebClient.RequestHeadersSpec.class);
        mockResponse = Mockito.mock(WebClient.ResponseSpec.class);

        when(mockWebClient.post()).thenReturn(mockRequest);
        when(mockRequest.uri(any(String.class))).thenReturn(mockBody);
        when(mockBody.contentType(MediaType.APPLICATION_JSON)).thenReturn(mockBody);
        when(mockBody.bodyValue(any())).thenReturn(mockHeaders);
        when(mockHeaders.retrieve()).thenReturn(mockResponse);
        when(mockResponse.bodyToMono(Void.class)).thenReturn(Mono.empty());

        // Inject mock WebClient
        setField("web", mockWebClient);

        // Inject required @Value fields
        setField("tcpPort", 0);
        setField("ingestUrl", "http://dummy/ingest");
        setField("blacklistCsv", "john,badhost");
    }

    private void setField(String field, Object val) throws Exception {
        Field f = CollectorService.class.getDeclaredField(field);
        f.setAccessible(true);
        f.set(service, val);
    }

    // Helper to call private process() directly
    private void invokeProcess(String json) {
        try {
            Method m = CollectorService.class.getDeclaredMethod("process", String.class);
            m.setAccessible(true);
            m.invoke(service, json.trim());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    // ---------------------------- TESTS ----------------------------

    @Test
    void testProcessParsesJsonAndUpdatesCounters() {
        String json = """
        {
          "timestamp":"2025-01-01T10:00:00Z",
          "event":{
            "category":"login.audit",
            "source":{
              "type":"linux"
            }
          },
          "severity":"INFO",
          "username":"testuser",
          "hostname":"node01",
          "service":"linux_login",
          "message":"hello"
        }
        """;

        invokeProcess(json);

        assertEquals(1, service.getTotal());
        assertEquals(1, service.getByCategory().get("login.audit"));
        assertEquals(1, service.getBySeverity().get("INFO"));
    }

    @Test
    void testBlacklistDetection() {
        String json = """
        {
          "timestamp":"2025-01-01",
          "event":{
            "category":"logout.audit"
          },
          "severity":"WARN",
          "username":"john",
          "hostname":"safehost",
          "message":"test"
        }
        """;

        invokeProcess(json);

        // Since WebClient is mocked, just ensure it was called
        verify(mockWebClient, times(1)).post();

        assertEquals(1, service.getTotal());
        assertEquals(1, service.getByCategory().get("logout.audit"));
    }

    @Test
    void testProcessHandlesInvalidJsonGracefully() {
        invokeProcess("INVALID_JSON");

        // total should NOT increase
        assertEquals(0, service.getTotal());
    }

    @Test
    void testSeverityCounterIncrements() {
        String json = """
        {
          "timestamp":"2025-01-01",
          "event":{
            "category":"sys.event"
          },
          "severity":"ERROR",
          "username":"mukesh",
          "hostname":"node02",
          "message":"hi"
        }
        """;

        invokeProcess(json);

        assertEquals(1, service.getBySeverity().get("ERROR"));
    }

    @Test
    void testCategoryCounterIncrement() {
        String json = """
        {
          "timestamp":"2025-01-01",
          "event":{
            "category":"auth.event"
          },
          "severity":"INFO",
          "username":"admin",
          "hostname":"host01",
          "message":"ok"
        }
        """;

        invokeProcess(json);

        assertEquals(1, service.getByCategory().get("auth.event"));
    }
}

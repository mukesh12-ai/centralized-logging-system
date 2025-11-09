package com.example.logserver.model;
import com.fasterxml.jackson.annotation.JsonProperty;
public record LogRecord(
        String timestamp,
        @JsonProperty("event.category") String eventCategory,
        @JsonProperty("event.source.type") String eventSourceType,
        String username,
        String hostname,
        String severity,
        String service,
        @JsonProperty("raw.message") String rawMessage,
        @JsonProperty("is.blacklisted") boolean isBlacklisted
) {}

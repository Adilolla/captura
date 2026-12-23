package com.captura;

import java.util.List;
import java.util.Map;

final class Models {
    private Models() {}
    record Fact(String value, String sourceId, String sourceLabel, String status) {}
    record Conflict(String field, List<Fact> values) {}
    record Profile(String name, String industry, String phone, String email, String location,
                   List<String> services, String description, Map<String, List<Fact>> evidence,
                   List<Conflict> conflicts) {
        static Profile empty() { return new Profile("", "", "", "", "", List.of(), "", Map.of(), List.of()); }
    }
    record Site(String templateId, String primaryColor, String headline, String subheadline,
                String about, String cta, List<String> services, List<String> imageIds, String logoId) {
        static Site empty() { return new Site("", "#263c32", "", "", "", "Get in touch", List.of(), List.of(), null); }
    }
    record Issue(String severity, String target, String message) {}
    record Qa(boolean passed, List<Issue> issues) { static Qa empty() { return new Qa(false, List.of()); } }
    record Asset(String id, String projectId, String storageKey, String originalName, String mimeType,
                 long sizeBytes, String sha256, String classification, String ocrText) {}
    record Project(String id, String draftTokenHash, String ownerId, String state, String notes,
                   Profile profile, Site site, Qa qa, List<String> warnings, String slug) {}
    record Run(String agentType, String provider, String model, String status, long latencyMs, String errorCode, String createdAt) {}
    record Lead(String id, String name, String phone, String email, String message, String status, String createdAt) {}
}

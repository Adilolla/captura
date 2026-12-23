package com.captura;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

interface OcrProvider { String extract(byte[] image) throws Exception; }
interface VisionProvider { VisionResult analyze(byte[] image) throws Exception; }
record VisionResult(String type, String text) {}
interface ImageGenerationProvider { /* Disabled until a verified provider is configured. */ }

@Service
class ModelGateway implements OcrProvider {
    private final boolean enabled;
    private final String url;
    private final ObjectMapper json;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    ModelGateway(@Value("${captura.ocr-enabled}") boolean enabled, @Value("${captura.ocr-url}") String url, ObjectMapper json) { this.enabled = enabled; this.url = url; this.json = json; }
    boolean enabled() { return enabled; }
    public String extract(byte[] image) throws Exception {
        if (!enabled) throw new IllegalStateException("OCR_DISABLED");
        HttpRequest req = HttpRequest.newBuilder(URI.create(url + "/ocr")).timeout(Duration.ofSeconds(90)).header("Content-Type", "application/octet-stream").POST(HttpRequest.BodyPublishers.ofByteArray(image)).build();
        HttpResponse<String> response = client.send(req, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200 || response.body().length() > 200_000) throw new IllegalStateException("OCR_UNAVAILABLE");
        JsonNode body = json.readTree(response.body());
        if (!body.path("text").isTextual()) throw new IllegalStateException("INVALID_OCR_OUTPUT");
        String text = body.path("text").asText();
        return text.length() > 30_000 ? text.substring(0, 30_000) : text;
    }
}

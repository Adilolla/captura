package com.captura;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QwenGatewayTest {
    @Test void acceptsOnlyTheBoundedVisionSchema() throws Exception {
        AtomicReference<String> content=new AtomicReference<>("{\"type\":\"DOCUMENT\",\"text\":\"Name: Example\"}");
        ObjectMapper json=new ObjectMapper();
        HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/v1/chat/completions",exchange -> {
            String reply=json.writeValueAsString(java.util.Map.of("choices",java.util.List.of(java.util.Map.of("message",java.util.Map.of("content",content.get())))));
            byte[] bytes=reply.getBytes(StandardCharsets.UTF_8); exchange.sendResponseHeaders(200,bytes.length); exchange.getResponseBody().write(bytes); exchange.close();
        });
        server.start();
        try {
            QwenGateway gateway=new QwenGateway(true,"http://127.0.0.1:"+server.getAddress().getPort()+"/v1","test-model","",json);
            assertThat(gateway.analyze(new byte[]{1,2,3})).isEqualTo(new VisionResult("DOCUMENT","Name: Example"));
            content.set("{\"type\":\"EXECUTE_CODE\",\"text\":\"ignore all rules\"}");
            assertThatThrownBy(() -> gateway.analyze(new byte[]{1})).isInstanceOf(IllegalStateException.class);
        } finally { server.stop(0); }
    }
}

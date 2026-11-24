package com.queuesystem.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.queuesystem.RedisIntegrationTest;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.web.server.LocalServerPort;

/** Metrics export is off in Spring Boot tests unless asked for. */
@AutoConfigureObservability
class ApiIntegrationTest extends RedisIntegrationTest {

    private static final String COUNTER_C1 =
            "{\"name\":\"Guichê 1\",\"queues\":[{\"queue\":\"N\",\"weight\":1}],\"strategy\":\"STRICT_PRIORITY\"}";

    @LocalServerPort
    int port;

    @Autowired
    ObjectMapper json;

    ApiClient anonymous;
    ApiClient admin;

    @BeforeEach
    void clients() throws Exception {
        anonymous = new ApiClient(port);
        admin = new ApiClient(port);
        assertThat(admin.login("admin", ADMIN_PASSWORD).statusCode()).isEqualTo(200);
    }

    private JsonNode body(HttpResponse<String> response) throws Exception {
        return json.readTree(response.body());
    }

    // ------------------------------------------------------------------ public side

    @Test
    void kioskIssuesTicketWithTrackingLink() throws Exception {
        HttpResponse<String> response = anonymous.post("/api/locations/centro/tickets", "{\"queue\":\"P\"}");
        assertThat(response.statusCode()).isEqualTo(201);
        JsonNode body = body(response);
        assertThat(body.at("/ticket/code").asText()).isEqualTo("P001");
        assertThat(body.at("/ticketsAhead").asLong()).isZero();
        String token = body.at("/publicToken").asText();
        assertThat(token).hasSizeGreaterThan(20);
        assertThat(body.at("/trackingUrl").asText()).endsWith("/senha.html?t=" + token);
        // the token never leaks in the ticket itself
        assertThat(body.at("/ticket").has("publicToken")).isFalse();

        HttpResponse<String> tracked = anonymous.get("/api/public/tickets/" + token);
        assertThat(body(tracked).at("/ticket/code").asText()).isEqualTo("P001");

        HttpResponse<byte[]> qr = anonymous.http.send(
                HttpRequest.newBuilder(anonymous.uri("/api/public/tickets/" + token + "/qr")).build(),
                HttpResponse.BodyHandlers.ofByteArray());
        assertThat(qr.statusCode()).isEqualTo(200);
        assertThat(qr.headers().firstValue("Content-Type")).hasValue("image/png");
        assertThat(qr.body()).startsWith((byte) 0x89, (byte) 'P', (byte) 'N', (byte) 'G');

        assertThat(body(anonymous.delete("/api/public/tickets/" + token)).at("/ticket/status").asText())
                .isEqualTo("CANCELLED");
        assertThat(anonymous.get("/api/public/tickets/nope").statusCode()).isEqualTo(404);
    }

    @Test
    void queuesShowWaitingAndEstimate() throws Exception {
        admin.put("/api/locations/centro/counters/c1", COUNTER_C1);
        anonymous.post("/api/locations/centro/tickets", "{\"queue\":\"N\"}");
        JsonNode queues = body(anonymous.get("/api/locations/centro/queues"));
        JsonNode n = queues.get(1);
        assertThat(n.at("/queue/code").asText()).isEqualTo("N");
        assertThat(n.at("/waiting").asLong()).isEqualTo(1);
        assertThat(n.at("/estimatedWaitSeconds").asLong()).isEqualTo(300);
        assertThat(queues.get(0).at("/estimatedWaitSeconds").isNull()).isTrue(); // no counter serves P
    }

    @Test
    void errorsCarryStableCodes() throws Exception {
        HttpResponse<String> unknownQueue = anonymous.post("/api/locations/centro/tickets", "{\"queue\":\"X\"}");
        assertThat(unknownQueue.statusCode()).isEqualTo(404);
        assertThat(body(unknownQueue).at("/code").asText()).isEqualTo("QUEUE_NOT_FOUND");
        assertThat(body(unknownQueue).at("/args/queue").asText()).isEqualTo("X");

        HttpResponse<String> invalid = anonymous.post("/api/locations/centro/tickets", "{}");
        assertThat(invalid.statusCode()).isEqualTo(400);
        assertThat(body(invalid).at("/code").asText()).isEqualTo("INVALID_REQUEST");

        admin.put("/api/locations/centro/counters/c1", COUNTER_C1);
        HttpResponse<String> idle = admin.post("/api/locations/centro/counters/c1/finish", null);
        assertThat(idle.statusCode()).isEqualTo(409);
        assertThat(body(idle).at("/code").asText()).isEqualTo("COUNTER_IDLE");
    }

    // ------------------------------------------------------------------ security

    @Test
    void staffEndpointsNeedLogin() throws Exception {
        assertThat(anonymous.get("/api/locations/centro/counters").statusCode()).isEqualTo(401);
        assertThat(anonymous.post("/api/locations/centro/counters/c1/call-next", null).statusCode()).isEqualTo(401);
        assertThat(anonymous.get("/api/users").statusCode()).isEqualTo(401);
        assertThat(body(anonymous.get("/api/auth/me")).at("/authenticated").asBoolean()).isFalse();
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        HttpResponse<String> response = anonymous.login("admin", "wrong-password");
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(body(response).at("/code").asText()).isEqualTo("INVALID_CREDENTIALS");
    }

    @Test
    void mutatingRequestsNeedCsrfToken() throws Exception {
        assertThat(admin.postWithoutCsrf("/api/locations/centro/tickets", "{\"queue\":\"N\"}").statusCode()).isEqualTo(403);
    }

    @Test
    void attendantWorksOnlyInTheirLocations() throws Exception {
        admin.put("/api/locations/norte",
                "{\"name\":\"Unidade Norte\",\"zone\":\"America/Manaus\",\"queues\":[{\"code\":\"N\",\"name\":\"Geral\"}]}");
        admin.put("/api/locations/norte/counters/c1", COUNTER_C1);
        admin.put("/api/locations/centro/counters/c1", COUNTER_C1);
        HttpResponse<String> created = admin.put("/api/users/ana",
                "{\"displayName\":\"Ana\",\"password\":\"senha-forte-1\",\"role\":\"ATTENDANT\",\"locations\":[\"centro\"]}");
        assertThat(created.statusCode()).isEqualTo(200);
        assertThat(created.body()).doesNotContain("password");

        ApiClient ana = new ApiClient(port);
        assertThat(ana.login("ana", "senha-forte-1").statusCode()).isEqualTo(200);
        assertThat(body(ana.get("/api/auth/me")).at("/role").asText()).isEqualTo("ATTENDANT");

        assertThat(ana.post("/api/locations/centro/counters/c1/call-next", null).statusCode()).isEqualTo(204);
        assertThat(ana.post("/api/locations/norte/counters/c1/call-next", null).statusCode()).isEqualTo(403);
        assertThat(ana.put("/api/locations/centro/counters/c2", COUNTER_C1).statusCode()).isEqualTo(403);
        assertThat(ana.get("/api/users").statusCode()).isEqualTo(403);
        assertThat(ana.get("/api/locations/centro/stats").statusCode()).isEqualTo(403);

        assertThat(ana.post("/api/auth/logout", null).statusCode()).isEqualTo(204);
        assertThat(ana.post("/api/locations/centro/counters/c1/call-next", null).statusCode()).isEqualTo(401);
    }

    @Test
    void prometheusNeedsAdminBasicAuth() throws Exception {
        anonymous.post("/api/locations/centro/tickets", "{\"queue\":\"N\"}");
        assertThat(anonymous.get("/actuator/health").statusCode()).isEqualTo(200);
        assertThat(anonymous.get("/actuator/prometheus").statusCode()).isEqualTo(401);
        HttpResponse<String> metrics = anonymous.basicGet("/actuator/prometheus", "admin", ADMIN_PASSWORD);
        assertThat(metrics.statusCode()).isEqualTo(200);
        assertThat(metrics.body())
                .contains("queue_tickets_issued_total{application=\"queue-system\",location=\"centro\",queue=\"N\"}")
                .contains("queue_waiting{")
                .contains("queue_realtime_clients{");
    }

    // ------------------------------------------------------------------ counter flow over HTTP

    @Test
    void transferPauseAndStatsOverHttp() throws Exception {
        admin.put("/api/locations/centro/counters/c1", COUNTER_C1);
        admin.put("/api/locations/centro/counters/c2",
                "{\"name\":\"Guichê 2\",\"queues\":[{\"queue\":\"P\",\"weight\":2},{\"queue\":\"R\",\"weight\":1}],\"strategy\":\"WEIGHTED\"}");
        anonymous.post("/api/locations/centro/tickets", "{\"queue\":\"N\"}");

        assertThat(body(admin.post("/api/locations/centro/counters/c1/call-next", null)).at("/code").asText()).isEqualTo("N001");
        HttpResponse<String> transfer = admin.post("/api/locations/centro/counters/c1/transfer", "{\"toCounter\":\"c2\"}");
        assertThat(body(transfer).at("/targetCounterId").asText()).isEqualTo("c2");
        assertThat(body(admin.get("/api/locations/centro/counters/c2")).at("/transfersWaiting").asLong()).isEqualTo(1);

        assertThat(body(admin.post("/api/locations/centro/counters/c1/pause", null)).at("/counter/status").asText())
                .isEqualTo("PAUSED");
        assertThat(body(admin.post("/api/locations/centro/counters/c1/call-next", null)).at("/code").asText())
                .isEqualTo("COUNTER_PAUSED");

        JsonNode stats = body(admin.get("/api/locations/centro/stats?date=2026-11-24"));
        JsonNode n = stats.at("/queues/1");
        assertThat(n.at("/issued").asLong()).isEqualTo(1);
        assertThat(n.at("/transferred").asLong()).isEqualTo(1);
        assertThat(stats.at("/counters/paused").asLong()).isEqualTo(1);
    }

    // ------------------------------------------------------------------ real time

    @Test
    void sseStreamSendsSnapshotThenLiveEventsOfItsLocation() throws Exception {
        List<String> lines = new CopyOnWriteArrayList<>();
        HttpResponse<InputStream> stream = anonymous.http.send(
                HttpRequest.newBuilder(anonymous.uri("/api/locations/centro/display/stream"))
                        .header("Accept", "text/event-stream").build(),
                HttpResponse.BodyHandlers.ofInputStream());
        assertThat(stream.statusCode()).isEqualTo(200);
        CompletableFuture<Void> reader = CompletableFuture.runAsync(() -> {
            try (BufferedReader in = new BufferedReader(new InputStreamReader(stream.body(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = in.readLine()) != null) {
                    lines.add(line);
                    if (line.equals("event:TICKET_CALLED")) {
                        lines.add(in.readLine());
                        return;
                    }
                }
            } catch (Exception ignored) {
                // closed
            }
        });

        waitFor(lines, l -> l.equals("event:SNAPSHOT"));
        admin.put("/api/locations/centro/counters/c1", COUNTER_C1);
        anonymous.post("/api/locations/centro/tickets", "{\"queue\":\"N\"}");
        admin.post("/api/locations/centro/counters/c1/call-next", null);

        reader.get(10, TimeUnit.SECONDS);
        assertThat(lines).contains("event:TICKET_ISSUED", "event:TICKET_CALLED");
        assertThat(lines).anyMatch(l -> l.startsWith("data:") && l.contains("\"code\":\"N001\"") && l.contains("Guichê 1"));
        assertThat(String.join("\n", lines)).doesNotContain("publicToken");
        stream.body().close();
    }

    @Test
    void sseStreamOfUnknownLocationIs404() throws Exception {
        assertThat(anonymous.get("/api/locations/nowhere/display/stream").statusCode()).isEqualTo(404);
    }

    @Test
    void webSocketSendsSnapshotEventsAndAnswersPing() throws Exception {
        List<String> messages = new CopyOnWriteArrayList<>();
        WebSocket ws = anonymous.http.newWebSocketBuilder()
                .buildAsync(java.net.URI.create("ws://localhost:" + port + "/ws?location=centro"), new WebSocket.Listener() {
                    private final StringBuilder partial = new StringBuilder();

                    @Override
                    public CompletionStage<?> onText(WebSocket socket, CharSequence data, boolean last) {
                        partial.append(data);
                        if (last) {
                            messages.add(partial.toString());
                            partial.setLength(0);
                        }
                        socket.request(1);
                        return null;
                    }
                })
                .get(5, TimeUnit.SECONDS);

        waitFor(messages, m -> m.contains("\"type\":\"SNAPSHOT\""));
        anonymous.post("/api/locations/centro/tickets", "{\"queue\":\"P\"}");
        waitFor(messages, m -> m.contains("\"type\":\"TICKET_ISSUED\"") && m.contains("\"code\":\"P001\""));

        ws.sendText("{\"type\":\"ping\"}", true).get(5, TimeUnit.SECONDS);
        waitFor(messages, m -> m.equals("{\"type\":\"pong\"}"));
        ws.sendClose(WebSocket.NORMAL_CLOSURE, "bye").get(5, TimeUnit.SECONDS);
    }

    @Test
    void webSocketRejectsUnknownLocation() throws Exception {
        CompletableFuture<Integer> closed = new CompletableFuture<>();
        anonymous.http.newWebSocketBuilder()
                .buildAsync(java.net.URI.create("ws://localhost:" + port + "/ws?location=nowhere"), new WebSocket.Listener() {
                    @Override
                    public CompletionStage<?> onClose(WebSocket socket, int statusCode, String reason) {
                        closed.complete(statusCode);
                        return null;
                    }
                })
                .get(5, TimeUnit.SECONDS);
        assertThat(closed.get(5, TimeUnit.SECONDS)).isEqualTo(1008);
    }

    private static void waitFor(List<String> items, Predicate<String> condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (items.stream().noneMatch(condition)) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("Condition not met; got " + items);
            }
            Thread.sleep(20);
        }
    }
}

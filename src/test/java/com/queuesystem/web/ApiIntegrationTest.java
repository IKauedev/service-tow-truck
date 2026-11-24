package com.queuesystem.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.queuesystem.RedisIntegrationTest;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;

class ApiIntegrationTest extends RedisIntegrationTest {

    @LocalServerPort
    int port;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private HttpResponse<String> send(String method, String path, String json) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json");
        request.method(method, json == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(json));
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void issueTicketReturns201() throws Exception {
        HttpResponse<String> response = send("POST", "/api/tickets", "{\"queue\":\"P\"}");
        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(response.headers().firstValue("Location")).hasValue("/api/tickets/20261124-P001");
        assertThat(response.body()).contains("\"code\":\"P001\"").contains("\"ticketsAhead\":0");
    }

    @Test
    void errorsUseProblemDetails() throws Exception {
        HttpResponse<String> unknownQueue = send("POST", "/api/tickets", "{\"queue\":\"X\"}");
        assertThat(unknownQueue.statusCode()).isEqualTo(404);
        assertThat(unknownQueue.body()).contains("Unknown queue: X");

        HttpResponse<String> missing = send("POST", "/api/tickets", "{}");
        assertThat(missing.statusCode()).isEqualTo(400);

        send("PUT", "/api/counters/c1", "{\"name\":\"Counter 1\",\"queues\":[\"N\"]}");
        HttpResponse<String> nothingToFinish = send("POST", "/api/counters/c1/finish", null);
        assertThat(nothingToFinish.statusCode()).isEqualTo(409);
    }

    @Test
    void invalidCounterIdIsRejected() throws Exception {
        HttpResponse<String> response = send("PUT", "/api/counters/bad%20id", "{\"name\":\"X\",\"queues\":[\"N\"]}");
        assertThat(response.statusCode()).isEqualTo(400);
    }

    @Test
    void callNextReturns204WhenEmpty() throws Exception {
        send("PUT", "/api/counters/c1", "{\"name\":\"Counter 1\",\"queues\":[\"N\"]}");
        assertThat(send("POST", "/api/counters/c1/call-next", null).statusCode()).isEqualTo(204);
    }

    @Test
    void streamSendsSnapshotThenLiveEvents() throws Exception {
        List<String> lines = new CopyOnWriteArrayList<>();
        HttpRequest streamRequest = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/display/stream"))
                .header("Accept", "text/event-stream")
                .build();
        HttpResponse<InputStream> stream = http.send(streamRequest, HttpResponse.BodyHandlers.ofInputStream());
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
                // stream closed
            }
        });

        waitFor(lines, "event:SNAPSHOT");
        send("PUT", "/api/counters/c1", "{\"name\":\"Counter 1\",\"queues\":[\"N\"]}");
        send("POST", "/api/tickets", "{\"queue\":\"N\"}");
        send("POST", "/api/counters/c1/call-next", null);

        reader.get(10, TimeUnit.SECONDS);
        assertThat(lines).contains("event:SNAPSHOT", "event:TICKET_ISSUED", "event:TICKET_CALLED");
        assertThat(lines).anyMatch(l -> l.startsWith("data:") && l.contains("\"code\":\"N001\"") && l.contains("Counter 1"));
        stream.body().close();
    }

    private static void waitFor(List<String> lines, String expected) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!lines.contains(expected)) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("Did not receive " + expected + "; got " + lines);
            }
            Thread.sleep(20);
        }
    }
}

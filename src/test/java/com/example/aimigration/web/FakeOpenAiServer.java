package com.example.aimigration.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A canned OpenAI Chat Completions endpoint on a random local port, built on the JDK's
 * HTTP server. The real OpenAiChatModel talks to it over HTTP, so the test covers the
 * provider adapter and the JSON on the wire, deterministically and offline.
 */
final class FakeOpenAiServer implements AutoCloseable {

    private final HttpServer server;
    private final Queue<String> replies = new ConcurrentLinkedQueue<>();
    private final List<String> requests = new CopyOnWriteArrayList<>();

    private FakeOpenAiServer(HttpServer server) {
        this.server = server;
    }

    static FakeOpenAiServer start() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            FakeOpenAiServer fake = new FakeOpenAiServer(server);
            server.createContext("/", fake::handle);
            server.start();
            return fake;
        }
        catch (IOException ex) {
            throw new IllegalStateException("Could not start the fake OpenAI server", ex);
        }
    }

    String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    void replyWithToolCall(String toolName, String argumentsJson) {
        replies.add(completion("""
                {"role":"assistant","content":null,"tool_calls":[{"id":"call_1","type":"function",
                 "function":{"name":"%s","arguments":%s}}]}""".formatted(toolName, quote(argumentsJson)),
                "tool_calls"));
    }

    void replyWithText(String text) {
        replies.add(completion("{\"role\":\"assistant\",\"content\":" + quote(text) + "}", "stop"));
    }

    List<String> requests() {
        return new ArrayList<>(requests);
    }

    void reset() {
        replies.clear();
        requests.clear();
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String reply = exchange.getRequestURI().getPath().endsWith("/chat/completions") ? replies.poll() : null;
        requests.add(body);
        byte[] bytes = (reply != null ? reply : "{\"error\":{\"message\":\"no scripted reply\"}}")
                .getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(reply != null ? 200 : 500, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static String completion(String message, String finishReason) {
        return """
                {"id":"chatcmpl-test","object":"chat.completion","created":1764460800,"model":"test-model",
                 "choices":[{"index":0,"message":%s,"finish_reason":"%s","logprobs":null}],
                 "usage":{"prompt_tokens":10,"completion_tokens":5,"total_tokens":15}}"""
                .formatted(message, finishReason);
    }

    private static String quote(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }
}

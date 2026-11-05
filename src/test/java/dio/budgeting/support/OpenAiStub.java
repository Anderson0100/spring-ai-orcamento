package dio.budgeting.support;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** Servidor HTTP local: simula respostas do provedor, sem executar IA nem gerar áudio real. */
public class OpenAiStub implements AutoCloseable {
    public static final byte[] AUDIO = "ID3-audio-simulado-para-testes".getBytes(StandardCharsets.UTF_8);
    private final JsonMapper json = JsonMapper.builder().build();
    private final HttpServer server;
    private final List<JsonNode> chatRequests = new CopyOnWriteArrayList<>();
    private String toolName;
    private Map<String, ?> toolArguments;
    private String finalText;
    private int transcriptionCalls;
    private int speechCalls;
    private String failure;

    public OpenAiStub() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", this::handle);
            server.start();
        } catch (IOException exception) {
            throw new IllegalStateException("Não foi possível iniciar o provedor simulado.", exception);
        }
        reset();
    }

    public void reset() {
        chatRequests.clear();
        transcriptionCalls = 0;
        speechCalls = 0;
        failure = null;
        scenario("persist-transaction", Map.of("input", Map.of(
                "description", "Mercado", "amount", 4990, "category", "GROCERIES")),
                "Gasto de 49 reais e 90 centavos registrado no mercado.");
    }

    public void scenario(String toolName, Map<String, ?> arguments, String finalText) {
        this.toolName = toolName;
        this.toolArguments = arguments;
        this.finalText = finalText;
    }

    private void handle(HttpExchange exchange) throws IOException {
        try {
            byte[] body = exchange.getRequestBody().readAllBytes();
            switch (exchange.getRequestURI().getPath()) {
                case "/v1/audio/transcriptions" -> {
                    transcriptionCalls++;
                    send(exchange, "text/plain; charset=utf-8",
                            "Gastei 49 reais e 90 centavos no mercado.".getBytes(StandardCharsets.UTF_8));
                }
                case "/v1/chat/completions" -> {
                    chatRequests.add(json.readTree(body));
                    Map<String, ?> message = chatRequests.size() == 1
                            ? Map.of("role", "assistant", "tool_calls", List.of(Map.of(
                                    "id", "call-local", "type", "function", "function", Map.of(
                                            "name", toolName, "arguments", json.writeValueAsString(toolArguments)))))
                            : Map.of("role", "assistant", "content", finalText);
                    send(exchange, "application/json", json.writeValueAsBytes(Map.of(
                            "id", "chatcmpl-local", "object", "chat.completion", "created", 1,
                            "model", "gpt-4o-mini", "choices", List.of(Map.of("index", 0, "message", message,
                                    "finish_reason", chatRequests.size() == 1 ? "tool_calls" : "stop")))));
                }
                case "/v1/audio/speech" -> {
                    speechCalls++;
                    if (!json.readTree(body).path("input").asString().equals(finalText)) {
                        throw new IllegalStateException("O texto final não chegou à etapa de voz.");
                    }
                    send(exchange, "audio/mpeg", AUDIO);
                }
                default -> throw new IllegalStateException("Endpoint inesperado: " + exchange.getRequestURI());
            }
        } catch (Exception exception) {
            failure = exception.toString();
            byte[] error = json.writeValueAsBytes(Map.of("error", Map.of("message", failure, "type", "stub_error")));
            exchange.sendResponseHeaders(500, error.length);
            exchange.getResponseBody().write(error);
        } finally {
            exchange.close();
        }
    }

    private void send(HttpExchange exchange, String contentType, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(200, body.length);
        exchange.getResponseBody().write(body);
    }

    public String baseUrl() { return "http://127.0.0.1:" + server.getAddress().getPort(); }
    public List<JsonNode> chatRequests() { return List.copyOf(chatRequests); }
    public int transcriptionCalls() { return transcriptionCalls; }
    public int speechCalls() { return speechCalls; }
    public String failure() { return failure; }
    @Override public void close() { server.stop(0); }
}

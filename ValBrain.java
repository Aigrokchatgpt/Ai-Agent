Fitrain:
package dev.mcagent.agent;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Мозг "Вал агент для маинкрафт": Claude API + Tool Use + память диалога + защита команд. */
final class ValBrain {
    private static final String API_URL = "https://api.anthropic.com/v1/messages";
    private static final int MAX_HISTORY = 12; // Храним последние 12 сообщений

    // Команды, которые Валу запрещено выполнять автоматически
    private static final Set<String> BLOCKED_COMMANDS = Set.of("stop", "op", "deop", "ban", "ban-ip", "pardon");

    private final HttpClient http = HttpClient.newHttpClient();
    private final String apiKey;
    private final String model;
    private final String agentName;
    private final Deque> history = new ArrayDeque<>();

    ValBrain(String apiKey, String model, String agentName) {
        this.apiKey = apiKey;
        this.model = model;
        this.agentName = agentName;
    }

    synchronized void clearMemory() {
        history.clear();
    }

    synchronized String ask(String player, String userMessage, Rcon rcon) throws IOException, InterruptedException {
        Map<String, Object> userMsg = Map.of("role", "user", "content", "Игрок " + player + ": " + userMessage);
        List> workingMessages = new ArrayList<>(history);
        workingMessages.add(userMsg);

        String finalReply = "";
        for (int step = 0; step < 5; step++) {
            Map<String, Object> response = sendRequest(workingMessages);
            List<Object> content = Json.arr(response.get("content"));
            String stopReason = String.valueOf(response.get("stop_reason"));

            workingMessages.add(Map.of("role", "assistant", "content", content));

            if (!"tool_use".equals(stopReason)) {
                StringBuilder reply = new StringBuilder();
                for (Object blockObj : content) {
                    Map<String, Object> block = Json.obj(blockObj);
                    if ("text".equals(block.get("type"))) {
                        if (!reply.isEmpty()) reply.append(" ");
                        reply.append(block.get("text"));
                    }
                }
                finalReply = reply.toString().strip();
                break;
            }

            List> toolResults = new ArrayList<>();
            for (Object blockObj : content) {
                Map<String, Object> block = Json.obj(blockObj);
                if (!"tool_use".equals(block.get("type"))) continue;

                String id = String.valueOf(block.get("id"));
                Map<String, Object> input = Json.obj(block.get("input"));
                String cmd = String.valueOf(input.getOrDefault("command", "")).strip();
                if (cmd.startsWith("/")) cmd = cmd.substring(1);

                String result = executeSafe(cmd, rcon);
                toolResults.add(Map.of(
                        "type", "tool_result",
                        "tool_use_id", id,
                        "content", result
                ));
            }
            workingMessages.add(Map.of("role", "user", "content", toolResults));
        }

        // Сохраняем в краткую память только текстовые реплики
        if (!finalReply.isBlank()) {
            history.addLast(userMsg);
            history.addLast(Map.of("role", "assistant", "content", finalReply));
            while (history.size() > MAX_HISTORY) {
                history.removeFirst();
            }
        }
        return finalReply.isBlank() ? "Готово." : finalReply;
    }

    private String executeSafe(String cmd, Rcon rcon) {
        if (cmd.isBlank()) return "Пустая команда.";

Fitrain:
String baseCmd = cmd.split("\\s+")[0].toLowerCase();
        if (BLOCKED_COMMANDS.contains(baseCmd)) {
            System.out.println("[БЕЗОПАСНОСТЬ] Заблокирована команда: /" + cmd);
            return "Команда '" + baseCmd + "' заблокирована настройками безопасности.";
        }
        try {
            String res = rcon.command(cmd);
            if (res == null || res.isBlank()) res = "OK";
            System.out.println("[RCON] /" + cmd + " -> " + res);
            return res;
        } catch (IOException e) {
            System.err.println("[RCON ОШИБКА] /" + cmd + " -> " + e.getMessage());
            return "Ошибка RCON: " + e.getMessage();
        }
    }

    private Map<String, Object> sendRequest(List> messages) throws IOException, InterruptedException {
        String systemPrompt = "Ты — «" + agentName + " агент для маинкрафт», умный и дружелюбный ИИ-помощник внутри сервера. "
                + "Выполняй просьбы игрока через инструмент run_mc_command (без слэша /). "
                + "Отвечай кратко, по-русски и с лёгким юмором, так как ответ идёт в игровой чат.";

        Map<String, Object> tool = new LinkedHashMap<>();
        tool.put("name", "run_mc_command");
        tool.put("description", "Выполнить команду на сервере Minecraft через RCON (без ведущего слэша /).");
        tool.put("input_schema", Map.of(
                "type", "object",
                "properties", Map.of(
                        "command", Map.of("type", "string", "description", "Команда Minecraft, например: give Steve diamond 5")
                ),
                "required", List.of("command")
        ));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("max_tokens", 1024);
        body.put("system", systemPrompt);
        body.put("tools", List.of(tool));
        body.put("messages", messages);

        HttpRequest req = HttpRequest.newBuilder(URI.create(API_URL))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "application/json")
                .header("x-api-key", apiKey)
                .header("anthropic-version", "2023-06-01")
                .POST(HttpRequest.BodyPublishers.ofString(Json.write(body), StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (res.statusCode() / 100 != 2) {
            throw new IOException("Claude API " + res.statusCode() + ": " + res.body());
        }
        return Json.obj(Json.parse(res.body()));
    }
}

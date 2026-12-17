Fitrain:
package dev.mcagent.agent;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public final class Main {
    private static final Pattern CHAT_PATTERN = Pattern.compile("<([^>]+)>\\s+(.+)$");

    public static void main(String[] args) throws Exception {
        System.out.println("=========================================");
        System.out.println("        ВАЛ АГЕНТ ДЛЯ МАИНКРАФТ          ");
        System.out.println("=========================================");

        Path configPath = Path.of("agent.properties");
        if (!Files.exists(configPath)) {
            Config.writeTemplate(configPath);
            System.out.println("Создан файл agent.properties. Заполни ANTHROPIC_API_KEY, RCON_PASSWORD и PLAYERS, затем перезапусти.");
            return;
        }

        Config cfg = Config.load(configPath);
        String apiKey = cfg.get("ANTHROPIC_API_KEY", "");
        if (apiKey.isBlank()) {
            System.err.println("Ошибка: не указан ANTHROPIC_API_KEY в agent.properties");
            return;
        }

        String agentName = cfg.get("AGENT_NAME", "Вал");
        String model = cfg.get("MODEL", "claude-sonnet-5-5");
        String rconHost = cfg.get("RCON_HOST", "127.0.0.1");
        int rconPort = Integer.parseInt(cfg.get("RCON_PORT", "25575"));
        String rconPass = cfg.get("RCON_PASSWORD", "");
        String mcLog = cfg.get("MC_LOG", "");

        Set<String> allowedPlayers = Arrays.stream(cfg.get("PLAYERS", "").split(","))
                .map(s -> s.strip().toLowerCase())
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());

        List<String> wakeWords = Arrays.stream(cfg.get("WAKE_WORDS", "вал,val,валл,агент").split(","))
                .map(s -> s.strip().toLowerCase())
                .filter(s -> !s.isEmpty())
                .toList();

        Rcon rcon = new Rcon(rconHost, rconPort, rconPass);
        ValBrain brain = new ValBrain(apiKey, model, agentName);

        System.out.println("Агент: " + agentName + " | Модель: " + model);
        System.out.println("Слушаю игроков: " + allowedPlayers);
        System.out.println("Слова-обращения: " + wakeWords);
        System.out.println("Быстрые команды: !день, !ночь, !погода ясно, !статус, !сброс, exit");

        if (!mcLog.isBlank()) {
            Path logPath = Path.of(mcLog);
            Thread logThread = new Thread(() -> watchLog(logPath, allowedPlayers, wakeWords, agentName, brain, rcon), "val-log-watcher");
            logThread.setDaemon(true);
            logThread.start();
            System.out.println("Чтение чата из лога: " + logPath);
        }

        System.out.println("-----------------------------------------");
        try (BufferedReader br = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                line = line.strip();
                if (line.equalsIgnoreCase("exit")) break;
                if (line.isEmpty()) continue;
                handleQuery("CONSOLE", line, agentName, brain, rcon, false);
            }
        }
        rcon.close();
    }

    private static void watchLog(Path logPath, Set<String> allowedPlayers, List<String> wakeWords, String agentName, ValBrain brain, Rcon rcon) {
        while (!Thread.currentThread().isInterrupted()) {
            try {
                if (!Files.exists(logPath)) {
                    Thread.sleep(2000);
                    continue;
                }
                long pointer = Files.size(logPath);

Fitrain:
try (RandomAccessFile raf = new RandomAccessFile(logPath.toFile(), "r")) {
                    while (!Thread.currentThread().isInterrupted()) {
                        long len = raf.length();
                        if (len < pointer) pointer = 0;
                        if (len > pointer) {
                            raf.seek(pointer);
                            String line;
                            while ((line = raf.readLine()) != null) {
                                String utf8Line = new String(line.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
                                processLogLine(utf8Line, allowedPlayers, wakeWords, agentName, brain, rcon);
                            }
                            pointer = raf.getFilePointer();
                        }
                        Thread.sleep(300);
                    }
                }
            } catch (Exception e) {
                System.err.println("[LOG] Ошибка: " + e.getMessage());
                try { Thread.sleep(2000); } catch (InterruptedException ignored) { break; }
            }
        }
    }

    private static void processLogLine(String line, Set<String> allowedPlayers, List<String> wakeWords, String agentName, ValBrain brain, Rcon rcon) {
        Matcher m = CHAT_PATTERN.matcher(line);
        if (!m.find()) return;

        String player = m.group(1).strip();
        String msg = m.group(2).strip();
        if (!allowedPlayers.contains(player.toLowerCase())) return;

        String lower = msg.toLowerCase();
        boolean triggered = lower.startsWith("!") || wakeWords.stream().anyMatch(lower::contains);
        if (!triggered) return;

        System.out.println("[CHAT] " + player + ": " + msg);
        handleQuery(player, msg, agentName, brain, rcon, true);
    }

    private static void handleQuery(String player, String text, String agentName, ValBrain brain, Rcon rcon, boolean sendToGame) {
        String lower = text.toLowerCase();
        try {
            // Быстрые команды без обращения к ИИ
            if (lower.equals("!сброс")) {
                brain.clearMemory();
                reply(agentName, "Память очищена.", rcon, sendToGame);
                return;
            }
            if (lower.equals("!день")) {
                rcon.command("time set day");
                reply(agentName, "Поставил день!", rcon, sendToGame);
                return;
            }
            if (lower.equals("!ночь")) {
                rcon.command("time set night");
                reply(agentName, "Поставил ночь!", rcon, sendToGame);
                return;
            }
            if (lower.startsWith("!погода ясно")) {
                rcon.command("weather clear");
                reply(agentName, "Погода очищена!", rcon, sendToGame);
                return;
            }
            if (lower.equals("!статус") || lower.equals("!игроки")) {
                String res = rcon.command("list");
                reply(agentName, "Онлайн: " + res, rcon, sendToGame);
                return;
            }

            // Обычный запрос к ИИ
            String answer = brain.ask(player, text, rcon);
            reply(agentName, answer, rcon, sendToGame);
        } catch (Exception e) {
            System.err.println("[ОШИБКА] " + e.getMessage());
        }
    }

    private static void reply(String agentName, String text, Rcon rcon, boolean sendToGame) {
        System.out.println("[" + agentName + "] " + text);
        if (sendToGame && !text.isBlank()) {
            try {
                String jsonMsg = Json.write(Map.of("text", "[" + agentName + "] " + text, "color", "gold"), true);
                rcon.command("tellraw @a " + jsonMsg);
            } catch (Exception e) {
                System.err.println("[CHAT SEND ERROR] " + e.getMessage());
            }
        }
    }
}

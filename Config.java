package dev.mcagent.agent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** Настройки из agent.properties (формат КЛЮЧ=значение). */
final class Config {
    private final Map<String, String> values = new HashMap<>();

    static Config load(Path file) throws IOException {
        Config c = new Config();
        for (String raw : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String line = raw.replace("\uFEFF", "").strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            c.values.put(line.substring(0, eq).strip(), line.substring(eq + 1).strip());
        }
        return c;
    }

    String get(String key, String def) {
        String env = System.getenv(key);
        if (env != null && !env.isBlank()) return env.strip();
        String v = values.get(key);
        return (v == null || v.isBlank()) ? def : v;
    }

    static void writeTemplate(Path file) throws IOException {
        Files.writeString(file, TEMPLATE, StandardCharsets.UTF_8);
    }

    static final String TEMPLATE = """
            # ===== Настройки "Вал агент для маинкрафт" =====
            # Формат: КЛЮЧ=значение. Пути пиши с прямыми слэшами: C:/server/logs/latest.log

            # Ключ Claude API (console.anthropic.com)
            ANTHROPIC_API_KEY=

            # Ключ OpenAI для распознавания голоса (platform.openai.com)
            OPENAI_API_KEY=

            # Ники, которым Вал подчиняется (через запятую)
            PLAYERS=ТвойНик

            # RCON сервера. В server.properties: enable-rcon=true, rcon.password=..., rcon.port=25575
            RCON_HOST=127.0.0.1
            RCON_PORT=25575
            RCON_PASSWORD=

            # Лог сервера, чтобы Вал видел чат Minecraft
            MC_LOG=

            # Слова-обращения к Валу
            WAKE_WORDS=вал,val,валл,агент

            # Имя агента
            AGENT_NAME=Вал

            # Модель ИИ
            MODEL=claude-sonnet-5-5

            # Голос (VOICE=off выключает)
            VOICE=on
            VOICE_HOST=127.0.0.1
            VOICE_PORT=8765
            VOICE_TOKEN=
            VOICE_ECHO=true

            # Распознавание речи
            STT_URL=https://api.openai.com/v1/audio/transcriptions
            STT_MODEL=whisper-1
            STT_LANGUAGE=ru
            STT_PROMPT=Обращение к помощнику: Вал. Minecraft: алмазы, телепорт, день, ночь, дождь.
            """;
}

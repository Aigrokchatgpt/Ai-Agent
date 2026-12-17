package dev.mcagent.agent;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

/** Р РµС‡СЊ РІ С‚РµРєСЃС‚ С‡РµСЂРµР· OpenAI-СЃРѕРІРјРµСЃС‚РёРјС‹Р№ /audio/transcriptions (OpenAI Whisper, Groq, Р»РѕРєР°Р»СЊРЅС‹Рµ СЃРµСЂРІРµСЂС‹). */
final class SpeechToText {
    private final HttpClient http = HttpClient.newHttpClient();
    private final String url;
    private final String apiKey;
    private final String model;
    private final String language;
    private final String prompt;

    SpeechToText(String url, String apiKey, String model, String language, String prompt) {
        this.url = url;
        this.apiKey = apiKey;
        this.model = model;
        this.language = language;
        this.prompt = prompt;
    }

    String transcribe(byte[] wav) throws IOException, InterruptedException {
        String boundary = "----mcagent" + UUID.randomUUID().toString().replace("-", "");
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        field(body, boundary, "model", model);
        if (language != null && !language.isBlank()) field(body, boundary, "language", language);
        if (prompt != null && !prompt.isBlank()) field(body, boundary, "prompt", prompt);
        write(body, "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"speech.wav\"\r\n"
                + "Content-Type: audio/wav\r\n\r\n");
        body.write(wav);
        write(body, "\r\n--" + boundary + "--\r\n");

        HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()));
        if (apiKey != null && !apiKey.isBlank()) req.header("Authorization", "Bearer " + apiKey);

        HttpResponse<String> res = http.send(req.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (res.statusCode() / 100 != 2) {
            String b = res.body();
            throw new IOException("STT " + res.statusCode() + ": " + (b.length() > 200 ? b.substring(0, 200) : b));
        }
        Object text = Json.obj(Json.parse(res.body())).get("text");
        return text == null ? "" : text.toString().strip();
    }

    private static void field(ByteArrayOutputStream out, String boundary, String name, String value) throws IOException {
        write(out, "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n"
                + value + "\r\n");
    }

    private static void write(ByteArrayOutputStream out, String s) throws IOException {
        out.write(s.getBytes(StandardCharsets.UTF_8));
    }
}

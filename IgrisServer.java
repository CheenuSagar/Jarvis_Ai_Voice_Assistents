import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpExchange;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.*;

/**
 * ╔══════════════════════════════════════════╗
 * ║    IGRIS AI SERVER - 100% JAVA BACKEND   ║
 * ╚══════════════════════════════════════════╝
 */
public class IgrisServer {

    private static final int PORT = 5000;
    private static final String OLLAMA_MODEL = "llama3.2:latest";
    private static final String OLLAMA_URL   = "http://localhost:11434/api/chat";
    private static final String EDGE_TTS_VOICE = "hi-IN-MadhurNeural";

    private static final String SYSTEM_PROMPT =
        "Your name is strictly Igris. You are Igris, an intelligent and powerful AI assistant. " +
        "When asked who you are, ALWAYS reply: 'Main Igris hoon, ek smart AI assistant.' " +
        "NEVER mention or use the name Jarvis under any circumstances. " +
        "Keep responses SHORT (2-3 sentences max). " +
        "No bullet points, no markdown formatting. " +
        "Speak naturally in the same language the user uses (Hindi or English).";

    private static final List<String[]> chatHistory = new ArrayList<>();

    public static void main(String[] args) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(PORT), 0);

        // Static files & audio handlers
        server.createContext("/", new StaticHandler());
        server.createContext("/api/audio", new AudioHandler());

        // API endpoints
        server.createContext("/api/status", new StatusHandler());
        server.createContext("/api/chat", new ChatHandler());
        server.createContext("/api/listen", new ListenHandler());

        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        server.start();

        System.out.println("\n⚡ IGRIS Java Backend Server active on http://localhost:" + PORT + "\n");
    }

    // ─────────────────────────────────────────
    // STATIC FILES HANDLER
    // ─────────────────────────────────────────
    static class StaticHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String path = exchange.getRequestURI().getPath();
            if (path.equals("/")) {
                path = "/templates/index.html";
            }

            File file = new File(System.getProperty("user.dir") + path.replace("/", File.separator));
            if (!file.exists() || file.isDirectory()) {
                sendString(exchange, "File Not Found", 404, "text/plain");
                return;
            }

            String contentType = "text/plain";
            if (path.endsWith(".html")) contentType = "text/html; charset=utf-8";
            else if (path.endsWith(".css")) contentType = "text/css; charset=utf-8";
            else if (path.endsWith(".js")) contentType = "application/javascript; charset=utf-8";

            byte[] bytes = Files.readAllBytes(file.toPath());
            exchange.getResponseHeaders().set("Content-Type", contentType);
            exchange.sendResponseHeaders(200, bytes.length);
            OutputStream os = exchange.getResponseBody();
            os.write(bytes);
            os.close();
        }
    }

    // ─────────────────────────────────────────
    // AUDIO FILE HANDLER
    // ─────────────────────────────────────────
    static class AudioHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String query = exchange.getRequestURI().getQuery();
            String filename = "";
            if (query != null && query.contains("file=")) {
                filename = query.split("file=")[1];
                filename = URLDecoder.decode(filename, StandardCharsets.UTF_8.name());
            }

            File file = new File(filename);
            if (file.exists() && file.isFile()) {
                byte[] bytes = Files.readAllBytes(file.toPath());
                exchange.getResponseHeaders().set("Content-Type", "audio/mpeg");
                exchange.sendResponseHeaders(200, bytes.length);
                OutputStream os = exchange.getResponseBody();
                os.write(bytes);
                os.close();
            } else {
                sendString(exchange, "Audio Not Found", 404, "text/plain");
            }
        }
    }

    // ─────────────────────────────────────────
    // STATUS API HANDLER
    // ─────────────────────────────────────────
    static class StatusHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendString(exchange, "Method Not Allowed", 405, "text/plain");
                return;
            }

            String ollamaStatus = "offline";
            try {
                URL url = new URL("http://localhost:11434/api/tags");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(2000);
                if (conn.getResponseCode() == 200) {
                    ollamaStatus = "online";
                }
            } catch (Exception ignored) {}

            String json = "{\"status\":\"online\",\"ollama\":\"" + ollamaStatus + "\",\"model\":\"" + OLLAMA_MODEL + "\"}";
            sendString(exchange, json, 200, "application/json");
        }
    }

    // ─────────────────────────────────────────
    // CHAT API HANDLER
    // ─────────────────────────────────────────
    static class ChatHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendString(exchange, "Method Not Allowed", 405, "text/plain");
                return;
            }

            String body = readStream(exchange.getRequestBody());
            String userMessage = extractJsonValue(body, "message");

            if (userMessage == null || userMessage.isBlank()) {
                sendString(exchange, "{\"error\":\"Empty message\"}", 400, "application/json");
                return;
            }

            // System command check first
            String responseText = handleSystemCommand(userMessage);
            if (responseText == null) {
                responseText = askOllama(userMessage);
            }

            // Enforce Igris name override
            if (responseText != null) {
                responseText = responseText.replaceAll("(?i)jarvis", "Igris");
            }

            // Generate TTS & play silently in background
            String audioFile = speakBackground(responseText);
            String audioUrl = "/api/audio?file=" + URLEncoder.encode(audioFile, StandardCharsets.UTF_8.name());

            String jsonResp = "{\"user\":\"" + escapeJson(userMessage) + 
                              "\",\"assistant\":\"" + escapeJson(responseText) + 
                              "\",\"audioUrl\":\"" + escapeJson(audioUrl) + "\"}";
            sendString(exchange, jsonResp, 200, "application/json");
        }
    }

    // ─────────────────────────────────────────
    // LISTEN API HANDLER (Vosk Mic)
    // ─────────────────────────────────────────
    static class ListenHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                sendString(exchange, "Method Not Allowed", 405, "text/plain");
                return;
            }

            String recognizedText = "";
            try {
                ProcessBuilder pb = new ProcessBuilder("python", "listen.py");
                pb.directory(new File(System.getProperty("user.dir")));
                Process p = pb.start();
                BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
                recognizedText = br.readLine();
                p.waitFor();
            } catch (Exception e) {
                System.out.println("Listen process error: " + e.getMessage());
            }

            if (recognizedText == null) recognizedText = "";

            String json = "{\"text\":\"" + escapeJson(recognizedText.trim()) + "\"}";
            sendString(exchange, json, 200, "application/json");
        }
    }

    // ─────────────────────────────────────────
    // SYSTEM COMMAND LOGIC
    // ─────────────────────────────────────────
    private static String handleSystemCommand(String input) {
        String cmd = input.toLowerCase().trim();

        if (cmd.contains("who are you") || cmd.contains("kaun ho") || cmd.contains("apna naam") || cmd.contains("who r u") || cmd.contains("tum kaun")) {
            return "Main Igris hoon, ek smart AI assistant. Main aapki har sawaal aur kaam mein madad kar sakta hoon.";
        }
        if (cmd.contains("chrome")) {
            openApp("chrome");
            return "Chrome browser open kar raha hoon.";
        }
        if (cmd.contains("notepad")) {
            openApp("notepad");
            return "Notepad khol raha hoon.";
        }
        if (cmd.contains("calc") || cmd.contains("calculator")) {
            openApp("calc");
            return "Calculator khol raha hoon.";
        }
        if (cmd.contains("youtube")) {
            String query = cmd.replaceAll("youtube pe|youtube|play|open|search", "").trim();
            if (!query.isEmpty()) {
                openURL("https://www.youtube.com/results?search_query=" + encode(query));
                return query + " YouTube par search kar raha hoon.";
            } else {
                openURL("https://www.youtube.com");
                return "YouTube khol raha hoon.";
            }
        }
        if (cmd.contains("search") || cmd.contains("google")) {
            String query = cmd.replaceAll("search karo|search|google karo|google|dhundo", "").trim();
            if (!query.isEmpty()) {
                openURL("https://www.google.com/search?q=" + encode(query));
                return query + " Google par search kar raha hoon.";
            }
            return "Aapko kya search karna hai?";
        }
        if (cmd.contains("time") || cmd.contains("samay")) {
            String t = new SimpleDateFormat("hh:mm a").format(new Date());
            return "Abhi " + t + " baj rahe hain.";
        }
        if (cmd.contains("date") || cmd.contains("aaj")) {
            String d = new SimpleDateFormat("dd MMMM yyyy, EEEE").format(new Date());
            return "Aaj " + d + " hai.";
        }

        return null;
    }

    // ─────────────────────────────────────────
    // OLLAMA LLM CALL
    // ─────────────────────────────────────────
    private static String askOllama(String userInput) {
        try {
            StringBuilder messagesJson = new StringBuilder("[");
            messagesJson.append("{\"role\":\"system\",\"content\":\"").append(escapeJson(SYSTEM_PROMPT)).append("\"}");

            for (String[] msg : chatHistory) {
                messagesJson.append(",{\"role\":\"").append(msg[0])
                            .append("\",\"content\":\"").append(escapeJson(msg[1]))
                            .append("\"}");
            }

            messagesJson.append(",{\"role\":\"user\",\"content\":\"").append(escapeJson(userInput)).append("\"}]");

            String body = "{\"model\":\"" + OLLAMA_MODEL + "\",\"messages\":" + messagesJson + ",\"stream\":false}";

            URL url = new URL(OLLAMA_URL);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(60000);
            conn.setDoOutput(true);

            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.getBytes(StandardCharsets.UTF_8));
            }

            int status = conn.getResponseCode();
            InputStream is = (status == 200) ? conn.getInputStream() : conn.getErrorStream();

            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }

            if (status == 200) {
                String content = extractOllamaContent(sb.toString());
                content = content.replaceAll("(?i)jarvis", "Igris");
                chatHistory.add(new String[]{"user", userInput});
                chatHistory.add(new String[]{"assistant", content});
                if (chatHistory.size() > 20) {
                    chatHistory.remove(0);
                    chatHistory.remove(0);
                }
                return content;
            } else {
                return "Ollama error. Make sure 'ollama serve' chal raha hai.";
            }

        } catch (Exception e) {
            return "Ollama connect nahi hua. Terminal mein 'ollama serve' run karo.";
        }
    }

    private static String extractOllamaContent(String json) {
        Pattern p = Pattern.compile("\"message\"\\s*:\\s*\\{[^}]*\"content\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
        Matcher m = p.matcher(json);
        if (m.find()) {
            String content = m.group(1);
            content = content.replace("\\n", " ").replace("\\r", "").replace("\\t", " ").replace("\\\"", "\"").replace("\\\\", "\\");
            content = content.replaceAll("[*_#>`|\\[\\]{}]", "").replaceAll("\\s{2,}", " ").trim();
            return content.replaceAll("(?i)jarvis", "Igris");
        }
        return "Jawab parse nahi hua.";
    }

    // ─────────────────────────────────────────
    // SILENT BACKGROUND AUDIO (EDGE TTS + play_audio.ps1)
    // ─────────────────────────────────────────
    private static String speakBackground(String text) {
        String tmpFile = System.getProperty("java.io.tmpdir") + "igris_tts_" + System.currentTimeMillis() + ".mp3";
        new Thread(() -> {
            try {
                String safeText = text.replace("\"", "'").replace("\n", " ");

                // Step 1: Edge TTS MP3
                Process p1 = new ProcessBuilder(
                    "cmd.exe", "/c",
                    "python -m edge_tts --voice " + EDGE_TTS_VOICE +
                    " --text \"" + safeText + "\" --write-media \"" + tmpFile + "\""
                ).redirectErrorStream(true).start();
                p1.waitFor();

                // Step 2: Headless WPF Media Player via play_audio.ps1
                String scriptPath = new File(System.getProperty("user.dir"), "play_audio.ps1").getAbsolutePath();
                Process p2 = new ProcessBuilder(
                    "powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", scriptPath, tmpFile
                ).redirectErrorStream(true).start();
                p2.waitFor();

            } catch (Exception e) {
                System.out.println("TTS Audio error: " + e.getMessage());
            }
        }).start();
        return tmpFile;
    }

    // ─────────────────────────────────────────
    // HELPERS
    // ─────────────────────────────────────────
    private static void openApp(String app) {
        try {
            Runtime.getRuntime().exec("cmd /c start " + app);
        } catch (Exception ignored) {}
    }

    private static void openURL(String url) {
        try {
            Runtime.getRuntime().exec("rundll32 url.dll,FileProtocolHandler " + url);
        } catch (Exception ignored) {}
    }

    private static void sendString(HttpExchange exchange, String data, int code, String contentType) throws IOException {
        byte[] bytes = data.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        exchange.sendResponseHeaders(code, bytes.length);
        OutputStream os = exchange.getResponseBody();
        os.write(bytes);
        os.close();
    }

    private static String readStream(InputStream is) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buffer = new byte[1024];
        int len;
        while ((len = is.read(buffer)) != -1) baos.write(buffer, 0, len);
        return baos.toString(StandardCharsets.UTF_8.name());
    }

    private static String extractJsonValue(String json, String key) {
        Pattern p = Pattern.compile("\"" + key + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
        Matcher m = p.matcher(json);
        if (m.find()) return m.group(1).replace("\\\"", "\"").replace("\\\\", "\\");
        return "";
    }

    private static String escapeJson(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t");
    }

    private static String encode(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; }
    }
}

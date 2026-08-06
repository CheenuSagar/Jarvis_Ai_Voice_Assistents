import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.*;

/**
 * ╔══════════════════════════════════════════╗
 * ║        IGRIS - AI Assistant (Java)       ║
 * ║       Powered by Ollama (Local AI)       ║
 * ╚══════════════════════════════════════════╝
 *
 * COMPILE:  javac Igris.java -d out
 * RUN:      java -cp out Igris
 */
public class Igris {

    private static final String OLLAMA_MODEL = "llama3.2:latest";
    private static final String OLLAMA_URL   = "http://localhost:11434/api/chat";
    private static final String EDGE_TTS_VOICE = "hi-IN-MadhurNeural";

    private static final String SYSTEM_PROMPT =
        "Your name is strictly Igris. You are Igris, an intelligent and powerful AI assistant. " +
        "ALWAYS introduce yourself ONLY as Igris. NEVER mention or use the name Jarvis under any circumstances. " +
        "Keep responses SHORT (2-3 sentences max). " +
        "No bullet points, no markdown formatting. " +
        "Speak naturally in the same language the user uses (Hindi or English).";

    private static final List<String[]> chatHistory = new ArrayList<>();
    private static final Scanner scanner = new Scanner(System.in);
    private static boolean voiceMode = false;

    public static void main(String[] args) {
        printBanner();
        speak("Hello! Main Igris hoon. Voice mode ke liye kaho voice mode on.");

        while (true) {
            String input = getInput();
            if (input == null || input.isBlank()) continue;
            process(input);
        }
    }

    private static String getInput() {
        if (voiceMode) {
            return listenVosk();
        } else {
            System.out.print("\n⌨️  Aap: ");
            try {
                String line = scanner.nextLine();
                return line == null ? null : line.trim();
            } catch (NoSuchElementException e) {
                return "exit";
            }
        }
    }

    private static String listenVosk() {
        try {
            System.out.println("\n🎤 Bol rahe hain... (chup hone par ruk jaayega)");

            ProcessBuilder pb = new ProcessBuilder("python", "listen.py");
            pb.redirectErrorStream(false);
            pb.directory(new File(System.getProperty("user.dir")));
            Process process = pb.start();

            BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8)
            );
            String text = reader.readLine();
            process.waitFor();

            if (text == null || text.isBlank()) {
                System.out.println("  (kuch samajh nahi aaya, dobara bolo)");
                return "";
            }

            System.out.println("🗣️  Aap: " + text);
            return text.trim();

        } catch (Exception e) {
            System.out.println("Voice input error: " + e.getMessage());
            return "";
        }
    }

    private static void process(String input) {
        String cmd = input.toLowerCase().trim();

        if (matches(cmd, "exit|quit|bye|goodbye|band kar|alvida")) {
            speak("Goodbye! Have a great day!");
            System.exit(0);
        }

        if (matches(cmd, "voice mode|microphone on|awaaz mode|bolna hai")) {
            voiceMode = true;
            speak("Voice mode on ho gaya. Ab bolte raho!");
            return;
        }

        if (matches(cmd, "type mode|keyboard mode|likhna hai|voice band")) {
            voiceMode = false;
            speak("Type mode on ho gaya.");
            return;
        }

        if (matches(cmd, "help|kya kar sakte|commands")) {
            printHelp();
            return;
        }

        if (matches(cmd, ".*time.*|.*samay.*|.*kitne baje.*|.*baj.*")) {
            String t = new SimpleDateFormat("hh:mm a").format(new Date());
            speak("Abhi " + t + " baj rahe hain.");
            return;
        }

        if (matches(cmd, ".*date.*|.*aaj.*|.*today.*")) {
            String d = new SimpleDateFormat("dd MMMM yyyy, EEEE").format(new Date());
            speak("Aaj " + d + " hai.");
            return;
        }

        if (matches(cmd, ".*chrome.*|.*browser.*")) {
            openApp("chrome");
            return;
        }

        if (matches(cmd, ".*notepad.*")) {
            openApp("notepad");
            return;
        }

        if (matches(cmd, ".*calculator.*|.*calc.*")) {
            openApp("calc");
            return;
        }

        if (matches(cmd, ".*youtube.*")) {
            String query = cmd.replaceAll("youtube pe|youtube|play|open|chala|search", "").trim();
            if (!query.isEmpty()) {
                openURL("https://www.youtube.com/results?search_query=" + encode(query));
                speak(query + " YouTube pe search kar raha hoon.");
            } else {
                openURL("https://www.youtube.com");
                speak("YouTube khol raha hoon.");
            }
            return;
        }

        if (matches(cmd, ".*search.*|.*google.*|.*dhundo.*")) {
            String query = cmd.replaceAll("search karo|search|google karo|google|dhundo|pe", "").trim();
            if (!query.isEmpty()) {
                openURL("https://www.google.com/search?q=" + encode(query));
                speak(query + " Google pe search kar raha hoon.");
            } else {
                speak("Kya search karna hai?");
            }
            return;
        }

        System.out.println("🧠 Ollama (" + OLLAMA_MODEL + ") se puch raha hoon...");
        String response = askOllama(input);
        speak(response);

        chatHistory.add(new String[]{"user", input});
        chatHistory.add(new String[]{"assistant", response});
        if (chatHistory.size() > 20) {
            chatHistory.remove(0);
            chatHistory.remove(0);
        }
    }

    private static String askOllama(String userInput) {
        try {
            StringBuilder messagesJson = new StringBuilder("[");

            messagesJson.append("{\"role\":\"system\",\"content\":\"")
                        .append(escapeJson(SYSTEM_PROMPT))
                        .append("\"}");

            for (String[] msg : chatHistory) {
                messagesJson.append(",{\"role\":\"").append(msg[0])
                            .append("\",\"content\":\"").append(escapeJson(msg[1]))
                            .append("\"}");
            }

            messagesJson.append(",{\"role\":\"user\",\"content\":\"")
                        .append(escapeJson(userInput))
                        .append("\"}]");

            String body = "{\"model\":\"" + OLLAMA_MODEL + "\"," +
                          "\"messages\":" + messagesJson + "," +
                          "\"stream\":false}";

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
                return content.replaceAll("(?i)jarvis", "Igris");
            } else {
                return "Ollama se jawab nahi aaya. 'ollama serve' chal raha hai?";
            }

        } catch (Exception e) {
            return "Kuch gadbad ho gayi: " + e.getMessage();
        }
    }

    private static String extractOllamaContent(String json) {
        Pattern p = Pattern.compile("\"message\"\\s*:\\s*\\{[^}]*\"content\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
        Matcher m = p.matcher(json);
        if (m.find()) {
            String content = m.group(1);
            content = content.replace("\\n", " ")
                             .replace("\\r", "")
                             .replace("\\t", " ")
                             .replace("\\\"", "\"")
                             .replace("\\\\", "\\");
            content = content.replaceAll("[*_#>`|\\[\\]{}]", "");
            content = content.replaceAll("\\s{2,}", " ").trim();
            return content;
        }
        return "Jawab parse nahi hua.";
    }

    private static void speak(String text) {
        System.out.println("\n🤖 Igris: " + text + "\n");
        try {
            String tmpFile = System.getProperty("java.io.tmpdir") + "igris_tts.mp3";
            String safeText = text.replace("\"", "'").replace("\n", " ");

            String os = System.getProperty("os.name").toLowerCase();
            if (os.contains("win")) {
                Process p1 = new ProcessBuilder(
                    "cmd.exe", "/c",
                    "python -m edge_tts --voice " + EDGE_TTS_VOICE +
                    " --text \"" + safeText + "\" --write-media \"" + tmpFile + "\""
                ).redirectErrorStream(true).start();
                p1.waitFor();

                String scriptPath = new File(System.getProperty("user.dir"), "play_audio.ps1").getAbsolutePath();
                new ProcessBuilder(
                    "powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", scriptPath, tmpFile
                ).redirectErrorStream(true).start().waitFor();
            }
        } catch (Exception e) {
            System.out.println("Voice error: " + e.getMessage());
        }
    }

    private static void openApp(String app) {
        speak(app + " khol raha hoon.");
        try {
            Runtime.getRuntime().exec("cmd /c start " + app);
        } catch (Exception ignored) {}
    }

    private static void openURL(String url) {
        try {
            Runtime.getRuntime().exec("rundll32 url.dll,FileProtocolHandler " + url);
        } catch (Exception ignored) {}
    }

    private static boolean matches(String input, String pattern) {
        return Pattern.compile(pattern).matcher(input).find();
    }

    private static String encode(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); }
        catch (Exception e) { return s; }
    }

    private static String escapeJson(String s) {
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }

    private static void printBanner() {
        System.out.println();
        System.out.println("  ╔══════════════════════════════════════════╗");
        System.out.println("  ║        IGRIS - AI Assistant (Java)       ║");
        System.out.println("  ║       Powered by Ollama (Local AI)       ║");
        System.out.println("  ╚══════════════════════════════════════════╝");
        System.out.println();
    }

    private static void printHelp() {
        System.out.println("  ┌─────────────────────────────────────────┐");
        System.out.println("  │            IGRIS COMMANDS               │");
        System.out.println("  └─────────────────────────────────────────┘");
    }
}

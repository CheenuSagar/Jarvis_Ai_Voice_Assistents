import os
import sys
import json
import time
import subprocess
import urllib.request
import urllib.parse
import tempfile
from http.server import HTTPServer, BaseHTTPRequestHandler
from socketserver import ThreadingMixIn

PORT = 5000
OLLAMA_URL = "http://localhost:11434/api/chat"
OLLAMA_MODEL = "llama3.2:latest"
EDGE_TTS_VOICE = "hi-IN-MadhurNeural"

SYSTEM_PROMPT = (
    "You are Jarvis, a smart and helpful AI assistant. "
    "Keep responses SHORT (2-3 sentences max). "
    "No bullet points, no markdown formatting. "
    "Speak naturally. "
    "Reply in the same language the user uses (Hindi or English)."
)

chat_history = []

def play_audio_background(file_path):
    """Play MP3 audio silently in background without popping up music player windows"""
    try:
        if sys.platform.startswith("win"):
            clean_path = file_path.replace("\\", "/")
            ps_cmd = f"$m = New-Object -ComObject WMPlayer.OCX; $m.URL='{clean_path}'; $m.controls.play(); while($m.playState -ne 1){{ Start-Sleep -m 100 }}"
            subprocess.Popen(
                ["powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-Command", ps_cmd],
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL
            )
        elif sys.platform == "darwin":
            subprocess.Popen(["afplay", file_path], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        else:
            subprocess.Popen(f"mpg123 '{file_path}' 2>/dev/null || ffplay -nodisp -autoexit '{file_path}'", shell=True)
    except Exception as e:
        print(f"Background Audio Play Error: {e}")

def generate_tts(text, output_file):
    """Generate audio using edge-tts"""
    try:
        safe_text = text.replace('"', "'").replace("\n", " ")
        cmd = f'python -m edge_tts --voice {EDGE_TTS_VOICE} --text "{safe_text}" --write-media "{output_file}"'
        subprocess.run(cmd, shell=True, check=True)
        return True
    except Exception as e:
        print(f"Edge-TTS Error: {e}")
        return False

def ask_ollama(user_input):
    """Call Ollama local LLM"""
    global chat_history
    messages = [{"role": "system", "content": SYSTEM_PROMPT}]
    for msg in chat_history[-10:]:
        messages.append({"role": msg["role"], "content": msg["content"]})
    messages.append({"role": "user", "content": user_input})

    payload = {
        "model": OLLAMA_MODEL,
        "messages": messages,
        "stream": False
    }

    data = json.dumps(payload).encode("utf-8")
    req = urllib.request.Request(OLLAMA_URL, data=data, headers={"Content-Type": "application/json"})

    try:
        with urllib.request.urlopen(req, timeout=60) as resp:
            res_data = json.loads(resp.read().decode("utf-8"))
            content = res_data.get("message", {}).get("content", "").strip()
            # Clean response text
            content = content.replace("\n", " ").replace("*", "").replace("#", "").replace("`", "")
            
            chat_history.append({"role": "user", "content": user_input})
            chat_history.append({"role": "assistant", "content": content})
            return content
    except Exception as e:
        print(f"Ollama Error: {e}")
        return "System notice: Ollama connect nahi ho pa raha hai. Make sure 'ollama serve' chal raha hai."

def handle_system_command(cmd):
    """Execute system command actions"""
    cmd_lower = cmd.lower().strip()
    
    if any(k in cmd_lower for k in ["open chrome", "chrome"]):
        if sys.platform.startswith("win"):
            subprocess.Popen("start chrome", shell=True)
        return "Chrome browser open kar raha hoon."

    if any(k in cmd_lower for k in ["open notepad", "notepad"]):
        if sys.platform.startswith("win"):
            subprocess.Popen("start notepad", shell=True)
        return "Notepad khol raha hoon."

    if any(k in cmd_lower for k in ["open calc", "calculator"]):
        if sys.platform.startswith("win"):
            subprocess.Popen("start calc", shell=True)
        return "Calculator khol raha hoon."

    if "youtube" in cmd_lower:
        query = cmd_lower.replace("youtube pe", "").replace("youtube", "").replace("play", "").replace("search", "").strip()
        if query:
            url = f"https://www.youtube.com/results?search_query={urllib.parse.quote(query)}"
            msg = f"{query} YouTube par search kar raha hoon."
        else:
            url = "https://www.youtube.com"
            msg = "YouTube open kar raha hoon."
        subprocess.Popen(f"start {url}" if sys.platform.startswith("win") else f"open {url}", shell=True)
        return msg

    if any(k in cmd_lower for k in ["search", "google"]):
        query = cmd_lower.replace("search karo", "").replace("search", "").replace("google", "").replace("dhundo", "").strip()
        if query:
            url = f"https://www.google.com/search?q={urllib.parse.quote(query)}"
            msg = f"{query} Google par search kar raha hoon."
            subprocess.Popen(f"start {url}" if sys.platform.startswith("win") else f"open {url}", shell=True)
            return msg
        return "Aapko kya search karna hai?"

    if "time" in cmd_lower or "samay" in cmd_lower:
        t = time.strftime("%I:%M %p")
        return f"Abhi {t} baj rahe hain."

    if "date" in cmd_lower or "aaj" in cmd_lower:
        d = time.strftime("%d %B %Y, %A")
        return f"Aaj {d} hai."

    return None

class ThreadedHTTPServer(ThreadingMixIn, HTTPServer):
    """Handle requests in a separate thread."""

class JARVISRequestHandler(BaseHTTPRequestHandler):
    def log_message(self, format, *args):
        pass # Silence verbose server logs

    def send_json(self, data, code=200):
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Access-Control-Allow-Origin", "*")
        self.end_headers()
        self.wfile.write(json.dumps(data).encode("utf-8"))

    def do_GET(self):
        parsed = urllib.parse.urlparse(self.path)
        path = parsed.path

        if path == "/":
            path = "/templates/index.html"

        if path.startswith("/templates/") or path.startswith("/static/"):
            rel_path = path.lstrip("/")
            full_path = os.path.join(os.path.dirname(__file__), rel_path)
            if os.path.exists(full_path) and os.path.isfile(full_path):
                self.send_response(200)
                if full_path.endswith(".html"):
                    self.send_header("Content-Type", "text/html; charset=utf-8")
                elif full_path.endswith(".css"):
                    self.send_header("Content-Type", "text/css; charset=utf-8")
                elif full_path.endswith(".js"):
                    self.send_header("Content-Type", "application/javascript; charset=utf-8")
                elif full_path.endswith(".png"):
                    self.send_header("Content-Type", "image/png")
                elif full_path.endswith(".svg"):
                    self.send_header("Content-Type", "image/svg+xml")
                self.end_headers()
                with open(full_path, "rb") as f:
                    self.wfile.write(f.read())
                return
            else:
                self.send_error(404, "File Not Found")
                return

        if path == "/api/status":
            # Check Ollama
            ollama_status = "offline"
            try:
                with urllib.request.urlopen("http://localhost:11434/api/tags", timeout=2) as r:
                    if r.status == 200:
                        ollama_status = "online"
            except Exception:
                pass

            self.send_json({
                "status": "online",
                "ollama": ollama_status,
                "model": OLLAMA_MODEL,
                "voice": EDGE_TTS_VOICE
            })
            return

        if path == "/api/audio":
            query = urllib.parse.parse_qs(parsed.query)
            filename = query.get("file", [""])[0]
            if filename and os.path.exists(filename):
                self.send_response(200)
                self.send_header("Content-Type", "audio/mpeg")
                self.end_headers()
                with open(filename, "rb") as f:
                    self.wfile.write(f.read())
                return
            self.send_error(404, "Audio file not found")
            return

        self.send_error(404)

    def do_POST(self):
        content_len = int(self.headers.get('Content-Length', 0))
        post_body = self.rfile.read(content_len).decode('utf-8')
        data = json.loads(post_body) if post_body else {}

        if self.path == "/api/chat":
            user_text = data.get("message", "").strip()
            if not user_text:
                self.send_json({"error": "Empty message"}, 400)
                return

            # Check for system command first
            sys_res = handle_system_command(user_text)
            if sys_res:
                response_text = sys_res
            else:
                response_text = ask_ollama(user_text)

            # Generate TTS audio
            tmp_dir = tempfile.gettempdir()
            tmp_audio = os.path.join(tmp_dir, f"jarvis_tts_{int(time.time()*1000)}.mp3")
            generate_tts(response_text, tmp_audio)

            # Play audio silently in background
            play_audio_background(tmp_audio)

            audio_url = f"/api/audio?file={urllib.parse.quote(tmp_audio)}"

            self.send_json({
                "user": user_text,
                "assistant": response_text,
                "audioUrl": audio_url
            })
            return

        if self.path == "/api/listen":
            # Run listen.py
            try:
                p = subprocess.Popen(
                    [sys.executable, "listen.py"],
                    stdout=subprocess.PIPE,
                    stderr=subprocess.PIPE,
                    cwd=os.path.dirname(__file__)
                )
                stdout, stderr = p.communicate()
                text = stdout.decode("utf-8", errors="ignore").strip()
                self.send_json({"text": text})
            except Exception as e:
                self.send_json({"error": str(e)}, 500)
            return

        self.send_error(404)

def run_server():
    server_address = ('', PORT)
    httpd = ThreadedHTTPServer(server_address, JARVISRequestHandler)
    print(f"⚡ JARVIS AI Dashboard active on http://localhost:{PORT}")
    try:
        httpd.serve_forever()
    except KeyboardInterrupt:
        print("\nShutting down server...")
        httpd.server_close()

if __name__ == "__main__":
    run_server()

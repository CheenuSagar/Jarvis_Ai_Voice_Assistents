// J.A.R.V.I.S. STARK SCI-FI HUD SCRIPT (JAVA ENGINE INTEGRATION)

let isAudioPlaying = false;
let particleCanvas, particleCtx;
let spectrumCanvas, spectrumCtx;
let particles = [];

document.addEventListener("DOMContentLoaded", () => {
    initClock();
    checkSystemStatus();
    initParticleMatrix();
    initSpectrumCanvas();
    simulateTelemetry();
    setInterval(checkSystemStatus, 5000);
});

// REAL-TIME DIGITAL CLOCK
function initClock() {
    const clockEl = document.getElementById("digital-clock");
    function update() {
        const now = new Date();
        clockEl.textContent = now.toTimeString().split(" ")[0];
    }
    update();
    setInterval(update, 1000);
}

// SYSTEM STATUS POLLING (JAVA SERVER)
async function checkSystemStatus() {
    try {
        const resp = await fetch("/api/status");
        if (resp.ok) {
            const data = await resp.json();
            const ollamaVal = document.getElementById("ollama-val");
            if (data.ollama === "online") {
                ollamaVal.textContent = "ONLINE";
                ollamaVal.className = "badge-value cyan-glow";
            } else {
                ollamaVal.textContent = "OFFLINE";
                ollamaVal.className = "badge-value highlight-red";
            }
            document.getElementById("model-val").textContent = (data.model || "LLAMA 3.2").toUpperCase();
        }
    } catch (err) {
        console.error("Status check error", err);
    }
}

// TELEMETRY SIMULATOR
function simulateTelemetry() {
    setInterval(() => {
        const neuralBar = document.getElementById("neural-bar");
        const neuralVal = document.getElementById("neural-val");
        const load = Math.floor(Math.random() * 20) + 15; // 15% - 35%
        if (neuralBar && neuralVal) {
            neuralBar.style.width = load + "%";
            neuralVal.textContent = load + "%";
        }
    }, 3000);
}

// UI STATE CONTROLLER
function setSystemState(state, badgeText) {
    const reactor = document.getElementById("arc-reactor");
    const badge = document.getElementById("system-state-badge");

    reactor.classList.remove("listening", "speaking", "thinking");
    badge.textContent = badgeText || state.toUpperCase();

    if (state === "listening") {
        reactor.classList.add("listening");
        badge.style.color = "var(--green-accent)";
        badge.style.borderColor = "var(--green-accent)";
    } else if (state === "speaking") {
        reactor.classList.add("speaking");
        badge.style.color = "var(--purple-accent)";
        badge.style.borderColor = "var(--purple-accent)";
    } else if (state === "thinking") {
        reactor.classList.add("thinking");
        badge.style.color = "var(--amber-gold)";
        badge.style.borderColor = "var(--amber-gold)";
    } else {
        badge.style.color = "var(--cyan-primary)";
        badge.style.borderColor = "var(--cyan-primary)";
    }
}

// INTERACTIVE CANVAS PARTICLE MATRIX
function initParticleMatrix() {
    particleCanvas = document.getElementById("particle-canvas");
    if (!particleCanvas) return;
    particleCtx = particleCanvas.getContext("2d");

    function resize() {
        particleCanvas.width = window.innerWidth;
        particleCanvas.height = window.innerHeight;
    }
    resize();
    window.addEventListener("resize", resize);

    const count = 45;
    particles = [];
    for (let i = 0; i < count; i++) {
        particles.push({
            x: Math.random() * particleCanvas.width,
            y: Math.random() * particleCanvas.height,
            vx: (Math.random() - 0.5) * 0.6,
            vy: (Math.random() - 0.5) * 0.6,
            size: Math.random() * 2 + 1
        });
    }

    function render() {
        particleCtx.clearRect(0, 0, particleCanvas.width, particleCanvas.height);
        
        for (let i = 0; i < particles.length; i++) {
            let p = particles[i];
            p.x += p.vx;
            p.y += p.vy;

            if (p.x < 0 || p.x > particleCanvas.width) p.vx *= -1;
            if (p.y < 0 || p.y > particleCanvas.height) p.vy *= -1;

            particleCtx.fillStyle = "rgba(0, 243, 255, 0.4)";
            particleCtx.beginPath();
            particleCtx.arc(p.x, p.y, p.size, 0, Math.PI * 2);
            particleCtx.fill();

            // Connect nearby nodes
            for (let j = i + 1; j < particles.length; j++) {
                let p2 = particles[j];
                let dist = Math.hypot(p.x - p2.x, p.y - p2.y);
                if (dist < 130) {
                    particleCtx.strokeStyle = `rgba(0, 243, 255, ${0.15 * (1 - dist / 130)})`;
                    particleCtx.lineWidth = 0.8;
                    particleCtx.beginPath();
                    particleCtx.moveTo(p.x, p.y);
                    particleCtx.lineTo(p2.x, p2.y);
                    particleCtx.stroke();
                }
            }
        }
        requestAnimationFrame(render);
    }
    render();
}

// MULTI-BAR AUDIO SPECTRUM CANVAS
function initSpectrumCanvas() {
    spectrumCanvas = document.getElementById("spectrum-canvas");
    if (!spectrumCanvas) return;
    spectrumCtx = spectrumCanvas.getContext("2d");

    let step = 0;
    function renderSpectrum() {
        const width = spectrumCanvas.width;
        const height = spectrumCanvas.height;
        spectrumCtx.clearRect(0, 0, width, height);

        const bars = 24;
        const barWidth = (width / bars) - 3;

        for (let i = 0; i < bars; i++) {
            let barHeight = isAudioPlaying 
                ? Math.sin((i + step) * 0.4) * 15 + Math.random() * 15 + 8
                : Math.sin((i + step) * 0.1) * 3 + 4;

            let x = i * (barWidth + 3);
            let y = height - barHeight;

            let gradient = spectrumCtx.createLinearGradient(0, height, 0, 0);
            gradient.addColorStop(0, "rgba(0, 243, 255, 0.2)");
            gradient.addColorStop(1, isAudioPlaying ? "#8b5cf6" : "#00f3ff");

            spectrumCtx.fillStyle = gradient;
            spectrumCtx.fillRect(x, y, barWidth, barHeight);
        }
        step += 0.2;
        requestAnimationFrame(renderSpectrum);
    }
    renderSpectrum();
}

// CHAT & MESSAGING
function appendMessage(speaker, text, isUser = false) {
    const feed = document.getElementById("chat-feed");
    const bubble = document.createElement("div");
    bubble.className = `chat-bubble ${isUser ? 'user' : 'assistant'}`;

    bubble.innerHTML = `
        <div class="bubble-header">
            <span class="speaker-name">${speaker}</span>
            <span class="bubble-tag">${isUser ? 'USER COMMAND' : 'IGRIS AI'}</span>
        </div>
        <div class="bubble-body"></div>
    `;

    feed.appendChild(bubble);
    feed.scrollTop = feed.scrollHeight;

    const bodyEl = bubble.querySelector(".bubble-body");
    
    // Typewriter effect for assistant response
    if (!isUser) {
        let idx = 0;
        bodyEl.textContent = "";
        const timer = setInterval(() => {
            if (idx < text.length) {
                bodyEl.textContent += text.charAt(idx);
                idx++;
                feed.scrollTop = feed.scrollHeight;
            } else {
                clearInterval(timer);
            }
        }, 15);
    } else {
        bodyEl.textContent = text;
    }
}

function clearChat() {
    document.getElementById("chat-feed").innerHTML = `
        <div class="chat-bubble assistant">
            <div class="bubble-header">
                <span class="speaker-name">IGRIS</span>
                <span class="bubble-tag">SYSTEM INITIALIZED</span>
            </div>
            <div class="bubble-body">
                Terminal cleared. Systems nominal.
            </div>
        </div>
    `;
}

function handleKeyPress(e) {
    if (e.key === "Enter") submitMessage();
}

async function submitMessage() {
    const input = document.getElementById("user-input");
    const text = input.value.trim();
    if (!text) return;

    input.value = "";
    appendMessage("YOU", text, true);
    await processRequest(text);
}

async function sendQuickCommand(cmdText) {
    appendMessage("YOU", cmdText, true);
    await processRequest(cmdText);
}

// PROCESS REQUEST API (JAVA BACKEND)
async function processRequest(promptText) {
    setSystemState("thinking", "PROCESSING");

    try {
        const resp = await fetch("/api/chat", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ message: promptText })
        });

        if (resp.ok) {
            const data = await resp.json();
            
            // Trigger visual speaking & audio spectrum
            setSystemState("speaking", "SPEAKING (BG AUDIO)");
            isAudioPlaying = true;

            appendMessage("IGRIS", data.assistant, false);

            if (data.audioUrl) {
                try {
                    const audio = new Audio(data.audioUrl);
                    audio.play().catch(e => console.log("Browser audio autoplay notice:", e));
                } catch (ignored) {}
            }

            setTimeout(() => {
                isAudioPlaying = false;
                setSystemState("idle", "STANDBY");
            }, 4000);

        } else {
            appendMessage("IGRIS", "Error connecting to Java backend Ollama model.", false);
            setSystemState("idle", "STANDBY");
        }
    } catch (err) {
        console.error("Chat request failed", err);
        appendMessage("IGRIS", "Connection error to local Java server.", false);
        setSystemState("idle", "STANDBY");
    }
}

// VOSK MIC VOICE INPUT
async function toggleVoiceInput() {
    const micBtn = document.getElementById("mic-btn");
    micBtn.classList.add("recording");
    setSystemState("listening", "LISTENING...");
    isAudioPlaying = true;

    try {
        const resp = await fetch("/api/listen", { method: "POST" });
        if (resp.ok) {
            const data = await resp.json();
            micBtn.classList.remove("recording");
            isAudioPlaying = false;

            if (data.text) {
                appendMessage("YOU (VOICE)", data.text, true);
                await processRequest(data.text);
            } else {
                appendMessage("J.A.R.V.I.S.", "No speech detected. Please try again.", false);
                setSystemState("idle", "STANDBY");
            }
        }
    } catch (err) {
        console.error("Mic input failed", err);
        micBtn.classList.remove("recording");
        isAudioPlaying = false;
        setSystemState("idle", "STANDBY");
    }
}

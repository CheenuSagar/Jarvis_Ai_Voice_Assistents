"""
listen.py - Dynamic Speech Recognition (Vosk + SpeechRecognition Fallback)
Auto-detects default input microphone and sample rate.
"""

import sys
import json
import queue
import numpy as np
import sounddevice as sd
from vosk import Model, KaldiRecognizer, SetLogLevel

MODEL_PATH = "vosk-model-small-hi-0.22"
VOSK_RATE = 16000
SetLogLevel(-1)

def resample_pcm(data, from_rate, to_rate=VOSK_RATE):
    if from_rate == to_rate:
        return data
    arr = np.frombuffer(data, dtype=np.int16)
    if len(arr) == 0:
        return data
    num_samples = int(len(arr) * to_rate / from_rate)
    resampled = np.interp(
        np.linspace(0, len(arr), num_samples, endpoint=False),
        np.arange(len(arr)),
        arr
    ).astype(np.int16)
    return resampled.tobytes()

def listen():
    result_text = ""
    try:
        # Get active default input device info
        dev_info = sd.query_devices(kind='input')
        device_id = dev_info['index']
        device_rate = int(dev_info['default_samplerate'])
        block_size = int(device_rate * 0.2) # 200ms blocks

        model = Model(MODEL_PATH)
        recognizer = KaldiRecognizer(model, VOSK_RATE)
        recognizer.SetWords(False)

        audio_queue = queue.Queue()

        def callback(indata, frames, time_info, status):
            audio_queue.put(bytes(indata))

        with sd.RawInputStream(
            samplerate=device_rate,
            blocksize=block_size,
            device=device_id,
            dtype='int16',
            channels=1,
            callback=callback
        ):
            silence_count = 0
            spoke = False

            # Listen for up to 10 seconds or until silence after speech
            for _ in range(100):
                try:
                    data = audio_queue.get(timeout=0.2)
                except queue.Empty:
                    silence_count += 1
                    if spoke and silence_count > 6:
                        break
                    if not spoke and silence_count > 30:
                        break
                    continue

                resampled = resample_pcm(data, device_rate, VOSK_RATE)

                if recognizer.AcceptWaveform(resampled):
                    res = json.loads(recognizer.Result())
                    text = res.get("text", "").strip()
                    if text:
                        result_text = text
                        break
                else:
                    partial = json.loads(recognizer.PartialResult())
                    p_text = partial.get("partial", "").strip()

                    if p_text:
                        spoke = True
                        silence_count = 0
                    else:
                        if spoke:
                            silence_count += 1

                    if spoke and silence_count > 6:
                        final = json.loads(recognizer.FinalResult())
                        result_text = final.get("text", "").strip()
                        break

                    if not spoke and silence_count > 25:
                        break

    except Exception as e:
        sys.stderr.write(f"Vosk error: {e}\n")

    # If Vosk yielded no text, attempt SpeechRecognition fallback
    if not result_text:
        try:
            import speech_recognition as sr
            r = sr.Recognizer()
            with sr.Microphone() as source:
                r.adjust_for_ambient_noise(source, duration=0.5)
                audio = r.listen(source, timeout=4, phrase_time_limit=8)
                result_text = r.recognize_google(audio, language="hi-IN")
        except Exception:
            pass

    print(result_text, flush=True)

if __name__ == "__main__":
    listen()
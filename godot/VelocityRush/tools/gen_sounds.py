#!/usr/bin/env python3
"""Generate all Velocity Rush 3D sound effects as WAV (synthesized, no
external assets). 22050 Hz mono 16-bit, normalised, no clipping.
Loop sounds (engine/skid) are built from integer-cycle components /
crossfaded noise so they loop seamlessly.
"""
import math, os, random, struct, wave

SR = 22050
OUT = os.path.join(os.path.dirname(__file__), "..", "assets", "sounds")
os.makedirs(OUT, exist_ok=True)
random.seed(7)


def save(name, samples, peak=0.92):
    top = max(1e-6, max(abs(s) for s in samples))
    samples = [s * peak / top for s in samples]
    path = os.path.join(OUT, name)
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(b"".join(struct.pack("<h", int(max(-1.0, min(1.0, s)) * 32767))
                                for s in samples))
    print(name, round(len(samples) / SR, 3), "s", os.path.getsize(path), "bytes")


def tone(freq, dur, vol=0.5, shape="sine", slide_to=None, attack=0.008, decay=None):
    n = int(SR * dur)
    out, phase = [], 0.0
    for i in range(n):
        t = i / SR
        f = freq if slide_to is None else freq + (slide_to - freq) * (i / n)
        phase += 2 * math.pi * f / SR
        if shape == "square":
            v = 1.0 if math.sin(phase) >= 0 else -1.0
        elif shape == "saw":
            v = 2 * ((phase / (2 * math.pi)) % 1.0) - 1
        elif shape == "tri":
            v = 2 * abs(2 * ((phase / (2 * math.pi)) % 1.0) - 1) - 1
        else:
            v = math.sin(phase)
        env = min(1.0, t / attack) if attack > 0 else 1.0
        env *= math.exp(-t / decay) if decay else 1.0 - 0.55 * (i / n)
        # short release fade to avoid clicks
        env *= min(1.0, (n - i) / (0.012 * SR))
        out.append(v * vol * env)
    return out


def mix(*tracks):
    n = max(len(t) for t in tracks)
    out = [0.0] * n
    for tr in tracks:
        for i, s in enumerate(tr):
            out[i] += s
    return out


def seq(*parts):
    out = []
    for p in parts:
        out += p
    return out


def noise(dur, vol=0.5, decay=None, lowpass=0.0, highpass=0.0):
    n = int(SR * dur)
    out, last, hp = [], 0.0, 0.0
    for i in range(n):
        t = i / SR
        v = random.uniform(-1, 1)
        if lowpass > 0:
            last += lowpass * (v - last)
            v = last
        if highpass > 0:
            hp += highpass * (v - hp)
            v = v - hp
        env = math.exp(-t / decay) if decay else 1.0 - 0.4 * (i / n)
        env *= min(1.0, t / 0.006, (n - i) / (0.012 * SR))
        out.append(v * vol * env)
    return out


def loopable_noise(dur, vol=0.5, lowpass=0.35, highpass=0.02, wobble_hz=9.0):
    """Noise loop: generate dur+fade, crossfade the tail over the head."""
    fade = int(SR * 0.18)
    n = int(SR * dur)
    raw, last, hp = [], 0.0, 0.0
    for _ in range(n + fade):
        v = random.uniform(-1, 1)
        last += lowpass * (v - last)
        v = last
        hp += highpass * (v - hp)
        raw.append(v - hp)
    out = raw[:n]
    for i in range(fade):
        t = i / fade
        out[i] = out[i] * t + raw[n + i] * (1 - t)
    for i in range(n):  # gentle integer-cycle amplitude wobble (tyre squeal-ish)
        out[i] *= vol * (0.82 + 0.18 * math.sin(2 * math.pi * wobble_hz * i / SR))
    return out


# --- Engine loop (~1 s, seamless): saw+square low rumble, integer cycles ---
eng = []
base = 60.0  # Hz; every component completes whole cycles in 1.0 s
for i in range(SR):
    t = i / SR
    saw = 2 * ((base * t) % 1.0) - 1
    square = 1.0 if math.sin(2 * math.pi * base * t) >= 0 else -1.0
    v = (0.42 * saw + 0.30 * square
         + 0.34 * math.sin(2 * math.pi * base * 2 * t)
         + 0.16 * math.sin(2 * math.pi * base * 3 * t)
         + 0.08 * math.sin(2 * math.pi * base * 5 * t))
    v *= 0.78 + 0.22 * math.sin(2 * math.pi * 30 * t)  # firing putter, loop-synced
    eng.append(v * 0.6)
save("engine.wav", eng)

# --- Tyre skid loop (1 s, seamless noise) ---
save("skid.wav", loopable_noise(1.0, vol=0.85, lowpass=0.30, highpass=0.03))

# --- Nitro whoosh: filtered noise swell + rising sweep ---
nitro = []
raw, last = [], 0.0
n = int(SR * 0.9)
for i in range(n):
    v = random.uniform(-1, 1)
    k = 0.04 + 0.55 * (i / n)          # filter opens up as boost kicks in
    last += k * (v - last)
    env = math.sin(math.pi * (i / n)) ** 1.4
    raw.append(last * 1.6 * env)
save("nitro.wav", mix(raw, tone(320, 0.9, 0.16, "saw", slide_to=1250, attack=0.12)))

# --- Countdown beep (short, low) / GO (higher, longer) ---
save("beep.wav", tone(440, 0.22, 0.55, "square", attack=0.005))
save("go.wav", mix(tone(880, 0.65, 0.5, "square", attack=0.005),
                   tone(1320, 0.65, 0.22, "sine", attack=0.005)))

# --- UI click ---
save("click.wav", mix(tone(1400, 0.06, 0.45, "sine", slide_to=900, decay=0.025),
                      noise(0.04, 0.18, decay=0.015, highpass=0.4)))

# --- Cash cha-ching ---
save("cash.wav", mix(seq(tone(988, 0.09, 0.4, "square"), tone(1319, 0.09, 0.4, "square"),
                         tone(1568, 0.28, 0.45, "square", decay=0.18)),
                     noise(0.38, 0.12, decay=0.1, highpass=0.5)))

# --- Finish jingle arpeggio (C-E-G-C-E-G, held top note + sparkle) ---
save("finish.wav", mix(
    seq(tone(523, 0.13, 0.45, "tri"), tone(659, 0.13, 0.45, "tri"),
        tone(784, 0.13, 0.45, "tri"), tone(1047, 0.16, 0.5, "tri"),
        tone(1319, 0.16, 0.5, "tri"), tone(1568, 0.55, 0.55, "tri", decay=0.35)),
    noise(1.1, 0.07, decay=0.5, highpass=0.6)))

# --- Crash thud: low boom + crunch noise ---
save("crash.wav", mix(noise(0.7, 0.95, decay=0.16, lowpass=0.10),
                      noise(0.25, 0.5, decay=0.06, highpass=0.25),
                      tone(68, 0.65, 0.85, "sine", slide_to=34, decay=0.20)))

# --- Horn: two-tone saw, short blast ---
save("horn.wav", mix(tone(370, 0.45, 0.42, "saw"), tone(466, 0.45, 0.36, "saw"),
                     tone(740, 0.45, 0.14, "saw")))
print("done")

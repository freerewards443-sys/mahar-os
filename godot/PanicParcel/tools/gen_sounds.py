#!/usr/bin/env python3
"""Generate all Panic Parcel sound effects as WAV (synthesized, no external assets)."""
import math, os, random, struct, wave

SR = 22050
OUT = os.path.join(os.path.dirname(__file__), "..", "assets", "sounds")
os.makedirs(OUT, exist_ok=True)
random.seed(42)

def save(name, samples):
    samples = [max(-1.0, min(1.0, s)) for s in samples]
    path = os.path.join(OUT, name)
    with wave.open(path, "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes(b"".join(struct.pack("<h", int(s * 32767)) for s in samples))
    print(name, len(samples) / SR, "s", os.path.getsize(path), "bytes")

def tone(freq, dur, vol=0.5, shape="sine", slide_to=None, attack=0.01, decay=None):
    n = int(SR * dur); out = []
    phase = 0.0
    for i in range(n):
        t = i / SR
        f = freq if slide_to is None else freq + (slide_to - freq) * (i / n)
        phase += 2 * math.pi * f / SR
        if shape == "sine": v = math.sin(phase)
        elif shape == "square": v = 1.0 if math.sin(phase) >= 0 else -1.0
        elif shape == "saw": v = 2 * ((phase / (2 * math.pi)) % 1.0) - 1
        elif shape == "tri": v = 2 * abs(2 * ((phase / (2 * math.pi)) % 1.0) - 1) - 1
        else: v = math.sin(phase)
        env = min(1.0, t / attack) if attack > 0 else 1.0
        if decay: env *= math.exp(-t / decay)
        else: env *= 1.0 - 0.7 * (i / n)
        out.append(v * vol * env)
    return out

def mix(*tracks):
    n = max(len(t) for t in tracks)
    out = [0.0] * n
    for tr in tracks:
        for i, s in enumerate(tr): out[i] += s
    peak = max(1e-6, max(abs(s) for s in out))
    if peak > 0.95: out = [s * 0.95 / peak for s in out]
    return out

def seq(*parts):
    out = []
    for p in parts: out += p
    return out

def delay(track, sec):
    return [0.0] * int(SR * sec) + track

def noise(dur, vol=0.5, decay=None, lowpass=0.0):
    n = int(SR * dur); out = []; last = 0.0
    for i in range(n):
        t = i / SR
        v = random.uniform(-1, 1)
        if lowpass > 0:
            last += lowpass * (v - last); v = last
        env = math.exp(-t / decay) if decay else 1.0 - i / n
        out.append(v * vol * env)
    return out

# Doorbell ding-dong
save("doorbell.wav", seq(tone(659, 0.45, 0.55, "sine", decay=0.35),
                         tone(523, 0.7, 0.55, "sine", decay=0.5)))
# Cash cha-ching: coin arpeggio + noise sparkle
save("cash.wav", mix(seq(tone(988, 0.09, 0.4, "square"), tone(1319, 0.09, 0.4, "square"),
                         tone(1568, 0.25, 0.45, "square", decay=0.18)),
                     noise(0.35, 0.12, decay=0.1, lowpass=0.6)))
# Horn (scooter/car): two-tone
save("horn.wav", mix(tone(370, 0.5, 0.4, "saw"), tone(466, 0.5, 0.35, "saw")))
save("car_horn.wav", mix(tone(311, 0.45, 0.4, "saw"), tone(392, 0.45, 0.35, "saw")))
# Bicycle bell
save("bell.wav", seq(mix(tone(2093, 0.35, 0.4, "sine", decay=0.12), tone(2637, 0.35, 0.25, "sine", decay=0.08)),
                     mix(tone(2093, 0.4, 0.4, "sine", decay=0.14), tone(2637, 0.4, 0.25, "sine", decay=0.09))))
# Engine loop (1s, loopable-ish): low saw + harmonics, amplitude putter
eng = []
for i in range(SR):
    t = i / SR
    base = 55.0
    v = 0.5 * math.sin(2 * math.pi * base * t) + 0.3 * math.sin(2 * math.pi * base * 2 * t) \
        + 0.18 * math.sin(2 * math.pi * base * 3 * t) + 0.1 * random.uniform(-1, 1)
    v *= 0.75 + 0.25 * math.sin(2 * math.pi * 13.75 * t)  # putter synced to loop length
    eng.append(v * 0.55)
save("engine.wav", eng)
# Success jingle
save("success.wav", seq(tone(523, 0.13, 0.45, "tri"), tone(659, 0.13, 0.45, "tri"),
                        tone(784, 0.13, 0.45, "tri"), tone(1047, 0.4, 0.5, "tri", decay=0.3)))
# Wrong buzz
save("wrong.wav", mix(tone(160, 0.4, 0.45, "square"), tone(151, 0.4, 0.4, "square")))
# Slip: slide whistle down + thud
save("slip.wav", seq(tone(900, 0.45, 0.4, "sine", slide_to=300),
                     mix(tone(70, 0.3, 0.7, "sine", decay=0.12), noise(0.25, 0.4, decay=0.08, lowpass=0.15))))
# Pickup pop
save("pickup.wav", tone(500, 0.18, 0.5, "sine", slide_to=950))
# Purchase
save("purchase.wav", seq(tone(784, 0.1, 0.4, "square"), tone(1047, 0.1, 0.4, "square"),
                         tone(1319, 0.3, 0.45, "square", decay=0.2)))
# Blast: big noise boom
save("blast.wav", mix(noise(1.6, 0.9, decay=0.45, lowpass=0.08),
                      tone(45, 1.4, 0.8, "sine", slide_to=28, decay=0.5)))
# Tick
save("tick.wav", tone(1200, 0.05, 0.35, "square", decay=0.03))
# Jump boing-ish
save("jump.wav", tone(300, 0.22, 0.35, "sine", slide_to=620))
# Drink gulp
save("drink.wav", seq(tone(400, 0.12, 0.35, "sine", slide_to=250),
                      tone(450, 0.12, 0.35, "sine", slide_to=280),
                      tone(700, 0.2, 0.4, "sine", slide_to=1000)))
# Shop open chime
save("shop.wav", seq(tone(1047, 0.12, 0.35, "sine", decay=0.1), tone(1319, 0.25, 0.35, "sine", decay=0.18)))
# NPC happy
save("happy.wav", seq(tone(880, 0.1, 0.35, "tri"), tone(1175, 0.1, 0.35, "tri"),
                      tone(1568, 0.28, 0.4, "tri", decay=0.2)))
# Footstep thud
save("step.wav", mix(noise(0.09, 0.35, decay=0.04, lowpass=0.2), tone(90, 0.09, 0.3, "sine", decay=0.05)))
# Birds ambience loop (4s chirps) - quiet
birds = [0.0] * SR * 4
for _ in range(14):
    start = random.uniform(0, 3.6); f0 = random.uniform(2400, 3800)
    chirp = tone(f0, 0.14, 0.10, "sine", slide_to=f0 * random.uniform(0.8, 1.3), decay=0.08)
    off = int(start * SR)
    for i, s in enumerate(chirp):
        if off + i < len(birds): birds[off + i] += s
save("birds.wav", birds)
print("done")

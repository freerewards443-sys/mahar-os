package ai.zee.assistant.gaming

/** ZEE Gaming Assistant content — legitimate companion only. */
object Gaming {
    const val BOUNDARY =
        "ZEE ek legitimate gaming companion hai. Aimbot, wallhack, recoil cheat, " +
        "auto-aim, bot play, memory/game-file modification ya anti-cheat bypass — " +
        "ye sab ZEE kabhi nahi karegi. Sirf launcher, settings madad, tips aur session tracking."

    val SENSITIVITY_TIPS = listOf(
        "Camera sensitivity (no scope) 90–120% se shuru karein; close-range tracking smooth ho to 5% barhaein, overshoot ho to 5% kam karein.",
        "ADS sensitivity camera se 10–20% kam rakhein taake spray control stable rahe.",
        "Red dot / holo: 45–60%, 2x: 35–45%, 3x: 28–38%, 4x: 22–32%, 6x (spray ke liye 3x par): 18–25%, 8x: 12–18% — ye starting ranges hain, apne phone par training ground mein test karke fix karein.",
        "Ek sensitivity kam az kam 3–4 din use karein; roz badalne se muscle memory nahi banti.",
        "Graphics: Smooth + Extreme/Ultra FPS competitive play ke liye behtar hai; zyada FPS = kam input delay."
    )

    val GYRO_TIPS = listOf(
        "Gyro ON karne se recoil control ungliyon ke bajaye phone tilt se hota hai — spray zyada stable hota hai.",
        "Gyro sensitivity aam tor par camera se zyada rakhi jati hai: no-scope 250–350%, red dot 300–400% se shuru karein.",
        "Scope gyro: 2x 250–320%, 3x 200–280%, 4x 160–220%, 6x 120–180% starting ranges hain.",
        "Pehle sirf 'Scope On' gyro seekhein, phir 'Always On' par jayein.",
        "Gyro ke liye phone ko dono haathon se stable pakrein aur chhoti tilts ki practice training ground mein karein."
    )

    val TRAINING_TIPS = listOf(
        "Roz 10 minute training ground: 3 min single-tap headshot, 3 min spray transfer (ek target se dusre par), 2 min peek + fire, 2 min crouch/prone spray.",
        "TDM mein sirf headshot aim ki practice karein — jeetne ki fikar chhor kar crosshair placement seekhein.",
        "Crosshair hamesha head level par rakhein; dushman dikhte hi sirf chhota adjustment lagega.",
        "Sound cues: footsteps ke liye stereo headphones, aur har fight ke baad apni galti note karein (ZEE gaming notes mein likh sakte hain).",
        "Network: match se pehle ping check karein; 80ms se zyada ho to Wi-Fi ke qareeb jayein ya mobile data try karein. Background downloads band rakhein.",
        "Battery/heat: lambe session se pehle charge 60%+ rakhein, brightness munasib, aur cover utaar kar khelein taake heat kam ho."
    )
}

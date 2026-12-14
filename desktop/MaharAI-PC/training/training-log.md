# Mahar AI Daily Training Log

Har roz 2 ghante ki class (Rehan ka hukum 2026-12-13). Curriculum rotate:
(a) Roman Urdu/English mix, voice galti, short hukum, context, correction
(b) intent: sawal/hukum/chat/correction, aik bundled sawal, khud kaam shuru
(c) research: search, source, date check, link ke saath jawab
(d) browser harness: plan-click-verify-retry, login live check
(e) phone apps/platform structure
(f) memory: preference/rule/lesson
(g) safety: password/OTP/key, paisa/delete/message confirmation
(h) kaam ki report: verify par "ho gaya", galti maan-na
(i) skill file / aik baar dekh-sun kar seekhna, correction se version
(j) roz-marra assistant: reminder, din report, hisaab, likhai/SEO, tarjuma

## 2026-12-14 — Topic (a) Roman Urdu/English mix, voice galti, short hukum, context, correction
- Brain: asal Gemini (custom.gemini surrogate), 3 calls kul (teach + test batch + retest batch). Rate limit nahi aaya.
- Sikhaya: short hukum context se jodo; link na ho to placeholder kabhi nahi; voice galti par risk wala kaam confirmation se; correction par behes nahi; referent ghayab ho to aik sawal options ke saath; sawal vs hukum; "hogaya?" khud check saboot ke saath; attach na hui cheez invent nahi; login expire live check pehle; poll matlab poll.
- Test (12 misalein): amal 12/12 sahi, intent label 8/12 — adhoora hukum ("us ko bhej do"), voice hukum aur sawal ("screenshot me kya likha hai") ko FOLLOWUP kaha.
- Galti theek ki: 3 naye seed lessons + 3 nayi misalein (FEW_SHOT) mahar_ai.py me; local classifier fix (correction phrases "wala nahi/lamba ho gaya/chhota rakho"; command lafz followup se pehle). Lessons asal memory me merge: 13 → 16, misalein 8 → 11.
- Retest (6 nayi misalein): intent + amal 6/6 sahi.
- Local tests: 14/14 pass (naye intent cases shamil).
- Backup: training/backup-2026-12-14.json (61 skills mahar-learned-skills/1 format me import-qabil, 16 lessons, memory; chats/keys nahi).
- Kal: topic (b) intent — sawal/hukum/chat/correction, aik bundled sawal, khud kaam shuru karna.

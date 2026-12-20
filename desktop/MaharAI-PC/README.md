# Mahar AI — PC Version v1.8 (Windows + Linux)

Mahar AI ka PC version: premium local web UI + CLI, Python stdlib only (koi heavy install nahi).
Dimaag = **tumhari apni free API key** (Gemini main, Groq fast, OpenRouter backup).

## Chalana

**Windows:** `MaharAI-PC.bat` double-click karo (Python 3 chahiye: python.org se).
**Linux:** `./run.sh` ya `python3 mahar_ai.py`

Browser me khulega: `http://127.0.0.1:8765`

CLI: `python mahar_ai.py --cli` • Teacher/mock mode: `python mahar_ai.py --teach`

## API key lagana (pehli dafa)

1. Upar **🔑 API Key** button dabao.
2. Free key banao: Gemini https://aistudio.google.com/apikey • Groq https://console.groq.com/keys • OpenRouter https://openrouter.ai/keys
3. Key wahan lagao, **Save + test** dabao. Key sirf is PC par save hoti hai
   (`~/.mahar-ai-pc/keys.json`, obfuscated + sirf tumhari file permission).
   **Key kabhi chat me mat bhejo, kisi ko mat do.**

Key na ho to app mock/teacher mode me jawab deti hai; asal dimaag key se chalega.

## Kya kya hai

- Roman Urdu baat samajhna (pehli skill): intent, tumhare jumlon ki misalein, correction par lesson save
- 59 skills registry (Android se port: FB Studio, browser skill, call diagnose, poll gate, Live Session…)
- Alag chats, memory (pasand, confirmation rules, lessons)
- Research: browser_search + browser_open, date/source check, links
- PC tools confirmation ke saath: app/file/folder kholna, allowed folder (`~/MaharAI-Files`) list/read, notes, PC halat, reminders, din report
- Voice: browser mic (Chrome/Edge) se bol kar hukum + jawab bol kar sunna (neeche dekho)
- 📧 Muse ko report (email tayyar, Send tum dabao ge), ⬆️ update check

## 🎓 Skill file sikhao (SKILL.md)

Haan — **SKILL.md / .md / .txt skill file do, Mahar AI us ka matlab samajh kar seekh lega**
(copy-paste nahi). Teen tareeqay:

1. **🎓 Skills** button → file choose karo (upload)
2. Wahi panel me file ka text **paste** karo — ya chat me seedha SKILL.md paste kar do
3. File `~/MaharAI-Files/` folder me rakho aur naam likh kar sikhao

File se ye nikalta hai: `name`, `description` (matlab), `triggers` (kab use karna hai),
`## Steps`, `## Verification`, `## Risks`. Phir hukum par wahi skill chalti hai aur
Gemini ko skill ka matlab prompt me jata hai taake haal ke hisaab se lagaye.
Dobara corrected file do to skill ka **naya version** ban jata hai.
Password/API key file me ho to save nahi hota (chhupa diya jata hai), aur file ke
code/commands **kabhi khud auto-run nahi hote** — risk wale step par pehle confirmation.

**Skill pack:** `skill-packs/muse-skill-pack.md` mein 59 generic personal-assistant
skills aik hi file mein hain (baat samajhna, har language, research, browser/login/switch,
har mashhoor app ka naqsha aur upload buttons, memory/save, safety, data saver,
offline queue, call mode waghera). Ye file Skills panel se upload/paste karo to
saari skills aik saath seekh lega.

## 🧠 Auto-learning (v1.3)

Jo kaam karwao ge, Mahar AI wo **khud seekh lega** — "seekho" bolna zaroori nahi.
Pehli baar kaam aam tareeqay se hoga aur neeche chhota note ayega:
"🧠 Seekh liya — agli baar ye kaam jaldi hoga". Dobara wahi ya milta-julta hukum
do to seekha hua tareeqa **local replay** hoga, bina LLM/API call ke, is liye jaldi.
Har seekhi skill mein steps, verification, runs/kamyab/fail counts aur waqt save
hota hai; galti batao to version barh jata hai. Password/OTP/API key kabhi record
nahi hotay, aur risk wale kaam (paisa/delete/bhejna) par confirmation gate qaim
rehta hai. Seekhi skills 🎓 Skills panel mein dikhti hain, wahan se delete bhi ho
sakti hain; backup export/import mein counts ke saath merge hoti hain.

## 🤖 Jarvis Phase 1+2 (v1.4)

Jarvis projects se sirf **ideas** liye hain (lehja, planner hadd, specialist naam) —
un ka code/text copy nahi kiya (license ki wajah se). Film wali awaz ka daawa bhi nahi,
sirf shaant, chhota, result-first lehja hai; tum English likho to English,
Roman Urdu likho to Roman Urdu jawab.

- **Instant local commands (bina AI/internet):** "waqt kya hai", "aaj tareekh kya hai",
  "pc ki halat batao", "note likho: …", "reminder: …", "mere reminders dikhao",
  "din kaisa hai" — foran local jawab, API call nahi.
- **Multi-command:** ek saans me kai hukum — "waqt kya hai aur phir pc ki halat batao" —
  har hisay ka result alag number ke saath.
- **Personality (⚙️ Settings):** **Brief** (default, sab se chhota result-first) ya
  **Classic** (Jarvis adab, "Ji Rehan", phir bhi chhota). Pasand is PC par save rehti hai.
- **Seekhe jumlay:** wahi jumla 2 dafa aye to us ka matlab/intent seekh leta hai,
  agli baar foran samajhta hai.
- **Contact shak:** nickname/typo se contact pehchanta hai; naam par shak ho
  (masalan do "Ali") to call/message se pehle **aik sawal** — andaze par galat
  banday ko kabhi nahi.
- **Planner hadd:** zyada se zyada **15 steps**, har step par **2 retry**,
  kul **2 minute** atke to ruk kar wajah. Sensitive screen (password/OTP/banking/
  payment) aye to foran pause, tum ko takeover — khud nahi parhta/likhta.
- **Specialist naam (routing label):** Research, Phone, Files, Scheduler, Content —
  jawab ke neeche agent label dikhta hai; assistant aik hi Mahar AI hai.
- **📥 Share-to-Mahar:** koi text share/paste karo — khulasa, jawab draft, ya
  calendar intent. Calendar save aur draft bhejna confirmation ke baghair nahi hota.
- Training seed lessons ab **44** hain (2026-12-20 training topic g safety
  samet; `training/backup-2026-12-20.json` me 44 lessons + 61 seekhi skills
  hain — Skills/backup import se merge ho jati hain, overwrite nahi) (update
  par purani memory me sirf naye add hotay hain, tumhari seekhi baatein kabhi
  overwrite nahi hotin).

## 🎙️ Voice — jawab bol kar sunao

PC par awaaz browser ki apni `speechSynthesis` hai (koi install/download nahi):

- **⚙️ Settings → Voice:** jawab awaaz me ON/OFF (default OFF — app ke andar
  text, har jawab par **🔊 Sunao** button hai; neeche bar me bhi 🔊 toggle hai,
  bolte hue **⏹ Ruko** ya "ruko/chup" likhne se awaaz band).
- **Voice picker:** jo voices is PC/browser me available hain, sab list me
  behtareen pehle — tartib **ur-PK Uzma/Asad neural > Urdu > Hindi > English**.
  Har voice ka **▶ Suno** dabao, A/B muqabla karo, pasand wali **Chuno** —
  pasand is PC par save rehti hai.
- **Raftaar/sur sliders:** rate 0.70–1.30 (default **1.0 = normal raftaar**,
  v1.8), pitch 0.70–1.40 (default **1.0**). Badalte hi preview sunai deta
  hai. Bola gaya jawab **chhota** hota hai (zyada se zyada ~160 harf ka
  khulasa), poori tafseel screen par rehti hai. Purana default 0.97 par
  atka install pehli dafa khud normal 1.0 ho jata hai; tum ne slider se
  khud raftaar chuni ho to wo pasand kabhi nahi badalti.
- **Bolna saaf hai:** jawab jumla-jumla queue me bolta hai (darmiyan gap nahi),
  numbers/waqt/paisa Roman Urdu alfaaz me parhta hai (masalan `Rs. 1,500` →
  "ek hazaar paanch sau rupay", `14:30` → "chaudah baj kar tees minute",
  `50%` → "pachaas feesad"), emoji/markdown/link nahi parhta. Lamba jawab
  awaaz me chhota khulasa hai — "baaki tafseel screen par hai".

**Imandari:** ye film/Jarvis wali awaaz ka clone nahi hai — lehja shaant aur
chhota hai, awaaz tumhare browser ki apni hai. Edge me Microsoft ki Uzma/Asad
neural Urdu awaaz mil sakti hai agar us PC par available ho, guarantee nahi;
Chrome me aksar Urdu/Hindi/English voices milti hain. Gemini ki Urdu awaaz is
app me nahi hai, aur mobile wali Kokoro awaaz Hindi hai, Urdu nahi — PC par
wo bhaari download nahi lagaya. Online (neural) voice chuno to bolne wala
text browser ki service ko ja sakta hai; local voice offline chalti hai.

## Imandari wali baatein

- Key storage obfuscation hai, bank-grade encryption nahi — PC apna rakho, key share mat karo.
- Screenshot samajhna vision key (Gemini) se behtar chalega.
- PC tools sirf allowed folder parhte hain; kholne/delete par pehle confirmation.

## 🛠️ v1.6 fixes (2026-12-19)

- **Online/refresh loop guard:** online/offline state tez badle (flapping) to
  page khud refresh/reload nahi hota — debounce + cooldown ke baad aik dafa
  status badalta hai. Update check bhi baar baar network nahi marta
  (cooldown me saaf jawab milta hai), aur Bhejo button double-click par
  wahi hukum do dafa nahi jata.
- **Garbled Roman Urdu safai:** voice/typo se tooti baat pehle saaf hoti hai
  ("yutub par video upload krdo" → "youtube par video upload kar do",
  dohraaya lafz, kheenchay harf). Asal jumla chat me rehta hai; link, number
  aur naam nahi badaltay. Sirf maloom garble theek hota hai — har galti
  pakarna guarantee nahi.
- **Tool timeout/recovery:** har PC tool ki waqt-hadd hai (default 15 second).
  Timeout/error par saaf recovery jawab milta hai. Sirf parhne wale tools
  (status/files/reminders) aik dafa khud retry hotay hain; badlao wale
  (note/reminder/kholna) khud retry nahi — pehle verify karo kaam ho to
  nahi gaya, warna duplicate ban sakta hai. Sach: Python thread zabardasti
  roka nahi ja sakta, timeout ka matlab jawab ka intzar chhor diya hai.
- **Duplicate post guard (48 ghante):** caption + file (naam ya bytes) +
  platform/account ka hash save hota hai; wahi post 48 ghante ke andar
  dobara block, us ke baad ijazat. Publish verify honay ke **baad** record
  karo (`/api/post-guard/check` aur `/api/post-guard/record`, ya tool
  `check_duplicate_post` / `record_post`). Guard sirf is PC ke record par
  hai — dusre phone/PC se ki gayi post isay nazar nahi aati.
- **Login live-check rule:** login expire andaze par kabhi nahi. Profile/
  dashboard dikhe to logged-in, slow load/khaali screen logout nahi
  (intzar/reload, dobara check), sirf asal login page dikhe tab expire —
  pending kaam save, aik dafa batao, login ke baad wahi se resume.
  CAPTCHA par rukna hai, baar baar try nahi.
- **Memory conflict — nayi baat jeet-ti hai:** `yaad rakho: rang = neela`
  phir `yaad rakho: rang = hara` kaho to purani value replace ho jati hai
  aur jawab me saaf likha aata hai kya badla. Takrati lesson bhi purani ko
  replace karti hai, duplicate nahi banti. Secret (password/OTP/API key/
  card) memory me kabhi save nahi, hukum ho tab bhi nahi.
- **Settings categories + search:** ⚙️ Settings ab sections me hai —
  Aam (personality), Awaaz (voice/rate/pitch), Dimaag (API key), Memory,
  Safety, About (version/update) — upar search box hai, Roman Urdu ya
  English lafz likho ("awaaz", "key", "duplicate") to sirf wahi section
  dikhta hai.
- **44 training lessons:** 2026-12-20 training backup ke saaray 44 lessons
  seed me hain (topic g safety samet), aur usi backup me **61 seekhi
  skills** bhi hain. Update par purani memory me sirf naye lessons add
  hotay hain, tumhari seekhi baatein overwrite nahi hotin.

### PC par jo nahi hai (imandari)

- **Wake word nahi hai:** PC web UI hamesha nahi sunti. 🎙️ mic button dabao
  ge tab hi sunegi, wo bhi browser permission se (Chrome/Edge). Background
  me "Mahar AI" kehne se khud nahi jaagti — ye mobile wali sahulat hai.
- **Screen-tap control nahi hai:** PC version dusri apps ki screen par tap/
  click nahi karti (Android accessibility jaisa control yahan nahi).
  PC tools sirf allowed folder (`~/MaharAI-Files`), notes, reminders aur
  confirmation ke saath app/file/folder kholna hain.

## 🔴 Live Session (v1.7) — Joyride technique

Live Session ki **technique** Joyride (github.com/fundotinc/joyride, MIT
license) se seekh kar PC ke hisaab se adopt ki hai — un ka code copy nahi
kiya. **Sach pehle:** ye ChatGPT Pro Skydive access **nahi** hai. Ye Mahar ka
apna Live Session hai, **tumhari apni API key** se chalta hai. PC par phone
ki screen/mic live share **nahi** hoti — ye session/timer/guard technique
hai, screen-share nahi.

- **Shuru/band:** chat me "live session shuru karo" / "live session band
  karo" kaho, ya upar **🔴 Live Session** button dabao (aik click shuru,
  aik click band). "20 minute ka live session shuru karo" bhi chalta hai.
- **Timer + auto-stop:** default **10 minute** (⚙️ Settings → Live Session
  me 5/10/20/30 chun sakte ho). Auto-stop ON ho to waqt khatam honay par
  session khud band ho jata hai, **wajah + summary** ke saath (kitne hukum,
  kitni der chala). Auto-stop band bhi kar sakte ho.
- **Status hamesha wazeh:** header me aur session ke dauran **har jawab ke
  neeche** `🔴 LIVE mm:ss baaki • hukum #N` aata hai. "session status" kaho
  to poori halat milti hai.
- **Idle pause (screen-lock jaisa):** default 3 minute koi hukum na aye to
  session khud **pause** ho jata hai wajah ke saath (Settings me
  band/1/2/3/5/10 minute). Pause ke dauran timer ruka rehta hai aur hukum
  nahi chalta — "session resume karo" kaho to dobara chalega, ya
  "live session band karo".
- **Sensitive guard:** session me password/PIN/OTP/API key wali baat aye to
  session foran **pause + warning** — secret chat history, memory ya backup
  me **save nahi** hota, jawab me echo bhi nahi. Wo cheez khud likho, phir
  resume karo.
- **Generation guard (purana hukum reject):** har session ka aik number
  (generation) hota hai. Session band/naya shuru honay ke baad purane
  session ka hukum der se aye to **reject** ho jata hai wajah ke saath,
  chalta nahi — hukum dobara dena hoga.
- **Skill + lesson:** registry me `live-session` skill hai (Roman
  Urdu/English triggers, steps, verification, risks) aur seed lessons ab
  **40** hain (naya lesson isi technique ka hai, MIT credit ke saath).
- **Hadd (imandari):** session sirf is PC ki memory me hai — app band ya PC
  restart ho to session bhi band (backup me session state nahi jati, sirf
  Live Session settings jati hain, backup format wahi `mahar-ai-backup/1`).
  Phone screen/mic live share, wake word aur screen-tap control PC par
  ab bhi nahi hain.


## 🆕 v1.8 — notification dedupe, transcript, normal awaaz, verify

Rehan ki 2026-12-20 report ke PC par lagne wale hisse:

- **Notification dedupe (aik report, aik notification):** wahi call/report
  30 minute ke andar dobara bane to **repeat notification nahi** jati —
  purani wali ka id wapas milta hai aur count barh jata hai. Ye halat disk
  par save hai, app restart ke baad bhi repeat nahi aata. Browser
  notification par tag bhi wahi id hai, is liye notifications stack nahi
  hotin. Live Session ke events bhi chat me dobara nahi aate.
- **Transcript live save (dono taraf):** tumhari (caller) baat jawab se
  **pehle** aur Mahar AI ka jawab bante hi — dono foran
  `~/.mahar-ai-pc/transcript.jsonl` me append + fsync ke saath persistent
  save hotay hain. App crash/restart ho jaye tab bhi transcript mehfooz
  hai. Mic se bolte hue alfaaz live dikhte hain (interim transcript),
  final jumla bhejte hi save ho jata hai. Secret hamesha scrubbed rehta
  hai. Backup export/import me transcript bhi merge hota hai, duplicate
  entry dobara nahi banti.
- **TTS normal speed + chhote jawab:** default raftaar **1.0 (normal)**,
  bola gaya jawab chhota khulasa (~160 harf), tafseel screen par.
- **Live Session verify + fail wajah:** har action (shuru/band/pause/
  resume) ke baad asal halat check hoti hai — sahi ho to
  "✅ Verify ho gaya", na ho to **"⚠️ Verify nahi hua — wajah: …"** saaf
  likha aata hai (masalan session pehle se chal raha hai, ya duration
  sirf 5/10/20/30 minute ho sakta hai). Andaze par "ho gaya" nahi.

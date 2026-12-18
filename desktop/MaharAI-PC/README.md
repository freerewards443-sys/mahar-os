# Mahar AI — PC Version v1.4 (Windows + Linux)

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
- 55 skills registry (Android se port: FB Studio, browser skill, call diagnose, poll gate…)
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
- Training seed lessons ab **33** hain (update par purani memory me sirf naye add
  hotay hain, tumhari seekhi baatein kabhi overwrite nahi hotin).

## 🎙️ Voice — jawab bol kar sunao

PC par awaaz browser ki apni `speechSynthesis` hai (koi install/download nahi):

- **⚙️ Settings → Voice:** jawab awaaz me ON/OFF (default OFF — app ke andar
  text, har jawab par **🔊 Sunao** button hai; neeche bar me bhi 🔊 toggle hai,
  bolte hue **⏹ Ruko** ya "ruko/chup" likhne se awaaz band).
- **Voice picker:** jo voices is PC/browser me available hain, sab list me
  behtareen pehle — tartib **ur-PK Uzma/Asad neural > Urdu > Hindi > English**.
  Har voice ka **▶ Suno** dabao, A/B muqabla karo, pasand wali **Chuno** —
  pasand is PC par save rehti hai.
- **Raftaar/sur sliders:** rate 0.70–1.30 (default **0.97**), pitch 0.70–1.40
  (default **1.0**) — mobile wale hi defaults. Badalte hi preview sunai deta hai.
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

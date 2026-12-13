# Mahar AI — PC Version (Windows + Linux)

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
- Voice: browser mic (Chrome/Edge) se bol kar hukum
- 📧 Muse ko report (email tayyar, Send tum dabao ge), ⬆️ update check

## Imandari wali baatein

- Key storage obfuscation hai, bank-grade encryption nahi — PC apna rakho, key share mat karo.
- Screenshot samajhna vision key (Gemini) se behtar chalega.
- PC tools sirf allowed folder parhte hain; kholne/delete par pehle confirmation.

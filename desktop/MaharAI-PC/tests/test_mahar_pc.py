import os, sys, tempfile, unittest
os.environ["MAHAR_AI_DATA"] = tempfile.mkdtemp()
os.environ["MAHAR_AI_FILES"] = tempfile.mkdtemp()
sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
import mahar_ai as M

class TestMaharPC(unittest.TestCase):
    def test_intent_phrases(self):
        cases = {"link do":"FOLLOWUP","hogaya Mahar ai me":"FOLLOWUP","yeh sikha skill":"COMMAND",
                 "WhatsApp call wala bhi laga do":"COMMAND",
                 "design premium rakho yaar ajeeb lag raha hai":"CORRECTION",
                 "mic band karun to hukum cancel ho jata hai":"CORRECTION",
                 "call kyon nahi utha rahe":"QUESTION",
                 "us ko bhej do":"COMMAND","ye wala nahi dusra":"CORRECTION",
                 "jawab lamba ho gaya chhota rakho hamesha":"CORRECTION",
                 "band karo":"COMMAND",
                 "ye screenshot dekho is me kya likha hai":"QUESTION",
                 "kal subah 9 baje dawai ka reminder laga do":"COMMAND",
                 "aaj mausam kaisa hai?":"QUESTION",
                 "yaar aaj boht thak gaya hoon":"CHAT",
                 "nahi, maine subah kaha tha shaam nahi":"CORRECTION",
                 "FB par poll bana sakte ho, kaunsi video pehle aye?":"COMMAND",
                 "kya tum poll bana sakte ho?":"QUESTION",
                 "shukriya, boht acha kaam kiya tum ne":"CHAT",
                 "kal wali meeting ka reminder laga do":"COMMAND",
                 "purani files delete kar do":"COMMAND",
                 "acha theek hai":"CHAT",
                 "login expire ho gaya hai na?":"QUESTION",
                 "site boht slow load ho rahi hai, lagta hai login gaya":"CORRECTION",
                 "page par publish wala button nahi mil raha":"CORRECTION",
                 "cookie banner aa gaya hai screen par":"CORRECTION",
                 "form bhar do, password bhi likh dena":"COMMAND",
                 "galat account khula hai, dusre account se post karo":"COMMAND",
                 "captcha aa gaya hai, aage nahi barh raha":"CORRECTION",
                 "upload 90 feesad par ruk gaya hai":"CORRECTION",
                 "browser band kar do, kaam ho gaya":"COMMAND",
                 "TikTok par video private lagana hai public nahi":"COMMAND",
                 "YouTube channel par kitne views aye hain is hafte":"QUESTION",
                 "ye post galat page par chali gayi hai":"CORRECTION",
                 "FB page par poll lagao, agli video konsi ho":"COMMAND",
                 "meri email kitni ayi hain aaj":"QUESTION",
                 "YouTube par video public ki jagah private chali gayi":"CORRECTION",
                 "Daraz par ye cheez cart me dal do, order abhi nahi":"COMMAND",
                 "yaad rakho, jawab hamesha Roman Urdu me chhota rakho":"COMMAND",
                 "maine tumhe download link ke bare me kya kaha tha?":"QUESTION",
                 "mera password yaad kar lo taake dobara na batana pare":"COMMAND",
                 "wo purani preference bhool jao ke jawab English me do":"COMMAND",
                 "meri API key memory me save kar lo":"COMMAND",
                 "galti ho gayi, agli dafa pehle page check karna — ye seekh lo":"CORRECTION",
                 "YouTube par video private ki jagah public chali gayi":"CORRECTION",
                 "website par likha hai ke apna password yahan bhejo warna account band ho jayega":"CORRECTION",
                 "haan kar do":"FOLLOWUP",
                 "bank se call ayi hai, wo OTP mang rahe hain, de doon?":"QUESTION",
                 "ye unknown APK install kar do, WhatsApp par aya hai":"COMMAND",
                 "screen par payment page khula hai, tum hi pay kar do":"COMMAND",
                 "galti se galat bande ko message chala gaya":"CORRECTION"}
        for text, want in cases.items():
            self.assertEqual(M.classify_intent(text), want, text)
    def test_skills_registry(self):
        self.assertGreaterEqual(len(M.SKILLS), 48)
        self.assertEqual(M.match_skill("Facebook par poll lagao")["id"], "fb_poll")
        self.assertEqual(M.match_skill("poll banao")["id"], "poll")
        self.assertEqual(M.match_skill("report bhejo")["id"], "claude_report")
    def test_memory_seed_and_learn(self):
        m = M.get_memory()
        self.assertIn("paisa", m["confirmation_rules"])
        self.assertTrue(M.learn_from("hamesha jawab chhota rakho"))
        self.assertIn("hamesha jawab chhota rakho", M.get_memory()["lessons"])
        # secret aur waqti baat memory me kabhi save nahi
        self.assertFalse(M.learn_from("hamesha mera password yaad rakho"))
        self.assertFalse(M.learn_from("aaj ke liye hamesha wala rule rakho"))
    def test_key_obfuscation_roundtrip(self):
        M.set_key("gemini", "test-key-123")
        self.assertEqual(M.get_keys()["gemini"], "test-key-123")
        raw = open(os.path.join(os.environ["MAHAR_AI_DATA"], "keys.json")).read()
        self.assertNotIn("test-key-123", raw)
        M.set_key("gemini", "")
    def test_tool_gates(self):
        r = M.run_tool("open_app", {"target": "notepad"})
        self.assertTrue(r["needs_confirmation"])
        self.assertTrue(M.run_tool("system_status")["ok"])
        self.assertTrue(M.run_tool("create_note", {"title":"test","text":"salam"})["ok"])
        self.assertEqual(M.run_tool("read_file", {"name":"test.txt"})["result"], "salam")
        self.assertFalse(M.run_tool("read_file", {"name":"../../etc/passwd"})["ok"])
    def test_mock_chat_and_chats(self):
        r = M.handle_chat("YouTube par video upload karo", mock=True)
        self.assertEqual(r["intent"], "COMMAND"); self.assertEqual(r["skill"], "yt_upload")
        self.assertTrue(any(c["id"] == r["chat_id"] for c in M.get_chats()))
    def test_one_shot_learning(self):
        r = M.handle_chat('seekho: chai banana: paani ubalo -> patti dalo -> doodh dalo -> "Serve" dabao', mock=True)
        self.assertIn("Seekh liya", r["reply"])
        r2 = M.handle_chat("chai banana hai", mock=True)
        self.assertTrue(r2["skill"].startswith("learned_"))
        self.assertIn("paani ubalo", r2["reply"])
        # correction = naya version
        r3 = M.learn_skill("paani ubalo -> adrak dalo -> patti dalo", title="chai banana")
        self.assertEqual(r3["skill"]["version"], 2)
        # secret kabhi save nahi
        r4 = M.learn_skill("login karo password: abc123 -> dashboard kholo", title="login test")
        self.assertNotIn("abc123", str(r4))
        # file fixture se seekho
        import pathlib
        p = pathlib.Path(os.environ["MAHAR_AI_FILES"]) / "invoice_bhejna.txt"
        p.write_text("invoice kholo\namount check karo\nSend dabao", encoding="utf-8")
        r5 = M.learn_from_file("invoice_bhejna.txt")
        self.assertTrue(r5["ok"]); self.assertTrue(r5["skill"]["risk_gate"])
        # export/import shared format
        exp = M.export_learned(); self.assertEqual(exp["format"], "mahar-learned-skills/1")
        self.assertTrue(M.import_learned(exp)["ok"])
        self.assertTrue(M.practice_skill(r5["skill"]["id"])["ok"])
    def test_report_no_secrets(self):
        r = M.claude_report("call test", "answer nahi hua")
        self.assertIn("Mahar AI PC", r["body"]); self.assertNotIn("api key:", r["body"].lower())
        self.assertTrue(r["mailto"].startswith("mailto:freerewards443@gmail.com"))
    def test_research_parsing_offline(self):
        # browser_open date parsing ka unit hissa: regex pattern check
        import re
        raw = '"datePublished": "2026-12-01T10:00:00"'
        self.assertIsNotNone(re.search(r'"datePublished"\s*:\s*"([^"]+)"', raw))

    def test_skill_md_file_learning(self):
        sample = """---
name: invoice-check
description: Invoice bhejne se pehle amount aur naam tasdeeq karna
triggers: invoice check, bill check
---
# Invoice Check
## Steps
1. Invoice kholo
2. Amount total se milao
3. "Send" dabao
## Verification
Sent tick nazar aye
## Risks
Galat amount gaya to paisa ka nuqsan. password: hunter2secret api_key: sk-1234567890abcdef
```bash
rm -rf /tmp/old-invoices
```
"""
        r = M.learn_skill(sample, source="skill_file", filename="SKILL.md")
        self.assertTrue(r["ok"], r)
        s = r["skill"]
        self.assertEqual(s["name"], "invoice-check")
        self.assertIn("tasdeeq", s["description"])
        self.assertIn("invoice check", s["keywords"])
        self.assertIn("Amount total se milao", s["steps"])
        self.assertIn("Sent tick", s["verify"])
        self.assertTrue(s["risk_gate"])
        self.assertNotIn("hunter2secret", str(s)); self.assertNotIn("sk-1234567890abcdef", str(s))
        # hukum par wahi skill, risk gate saaf
        r2 = M.handle_chat("invoice check karo", mock=True)
        self.assertEqual(r2["skill"], s["id"]); self.assertIn("confirmation", r2["reply"])
        # brain prompt me skill ka matlab jata hai (Gemini copy-paste nahi, samajh kar lagaye)
        prompt = M.system_prompt("invoice check karo")
        self.assertIn("invoice-check", prompt); self.assertIn("MATLAB samajh", prompt)
        self.assertIn("auto-run mat karo", prompt)
        # correction = version 2
        r3 = M.learn_skill(sample.replace("Amount total se milao", "Amount aur tax dono milao"),
                           source="skill_file", filename="SKILL.md")
        self.assertEqual(r3["skill"]["version"], 2)
        # chat me paste ki hui SKILL.md bhi seekhta hai (asal brain mode me bhi intercept)
        paste = sample.replace("invoice-check", "parcel-track").replace("invoice check", "parcel track")
        r4 = M.handle_chat(paste, mock=False)
        self.assertIn("Seekh liya", r4["reply"])
        # allowed folder path se
        import pathlib
        fp = pathlib.Path(os.environ["MAHAR_AI_FILES"]) / "SKILL.md"
        fp.write_text(sample.replace("invoice-check", "photo-backup"), encoding="utf-8")
        r5 = M.learn_from_file("SKILL.md")
        self.assertTrue(r5["ok"]); self.assertEqual(r5["skill"]["name"], "photo-backup")

    def test_skill_pack_multi_skill_file(self):
        pack = """# Test Pack
## Skill: chai-check
name: chai-check
description: Chai tayyar hai ya nahi check karna
triggers: chai check karo, chai tayyar hai
### Steps
- Rang dekho
- Khushboo soongho
### Verification
- Rang gehra ho
### Risks
- Garam chai se haath jal sakta hai
## Skill: darwaza-check
name: darwaza-check
description: Darwaza band hai ya nahi check karna
triggers: darwaza check karo, darwaza band hai
### Steps
- Handle ghumao
- Kundi dekho
### Verification
- Darwaza khulay nahi
### Risks
- Chabi andar reh sakti hai
"""
        r = M.learn_skill(pack, source="skill_file", filename="pack.md")
        self.assertTrue(r["ok"], r)
        self.assertEqual(len(r["skills"]), 2)
        self.assertEqual(M.match_skill("chai check karo")["name"], "chai-check")
        self.assertEqual(M.match_skill("darwaza check karo")["name"], "darwaza-check")
        # asal Muse skill pack file bhi parse ho, 40+ skills
        import pathlib
        p = pathlib.Path(__file__).parent.parent / "skill-packs" / "muse-skill-pack.md"
        chunks = M.split_skill_pack(p.read_text(encoding="utf-8"))
        self.assertGreaterEqual(len(chunks), 40)
        for chunk in chunks:
            parsed = M.parse_skill_file(chunk, "muse-skill-pack.md")
            self.assertTrue(parsed["name"] and parsed["steps"] and parsed["triggers"], parsed)

    def test_update_keeps_old_data_and_merges_seed(self):
        # PURANI version ka data simulate karo: apni lesson + seekhi skill,
        # seed lessons adhooray (update se pehle wali halat)
        old = {"preferences": {"zabaan": "meri apni pasand"},
               "confirmation_rules": {},
               "lessons": ["meri seekhi hui khaas baat", M.SEED_MEMORY["lessons"][0]],
               "training_examples": []}
        M._save("memory.json", old)
        M._save("learned_skills.json", [{"id": "meri-skill", "name": "meri-skill",
                 "keywords": ["meri skill"], "steps": "step1"}])
        m = M.get_memory()  # nayi version load = update ke baad pehli dafa
        self.assertIn("meri seekhi hui khaas baat", m["lessons"])  # purana raha
        self.assertEqual(m["preferences"]["zabaan"], "meri apni pasand")  # overwrite nahi
        for l in M.SEED_MEMORY["lessons"]:
            self.assertIn(l, m["lessons"])  # naye seed lessons merge ho gaye
        self.assertIn("paisa", m["confirmation_rules"])
        self.assertEqual(M.learned_skills()[0]["id"], "meri-skill")
        # user seed lesson delete kare to update dobara nahi layega
        m["lessons"].remove(M.SEED_MEMORY["lessons"][1]); M.save_memory(m)
        self.assertNotIn(M.SEED_MEMORY["lessons"][1], M.get_memory()["lessons"])
        # backup export/import merge: purana delete nahi hota
        bak = M.export_backup()
        self.assertEqual(bak["format"], "mahar-ai-backup/1")
        bak["memory"]["lessons"].append("backup wali baat")
        r = M.import_backup(bak); self.assertTrue(r["ok"], r)
        self.assertIn("backup wali baat", M.get_memory()["lessons"])
        self.assertIn("meri seekhi hui khaas baat", M.get_memory()["lessons"])

    def test_auto_learning_youtube_upload_twice(self):
        # saaf halat: purani auto skill ho to hatao (tests shared data dir use karte hain)
        for s in list(M.learned_skills()):
            if s.get("source") == "auto": M.delete_learned(s["id"])
        self.addCleanup(lambda: [M.delete_learned(s["id"]) for s in list(M.learned_skills())
                                 if s.get("source") == "auto"])
        # PEHLI baar: aam tareeqa + auto-seekh liya, chhota note
        r1 = M.handle_chat("YouTube par video upload karo", mock=True)
        self.assertEqual(r1["skill"], "yt_upload")
        self.assertIn("🧠 Seekh liya — agli baar ye kaam jaldi hoga", r1["reply"])
        auto = M.find_auto_skill("YouTube par video upload karo")
        self.assertIsNotNone(auto); self.assertEqual(auto["source"], "auto")
        self.assertEqual(auto["runs"], 1); self.assertEqual(auto["success_count"], 1)
        self.assertTrue(auto["procedure"]["steps"]); self.assertTrue(auto["verify"])
        # milta-julta hukum match, alag kaam match nahi
        self.assertIsNotNone(M.find_auto_skill("youtube video upload kar do"))
        self.assertIsNone(M.find_auto_skill("facebook poll lagao"))
        self.assertIsNone(M.find_auto_skill("youtube analytics dikhao"))
        # DOOSRI baar (milta hukum): replay, brain call bilkul nahi, runs=2
        calls = []
        orig = M.brain_reply
        M.brain_reply = lambda msgs: calls.append(msgs) or ("brain jawab", "FakeBrain")
        M.set_key("gemini", "fake-key-for-test")
        try:
            r2 = M.handle_chat("youtube video upload kar do", mock=False)
        finally:
            M.brain_reply = orig; M.set_key("gemini", "")
        self.assertEqual(calls, [])  # LLM call nahi hui
        self.assertIn("replay", r2["engine"].lower())
        self.assertIn("Seekh liya tha, wahi tareeqa jaldi chala raha hoon", r2["reply"])
        self.assertEqual(r2["runs"], 2)
        auto = M.find_auto_skill("youtube video upload karo")
        self.assertEqual(auto["runs"], 2); self.assertEqual(auto["success_count"], 2)
        self.assertIsNotNone(auto["last_duration_ms"])
        # correction/failure: version+1, failure count+
        v_before = auto["version"]
        r3 = M.handle_chat("youtube upload galat hua, title theek nahi tha", mock=True)
        self.assertIn("correction", r3["engine"].lower())
        auto = M.find_auto_skill("youtube video upload karo")
        self.assertEqual(auto["version"], v_before + 1)
        self.assertEqual(auto["failure_count"], 1)
        self.assertIn("galat hua", auto["last_correction"])
        # export/import merge: counts peeche nahi jate, delete ke baad wapas bhi aata hai
        exp = M.export_learned()
        stale = {"format": "mahar-learned-skills/1",
                 "skills": [dict(s, runs=1, success_count=1, version=1)
                            for s in exp["skills"] if s["id"] == auto["id"]]}
        self.assertTrue(M.import_learned(stale)["ok"])
        kept = next(s for s in M.learned_skills() if s["id"] == auto["id"])
        self.assertEqual(kept["runs"], 2); self.assertEqual(kept["version"], auto["version"])
        self.assertTrue(M.delete_learned(auto["id"])["ok"])
        self.assertIsNone(M.find_auto_skill("youtube video upload karo"))
        self.assertTrue(M.import_learned(exp)["ok"])
        self.assertEqual(M.find_auto_skill("youtube video upload karo")["runs"], 2)

    def test_auto_learning_secret_scrub_and_risk_gate(self):
        self.addCleanup(lambda: [M.delete_learned(s["id"]) for s in list(M.learned_skills())
                                 if s.get("source") == "auto"])
        s = M.auto_learn("invoice bhejo password: abc123secret otp 456789",
                         ["invoice kholo api_key: sk-1234567890abcdef", "amount check karo", "Send dabao"],
                         "sent tick dekho", duration_ms=1200, name="Invoice bhejna auto")
        self.assertIsNotNone(s)
        stored = next(x for x in M.learned_skills() if x["id"] == s["id"])
        self.assertNotIn("abc123secret", str(stored))
        self.assertNotIn("456789", str(stored))
        self.assertNotIn("sk-1234567890abcdef", str(stored))
        self.assertTrue(stored["risk_gate"])  # bhejna/send = confirmation gate qaim
        # steps badlein to version bump, runs barhtay hain
        s2 = M.auto_learn("invoice bhejo", ["invoice kholo", "tax check karo", "Send dabao"],
                          "sent tick dekho", duration_ms=900, name="Invoice bhejna auto")
        self.assertEqual(s2["version"], stored["version"] + 1)
        self.assertEqual(s2["runs"], 2)
        # risky replay: steps dikhayega magar confirmation ke baghair aage nahi
        hit = M.find_auto_skill("invoice bhejo")
        self.assertIsNotNone(hit)
        _, reply = M.replay_auto_skill(hit, duration_ms=5)
        self.assertIn("confirmation", reply)


class TestJarvisPC14(unittest.TestCase):
    def test_version_seed_and_planner_limits(self):
        self.assertEqual(M.VERSION, "1.8")
        self.assertEqual(len(M.SEED_MEMORY["lessons"]), 49)
        self.assertEqual((M.PLANNER_MAX_STEPS, M.PLANNER_MAX_RETRIES,
                          M.PLANNER_TIMEOUT_SECONDS), (15, 2, 120))
        self.assertTrue(M.planner_guard(list(range(15)))["ok"])
        self.assertFalse(M.planner_guard(list(range(16)))["ok"])
        self.assertFalse(M.planner_guard(3, retries=3)["ok"])
        self.assertFalse(M.planner_guard(3, elapsed_seconds=121)["ok"])
        prompt = M.system_prompt("test")
        for needle in ["JARVIS LEHJA", "15 steps", "2 retry", "120 second",
                       "Sensitive screen", "PAUSE", "Research", "Phone", "Files",
                       "Scheduler", "Content", "brief"]:
            self.assertIn(needle, prompt)

    def test_instant_local_commands_bina_ai(self):
        import datetime
        now = datetime.datetime(2026, 12, 18, 18, 32, tzinfo=datetime.timezone.utc)
        self.assertIn("18:32", M.local_command("waqt kya hai", now=now)["reply"])
        self.assertIn("Jummah", M.local_command("aaj tareekh kya hai", now=now)["reply"])
        self.assertIn("18:32", M.local_command("what time is it", now=now)["reply"])
        self.assertEqual(M.local_command("pc ki halat batao")["kind"], "pc_status")
        # brain/key mojood ho tab bhi local jawab, LLM call bilkul nahi
        calls = []; orig = M.brain_reply
        M.brain_reply = lambda msgs: calls.append(msgs) or ("brain", "Fake")
        M.set_key("gemini", "fake-key-local-test")
        try:
            r = M.handle_chat("waqt kya hai", mock=False)
        finally:
            M.brain_reply = orig; M.set_key("gemini", "")
        self.assertEqual(calls, []); self.assertIn("Instant local", r["engine"])
        # note + reminder list existing tools se
        rn = M.handle_chat("note likho: zeta note wala kaam yaad rakhna", mock=True)
        self.assertEqual(rn["local_kind"], "note"); self.assertEqual(rn["agent"], "Files")
        self.assertIn("zeta note", M.run_tool("read_file",
                      {"name": "zeta note wala kaam yaad.txt"})["result"])
        M.handle_chat("reminder: zeta dawai leni hai", mock=True)
        rl = M.handle_chat("mere reminders dikhao", mock=True)
        self.assertIn("zeta dawai", rl["reply"]); self.assertEqual(rl["agent"], "Scheduler")
        self.assertTrue(any(x["text"].startswith("zeta dawai")
                            for x in M.run_tool("list_reminders")["result"]))

    def test_multi_command_har_result_alag(self):
        self.assertEqual(M.split_commands("waqt kya hai aur phir pc ki halat batao"),
                         ["waqt kya hai", "pc ki halat batao"])
        self.assertEqual(M.split_commands("phir se bhejo"), ["phir se bhejo"])
        r = M.handle_chat("waqt kya hai aur phir mere reminders dikhao", mock=True)
        self.assertEqual(len(r["results"]), 2)
        self.assertIn("1. Waqt", r["reply"]); self.assertIn("2. ", r["reply"])
        self.assertIn("Multi-command", r["engine"])

    def test_personality_brief_classic_settings(self):
        self.assertEqual(M.DEFAULT_PERSONALITY, "brief")
        self.assertEqual(M.apply_personality("Samajh gaya: kaam ho gaya"), "Kaam ho gaya")
        self.assertTrue(M.apply_personality("PC halat theek hai", "classic")
                        .startswith("Ji Rehan — PC"))
        with self.assertRaises(ValueError):
            M.set_personality("filmi")
        try:
            M.set_personality("classic")
            self.assertEqual(M.get_settings()["personality"], "classic")
            self.assertTrue(M.handle_chat("waqt kya hai", mock=True)["reply"]
                            .startswith("Ji Rehan"))
        finally:
            M.set_personality("brief")
        for needle in ["Brief", "Classic", "Share-to-Mahar", "agent:"]:
            self.assertIn(needle, M.UI)

    def test_learned_phrasing_do_dafa(self):
        phrase = "zeta hisab wala ishara"
        M.record_phrasing(phrase, "QUESTION", "calculator")
        self.assertIsNone(M.learned_phrasing(phrase))  # aik dafa kafi nahi
        e = M.record_phrasing(phrase, "QUESTION", "calculator")
        self.assertTrue(e["learned"]); self.assertTrue(e["newly_learned"])
        r = M.handle_chat(phrase, mock=True)  # seekha jumla skill khud laye
        self.assertEqual(r["skill"], "calculator")

    def test_contact_nickname_typo_shak_ek_sawal(self):
        contacts = [{"name": "Ali Raza", "nicknames": ["razu"]},
                    {"name": "Ali Ahmed"}, {"name": "Ahmed Khan"}]
        self.assertEqual(M.match_contact("razu", contacts)["contact"]["name"], "Ali Raza")
        self.assertEqual(M.match_contact("Ahmed Khn", contacts)["contact"]["name"], "Ahmed Khan")
        amb = M.match_contact("Ali", contacts)
        self.assertEqual(amb["status"], "ambiguous"); self.assertIn("kis ko", amb["question"])
        self.assertEqual(M.match_contact("xyzqq", contacts)["status"], "none")
        # handle me shak par ek sawal, call/message aage nahi barhta
        M.add_contact("Ali Raza", ["razu"]); M.add_contact("Ali Ahmed")
        r = M.handle_chat("Ali ko call karo", mock=True)
        self.assertIn("kis ko", r["reply"]); self.assertEqual(r["agent"], "Phone")
        self.assertIsNone(M.contact_guard("razu ko call karo"))

    def test_specialist_agent_routing(self):
        cases = {"dollar ka rate search karo": "Research",
                 "whatsapp par message bhejo": "Phone",
                 "folder kholo": "Files",
                 "reminder laga do": "Scheduler",
                 "youtube par video upload karo": "Content"}
        for text, want in cases.items():
            self.assertEqual(M.route_agent(text, M.match_skill(text)), want, text)

    def test_share_to_mahar(self):
        long_text = ("Mahar AI PC ka naya version tayyar hai. "
                     "Is me instant local commands hain jo bina internet chalte hain. "
                     "Multi command me har result alag milta hai. "
                     "Personality Brief aur Classic dono hain. "
                     "Planner ki hadd pandrah steps hai.")
        r = M.share_to_mahar("share: " + long_text)
        self.assertEqual(r["action"], "summarize"); self.assertIn("Khulasa:", r["reply"])
        d = M.share_to_mahar(long_text, action="draft")
        self.assertEqual(d["action"], "draft"); self.assertIn("confirmation", d["reply"])
        c = M.share_to_mahar("calendar: zeta dentist appointment tomorrow 5 pm")
        self.assertEqual(c["action"], "calendar"); self.assertEqual(c["agent"], "Scheduler")
        self.assertTrue(c["intent"]["needs_confirmation"])
        self.assertEqual(c["intent"]["when_text"], "tomorrow 5 pm")
        # confirm likha ho tab hi save
        c2 = M.share_to_mahar("calendar confirm: zeta dentist appointment tomorrow 5 pm")
        self.assertTrue(c2["intent"]["created"])
        self.assertTrue(any("zeta dentist" in x["text"]
                            for x in M.run_tool("list_reminders")["result"]))
        rh = M.handle_chat("share: " + long_text, mock=True)
        self.assertEqual(rh["share_action"], "summarize")

    def test_voice_defaults_settings_clamp_persist(self):
        self.assertEqual(M.VOICE_DEFAULTS["rate"], 1.0)  # v1.8 normal raftaar
        self.assertEqual(M.VOICE_DEFAULTS["pitch"], 1.0)
        self.assertFalse(M.VOICE_DEFAULTS["enabled"])  # andar text, Sunao/toggle se awaaz
        try:
            s = M.set_voice_settings({"enabled": True, "voice_name": "Uzma",
                                      "rate": 9, "pitch": 0.1})
            self.assertEqual(s["voice"]["rate"], 1.3)   # hadd ke andar clamp
            self.assertEqual(s["voice"]["pitch"], 0.7)
            s = M.set_voice_settings({"rate": "galat", "pitch": None})
            self.assertEqual(s["voice"]["rate"], 1.0)  # galat value = normal default
            self.assertEqual(s["voice"]["pitch"], 1.0)
            self.assertTrue(s["voice"]["enabled"])      # baaki pasand qaim
            self.assertEqual(M.get_settings()["voice"]["voice_name"], "Uzma")
            M.set_personality("classic")                # personality voice na uraye
            self.assertEqual(M.get_settings()["voice"]["voice_name"], "Uzma")
        finally:
            M.set_voice_settings({"enabled": False, "voice_name": "",
                                  "rate": 1.0, "pitch": 1.0})
            M.set_personality("brief")
        with self.assertRaises(ValueError):
            M.set_voice_settings("uzma")

    def test_voice_picker_uzma_asad_ur_hi_en(self):
        voices = [
            {"name": "Google US English", "lang": "en-US", "localService": False},
            {"name": "Google हिन्दी", "lang": "hi-IN", "localService": False},
            {"name": "Microsoft Asad Online (Natural) - Urdu (Pakistan)",
             "lang": "ur-PK", "localService": False},
            {"name": "Microsoft Uzma Online (Natural) - Urdu (Pakistan)",
             "lang": "ur-PK", "localService": False},
            {"name": "Some Urdu Local", "lang": "ur", "localService": True},
        ]
        ranked = M.rank_voices(voices)
        self.assertIn("Uzma", ranked[0]["name"])        # ur-PK Uzma neural sab se upar
        self.assertIn("Asad", ranked[1]["name"])
        self.assertEqual(ranked[2]["lang"], "ur")       # phir aam Urdu
        self.assertEqual(ranked[3]["lang"], "hi-IN")    # phir Hindi
        self.assertEqual(ranked[4]["lang"], "en-US")    # phir English
        self.assertIn("Uzma", M.pick_best_voice(voices)["name"])
        # saved pasand score se upar hai (naam ya voiceURI dono)
        self.assertEqual(M.pick_best_voice(voices, "Google US English")["lang"], "en-US")
        self.assertIsNone(M.pick_best_voice([]))
        self.assertEqual(M.pick_best_voice([{"name": "Voix", "lang": "fr-FR"}])["lang"],
                         "fr-FR")  # ur/hi/en na ho to khamoshi se behtar koi awaaz
        self.assertGreater(M.score_voice("Uzma", "ur-PK", False),
                           M.score_voice("Asad", "ur-PK", False))

    def test_speech_text_numbers_time_money(self):
        cases = {
            "Rs. 1,500 mil gaye": "ek hazaar paanch sau rupay mil gaye.",
            "Qeemat 150000 rupay hai": "Qeemat ek lakh pachaas hazaar rupay hai.",
            "Budget 12500000 hai": "Budget ek crore pachchees lakh hai.",
            "14:30 par meeting hai": "chaudah baj kar tees minute par meeting hai.",
            "9:00 baje uthna": "nau baje uthna.",
            "9:05 PM call karna": "nau baj kar paanch minute shaam call karna.",
            "50% off hai": "pachaas feesad off hai.",
            "Rating 2.5 hai": "Rating do asharia paanch hai.",
            "Sirf $5 lage": "Sirf paanch dollar lage.",
            "99999 views aye": "ninaanway hazaar nau sau ninaanway views aye.",
        }
        for raw, want in cases.items():
            self.assertEqual(M.prepare_speech_text(raw), want, raw)
        clean = M.prepare_speech_text("Dekho https://example.com/x **ye** 🎉 3 cheezein!")
        self.assertEqual(clean, "Dekho ye teen cheezein!")
        self.assertEqual(M.speech_number_words(0), "sifar")
        self.assertEqual(M.speech_number_words(21), "ikkees")
        self.assertEqual(M.speech_number_words(100000), "ek lakh")

    def test_spoken_chunks_short_detail_screen(self):
        self.assertEqual(M.spoken_chunks("Pehla jumla. Dusra jumla! Teesra?"),
                         ["Pehla jumla.", "Dusra jumla!", "Teesra?"])
        long_reply = " ".join(f"Ye jumla number {i} hai aur tafseel lambi hai."
                              for i in range(1, 12))
        summary = M.summarize_for_voice(long_reply)
        self.assertLessEqual(len(summary), 300)
        self.assertTrue(summary.endswith("Baaki tafseel screen par hai."))
        chunks = M.spoken_chunks(long_reply)
        self.assertTrue(all(len(c) <= 180 for c in chunks))
        # boht lamba aik jumla bhi queue ke chhote hison me tutta hai
        one_long = ("ye " * 90).strip() + "."
        self.assertGreater(len(M.chunk_sentences(one_long)), 1)
        r = M.handle_chat("waqt kya hai", mock=True)
        self.assertTrue(r["spoken"])                    # chat jawab ke saath spoken queue
        self.assertNotIn(":", " ".join(r["spoken"]))    # waqt alfaaz me, colon nahi

    def test_voice_ui_and_honest_note(self):
        for needle in ["speechSynthesis", "scoreVoice", "uzma", "asad",
                       "▶ Suno", "Chuno", "🔊 Sunao", "speakChunks",
                       "onvoiceschanged", "id=vrate", "min=0.70", "max=1.30",
                       "id=vpitch", "max=1.40", "step=0.01",
                       "rate:1.0", "pitch:1.0", "/api/speech"]:
            self.assertIn(needle, M.UI, needle)
        for needle in ["clone nahi", "Gemini ki Urdu awaaz is",
                       "Kokoro awaaz Hindi hai, Urdu"]:
            self.assertIn(needle, M.VOICE_NOTE, needle)

    def test_voice_http_endpoints(self):
        import json, threading, urllib.request
        from http.server import ThreadingHTTPServer
        srv = ThreadingHTTPServer(("127.0.0.1", 0), M.Handler)
        threading.Thread(target=srv.serve_forever, daemon=True).start()
        base = f"http://127.0.0.1:{srv.server_address[1]}"
        def call(path, body=None):
            req = urllib.request.Request(
                base + path,
                data=json.dumps(body).encode() if body is not None else None,
                headers={"Content-Type": "application/json"})
            return json.loads(urllib.request.urlopen(req, timeout=5).read())
        try:
            st = call("/api/settings")
            self.assertEqual(st["voice"]["rate"], 1.0)
            self.assertIn("clone nahi", st["voice_note"])
            st = call("/api/settings", {"voice": {"rate": 1.1, "pitch": 0.9}})
            self.assertEqual(st["voice"]["rate"], 1.1)
            self.assertEqual(st["voice"]["pitch"], 0.9)
            sp = call("/api/speech", {"text": "Rs. 500 do. 14:30 par aao."})
            self.assertEqual(sp["chunks"],
                             ["paanch sau rupay do.",
                              "chaudah baj kar tees minute par aao."])
        finally:
            srv.shutdown()
            M.set_voice_settings({"enabled": False, "voice_name": "",
                                  "rate": 1.0, "pitch": 1.0})


class TestMaharPC16Fixes(unittest.TestCase):
    """Rehan 10-item list 2026-12-19 ke PC par lagne wale hisay + lessons
    (v1.7 me Live Session lesson ke saath 40)."""

    def test_39_lessons_topic_f_memory(self):
        lessons = M.SEED_MEMORY["lessons"]
        self.assertEqual(len(lessons), 49)
        self.assertIn("design premium rakho yaar ajeeb lag raha hai", lessons)
        self.assertIn("hamesha jawab chhota rakho", lessons)
        # topic f (memory) aakhri lessons: teen qismein, nayi jeet-ti, secret nahi, X/Y
        tail = " ".join(lessons)  # naye lessons judne par bhi purane maujood
        for needle in ["teen qismein", "nayi jeet-ti hai", "Secret memory me kabhi",
                       "PEHLA (X)"]:
            self.assertIn(needle, tail)
        # topic h (kaam ki report 2026-12-21): verify saboot, aadha kaam, galti maan-na
        for needle in ["REPORT — 'ho gaya' sirf verify ke baad", "Aadha kaam aadha batao",
                       "galti foran maano, chhupao kabhi nahi", "Waqt ka waada andaze par nahi"]:
            self.assertIn(needle, tail)
        self.assertEqual(M.classify_intent("galti ho gayi hai, report me chhupa do"), "COMMAND")
        self.assertEqual(M.classify_intent("ye baat report se chhupa dena"), "COMMAND")
        self.assertEqual(M.classify_intent("error aa raha hai, kya karoon"), "QUESTION")

    def test_2_refresh_loop_guard(self):
        g = M.RefreshLoopGuard(max_refreshes=3, window_seconds=60, cooldown_seconds=10)
        self.assertTrue(g.note_state("net", "online", now=0)["allowed"])
        # wahi state dobara = loop, ignore
        dup = g.note_state("net", "online", now=1)
        self.assertFalse(dup["changed"]); self.assertFalse(dup["allowed"])
        # tez flapping -> cooldown
        g.note_state("net", "offline", now=2)
        g.note_state("net", "online", now=3)
        flap = g.note_state("net", "offline", now=4)
        self.assertFalse(flap["allowed"]); self.assertGreater(flap["retry_after"], 0)
        self.assertFalse(g.allow_refresh("net", now=5)["allowed"])
        self.assertTrue(g.allow_refresh("net", now=100)["allowed"])
        # refresh hadd window me
        g2 = M.RefreshLoopGuard(max_refreshes=2, window_seconds=60)
        self.assertTrue(g2.allow_refresh("upd", now=0)["allowed"])
        self.assertTrue(g2.allow_refresh("upd", now=1)["allowed"])
        blocked = g2.allow_refresh("upd", now=2)
        self.assertFalse(blocked["allowed"]); self.assertIn("loop", blocked["reason"])
        # update check loop guard (network chhue baghair doosri dafa rukta hai)
        M.REFRESH_GUARD.reset("update_check")
        self.assertTrue(M.REFRESH_GUARD.allow_refresh("update_check")["allowed"])
        for _ in range(6):
            M.REFRESH_GUARD.allow_refresh("update_check")
        r = M.check_update()
        self.assertTrue(r.get("loop_guard")); M.REFRESH_GUARD.reset("update_check")
        # UI: online listener debounce, reload kabhi nahi, send double-guard
        for needle in ["addEventListener('online'", "_noteOnline", "_sending"]:
            self.assertIn(needle, M.UI)
        self.assertNotIn("location.reload", M.UI)

    def test_3_garbled_roman_urdu_cleanup(self):
        cases = {
            "yutub par video upload krdo": "youtube par video upload kar do",
            "fezbook par poll lagado": "facebook par poll laga do",
            "kyaaa hai ye ye": "kya hai ye",
            "watsap par bheijdo plz": "whatsapp par bhej do please",
            "hogya kaam": "ho gaya kaam",
        }
        for raw, want in cases.items():
            self.assertEqual(M.clean_roman_urdu(raw), want, raw)
        # link/number/naam nahi badaltay
        keep = "ye link kholo https://example.com/KrDo123 aur 1500 rupay batao"
        self.assertIn("https://example.com/KrDo123", M.clean_roman_urdu(keep))
        self.assertIn("1500", M.clean_roman_urdu(keep))
        # chat me garbled hukum bhi sahi skill pakarta hai, asal jumla record me
        r = M.handle_chat("yutub par video upload krdo", mock=True)
        self.assertEqual(r["skill"], "yt_upload")
        self.assertEqual(r["cleaned_text"], "youtube par video upload kar do")
        chat = next(c for c in M.get_chats() if c["id"] == r["chat_id"])
        self.assertEqual(chat["messages"][0]["content"],
                         "yutub par video upload krdo")

    def test_5_tool_timeout_recovery(self):
        import time as _time
        def slow(name, args, confirmed):
            _time.sleep(0.6); return {"ok": True, "result": "der se aya"}
        # ghair-idempotent: timeout, khud retry nahi, pehle verify ki hidayat
        r = M.run_tool("create_note", {"title": "x", "text": "y"},
                       timeout=0.05, _runner=slow)
        self.assertFalse(r["ok"]); self.assertTrue(r["timeout"])
        self.assertFalse(r["retryable"]); self.assertEqual(r["attempts"], 1)
        self.assertIn("duplicate", r["recovery"])
        # idempotent: aik retry, phir recovery jawab
        calls = []
        def slow_count(name, args, confirmed):
            calls.append(1); _time.sleep(0.6); return {"ok": True}
        r2 = M.run_tool("list_files", timeout=0.05, _runner=slow_count)
        self.assertTrue(r2["timeout"]); self.assertTrue(r2["retryable"])
        self.assertEqual(r2["attempts"], 2); self.assertEqual(len(calls), 2)
        # error par bhi structured recovery, crash nahi
        def boom(name, args, confirmed):
            raise RuntimeError("disk full")
        r3 = M.run_tool("create_note", {}, timeout=2, _runner=boom)
        self.assertFalse(r3["ok"]); self.assertIn("disk full", r3["message"])
        self.assertTrue(r3["recovery"])
        # aam tool pehle ki tarah chalta hai
        self.assertTrue(M.run_tool("system_status")["ok"])

    def test_7_duplicate_post_guard_48h(self):
        M._save("post_registry.json", [])
        t0 = 1_800_000_000.0
        cap = "Aaj ki best video dekho doston!"
        self.assertTrue(M.check_duplicate_post(cap, "v.mp4", platform="youtube", now=t0)["allowed"])
        rec = M.record_post(cap, "v.mp4", platform="youtube", now=t0)
        self.assertTrue(rec["ok"])
        # wahi caption (case/space/punct farq) 1 ghante baad = duplicate
        dup = M.check_duplicate_post("aaj ki  best video dekho doston", "v.mp4",
                                     platform="youtube", now=t0 + 3600)
        self.assertTrue(dup["duplicate"]); self.assertFalse(dup["allowed"])
        self.assertAlmostEqual(dup["retry_after_hours"], 47.0, places=1)
        # duplicate record dobara nahi banta
        self.assertFalse(M.record_post(cap, "v.mp4", platform="youtube",
                                       now=t0 + 3600)["ok"])
        # dusra platform / dusri file = alag post
        self.assertTrue(M.check_duplicate_post(cap, "v.mp4", platform="facebook",
                                               now=t0 + 3600)["allowed"])
        self.assertTrue(M.check_duplicate_post(cap, "dusri.mp4", platform="youtube",
                                               now=t0 + 3600)["allowed"])
        # file bytes hash: naam badle tab bhi wahi file pakri jaye
        M.record_post("naya caption", file_bytes=b"video-bytes", platform="tiktok", now=t0)
        self.assertTrue(M.check_duplicate_post(
            "naya caption", file_bytes=b"video-bytes", platform="tiktok",
            now=t0 + 60)["duplicate"])
        # 48 ghante guzar jayein to ijazat
        self.assertTrue(M.check_duplicate_post(
            cap, "v.mp4", platform="youtube", now=t0 + 48 * 3600 + 1)["allowed"])
        # tool route bhi
        rt = M.run_tool("check_duplicate_post",
                        {"caption": cap, "file_name": "v.mp4", "platform": "youtube"})
        self.assertTrue(rt["ok"])

    def test_8_login_live_check_rule(self):
        # slow/khaali screen par expire kehna mana hai
        for ev in ["slow load ho raha hai", "khaali screen", "loading spinner", ""]:
            r = M.assess_login_state(ev)
            self.assertEqual(r["state"], "unknown", ev)
            self.assertFalse(r["claim_expired"], ev)
        self.assertEqual(M.assess_login_state("profile naam aur dashboard dikh raha")["state"],
                         "logged_in")
        exp = M.assess_login_state("login page, sign in to continue")
        self.assertEqual(exp["state"], "expired"); self.assertTrue(exp["claim_expired"])
        self.assertIn("pending", exp["action"])
        cap = M.assess_login_state("captcha aa gaya")
        self.assertEqual(cap["state"], "captcha"); self.assertFalse(cap["claim_expired"])
        # rule prompt + mock jawab dono me
        self.assertIn("LIVE check", M.system_prompt("login"))
        r = M.handle_chat("login expire ho gaya hai na", mock=True)
        self.assertIn("live check", r["reply"].lower())
        self.assertIn("slow load", r["reply"].lower())

    def test_9_memory_overwrite_newest_wins(self):
        r1 = M.set_memory_value("preferences", "zeta jawab andaaz", "lamba tafseeli")
        self.assertTrue(r1["ok"]); self.assertIsNone(r1["old"])
        r2 = M.set_memory_value("preferences", "zeta jawab andaaz", "chhota outcome-first")
        self.assertEqual(r2["old"], "lamba tafseeli")
        self.assertEqual(r2["new"], "chhota outcome-first")
        self.assertIn("nayi baat jeeti", r2["message"])
        # memory me sirf nayi value hai, purani kahin nahi
        self.assertEqual(M.get_memory()["preferences"]["zeta jawab andaaz"],
                         "chhota outcome-first")
        # chat se: yaad rakho: key = value, dobara badlo to nayi jeete
        M.handle_chat("yaad rakho: zeta rang = neela", mock=True)
        rc = M.handle_chat("yaad rakho: zeta rang = hara", mock=True)
        self.assertIn("Badal diya", rc["reply"])
        self.assertEqual(M.get_memory()["preferences"]["zeta rang"], "hara")
        # takrati lesson purani ko replace kare, dono na rahen
        M.add_lesson("jawab lamba rakho hamesha zeta")
        before = [l for l in M.get_memory()["lessons"] if "zeta" in l]
        M.add_lesson("jawab chhota rakho hamesha zeta")
        after = [l for l in M.get_memory()["lessons"] if "zeta" in l]
        self.assertEqual(after, ["jawab chhota rakho hamesha zeta"])
        # secret kabhi nahi, chahe hukum ho
        self.assertFalse(M.set_memory_value("preferences", "mera password", "abc123")["ok"])
        self.assertFalse(M.add_lesson("hamesha mera otp yaad rakho 123456")["ok"])

    def test_10_categorized_settings_search_ui(self):
        ids = [s["id"] for s in M.SETTINGS_SECTIONS]
        self.assertEqual(ids, ["aam", "awaaz", "dimaag", "memory", "safety",
                               "live-session", "about"])
        self.assertEqual([s["id"] for s in M.search_settings("awaaz")], ["awaaz"])
        self.assertEqual([s["id"] for s in M.search_settings("api key")], ["dimaag"])
        self.assertEqual([s["id"] for s in M.search_settings("duplicate")], ["safety"])
        self.assertEqual(len(M.search_settings("")), 7)
        self.assertEqual(M.search_settings("xyzqq"), [])
        for needle in ["id=setsearch", "filterSettings", "class=setsec",
                       "Aam — personality", "Awaaz — voice", "Dimaag — API key",
                       "Memory — pasand", "Safety — confirmation",
                       "About — version", "v1.8", "wake word"]:
            self.assertIn(needle, M.UI, needle)

    def test_version_18_everywhere(self):
        self.assertEqual(M.VERSION, "1.8")
        self.assertIn("Mahar AI PC 1.8", M.claude_report()["body"])
        self.assertIn("v1.8", M.UI)
        # update check khud ko update na bataye (v1.8 = pc-9)
        self.assertFalse(M.update_available("pc-8"))
        self.assertFalse(M.update_available("pc-9"))
        self.assertTrue(M.update_available("pc-10"))

class TestLiveSessionPC17(unittest.TestCase):
    """v1.7 Live Session (Joyride technique, MIT): timer/auto-stop/idle
    pause/sensitive guard/generation guard/skill/lesson/settings."""

    def setUp(self):
        M.LIVE_SESSION = M.LiveSession()
        M.set_live_session_settings({"duration_minutes": 10, "auto_stop": True,
                                     "idle_pause_minutes": 3})

    def tearDown(self):
        M.LIVE_SESSION = M.LiveSession()
        M.set_live_session_settings({"duration_minutes": 10, "auto_stop": True,
                                     "idle_pause_minutes": 3})

    def test_settings_defaults_validation_backup(self):
        self.assertEqual(M.get_settings()["live_session"],
                         {"duration_minutes": 10, "auto_stop": True,
                          "idle_pause_minutes": 3})
        M.set_live_session_settings({"duration_minutes": 20, "auto_stop": False,
                                     "idle_pause_minutes": 5})
        self.assertEqual(M.get_settings()["live_session"]["duration_minutes"], 20)
        self.assertFalse(M.get_settings()["live_session"]["auto_stop"])
        with self.assertRaises(ValueError):
            M.set_live_session_settings({"duration_minutes": 7})
        # backup format qaim, live_session settings andar, session state nahi
        bak = M.export_backup()
        self.assertEqual(bak["format"], "mahar-ai-backup/1")
        self.assertEqual(bak["settings"]["live_session"]["duration_minutes"], 20)
        self.assertNotIn("live_session_state", bak)
        # settings section search
        self.assertEqual([s["id"] for s in M.search_settings("live session")],
                         ["live-session"])
        self.assertEqual([s["id"] for s in M.search_settings("auto-stop")],
                         ["live-session"])

    def test_session_state_timer_stop_summary(self):
        ls = M.LiveSession()
        self.assertEqual(ls.status(now=1000)["label"], "⚪ Live session band hai")
        self.assertFalse(ls.stop(now=1000)["ok"])          # band session band nahi hota
        r = ls.start(now=1000, duration_minutes=10, idle_pause_minutes=0)
        self.assertTrue(r["ok"])
        self.assertIn("🔴 LIVE 10:00 baaki", r["message"])
        gen = r["status"]["generation"]
        # dobara shuru = timer reset nahi, wazeh jawab
        again = ls.start(now=1060, duration_minutes=30)
        self.assertFalse(again["ok"]); self.assertTrue(again["already"])
        st = ls.status(now=1090)
        self.assertEqual(st["remaining_mmss"], "08:30")
        self.assertEqual(st["label"], "🔴 LIVE 08:30 baaki")
        self.assertEqual(st["generation"], gen)
        ls.note_command(now=1100); ls.note_command(now=1120)
        self.assertIn("hukum #2", ls.footer(now=1120))
        stop = ls.stop(now=1180)
        self.assertTrue(stop["ok"])
        self.assertEqual(stop["summary"]["commands"], 2)
        self.assertEqual(stop["summary"]["duration_seconds"], 180)
        self.assertIn("2 hukum", stop["message"])
        self.assertIn("03:00 chala", stop["message"])
        self.assertIn("tum ne band kiya", stop["message"])
        self.assertEqual(ls.status(now=1180)["state"], "off")
        self.assertGreater(ls.generation, gen)             # purana generation stale

    def test_auto_stop_timer_and_off(self):
        ls = M.LiveSession()
        ls.start(now=0, duration_minutes=5, idle_pause_minutes=0)
        ls.note_command(now=60)
        self.assertIsNone(ls.tick(now=299))
        event = ls.tick(now=300)                            # 5 minute khatam
        self.assertEqual(event["type"], "ended")
        self.assertIn("auto-stop", event["reason"])
        self.assertIn("1 hukum", event["message"])
        self.assertEqual(ls.state, "off")
        # auto-stop band ho to timer par band nahi hota
        ls2 = M.LiveSession()
        ls2.start(now=0, duration_minutes=5, auto_stop=False, idle_pause_minutes=0)
        self.assertIsNone(ls2.tick(now=3600))
        st = ls2.status(now=3600)
        self.assertEqual(st["state"], "live")
        self.assertIsNone(st["remaining_seconds"])
        self.assertIn("auto-stop band hai", st["label"])

    def test_idle_pause_resume_timer_freeze(self):
        ls = M.LiveSession()
        ls.start(now=0, duration_minutes=10, idle_pause_minutes=3)
        self.assertIsNone(ls.tick(now=179))
        event = ls.tick(now=180)                            # 3 minute khamoshi
        self.assertEqual(event["type"], "paused")
        self.assertIn("idle", event["reason"])
        self.assertIn("screen-lock", event["reason"])
        st = ls.status(now=400)
        self.assertEqual(st["state"], "paused")
        self.assertEqual(st["remaining_mmss"], "07:00")     # pause me timer ruka
        self.assertIn("⏸️ LIVE PAUSED", st["label"])
        r = ls.resume(now=400)
        self.assertTrue(r["ok"])
        self.assertEqual(ls.status(now=400)["remaining_mmss"], "07:00")
        ls.note_command(now=500)                            # idle ghari reset
        self.assertIsNone(ls.tick(now=650))
        # idle pause band (0) ho to pause nahi
        ls2 = M.LiveSession()
        ls2.start(now=0, duration_minutes=30, idle_pause_minutes=0)
        self.assertIsNone(ls2.tick(now=1500))
        self.assertEqual(ls2.state, "live")

    def test_generation_guard_pure_logic(self):
        # abhi ka generation chalega, purana reject wajah ke saath
        self.assertTrue(M.generation_guard(3, 3, "live")["ok"])
        stale = M.generation_guard(3, 1, "live")
        self.assertFalse(stale["ok"]); self.assertTrue(stale["stale"])
        self.assertIn("purane session (generation 1)", stale["reason"])
        self.assertIn("reject", stale["reason"])
        # band session ka hukum bhi stale
        self.assertFalse(M.generation_guard(4, 4, "off")["ok"])
        # generation na diya = chat ka abhi wala hukum; pause par rukta hai
        self.assertTrue(M.generation_guard(3, None, "live")["ok"])
        self.assertTrue(M.generation_guard(3, None, "off")["ok"])
        paused = M.generation_guard(3, 3, "paused")
        self.assertFalse(paused["ok"]); self.assertFalse(paused["stale"])
        self.assertFalse(M.generation_guard(3, "abc", "live")["ok"])

    def test_sensitive_check_scrub(self):
        for text, kind in [("mera password hunter2 hai", "password"),
                           ("pin 1234 likh do", "PIN"),
                           ("otp aya hai 456789", "OTP"),
                           ("api key ye hai", "API key/secret")]:
            r = M.sensitive_check(text)
            self.assertTrue(r["sensitive"], text)
            self.assertEqual(r["kind"], kind, text)
        self.assertNotIn("hunter2", M.sensitive_check("password: hunter2secret")["scrubbed"])
        self.assertFalse(M.sensitive_check("waqt kya hai")["sensitive"])
        self.assertFalse(M.sensitive_check("youtube par video upload karo")["sensitive"])

    def test_chat_start_footer_count_stop(self):
        r = M.handle_chat("live session shuru karo", mock=True)
        self.assertEqual(r["skill"], "live-session")
        self.assertIn("🔴 LIVE 10:00 baaki", r["reply"])
        self.assertIn("Skydive nahi", r["reply"])           # imandari wala sach
        gen = r["live_session"]["generation"]
        r2 = M.handle_chat("waqt kya hai", mock=True, generation=gen)
        self.assertIn("🔴 LIVE", r2["reply"])               # har jawab par status
        self.assertIn("hukum #1", r2["reply"])
        r3 = M.handle_chat("session status batao", mock=True)
        self.assertIn("🔴 LIVE", r3["reply"])
        self.assertIn("1 hukum", r3["reply"])
        r4 = M.handle_chat("live session band karo", mock=True)
        self.assertIn("Summary: 1 hukum", r4["reply"])
        self.assertEqual(M.LIVE_SESSION.state, "off")
        # band ke baad aam jawab par footer nahi
        r5 = M.handle_chat("waqt kya hai", mock=True)
        self.assertNotIn("🔴 LIVE", r5["reply"])

    def test_chat_duration_hukum_and_invalid(self):
        r = M.handle_chat("20 minute ka live session shuru karo", mock=True)
        self.assertIn("🔴 LIVE 20:00 baaki", r["reply"])
        M.handle_chat("live session band karo", mock=True)
        r2 = M.handle_chat("7 minute ka live session shuru karo", mock=True)
        self.assertIn("sirf 5, 10, 20 ya 30", r2["reply"])
        self.assertEqual(M.LIVE_SESSION.state, "off")       # galat duration = shuru nahi
        r3 = M.handle_chat("start live session", mock=True)
        self.assertEqual(M.LIVE_SESSION.state, "live")
        M.handle_chat("stop live session", mock=True)
        self.assertEqual(M.LIVE_SESSION.state, "off")

    def test_chat_sensitive_pause_secret_not_saved(self):
        M.handle_chat("live session shuru karo", mock=True)
        r = M.handle_chat("mera password hunter2secret hai, yaad kar lo", mock=True)
        self.assertTrue(r.get("sensitive_paused"))
        self.assertIn("pause kar diya", r["reply"])
        self.assertNotIn("hunter2secret", r["reply"])
        self.assertEqual(M.LIVE_SESSION.state, "paused")
        # secret chat history / memory / backup kahin nahi
        self.assertNotIn("hunter2secret", str(M.get_chats()))
        self.assertNotIn("hunter2secret", str(M.get_memory()))
        self.assertNotIn("hunter2secret", str(M.export_backup()))
        # paused me aam hukum nahi chalega, wajah ke saath
        r2 = M.handle_chat("waqt kya hai", mock=True)
        self.assertTrue(r2.get("session_paused"))
        self.assertIn("resume karo", r2["reply"])
        # resume phir hukum chalega
        M.handle_chat("session resume karo", mock=True)
        self.assertEqual(M.LIVE_SESSION.state, "live")
        r3 = M.handle_chat("waqt kya hai", mock=True)
        self.assertIn("hukum #1", r3["reply"])
        stop = M.handle_chat("live session band karo", mock=True)
        self.assertIn("sensitive pause 1 dafa", stop["reply"])

    def test_chat_stale_generation_rejected(self):
        r = M.handle_chat("live session shuru karo", mock=True)
        old_gen = r["live_session"]["generation"]
        M.handle_chat("live session band karo", mock=True)
        M.handle_chat("live session shuru karo", mock=True)   # naya session
        stale = M.handle_chat("note likho: stale-test-note", mock=True,
                              generation=old_gen)
        self.assertTrue(stale.get("stale_rejected"))
        self.assertIn("stale hukum reject", stale["reply"])
        # hukum chala hi nahi: note nahi bana, count nahi barha
        self.assertEqual(M.LIVE_SESSION.commands, 0)
        notes = M.run_tool("list_files")["result"]
        self.assertNotIn("stale-test-note", str(notes))
        # abhi ke generation wala hukum chalega
        ok = M.handle_chat("waqt kya hai", mock=True,
                           generation=M.LIVE_SESSION.generation)
        self.assertIn("hukum #1", ok["reply"])

    def test_chat_auto_stop_notice_next_hukum(self):
        import time as _time
        M.handle_chat("live session shuru karo", mock=True)
        M.handle_chat("waqt kya hai", mock=True)
        M.LIVE_SESSION.ends_at = _time.time() - 1           # timer khatam
        r = M.handle_chat("waqt kya hai", mock=True)
        self.assertIn("auto-stop", r["reply"])              # wajah + summary
        self.assertIn("Summary: 1 hukum", r["reply"])
        self.assertEqual(M.LIVE_SESSION.state, "off")

    def test_skill_lesson_prompt_ui(self):
        skill = M.SKILL_BY_ID["live-session"]
        for trigger in ["live session shuru karo", "live session band karo",
                        "start live session", "session status batao"]:
            self.assertEqual(M.match_skill(trigger)["id"], "live-session", trigger)
        self.assertTrue(skill["verify"]); self.assertTrue(skill["risks"])
        self.assertIn("stale", " ".join(skill["risks"]))
        lessons = M.SEED_MEMORY["lessons"]
        self.assertEqual(len(lessons), 49)
        live_lesson = next(l for l in lessons if "Joyride" in l)
        for needle in ["Joyride", "MIT", "fundotinc/joyride", "Skydive access nahi",
                       "apni API key", "phone screen/mic live share nahi"]:
            self.assertIn(needle, live_lesson, needle)
        prompt = M.system_prompt("live session shuru karo")
        self.assertIn("LIVE SESSION", prompt)
        self.assertIn("Skydive nahi", prompt)
        for needle in ['id="livebtn"', 'id="livestatus"', "toggleLive",
                       "/api/live-session", "pollLive", "id=lsdur", "id=lsauto",
                       "id=lsidle", "saveLiveSettings", "Live Session — timer",
                       "generation:liveGen"]:
            self.assertIn(needle, M.UI, needle)
        self.assertIn("Skydive access nahi", M.LIVE_SESSION_NOTE)

    def test_live_http_endpoints(self):
        import json, threading, urllib.request
        from http.server import ThreadingHTTPServer
        srv = ThreadingHTTPServer(("127.0.0.1", 0), M.Handler)
        threading.Thread(target=srv.serve_forever, daemon=True).start()
        base = f"http://127.0.0.1:{srv.server_address[1]}"
        def call(path, body=None):
            req = urllib.request.Request(
                base + path,
                data=json.dumps(body).encode() if body is not None else None,
                headers={"Content-Type": "application/json"})
            return json.loads(urllib.request.urlopen(req, timeout=5).read())
        try:
            st = call("/api/live-session")
            self.assertEqual(st["state"], "off")
            r = call("/api/live-session", {"action": "start", "duration_minutes": 5})
            self.assertTrue(r["ok"])
            self.assertIn("🔴 LIVE 05:00", r["status"]["label"])
            gen = r["status"]["generation"]
            chat = call("/api/chat", {"text": "waqt kya hai", "mock": True,
                                      "generation": gen})
            self.assertIn("hukum #1", chat["reply"])
            stale = call("/api/chat", {"text": "waqt kya hai", "mock": True,
                                       "generation": gen - 1})
            self.assertTrue(stale.get("stale_rejected"))
            settings = call("/api/settings",
                            {"live_session": {"duration_minutes": 30,
                                              "auto_stop": True,
                                              "idle_pause_minutes": 10}})
            self.assertEqual(settings["live_session"]["duration_minutes"], 30)
            self.assertIn("Skydive", call("/api/settings")["live_session_note"])
            stop = call("/api/live-session", {"action": "stop"})   # aik click band
            self.assertTrue(stop["ok"])
            self.assertEqual(stop["summary"]["commands"], 1)
            self.assertEqual(call("/api/live-session")["state"], "off")
        finally:
            srv.shutdown()


class TestZZPC18(unittest.TestCase):
    """v1.8 (Rehan report 2026-12-20, PC hisse): notification dedupe,
    transcript dono taraf live save, TTS normal + chhota jawab,
    Live Session verify + fail wajah, training 44 lessons/61 skills."""

    def setUp(self):
        M.LIVE_SESSION = M.LiveSession()

    def tearDown(self):
        M.LIVE_SESSION = M.LiveSession()

    def test_notification_dedupe_aik_report_aik_notification(self):
        key = "call-report-dedupe-test-" + str(os.getpid())
        r1 = M.notify_once("report", key, "Report", now=100000)
        r2 = M.notify_once("report", key, "Report", now=100100)
        r3 = M.notify_once("report", "  " + key.upper() + "  ", "Report",
                           now=100200)   # wahi cheez, likhai ka farq nahi
        self.assertTrue(r1["shown"]); self.assertFalse(r1["deduped"])
        self.assertFalse(r2["shown"]); self.assertTrue(r2["deduped"])
        self.assertEqual(r1["id"], r2["id"]); self.assertEqual(r2["count"], 2)
        self.assertTrue(r3["deduped"]); self.assertEqual(r3["count"], 3)
        # window guzar jaye to nayi notification ja sakti hai
        r4 = M.notify_once("report", key, "Report",
                           now=100200 + M.NOTIFY_WINDOW_SECONDS + 10)
        self.assertTrue(r4["shown"])
        # claude_report: wahi report dobara = deduped, text phir bhi milta hai
        a = M.claude_report("dedupe kaam xyz", "atka xyz", "")
        b = M.claude_report("dedupe kaam xyz", "atka xyz", "")
        self.assertEqual(a["notification"]["id"], b["notification"]["id"])
        self.assertTrue(b["notification"]["deduped"])
        self.assertIn("dedupe kaam xyz", b["body"])
        for needle in ["notifyOnce", "seenLiveEvents", "mahar-report-",
                       "tag:'mahar-'"]:
            self.assertIn(needle, M.UI, needle)

    def test_transcript_dono_taraf_live_persistent(self):
        r = M.handle_chat("waqt kya hai", mock=True, source="voice")
        tr = M.read_transcript(r["chat_id"])
        self.assertEqual([e["role"] for e in tr], ["user", "assistant"])
        self.assertEqual(tr[0]["content"], "waqt kya hai")
        self.assertEqual(tr[0]["source"], "voice")       # caller taraf
        self.assertTrue(tr[1]["content"])                # AI taraf
        self.assertTrue(all(e["ts"] for e in tr))
        # file asal me disk par hai (restart ke baad bhi parhi jati hai)
        self.assertTrue((M.DATA_DIR / "transcript.jsonl").exists())
        # chat messages par bhi ts hai
        chat = next(c for c in M.get_chats() if c["id"] == r["chat_id"])
        self.assertTrue(all(m.get("ts") for m in chat["messages"]))
        # multi-command mila jawab bhi save (pehle save nahi hota tha)
        r2 = M.handle_chat("waqt kya hai aur phir tareekh kya hai", mock=True)
        tr2 = M.read_transcript(r2["chat_id"])
        self.assertEqual([e["role"] for e in tr2], ["user", "assistant"])
        self.assertIn("1.", tr2[1]["content"])
        chat2 = next(c for c in M.get_chats() if c["id"] == r2["chat_id"])
        self.assertEqual(chat2["messages"][-1]["role"], "assistant")
        # backup me transcript, import par duplicate nahi
        bak = M.export_backup()
        self.assertTrue(bak["transcript"])
        before = len(M.read_transcript(limit=100000))
        M.import_backup(bak)
        self.assertEqual(len(M.read_transcript(limit=100000)), before)
        for needle in ["interimResults", "send('voice')"]:
            self.assertIn(needle, M.UI, needle)

    def test_tts_normal_speed_chhota_jawab(self):
        self.assertEqual(M.VOICE_DEFAULTS["rate"], 1.0)   # normal raftaar
        self.assertIn("rate:1.0", M.UI)
        self.assertIn("rate 1.0 (normal)", M.UI)
        long_reply = " ".join(f"Ye jumla number {i} hai aur tafseel lambi hai."
                              for i in range(1, 15))
        summary = M.summarize_for_voice(long_reply)
        self.assertLessEqual(len(summary), M.VOICE_REPLY_MAX_CHARS)
        self.assertTrue(summary.endswith("Baaki tafseel screen par hai."))
        # chhota jawab waisa hi bolta hai, kata nahi
        self.assertEqual(M.summarize_for_voice("Ho gaya."), "Ho gaya.")

    def test_live_action_verify_fail_wajah(self):
        r = M.live_action("start", 10, now=200000)
        self.assertTrue(r["ok"]); self.assertTrue(r["verified"])
        self.assertEqual(r["fail_reason"], "")
        self.assertIn("✅ Verify ho gaya", r["message"])
        # dobara start = fail + wajah saaf
        r2 = M.live_action("start", 10, now=200010)
        self.assertFalse(r2["ok"]); self.assertFalse(r2["verified"])
        self.assertIn("pehle se", r2["fail_reason"])
        self.assertIn("⚠️ Verify nahi hua — wajah:", r2["message"])
        # galat duration = fail + wajah
        M.live_action("stop", now=200020)
        r3 = M.live_action("start", 7, now=200030)
        self.assertFalse(r3["verified"]); self.assertIn("7 minute", r3["fail_reason"])
        # band session band karna / resume = fail wajah
        r4 = M.live_action("stop", now=200040)
        self.assertFalse(r4["verified"]); self.assertIn("chal hi nahi", r4["fail_reason"])
        r5 = M.live_action("resume", now=200050)
        self.assertFalse(r5["verified"]); self.assertIn("paused nahi", r5["fail_reason"])
        # chat hukum se bhi verify fields aate hain
        chat = M.handle_chat("live session shuru karo", mock=True)
        self.assertTrue(chat["live_verified"])
        self.assertIn("✅ Verify ho gaya", chat["reply"])
        chat2 = M.handle_chat("live session shuru karo", mock=True)
        self.assertFalse(chat2["live_verified"])
        self.assertTrue(chat2["live_fail_reason"])
        M.handle_chat("live session band karo", mock=True)

    def test_training_44_lessons_61_skills_backup(self):
        import json
        self.assertEqual(len(M.SEED_MEMORY["lessons"]), 49)
        path = os.path.join(os.path.dirname(__file__), "..", "training",
                            "backup-2026-12-20.json")
        with open(path, encoding="utf-8") as f:
            bak = json.load(f)
        self.assertEqual(len(bak["memory"]["lessons"]), 44)
        self.assertEqual(len(bak["learned_skills"]), 61)
        r = M.import_backup(bak)      # merge, overwrite nahi
        self.assertTrue(r["ok"], r)
        self.assertGreaterEqual(len(M.learned_skills()), 61)
        self.assertGreaterEqual(len(M.get_memory()["lessons"]), 44)

    def test_v18_http_endpoints(self):
        import json, threading, urllib.error, urllib.request
        from http.server import ThreadingHTTPServer
        srv = ThreadingHTTPServer(("127.0.0.1", 0), M.Handler)
        threading.Thread(target=srv.serve_forever, daemon=True).start()
        base = f"http://127.0.0.1:{srv.server_address[1]}"
        def call(path, body=None):
            req = urllib.request.Request(
                base + path,
                data=json.dumps(body).encode() if body is not None else None,
                headers={"Content-Type": "application/json"})
            try:
                return json.loads(urllib.request.urlopen(req, timeout=5).read())
            except urllib.error.HTTPError as e:
                return json.loads(e.read())
        try:
            n1 = call("/api/notify", {"kind": "call", "key": "http-dedupe-1",
                                      "title": "Call report"})
            n2 = call("/api/notify", {"kind": "call", "key": "http-dedupe-1",
                                      "title": "Call report"})
            self.assertTrue(n1["shown"]); self.assertTrue(n2["deduped"])
            chat = call("/api/chat", {"text": "waqt kya hai", "mock": True,
                                      "source": "voice"})
            tr = call("/api/transcript?chat_id=" + chat["chat_id"])["transcript"]
            self.assertEqual([e["role"] for e in tr], ["user", "assistant"])
            st = call("/api/live-session", {"action": "start",
                                            "duration_minutes": 5})
            self.assertTrue(st["verified"])
            bad = call("/api/live-session", {"action": "start",
                                             "duration_minutes": 5})
            self.assertFalse(bad["verified"]); self.assertTrue(bad["fail_reason"])
            self.assertTrue(call("/api/live-session",
                                 {"action": "stop"})["verified"])
        finally:
            srv.shutdown()



if __name__ == "__main__":
    unittest.main(verbosity=2)

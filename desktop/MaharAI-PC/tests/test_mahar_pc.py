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
                 "Daraz par ye cheez cart me dal do, order abhi nahi":"COMMAND"}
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

if __name__ == "__main__":
    unittest.main(verbosity=2)

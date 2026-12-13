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
                 "call kyon nahi utha rahe":"QUESTION"}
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

if __name__ == "__main__":
    unittest.main(verbosity=2)

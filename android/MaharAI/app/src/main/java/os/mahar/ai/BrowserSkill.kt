package os.mahar.ai

/**
 * MAHAR BROWSER COMPLETE SKILL (v1.9) — Mahar Browser v13 ke asal
 * source (android/MaharBrowser) se parh kar banaya gaya naqsha.
 * Do browser hain, farq yaad rakho:
 * 1) Mahar AI ke ANDAR wala full-window browser (research/website kaam)
 * 2) Alag Mahar Browser app v13 (profiles/tabs/background play)
 */
object BrowserSkill {

    val ALL = listOf(
        Skills.Skill(
            "mahar_browser", "🌐 Mahar Browser chalana",
            "Mahar Browser app ya andar wala browser: website, search, " +
                "tabs, profiles, download, doosra account",
            listOf("mahar browser", "browser kholo", "browser me",
                "profile badlo", "doosra account", "tab kholo",
                "website kholo", "download karo website se"),
            """
MAHAR BROWSER v13 KA NAQSHA (asal app):
- Upar toolbar: ← back, → forward, ⟳ reload, beech me ADDRESS BAR
  (URL ya search likho), ☆ bookmark star, ▣ tabs button (number ke
  saath), ⋮ menu.
- Address bar ke neeche PROFILE BAR: current profile ka naam dikhta
  hai — dabao to Profiles screen. Profile = alag login/cookies.
  Aik profile me aik account, doosri me doosra (YouTube/Facebook
  do accounts aik saath). Switch par cookies save/load hoti hain.
- Home page: mascot logo, search box, profile naam. Search engine
  Google (default) ya DuckDuckGo — menu > Search engine se badlo.
- Tabs: ▣ button = tab switcher, har tab ki preview tasveer, band
  karne ka ✕, per-tab MUTE button (awaaz band), nayi tab +. Tabs
  app band kar ke kholne par wapas aati hain (private tab nahi).
- ⋮ MENU ke saare options: New tab, Private tab, Home, Close tab,
  Bookmarks, History, Mahar AI, Profiles, Cookies (import/export),
  Translate page (Urdu), My Links, Mahar Game, Find in page, Share,
  Search engine, Theme, Desktop site (tick), Block ads (tick),
  Background play (tick), IP changer, Check update, Version.
- Background play ON ho to video tab badalne/app minimize par bhi
  chalti rehti hai; per-tab mute se sirf us tab ki awaaz band.
- Desktop site tick = website computer wali shakl me khulti hai.
- Block ads tick = adblock ON.
- Download: page par download link dabao to file Downloads folder
  me jati hai, notification me "Downloading: naam" aata hai.
- History/Bookmarks har profile ke alag hote hain.
- Cookies screen: cookies.txt/JSON import/export — ye user ka kaam
  hai, tum cookies kabhi mat maango/bhejo.
ANDAR WALA BROWSER (Mahar AI ke andar, research ke liye):
- Full-window page, upar address/back/forward/reload/desktop/tabs,
  neeche step patti + Pause/Stop/"Main khud chalata hoon" takeover.
- Tools: browser_search (search), browser_open (URL kholo),
  browser_read (page parho + source/date check), browser_click.
""".trimIndent(),
            """
SEARCH KA TAREEQA:
1) Query saaf banao: asal alfaaz + jagah/saal jahan zaroori
   (misal "dollar rate Pakistan aaj", "petrol price Pakistan").
2) browser_search karo, results me se 2-3 bharose wale sources
   chuno (official site, mashhoor akhbaar — random blog nahi).
3) browser_open se kholo, browser_read se asal text parho —
   sirf snippet par jawab mat do.
4) SOURCE CHECK har page ke saath ata hai: source, published
   tariq, checked waqt. Purani khabar ko nayi mat kaho; tariq na
   mile to dusra source bhi dekho.
5) Jawab links ke saath do, batao kab check kiya.
BROWSER CHALANA:
- Site kholna: browser_open ya address bar me URL/search.
- Scroll: scroll tool; link/button: numbered elements [1][2] ya
  browser_click label se; form: field par tap, type_text.
- Download: link dabao, phir batao file Downloads me gayi —
  "ho gaya" tab kaho jab notification/screen se confirm ho.
- Doosra account: pehle PROFILE BAR par current profile parho,
  phir sahi profile switch karo, phir site kholo. Kaun sa kaam kis
  profile me hai, user ki yaad (memory) se dekho; na pata ho to
  aik sawal poochho.
""".trimIndent(),
            """
VERIFY (har dafa):
- Login/post se pehle profile naam screen par parh kar confirm
  karo — ghalat profile me login/post sab se bari ghalti hai.
- Page load hua ya nahi: title/URL parho, khaali page par jawab
  mat banao.
- Login expire kehne se pehle LIVE page khol kar dekho — slow
  load matlab logout nahi. Login screen asal me dikhe tab kaho.
- Download ke baad file ka naam + Downloads jagah batao.
""".trimIndent(),
            """
GALTIYON SE BACHO / RECOVERY:
- Page na khule: reload, phir desktop mode, phir dusra source;
  internet check karo (offline chip). Teen koshish ke baad saaf
  batao kya hua, andaza mat lagao.
- Ghalat profile khul jaye: foran ruk jao, kuch post/login mat
  karo, sahi profile switch kar ke dobara verify karo.
- Video background me band ho: menu > Background play tick check
  karo; tab mute to nahi, ye bhi dekho.
- CAPTCHA/login/OTP aye: ruk jao, user khud kare — password/OTP
  kabhi mat bharo, kabhi mat mango.
- Private tab history nahi rakhti — zaroori page private me mat
  kholo warna baad me nahi milega.
""".trimIndent())
    )
}

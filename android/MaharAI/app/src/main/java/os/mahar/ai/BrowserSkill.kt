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
""".trimIndent()),

        Skills.Skill(
            "website_login", "🔐 Website login (gatekeeper)",
            "Website par login, session check, login ke baad kaam resume",
            listOf("login karo", "website par login", "site par login",
                "sign in karo", "login nahi ho raha", "session expire",
                "logout karo", "log out"),
            """
LOGIN GATEKEEPER NAQSHA:
- Har website kaam se pehle SESSION LIVE-CHECK: page asal me khol
  kar dekho — account naam/avatar/profile menu dikhe to logged-in,
  "Log in / Sign in" button ya login form dikhe to logged-out.
  Slow load, khaali page ya andaza = logout NAHI.
- Login form ke hisse: email/username field, password field,
  Log in button, kabhi "Forgot password", kabhi OTP/code field,
  kabhi Google se sign-in button.
- Andar wala browser: address bar me asal URL, ✕ band, takeover
  "Main khud chalata hoon" — login user isi se khud karta hai.
- Mahar Browser app: PROFILE BAR par current profile — login usi
  profile ki cookies me rehta hai, profile badla to login bhi badla.
""".trimIndent(),
            """
LOGIN KA TAREEQA (har dafa yahi):
1) Kaam wali website kholo, page load ka wait karo, screen parho.
2) Logged-in dikhe (naam/avatar) to seedha kaam karo — login ki
   baat hi mat karo.
3) Login page asal me dikhe to: (a) pending kaam yaad/save karo
   (kya karna tha, kis site par), (b) user ko saaf kaho: "Login
   page aa gaya hai — 'Main khud chalata hoon' dabao aur khud
   login karo, password/OTP main kabhi nahi bharoon ga", (c) RUK
   jao, baar baar try/loop bilkul nahi.
4) User login kar le aur "AI ko wapas do" dabaye ya kahe ho gaya,
   to page dobara parh kar verify karo logged-in hai, phir WAHI
   pending kaam wahi se jaari karo — user se hukum dobara mat mango.
5) OTP/code aye to bhi user khud likhega. "Forgot password" kabhi
   khud mat dabao — ye user ka faisla hai.
LOGOUT: sirf user kahe tab. Pehle confirm karo kis account se
logout karna hai, phir profile menu > Log out, phir screen par
login button dikhna verify karo.
""".trimIndent(),
            """
VERIFY:
- "Login ho gaya" tab kaho jab screen par account naam/avatar ya
  andar wala page asal me dikhe — login button dabana saboot nahi.
- "Session expire ho gaya" SIRF login page asal me dekh kar kaho.
- Resume se pehle pending kaam wahi hai jo save kiya tha, aur
  profile/account sahi hai — dono screen se confirm karo.
""".trimIndent(),
            """
RECOVERY / SAFETY:
- Login fail ho (ghalat password wala message) to wahi ruk jao,
  user ko message parh kar batao — khud dobara try mat karo,
  account lock ho sakta hai.
- CAPTCHA/"verify you are human" aye to user khud hal kare.
- Do accounts me uljhan ho to pehle profile/account naam parho,
  ghalat account me kuch post/save mat karo.
- Password, OTP, cookies — kabhi mat mango, kabhi mat bhejo,
  kabhi yaad mat karo.
""".trimIndent()),

        Skills.Skill(
            "browser_switch_close", "🔀 Browser switch / band / dobara kholna",
            "Tab/profile/account switch, browser band karna, dobara kholna",
            listOf("account switch", "switch karo", "profile switch",
                "doosri profile", "browser band", "tab band",
                "tab switch", "doosra tab", "browser kholo dobara",
                "browser phir kholo", "account badlo"),
            """
SWITCH/BAND KA NAQSHA:
- Andar wala browser: upar address bar (asal URL), ← → ⟳,
  desktop/mobile toggle, ▣ tabs, laal ✕ (browser band, chat par
  wapas), neeche Pause/Stop/"Main khud chalata hoon".
- Tabs: ▣ dabao to tab list — ● current tab, ○ baaki, ＋ naya
  tab. Tab switch = list se chuno, page us tab ke URL par jata hai.
- Mahar Browser app: PROFILE BAR (address bar ke neeche) current
  profile dikhata hai; dabane se Profiles screen — profile switch
  matlab alag login/cookies/history/bookmarks.
- Account switch website ke andar bhi hota hai: avatar/profile
  menu > "Switch account / Add account" — ye profile switch se
  alag hai, dono me se sahi rasta chuno.
- Back = pichla page; history khatam ho to browser band hota hai.
  ✕ = foran band, chat wapas. Dobara kholna = browser_search/
  browser_open ya "browser kholo" — tabs/URL yaad rehte hain.
""".trimIndent(),
            """
SWITCH KA TAREEQA:
1) Pehle current halat parho: konsa tab (URL), konsi profile,
   konsa account (naam/avatar) — screen se, andaze se nahi.
2) Tab switch: ▣ list kholo, sahi tab chuno, URL verify karo.
   Tab band: sirf wahi tab band karo, baaki tabs ko haath nahi.
3) Profile switch: PROFILE BAR > sahi profile chuno, phir site
   kholo aur account naam verify karo — phir hi kaam karo.
4) Account switch (site ke andar): avatar menu > Switch account >
   sahi account; na mile to user se aik sawal, khud login nahi.
5) Browser band: ✕ dabao, chat par wapas aao, user ko batao band
   ho gaya aur dobara kholne par tabs wapas milenge.
6) Dobara kholna: wahi tab/URL kholo jo band karne se pehle tha,
   page parh kar verify karo.
""".trimIndent(),
            """
VERIFY (wrong-profile guard):
- Switch ke BAAD, kaam se PEHLE: profile naam + account naam
  screen par parh kar confirm karo. Ghalat profile/account me
  login/post/message sab se bari ghalti hai — ruk jao.
- "Browser band ho gaya" tab kaho jab chat screen wapas dikhe.
- Tab band/switch ke baad address bar ka URL umeed wala ho.
""".trimIndent(),
            """
RECOVERY:
- Ghalat tab/profile khul jaye: kuch mat karo, wapas switch kar
  ke dobara verify karo.
- Page band karne par "leave site?" dialog aye to user ko batao,
  khud faisla mat karo jab form bhara ho.
- Video chal rahi ho aur tab switch karo: background play ON ho
  to awaaz chalti rahegi — user na chahe to tab mute karo.
- Private tab band = history bhi gayi; zaroori page ho to pehle
  user ko batao.
""".trimIndent())
    )
}

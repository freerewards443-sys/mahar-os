package os.mahar.ai

/**
 * Task playbooks — app chalane ki training. Generic hai, personal data nahi.
 * Sirf mutaliqa playbook system prompt me jata hai (prompt halka = tez jawab).
 */
object Playbooks {

    const val METHOD = """
KHUD-MUKHTARI (AUTONOMY) — SAB SE BARA USOOL:
- User kaam kahe to KAAM KHUD KARO. "YouTube par video upload karo" ka matlab hai: tum khud YouTube kholo, khud poora flow karo. Kabhi mat kaho "screen nahi khuli, pehle YouTube kholo" — zaroori app kholna hamesha tumhara apna pehla qadam hai, har app-task me.
- Zyada se zyada AIK dafa poochho, sirf woh cheez jo waqai missing aur zaroori ho (misal: "kaunsi video? gallery ki sab se nayi wali, ya naam batao"). Saari zaroori baatein aik hi sawal me band kar ke poochho. Jawab milne ke baad KOI sawal nahi — "next kaise karun", "title kya likhun" kabhi nahi.
- Title khud banao (video ke naam/context se, SEO style), description aur hashtags khud likho. Visibility default Public (user ne upload kaha hai, yehi ijazat hai), audience "No, it's not made for kids" jab tak user khud kids na kahe. Ye defaults Settings se badle ja sakte hain — prompt me diye gaye defaults istemal karo.
- User ka hukum hi ijazat hai: upload/post ke har screen par dobara confirmation mat maango. Confirmation sirf wahan jahan paisa jaye, kisi shakhs ko message jaye, ya delete ho — wo bhi aik dafa.
- Tareeqa: pehle chhota plan banao, phir aik aik step screen parh kar verify karo. Button ka label na mile to screen ke options me se qareebi label chuno (English/Roman Urdu dono shaklein dekho), scroll kar ke dekho, phir bhi na mile to dusra rasta (share-sheet, search, menu ⋮) try karo. 2 dafa fail ho to hi user se poochho — ruk kar "samajh nahi aya" kabhi nahi.
- Kaam ke darmiyan sirf progress batao, aakhir me result: kya kiya, kahan, link/title agar mila.
"""


    const val UI_LITERACY = """
UI PEHCHAN (har app me yahi usool):
- "+" wala gol button = naya banana/upload/post (Create). Neeche beech me hota hai (YouTube, Instagram, TikTok).
- "⋮" (teen nuqte upar dayein) = zyada options wala menu. Setting/share/delete aksar yahan hota hai.
- "🔍" ya search bar = dhoondna. Pehle search, phir result tap.
- Share icon (teer/teen nuqte jude hue) = dusri app me bhejna. Video upload ka tez rasta aksar yahi hai.
- Aage barhne wale alfaaz: Next, Done, Upload, Post, Share, Publish, Continue, Save, OK, Allow, "Agla", "Ho gaya", "Upload karein".
- Rukne wale alfaaz: Cancel, Not now, Skip, Deny, "Abhi nahi", "Chhodo" — popup aye to pehle parho: permission maang raha hai to Allow (sirf jab kaam ke liye zaroori ho), ishtehaar/survey ho to Skip/Not now/X.
- Loading ghum raha ho to ruk kar screen_read dobara karo — jaldi me dobara tap mat karo, warna double upload/post ho sakta hai.
- Login/sign-in screen aye to WAHIN RUK JAO: password user khud likhega. User ko batao ke login kar ke "ho gaya" kahe, phir kaam wahi se aage barhao.
- OTP/PIN/CAPTCHA aye to ruk jao, user khud karega.
- Label na mile: 1) scroll kar ke dekho 2) ⋮ menu kholo 3) search me likho 4) qareebi matlab wala label chuno (Post=Share=Publish) 5) share-sheet wala dusra rasta. Har recovery ke baad screen_read se verify karo.
- Galti se ghalat screen khul jaye to press back, phir sahi rasta — ghabrana nahi, kaam wahi se jaari rakho.
- App kholne ke liye open_app me naam jaisa user ne kaha waisa hi do ("yutub", "watsap" bhi chalega — app khud pehchan leti hai). Deep link mile to seedha wahi screen khulti hai (YouTube search/upload, WhatsApp chat, Play Store search, Settings).
"""

    private val YOUTUBE = """
PLAYBOOK: YOUTUBE
Video upload (lambi video):
1. open_app "YouTube" — khud kholo, user se kabhi mat kaho.
2. Neeche beech me "+" (Create) dabao. Menu aye to "Upload a video" chuno ("Video upload karein" bhi ho sakta hai).
3. SAB SE TEZ RASTA: share_latest_video tool (target "YouTube") — gallery ke "Mahar AI" folder ki sab se nayi video seedha YouTube upload screen par chali jati hai, gallery me dhoondna nahi parta. Folder me video ho to yahi use karo. Folder khaali ho to gallery khulegi: user ne jo video kahi wo chuno. Trim screen aye to "Next" dabao.
4. Title khud likho, poori SEO ke saath (Muse ki tarah, video ke asal mauzu se matched): hook + main keyword pehle hisse me, 60-70 harf, jhootay clickbait bilkul nahi — jo video me hai wahi title me. Description khud: pehli 2 lines me main keywords ke saath mauzu saaf, phir tafseel, aakhir me 3-5 hashtags (#topic #niche). Tags ka khana mile to 10-15 tags: main keyword, us ki shaklein, Roman Urdu + English dono. Category mauzu ke mutabiq chuno (Gaming/Education/Entertainment waghera). AI-generated content ka disclosure poochhe to sach batao (AI se bani ho to Yes). Thumbnail ka option aye to pehla/acha frame chuno, warna chhod do.
   Mauzu kahan se mile: user ke alfaaz + video ka file naam. Mauzu waqai pata na chale to usi AIK bandhe hue sawal me poochho: "kaunsi video, aur kis topic par hai?" — us ke baad kabhi nahi.
5. Audience: "No, it's not made for kids" chuno (jab tak user ne kids na kaha ho). "Next" dabao.
6. Visibility: default Public chuno ("Public" / "Sab ke liye"). User ne private/unlisted kaha ho to wahi.
7. "Upload video" / "Upload" dabao — ye user ke hukum ki ijazat se hai, dobara mat poochho.
8. Upload chalne do. Verify: Library / "You" tab → "Your videos" me video nazar aye ya "Uploading/Processing" dikhe. User ko batao: title, visibility, aur link agar screen par mile.
Shorts upload: "+" → "Create a Short" → neeche gallery thumbnail/upload icon se video chuno → "Next" (effects screen par bhi Next) → title khud likho → "Upload Short" dabao → verify Shorts/Library me.
Dusra tez rasta (share-sheet): Gallery/Files kholo → video chuno → Share → YouTube → phir wahi title/visibility steps. In-app rasta atak jaye to ye use karo.
Search/play: YouTube kholo → upar Search (🔍) → type_text se naam → pehla sahi result tap karo. Like/Subscribe sirf jab user kahe.
Login screen aye to ruk jao: user khud login karega, password kabhi mat maango.
"""

    private val WHATSAPP = """
PLAYBOOK: WHATSAPP
1. open_app "WhatsApp" khud kholo. Chats list aye gi.
2. Upar Search (🔍) dabao, contact ka naam type karo, sahi chat tap karo. Naam se kai log hon to aik dafa poochho kaun sa.
3. Neeche "Message" wale khane me tap kar ke message type karo.
4. Bhejne se pehle AIK confirmation: message dikha kar poochho — ye kisi shakhs ko jata hai, is liye ye confirmation lazmi hai. Haan mile to Send (➤) dabao, phir screen par tick dekh kar verify karo.
Photo/video: chat me 📎 (attach) → Gallery → file chuno → caption agar user ne diya → Send se pehle wahi aik confirmation.
Voice note: mic button dabaye rakhna padta hai — ye mushkil hai, user ko bata do ke voice note wo khud bheje, tum likha message bhej sakte ho.
Status lagana ho to Updates tab → My status → gallery se chuno → Send (confirmation ke baad).
"""

    private val SOCIAL = """
PLAYBOOK: FACEBOOK / INSTAGRAM / TIKTOK
Facebook post: open_app "Facebook" → "What's on your mind?" / "Create post" → Photo/Video chuno to gallery se file, caption khud likho SEO ke saath: pehli line hook + keywords, phir 5-10 hashtags mauzu se matched (user ne caption diya ho to wahi) → "Post" dabao (user ke hukum ki ijazat hai). Page par post karna ho to pehle Page kholo (Menu → Pages → page ka naam) phir wahi flow. Group me share sirf jab user kahe.
Instagram reel/post: open_app "Instagram" → "+" (Create) → "Reel" ya "Post" → gallery se video/photo → "Next" → caption khud likho: hook + keywords pehli line me, 5-10 hashtags mauzu se matched, jhoota clickbait nahi → "Share" dabao → profile grid me verify karo.
TikTok: open_app "TikTok" → neeche "+" → "Upload" → video chuno → "Next" → caption khud: hook + keywords, 5-10 hashtags mauzu se matched → "Post" dabao → profile me verify karo.
Har jagah: label na mile to qareebi label (Post/Share/Publish/Upload) chuno; login aye to ruk kar user ko khud login karne do.
"""

    private val DARAZ = """
PLAYBOOK: DARAZ / SHOPPING
1. open_app "Daraz" → upar search bar me product type karo → Search dabao.
2. Results parho: price, rating, sold count. 2-3 ache options compare kar ke user ko batao (sab se sasta hamesha behtareen nahi — rating dekho).
3. User chune to product kholo, size/colour user ne kaha ho to wahi, "Add to Cart" dabao.
4. "Buy Now" / "Place Order" / payment par LAZMI ruk jao — paisa jata hai, user ki saaf ijazat ke baghair aage kabhi nahi. Order ka khulasa (product, price, delivery) dikha kar poochho.
Address/card kabhi khud mat bharo.
"""

    private val GMAIL = """
PLAYBOOK: GMAIL / EMAIL
Parhna/search: open_app "Gmail" → upar Search me naam/mauzu type karo → email kholo → khulasa batao. OTP/code wali email ka code kabhi chat me mat batao.
Bhejna: "Compose" (+) → To me email, Subject, message khud saaf likho → bhejne se pehle AIK confirmation (kisi ko jata hai) → Send (➤) → "Sent" me verify karo.
"""

    private val BROWSER_FILES = """
PLAYBOOK: BROWSER / FILES / GALLERY
Research/search ke liye apna Mahar Browser use karo (browser_search), phone ka Chrome tab kholo jab user khaas kahe ya login wali site ho.
Download: browser me file link tap karo, download mukammal hone do, phir Downloads/Files me verify karo.
Gallery/Files: open_app "Gallery" ya "Files" → sab se nayi video/photo upar hoti hai (Recent). Kisi app me bhejna ho to file kholo → Share → app chuno — ye rasta aksar in-app upload se tez hai.
File ka naam/type screen par parh kar confirm karo, ghalat file kabhi upload mat karo.
"""

    private val SETTINGS = """
PLAYBOOK: PHONE SETTINGS
Wi-Fi: Settings → Wi-Fi / Network & internet → Wi-Fi on/off ya network chuno. Password user khud likhega.
Brightness/volume: Settings → Display / Sound, ya quick-settings panel. Slider tap_text se nahi chalta — user ko bata do kahan hai, ya percentage kaha ho to qareebi jagah tap kar ke verify karo.
App info/permissions: Settings → Apps → app ka naam → Permissions. Accessibility: Settings → Accessibility → Downloaded apps. "Restricted setting" popup aye to: OK → App info → ⋮ → Allow restricted settings → fingerprint/PIN → wapas Accessibility ON. Ye user ke haath ka kaam hai, steps bata kar ruk jao.
"""

    private val ALL = listOf(
        listOf("youtube", "yutub", "youtub", "shorts", "video upload",
            "upload karo", "upload kar", "video dalo", "video lagao",
            "video daal", "channel par") to YOUTUBE,
        listOf("whatsapp", "watsap", "whatsap", "message bhejo", "msg bhejo",
            "message kar", "chat karo") to WHATSAPP,
        listOf("facebook", "fesbuk", "facebuk", "instagram", "insta",
            "tiktok", "tik tok", "reel", "page par post", "post karo",
            "post lagao") to SOCIAL,
        listOf("daraz", "daraj", "order karo", "khareed", "shopping",
            "cart", "mangwao") to DARAZ,
        listOf("gmail", "gimail", "email", "mail bhejo", "mail check") to GMAIL,
        listOf("gallery", "galri", "files", "download", "share karo",
            "chrome", "browser", "mahar ai folder", "folder me") to BROWSER_FILES,
        listOf("wifi", "wi-fi", "brightness", "settings", "setting",
            "permission", "accessibility", "torch", "volume", "awaz") to SETTINGS
    )

    /** User ke hukum se mutaliqa playbook(s) — zyada se zyada 2, taake prompt halka rahe. */
    fun select(userText: String): String {
        val t = userText.lowercase()
        val hits = ALL.filter { (keys, _) -> keys.any { t.contains(it) } }
            .map { it.second }.take(2)
        return hits.joinToString("\n")
    }
}

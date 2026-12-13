package os.mahar.ai

import android.content.Context

/**
* HARNESS — Mahar AI ka asal product.
* Mahar AI = API brain (Gemini/Groq/OpenRouter, badla ja sakta hai)
* + harness (perceive → skill → plan → act → verify →
* recover → report) + skills (platform structure knowledge).
* Model sirf sochta hai; harness dekhta, karta, aur verify karta hai.
*/
object Harness {

/** Perceive: abhi kis app/screen par hain, screen par kya hai. */
data class Perception(
val pkg: String, val appName: String, val screenName: String,
val screenText: String, val signature: String
)

fun perceive(ctx: Context): Perception? {
val svc = MaharAccessibilityService.instance?: return null
val pkg = try { svc.currentPackage()} catch (e: Exception) { ""}
val text = try { svc.screenText()} catch (e: Exception) { ""}
val app = PlatformAtlas.appForPackage(pkg)
val screen = app?.let { PlatformAtlas.identifyScreen(it, text)}
return Perception(
pkg = pkg,
appName = app?.name?: pkg,
screenName = screen?.name?: "unknown",
screenText = text,
signature = signature(pkg, text)
)
}

/** Screen signature: package + ahem alfaaz ka hash (change detect). */
fun signature(pkg: String, screenText: String): String {
val words = screenText.lowercase()
.replace(Regex("[^a-z0-9]"), " ")
.split(" ").filter { it.length > 2}
.distinct().sorted().take(60).joinToString(",")
return pkg + "|" + words.hashCode().toString()
}

/**
* Verify: action ke baad screen expected tareeqe se badli?
* Return: null = theek, warna recovery hidayat.
*/
fun verifyChange(before: Perception?, after: Perception?,
expectedText: String = ""): String? {
if (before == null || after == null) return null
if (expectedText.isNotBlank() &&
!after.screenText.contains(expectedText, ignoreCase = true)) {
return "VERIFY FAIL: screen par '$expectedText' nahi mila. " +
"Screen parho, ghalat jagah ho to back ja kar sahi " +
"option chuno — andaze se agay mat barho."
}
if (before.signature == after.signature &&
before.pkg == after.pkg) {
return "VERIFY: screen nahi badli — tap shayad nahi laga. " +
"Element dobara dhoondo, scroll karo, ya dusra rasta lo."
}
return null
}

/**
* supports() check (mobile-harness pattern): kaam shuru karne se pehle
* dekho salahiyat maujood hai ya nahi — accessibility, feature toggle,
* skill toggle. Na ho to andaze se agay mat barho, saaf batao.
*/
fun supports(ctx: Context, featureId: String? = null,
skillId: String? = null): String? {
if (!MaharAccessibilityService.isOn()) {
return "App Control (Accessibility) ON nahi hai — screen " +
"parh/daba nahi sakta. Settings > Accessibility > " +
"Downloaded apps > Mahar AI ON karo."
}
if (featureId != null && !FeatureToggles.isOn(ctx, featureId)) {
return "Ye feature Settings > Features me OFF hai — pehle " +
"ON karo, phir hukum do."
}
if (skillId != null && !Skills.isOn(ctx, skillId)) {
return "Ye skill Settings > Skills me OFF hai."
}
return null
}

/**
* Pre/postcondition (mobile-agent-harness pattern): step se pehle
* expected element screen par hona chahiye (pre), step ke baad
* expected nateeja dikhna chahiye (post). Post fail = flow stale,
* seekha note update karo taake agli dafa naya layout istemal ho.
*/
fun checkPrecondition(perception: Perception?,
expectedOnScreen: String): String? {
if (perception == null || expectedOnScreen.isBlank()) return null
if (perception.screenText.contains(expectedOnScreen,
ignoreCase = true)) return null
return "PRECONDITION FAIL: '$expectedOnScreen' screen par nahi " +
"hai (${perception.appName}/${perception.screenName}). " +
"Scroll karo, menu kholo, ya sahi screen par jao — phir step karo."
}

fun checkPostcondition(ctx: Context, before: Perception?,
after: Perception?, expectedOnScreen: String): String? {
val fail = verifyChange(before, after, expectedOnScreen)
if (fail != null && after != null) {
markStale(ctx, after.appName,
"Layout badla lagta hai: '${after.screenName}' screen par " +
"expected '$expectedOnScreen' nahi mila. Agli dafa pehle " +
"screen gaur se parho.")
}
return fail
}

/** Stale marking: purana map ghalat nikla to note seekh lo. */
fun markStale(ctx: Context, appName: String, note: String) {
PlatformAtlas.learnLayout(ctx, appName, note)
}

/**
* Exploration note (AppAgent pattern): nayi app/screen explore kar ke
* jo seekha wo knowledge base me likh do, agli dafa wahi kaam ayega.
*/
fun recordExploration(ctx: Context, appName: String,
screenName: String, note: String) {
PlatformAtlas.learnLayout(ctx, appName,
"Screen '$screenName': $note")
}

fun confidence(p: Perception?): Int {
if (p == null) return 0
var c = 20
if (p.appName != p.pkg) c += 30
if (p.screenName != "unknown") c += 30
if (p.screenText.length > 80) c += 20
return c.coerceAtMost(100)
}
/** Element ranking: exact label > contains > Urdu synonym > position hint. */
fun rankElement(label: String, candidates: List<String>): String? {
val l = label.lowercase().trim()
return candidates.maxByOrNull { cand ->
val c = cand.lowercase()
when {
c == l -> 100
c.startsWith(l) -> 80
c.contains(l) -> 60
l.split(" ").any { it.length > 2 && c.contains(it) } -> 30
else -> 0
}
}?.takeIf { cand ->
val c = cand.lowercase()
c.contains(l) || l.split(" ").any { it.length > 2 && c.contains(it) }
}
}

val LOOP_PROMPT = """
HARNESS LOOP (har kaam isi tartib se):
1. PERCEIVE: pehle screen_read se dekho kis app/screen par ho, kya dikh raha hai.
2. SKILL: hukum ke mutabiq sahi skill chuno (neeche di gayi ho to wahi).
3. PLAN: chhota plan banao — konsa element, kahan hai (atlas), kya khulega.
4. ACT: aik step karo (tap/type/scroll/open).
5. VERIFY: screen parho — expected screen/element aaya? Na aaya to ruk jao.
6. RECOVER: ghalat screen ho to back ja kar sahi option chuno, plan badlo.
7. REPORT: jo asal me hua wahi batao — verify kiye baghair "ho gaya" kabhi nahi.
""".trimIndent() + "\n"
}

/**
* SKILLS REGISTRY — har skill: naam, kab istemal, platform structure,
* steps, verification, recovery. Sirf mutaliqa skill prompt me jati hai.
* Settings → 🎓 Skills me har skill ON/OFF ho sakti hai.
*/
object Skills {

data class Skill(
val id: String, val name: String, val whenToUse: String,
val triggers: List<String>, val structure: String,
val steps: String, val verification: String,
val recovery: String, val defaultOn: Boolean = true
)

val CORE = listOf(
Skill("poll", "📊 Poll banana",
"User poll/raye shumaari mange — text post NAHI, asal poll feature",
listOf("poll", "raye", "vote", "option do", "sawal poochho logo se"),
"""
FEATURE MAP (intent → exact feature):
- Facebook Page/Group/Profile: composer kholo → neeche options me "Poll" (kabhi "…" / More me chhupa hota hai) → Poll composer: Question field + Option 1, Option 2 (+ Add option). Group me poll aam hai; Page par bhi composer ke andar hota hai; Profile par kabhi sirf group/page me milta hai.
- YouTube: Community tab → Create (+) → Poll → sawal + 2-4 options (tasveer wale options bhi). Video/Short se alag feature hai.
- Instagram: Story → sticker icon → Poll sticker → sawal + 2 options. Feed post me poll nahi hota.
- WhatsApp: Group/Channel chat → 📎 attach → Poll → sawal + options (multiple answers toggle).
- X (Twitter): compose → poll icon (bars) → sawal + options + duration.
""".trimIndent(),
"1) Platform pehchano. 2) Composer kholo. 3) Poll option dhoondo (options/… menu scroll karo). " +
"4) Poll composer me sawal + kam az kam 2 options likho. 5) Publish se pehle VERIFY GATE.",
"PRE-SUBMIT GATE: screen par Poll composer hona chahiye — Question field AUR Option fields dikhne chahiyein. " +
"Agar sirf text box hai to ye text post hai, poll NAHI — back jao aur Poll option chuno. " +
"Options khaali hon to publish mat karo.",
"Poll option na mile: composer ke saare options scroll karo, '…' More kholo. " +
"Phir bhi na mile to user ko saaf batao is jagah poll feature nahi hai — text post ko poll keh kar mat bhejo."),

Skill("yt_upload", "🎬 YouTube upload",
"YouTube par video/Short upload karna",
listOf("youtube", "yt ", "video upload", "short upload"),
"YouTube app: bottom-center Create(+) → Video/Short. YT Studio: upar Create. " +
"3 min se chhoti vertical = Short. Details: title (100), description, visibility, audience.",
"Create → file chuno (Mahar AI folder pehle) → NEXT → title/description SEO khud likho → " +
"visibility Public → audience No (not made for kids) → Upload.",
"Upload se pehle: title bhara ho, visibility Public dikhe, audience chuna ho. " +
"Baad me: Content list me video dikhe tabhi 'ho gaya' kaho.",
"Gallery me video na mile: Mahar AI folder dekho, Downloads dekho. " +
"Copyright dialog aye to parh kar user ko batao."),

Skill("fb_post", "📘 Facebook post/reel",
"Facebook par post, photo, reel ya page post",
listOf("facebook", "fb ", "page par post", "reel facebook"),
"Profile: 'What's on your mind?' composer. Page: Menu → Pages → page → Create post. " +
"Reel: Create → Reel. Poll alag skill hai — poll manga ho to ye skill NAHI.",
"Composer → caption khud likho → photo/video lagao → audience Public → Post (top-right).",
"Post se pehle audience Public verify karo. Baad me profile/page par post dikhe.",
"Page switch na ho to Menu → Pages se sahi page chuno; ghalat page par post mat karo."),

Skill("ig_post", "📸 Instagram post/reel/story",
"Instagram par post/reel/story",
listOf("instagram", "insta", "reel", "story lagao"),
"Create(+) top-right/bottom-center → Post/Reel/Story. Reel gallery thumbnail neeche-left. " +
"Story poll = sticker → Poll.",
"Create → qism chuno → media → Next → caption+hashtags khud → Share.",
"Share se pehle caption aur media verify karo; profile par post dikhe tab done.",
"Crop screen par phas jao to Next dabao; draft dialog aye to Discard/Keep soch kar."),

Skill("tiktok_post", "🎵 TikTok video",
"TikTok par video post karna",
listOf("tiktok", "tik tok"),
"Bottom-center (+) → Upload (neeche-right) → video → Next → caption, Who can watch.",
"(+) → Upload → video → Next → caption+hashtags → Everyone → Post.",
"Post se pehle Who can watch = Everyone verify karo.",
"Sound copyright warning aye to parho, user ko batao."),

Skill("whatsapp_msg", "💬 WhatsApp message",
"WhatsApp par message/media bhejna (confirmation lazmi)",
listOf("whatsapp", "message bhejo", "chat par bhejo"),
"Chats tab → chat kholo → type box neeche, 📎 attach, mic voice note. " +
"Poll: 📎 → Poll.",
"Sahi chat pehchano (naam verify) → message likho → bhejne se pehle user confirmation → send.",
"Send se pehle chat ka naam aur message dono verify karo — ghalat bande ko kabhi nahi.",
"Naam milta julta ho to ruk kar user se poochho."),

Skill("browser_research", "🌐 Browser research",
"Online maloomat, search, website parhna",
listOf("search", "research", "website", "maloomat", "price", "khabar"),
"Mahar Browser full-window: address bar upar, tabs, desktop toggle, step strip neeche.",
"Plan → search → 2-3 sources kholo → parho → mila kar jawab links ke saath.",
"Har dawa source se verify; tareekh dekho; aik source par yaqeen mat karo.",
"Page na khule to dusra source; paywall ho to snippet+doosri site."),

Skill("shopping", "🛒 Shopping (Daraz waghera)",
"Product dhoondna, price compare, cart (order = confirmation)",
listOf("daraz", "khareed", "order", "price batao", "shopping"),
"Daraz: search upar, Categories/Cart/Account neeche. Product page: Add to Cart / Buy Now neeche.",
"Search → 3-4 options compare (price+delivery+rating) → best batao → cart tak theek, " +
"Place Order se pehle user confirmation lazmi.",
"Total price delivery samet verify karo. OTP/password kabhi mat mango.",
"Login mange to user khud login kare; tum ruk jao."),

Skill("email", "✉️ Email",
"Gmail par mail parhna/likhna (bhejna = confirmation)",
listOf("email", "gmail", "mail bhejo", "inbox"),
"Gmail: Compose bottom-right, search upar, ☰ labels. Compose: To/Subject/body, Send top-right.",
"Parhna: search/label se dhoondo. Likhna: draft tayyar karo, bhejne se pehle confirmation.",
"Recipient aur subject verify karo; attachment lagi hai ya nahi dekho.",
"Ghalat draft ho to discard; bheja hua mail wapas nahi aata."),

Skill("call_diagnose", "📞 Call kyon nahi uthi — diagnosis",
"Incoming/SIM/WhatsApp call attend na ho, Call Mode setup check",
listOf("call kyon", "call kyun", "call nahi utha", "coming calls",
"incoming call", "call mode check", "call attend"),
"Call Mode ke gates: switch ON + feature ON; SIM ke liye default phone app ya ANSWER_PHONE_CALLS fallback; screening rasta call REJECT kar ke SMS bhejta hai, uthata NAHI; WhatsApp ke liye toggle ON + notification access + Accessibility (Answer dabana); schedule/filter/ring delay; battery unrestricted.",
"1) CallDiag.summaryText se asal halat parho. 2) Rukawat aik aik kar ke batao. 3) User ko Call Mode > Setup check kholne ko kaho, har ❌ ka aik-tap fix hai. 4) Event log dekho — aakhri call kis wajah se ruki.",
"Andaza kabhi nahi: jo gate asal me OFF hai wahi wajah batao, checklist se verify kar ke.",
"Setup theek ho phir bhi call na uthe to event log ke saath Muse ko report bhejo (report me halat khud jati hai)."),

Skill("settings_fix", "⚙️ Phone settings",
"Settings badalna, permission, accessibility, battery",
listOf("settings", "permission", "accessibility", "battery", "wifi"),
"Settings search bar upar sab se tez rasta hai. Apps → app → Permissions. " +
"Accessibility → Downloaded apps.",
"Search se setting dhoondo → maujooda halat parho → badlo → wapas parh kar verify.",
"Badalne ke baad toggle ki nayi halat screen par verify karo.",
"Restricted setting: popup OK → App info → ⋮ → Allow restricted settings → wapas Accessibility."),
)

val ALL: List<Skill> get() = CORE + SkillsExtra.ALL + BrowserSkill.ALL

private fun sp(ctx: Context) =
ctx.getSharedPreferences("mahar_skills", Context.MODE_PRIVATE)

fun isOn(ctx: Context, id: String): Boolean {
val skill = ALL.firstOrNull { it.id == id}?: return true
return sp(ctx).getBoolean("skill_$id", skill.defaultOn)
}

fun setOn(ctx: Context, id: String, on: Boolean) {
sp(ctx).edit().putBoolean("skill_$id", on).apply()
}

/** Hukum ke mutabiq sirf mutaliqa skill(s) chuno (max 2). */
fun score(skill: Skill, userText: String): Int {
val t = userText.lowercase()
var sc = 0
for (tr in skill.triggers) if (t.contains(tr)) sc += tr.length
// Poll hamesha text-post skill se jeete
if (skill.id.contains("poll") && t.contains("poll")) sc += 100
return sc
}
fun select(ctx: Context, userText: String): List<Skill> =
ALL.filter { isOn(ctx, it.id) && score(it, userText) > 0 }
.sortedByDescending { score(it, userText) }.take(2)

fun promptFor(ctx: Context, userText: String): String {
val skills = select(ctx, userText)
if (skills.isEmpty()) return ""
val sb = StringBuilder("\nSKILL (harness ne chuni):\n")
for (skill in skills) {
sb.append(" ")
.append(skill.whenToUse).append("\n")
sb.append("Structure: ").append(skill.structure).append("\n")
sb.append("Steps: ").append(skill.steps).append("\n")
sb.append("Verification: ").append(skill.verification)
.append("\n")
sb.append("Recovery: ").append(skill.recovery).append("\n")
}
return sb.toString()
}
}

/**
* INTENT → FEATURE VERIFICATION GATE.
* Publish/send se pehle: screen asal me wahi feature dikha rahi hai
* jo user ne manga tha? Poll manga tha to poll composer hona chahiye,
* text post nahi. Ghalat composer ho to back ja kar sahi chuno.
*/
object FeatureGate {

enum class Intent { POLL, REEL, STORY, VIDEO, PHOTO_POST,
TEXT_POST, LIVE, MESSAGE, OTHER}

fun detectIntent(userText: String): Intent {
val t = userText.lowercase()
return when {
t.contains("poll") || t.contains("raye shumaari") ->
Intent.POLL
t.contains("reel") -> Intent.REEL
t.contains("story") || t.contains("status lagao") ->
Intent.STORY
t.contains("live") && (t.contains("jao") ||
t.contains("karo") || t.contains("stream")) -> Intent.LIVE
t.contains("video upload") || t.contains("video lagao") ||
t.contains("short") -> Intent.VIDEO
t.contains("photo") || t.contains("tasveer lagao") ->
Intent.PHOTO_POST
t.contains("message bhejo") || t.contains("msg bhejo") ->
Intent.MESSAGE
t.contains("post") -> Intent.TEXT_POST
else -> Intent.OTHER
}
}

/** Screen text is feature ke composer jaisi hai? */
fun screenMatches(intent: Intent, screenText: String): Boolean {
val s = screenText.lowercase()
return when (intent) {
Intent.POLL ->
(s.contains("poll") || s.contains("option 1") ||
s.contains("add option") || s.contains("ask a question")) &&
(s.contains("option") || s.contains("choices"))
Intent.REEL -> (s.contains("reel") || s.contains("add audio")) &&
!s.contains("upload a video")
Intent.STORY -> s.contains("your story") ||
s.contains("add to story") || s.contains("story")
Intent.VIDEO -> (s.contains("title") || s.contains("upload") ||
s.contains("visibility")) &&
AtlasExtra.composerKind(screenText) != "REEL"
Intent.PHOTO_POST -> s.contains("caption") ||
s.contains("create post") || s.contains("share")
Intent.TEXT_POST -> s.contains("what's on your mind") ||
s.contains("create post") || s.contains("write")
Intent.LIVE -> s.contains("go live") || s.contains("live")
Intent.MESSAGE -> s.contains("message") || s.contains("type")
Intent.OTHER -> true
}
}

/**
* Publish/send wale tap se pehle gate. Return null = agay barho,
* warna rukne ki wajah (model ko recovery hidayat).
*/
fun checkBeforePublish(ctx: Context, userText: String,
tapLabel: String): String? {
val publishWords = listOf("post", "share", "publish", "upload",
"send", "bhejo", "lagao", "done")
if (publishWords.none { tapLabel.lowercase().contains(it)})
return null
val intent = detectIntent(userText)
if (intent == Intent.OTHER) return null
val perception = Harness.perceive(ctx)?: return null
val kind = AtlasExtra.composerKind(perception.screenText)
val kindOk = when (intent) {
Intent.POLL -> kind == "POLL" || kind == "UNKNOWN"
Intent.REEL -> kind == "REEL" || kind == "UNKNOWN"
Intent.VIDEO -> kind != "REEL" && kind != "POLL"
Intent.TEXT_POST, Intent.PHOTO_POST -> kind != "POLL" && kind != "REEL"
else -> true
}
if (kindOk && screenMatches(intent, perception.screenText)) return null
return "⛔ FEATURE GATE: user ne ${intent.name} manga tha lekin " +
"screen ${perception.appName} par '${perception.screenName}' " +
"lagti hai — ye sahi composer nahi lagta. Publish/send MAT " +
"karo. Back jao, sahi feature option chuno (masalan poll ke " +
"liye composer ke options/… me 'Poll'), phir screen par " +
"feature ke fields verify kar ke agay barho."
}
}

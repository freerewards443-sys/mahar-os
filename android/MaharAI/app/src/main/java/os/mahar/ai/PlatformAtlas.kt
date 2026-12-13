package os.mahar.ai

import android.content.Context

/**
 * PLATFORM ATLAS — har mashhoor app ka screen map.
 * Pehle pehchano kis platform/screen par ho, phir usi screen ke
 * elements prompt me jao. Tap se pehle expected element verify karo;
 * layout mukhtalif mile to seekha hua map local update karo.
 * (Official help docs se verify kiye gaye flows, Dec 2026.)
 */
object PlatformAtlas {

    data class Element(val label: String, val urdu: String,
                       val area: String, val opens: String)
    data class Screen(val name: String, val signature: List<String>,
                      val elements: List<Element>, val paths: String)
    data class AppMap(val pkg: String, val name: String,
                      val screens: List<Screen>, val dialogs: String)

    private fun e(label: String, urdu: String, area: String,
                  opens: String) = Element(label, urdu, area, opens)

    val APPS = listOf(
        AppMap("com.google.android.youtube", "YouTube", listOf(
            Screen("Home", listOf("Home", "Shorts", "Subscriptions"),
                listOf(
                    e("Search (magnifier)", "talaash", "top-right", "search"),
                    e("Create (+)", "naya banao", "bottom-center", "Create menu: Short/Video/Live"),
                    e("Home", "ghar", "bottom-left", "home feed"),
                    e("Shorts", "chhoti videos", "bottom", "Shorts feed"),
                    e("Subscriptions", "channel jinhe follow kiya", "bottom", "subs feed"),
                    e("You (profile)", "tum/profile", "bottom-right", "library, history, your videos")),
                "Upload: Create(+) → Video → file chuno → NEXT → title/visibility → audience → Upload. " +
                    "3 min se chhoti vertical = Short khud ban jati hai."),
            Screen("Create menu", listOf("Create a Short", "Upload a video", "Go live"),
                listOf(
                    e("Create a Short", "Short banao", "center", "Shorts camera"),
                    e("Upload a video", "video upload", "center", "gallery picker"),
                    e("Go live", "live jao", "center", "live setup")),
                "Gallery se video chuno, NEXT dabao."),
            Screen("Upload details", listOf("Add a title", "Visibility", "Next"),
                listOf(
                    e("Title field", "unwaan", "top", "title likho (100 harf)"),
                    e("Description", "tafseel", "middle", "description/SEO"),
                    e("Visibility", "kis ko dikhe", "middle", "Public/Unlisted/Private"),
                    e("Next", "agay", "bottom-right", "audience screen")),
                "Title+description khud likho, visibility default Public."),
            Screen("Audience", listOf("made for kids", "Upload video"),
                listOf(
                    e("Yes, it's made for kids", "bachon ke liye hai", "middle", "kids audience"),
                    e("No, it's not made for kids", "bachon ke liye nahi", "middle", "aam audience"),
                    e("Upload video", "upload karo", "bottom", "publish")),
                "Default: No (not made for kids), phir Upload video."),
            Screen("Watch", listOf("Subscribe", "Share", "Download"),
                listOf(
                    e("Like/Dislike", "pasand", "below video", "like"),
                    e("Share", "baanto", "below video", "share sheet"),
                    e("Subscribe", "follow karo", "below video", "subscribe"),
                    e("Comments", "tabsaray", "below", "comments kholo")),
                "Video ke neeche actions ki patti hoti hai.")
        ), "Dialogs: 'Discard video?' = draft chhodo; copyright check upload ke baad aata hai."),

        AppMap("com.google.android.apps.youtube.creator", "YT Studio", listOf(
            Screen("Dashboard", listOf("Dashboard", "Content", "Analytics"),
                listOf(
                    e("Create (+)", "naya upload", "top", "upload flow"),
                    e("Dashboard", "jaiza", "bottom-left", "channel summary"),
                    e("Content", "videos ki list", "bottom", "videos/Shorts/live tabs"),
                    e("Analytics", "adaad", "bottom", "views/watch time"),
                    e("Community", "comments", "bottom", "comments"),
                    e("Earn", "kamai", "bottom-right", "monetization (eligible ho to)")),
                "Upload: upar Create → file → details (title/privacy) → Show more → Next → audience → Upload video."),
            Screen("Content", listOf("Videos", "Shorts", "Live"),
                listOf(
                    e("Video row ⋮", "video ke options", "right", "edit/analytics/delete"),
                    e("Filter", "chhano", "top-right", "visibility filter")),
                "Video dabao to edit screen: title, description, thumbnail, visibility.")
        ), "Note: Studio app se ratings self-certify nahi hoti."),

        AppMap("com.facebook.katana", "Facebook", listOf(
            Screen("Home feed", listOf("What's on your mind", "Home", "Watch"),
                listOf(
                    e("What's on your mind?", "post likho", "top", "composer"),
                    e("Photo/Video", "tasveer/video", "top", "gallery picker"),
                    e("Home", "ghar", "top bar", "feed"),
                    e("Watch/Video", "videos", "top bar", "video feed"),
                    e("Marketplace", "bazaar", "top bar", "buy/sell"),
                    e("Notifications (bell)", "ittila", "top-right", "notifications"),
                    e("Menu (☰/profile)", "menu", "top-right", "pages, settings, groups")),
                "Post: composer → text/photo → audience (Public) → Post (top-right). " +
                    "Page post: Menu → Pages → page chuno → Create post."),
            Screen("Composer", listOf("Create post", "Post"),
                listOf(
                    e("Audience selector", "kis ko dikhe", "top", "Public/Friends"),
                    e("Photo/video button", "media lagao", "bottom", "gallery"),
                    e("Post", "shaya karo", "top-right", "publish")),
                "Caption khud likho, Public rakho, Post dabao.")
        ), "Dialogs: 'Save as draft?' back dabane par; account quality warnings menu me."),

        AppMap("com.instagram.android", "Instagram", listOf(
            Screen("Home", listOf("Instagram", "Your story"),
                listOf(
                    e("Create (+)", "naya banao", "top-right/bottom-center", "Post/Reel/Story menu"),
                    e("Messages (paper plane)", "paigham", "top-right", "DMs"),
                    e("Home", "ghar", "bottom-left", "feed"),
                    e("Search (magnifier)", "talaash", "bottom", "explore"),
                    e("Reels", "reels", "bottom", "reels feed"),
                    e("Profile", "profile", "bottom-right", "apni posts")),
                "Reel: Create(+) → Reel → gallery (neeche-left thumbnail) → video → Next → caption → Share. " +
                    "Post: Create → Post → photo → Next → caption → Share."),
            Screen("New reel", listOf("Next", "Add audio"),
                listOf(
                    e("Gallery thumbnail", "gallery", "bottom-left", "media picker"),
                    e("Next", "agay", "bottom-right", "caption screen"),
                    e("Share", "shaya karo", "bottom", "publish")),
                "Caption+hashtags khud likho.")
        ), "Dialogs: 'Discard post?' draft; account private ho to audience sirf followers."),

        AppMap("com.zhiliaoapp.musically", "TikTok", listOf(
            Screen("For You", listOf("For You", "Following", "Profile"),
                listOf(
                    e("Following", "jinhe follow kiya", "top", "following feed"),
                    e("For You", "tumhare liye", "top", "main feed"),
                    e("Search", "talaash", "top-right", "search"),
                    e("Home", "ghar", "bottom-left", "feed"),
                    e("Discover/Shop", "dhoondo/dukaan", "bottom", "discover"),
                    e("Create (+)", "video banao", "bottom-center", "camera/upload"),
                    e("Inbox", "paigham", "bottom", "notifications/DM"),
                    e("Profile", "profile", "bottom-right", "apni videos")),
                "Upload: (+) → Upload (neeche-right) → video chuno → Next → caption/hashtags, " +
                    "Who can watch = Everyone → Post."),
            Screen("Post screen", listOf("Who can watch", "Post"),
                listOf(
                    e("Caption field", "caption", "top", "caption+hashtags"),
                    e("Who can watch this video", "kon dekh sakta hai", "middle", "Everyone/Friends/Only me"),
                    e("Post", "shaya karo", "bottom-right", "publish")),
                "Default Everyone (Public).")
        ), "Dialogs: copyrighted sound warning; draft save back par."),

        AppMap("com.whatsapp", "WhatsApp", listOf(
            Screen("Chats", listOf("Chats", "Updates", "Calls"),
                listOf(
                    e("Search", "talaash", "top", "chat search"),
                    e("Camera", "camera", "top-right", "status camera"),
                    e("⋮ Menu", "menu", "top-right", "New group, Settings"),
                    e("Chats", "gupshup", "bottom/top tabs", "chat list"),
                    e("Updates", "status", "tabs", "status/channels"),
                    e("Communities", "groups", "tabs", "communities"),
                    e("Calls", "calls", "tabs", "call log"),
                    e("New chat (green bubble)", "nayi chat", "bottom-right", "contacts")),
                "Message: chat kholo → neeche type box → send (green teer). " +
                    "Media: 📎 attach → Gallery/Document → bhejo. Voice note: mic dabaye rakho."),
            Screen("Chat", listOf("Message", "Type a message"),
                listOf(
                    e("Attach (📎)", "file lagao", "bottom", "gallery/camera/document/location"),
                    e("Camera", "tasveer", "bottom", "camera"),
                    e("Mic/Send", "bolo/bhejo", "bottom-right", "voice note ya send")),
                "Kisi ko message bhejna confirmation wala kaam hai.")
        ), "Dialogs: 'Delete for everyone?' message delete par; backup prompt kabhi kabhi."),

        AppMap("com.daraz.android", "Daraz", listOf(
            Screen("Home", listOf("Daraz", "Categories", "Cart"),
                listOf(
                    e("Search bar", "talaash", "top", "product search"),
                    e("Categories", "qismein", "bottom", "category list"),
                    e("Cart", "tokri", "bottom", "cart"),
                    e("Account", "khata", "bottom-right", "orders, address"),
                    e("Home", "ghar", "bottom-left", "deals feed")),
                "Order: product → Buy Now/Add to Cart → checkout → address → payment (COD) → Place Order. " +
                    "Paisay wala step = user confirmation lazmi."),
            Screen("Product", listOf("Add to Cart", "Buy Now"),
                listOf(
                    e("Add to Cart", "tokri me dalo", "bottom", "cart"),
                    e("Buy Now", "abhi khareedo", "bottom-right", "checkout"),
                    e("Chat (seller)", "bechne wale se baat", "bottom-left", "seller chat")),
                "Price/delivery pehle parho, phir faisla.")
        ), "Dialogs: voucher popup; login OTP mang sakta hai — OTP kabhi share nahi."),

        AppMap("com.google.android.gm", "Gmail", listOf(
            Screen("Inbox", listOf("Search in mail", "Compose", "Primary"),
                listOf(
                    e("Search in mail", "mail talaash", "top", "search"),
                    e("☰ Menu", "menu", "top-left", "labels: Sent, Drafts, Spam"),
                    e("Compose (pencil)", "naya mail", "bottom-right", "compose"),
                    e("Mail (bottom tab)", "mail", "bottom-left", "inbox"),
                    e("Meet", "video call", "bottom-right", "meet")),
                "Mail bhejna: Compose → To → Subject → body → Send (top-right teer). " +
                    "Bhejna confirmation wala kaam hai."),
            Screen("Compose", listOf("To", "Subject", "Compose email"),
                listOf(
                    e("To field", "kis ko", "top", "recipient"),
                    e("Subject", "unwaan", "middle", "subject"),
                    e("Attach (📎)", "file lagao", "top-right", "attachment"),
                    e("Send (➤)", "bhejo", "top-right", "send")),
                "Draft khud save hota hai.")
        ), "Dialogs: 'Discard draft?' back par."),

        AppMap("com.android.chrome", "Chrome", listOf(
            Screen("Browser", listOf("Search or type URL"),
                listOf(
                    e("Address bar", "pata/talaash", "top", "URL/search"),
                    e("Tabs (number box)", "tabs", "top-right", "tab list"),
                    e("⋮ Menu", "menu", "top-right", "history, downloads, settings, desktop site"),
                    e("Home", "ghar", "top-left", "new tab page")),
                "Naya tab: tabs button → + . Desktop site: ⋮ → Desktop site tick."),
            Screen("New tab", listOf("Discover", "Shortcuts"),
                listOf(
                    e("Search box", "talaash", "top", "search"),
                    e("Shortcuts", "shortcut", "middle", "saved sites")),
                "Address bar me likh kar Enter.")
        ), "Dialogs: download prompt, notification permission, save password (user ka faisla)."),

        AppMap("com.android.vending", "Play Store", listOf(
            Screen("Home", listOf("Search for apps", "Games", "Apps"),
                listOf(
                    e("Search", "talaash", "top", "app search"),
                    e("Games/Apps tabs", "games/apps", "top", "categories"),
                    e("Profile (top-right)", "profile", "top-right", "manage apps, payments"),
                    e("Books", "kitabein", "bottom", "books")),
                "Install: search → app → Install → Open. Paid app = paisay, confirmation lazmi."),
            Screen("App page", listOf("Install", "About this app"),
                listOf(
                    e("Install", "lagao", "middle", "download+install"),
                    e("Uninstall", "hatao", "middle", "remove"),
                    e("Open", "kholo", "middle", "launch")),
                "Size/rating pehle dekho.")
        ), "Dialogs: payment method, parental controls."),

        AppMap("com.android.settings", "Settings", listOf(
            Screen("Settings home", listOf("Network", "Connected devices", "Apps"),
                listOf(
                    e("Search settings", "setting talaash", "top", "search"),
                    e("Network & internet", "internet", "list", "Wi-Fi/mobile data"),
                    e("Connected devices", "jure hue aalaat", "list", "Bluetooth"),
                    e("Apps", "apps", "list", "app list/permissions"),
                    e("Notifications", "ittilaat", "list", "notification settings"),
                    e("Battery", "battery", "list", "battery usage"),
                    e("Storage", "jagah", "list", "storage"),
                    e("Accessibility", "rasai", "list (neeche)", "accessibility services"),
                    e("About phone", "phone ke baare me", "bottom", "model/version")),
                "Accessibility: Settings → Accessibility → Downloaded apps → Mahar AI. " +
                    "Restricted setting aye to: pehle popup OK → App info → ⋮ → Allow restricted settings."),
            Screen("App info", listOf("Force stop", "Uninstall", "Permissions"),
                listOf(
                    e("Permissions", "ijazatein", "middle", "permission toggles"),
                    e("Storage & cache", "jagah", "middle", "clear data"),
                    e("⋮ (top-right)", "options", "top-right", "Allow restricted settings")),
                "Uninstall/clear data = deletion, confirmation lazmi.")
        ), "OEM (Samsung/Xiaomi) me naam thode mukhtalif hote hain — search bar istemal karo."),

        AppMap("com.google.android.apps.photos", "Gallery/Photos", listOf(
            Screen("Photos", listOf("Photos", "Collections", "Search"),
                listOf(
                    e("Search", "talaash", "bottom", "photo search"),
                    e("Collections", "album", "bottom", "albums/folders"),
                    e("Profile", "profile", "top-right", "backup settings")),
                "Share: photo kholo → Share (upar teer) → app chuno. " +
                    "Mahar AI folder: Collections → On this device → Mahar AI."),
            Screen("Photo view", listOf("Share", "Edit", "Delete"),
                listOf(
                    e("Share", "baanto", "bottom", "share sheet"),
                    e("Edit", "badlo", "bottom", "editor"),
                    e("Delete (trash)", "mitao", "bottom", "delete (confirmation)")),
                "Delete hamesha confirmation se.")
        ), "Files app: Browse → Downloads/Documents; ⋮ me rename/move."),

        AppMap("com.google.android.GoogleCamera", "Camera", listOf(
            Screen("Camera", listOf("Photo", "Video", "Portrait"),
                listOf(
                    e("Shutter (bara gola)", "tasveer lo", "bottom-center", "capture"),
                    e("Gallery thumbnail", "aakhri tasveer", "bottom-left", "preview"),
                    e("Switch camera (🔄)", "camera badlo", "bottom-right", "front/back"),
                    e("Modes (Photo/Video)", "mode", "bottom", "photo/video/portrait")),
                "Video: Video mode → laal button record → dobara dabao stop. " +
                    "OEM camera me modes ke naam milte julte hain.")
        ), "Permission dialog pehli dafa aata hai."),

        AppMap("com.google.android.apps.maps", "Maps", listOf(
            Screen("Map", listOf("Search here", "Directions", "Saved"),
                listOf(
                    e("Search here", "jagah talaash", "top", "place search"),
                    e("Directions (neela teer)", "rasta", "bottom-right", "route"),
                    e("Explore", "aas paas", "bottom-left", "nearby"),
                    e("Saved", "mehfooz", "bottom", "saved places"),
                    e("Profile", "profile", "top-right", "timeline/settings")),
                "Rasta: jagah talaash → Directions → Start. Location permission user deta hai.")
        ), "Dialogs: location permission, offline maps download.")
    )

    fun appForPackage(pkg: String): AppMap? =
        APPS.firstOrNull { it.pkg == pkg }
            ?: when {
                pkg.contains("camera") -> APPS.first { it.name == "Camera" }
                pkg.contains("gallery") || pkg.contains("photos") ->
                    APPS.first { it.name == "Gallery/Photos" }
                pkg.contains("settings") -> APPS.first { it.name == "Settings" }
                pkg.contains("chrome") || pkg.contains("browser") ->
                    APPS.first { it.name == "Chrome" }
                else -> null
            }

    /** Screen signature se pehchano konsi screen hai. */
    /** Asal screens + upload/composer wali extra screens (AtlasExtra). */
    fun allScreens(app: AppMap): List<Screen> =
        app.screens + (AtlasExtra.EXTRA_SCREENS[app.name] ?: emptyList())

    fun identifyScreen(app: AppMap, screenText: String): Screen? {
        val text = screenText.lowercase()
        return allScreens(app).maxByOrNull { screen ->
            screen.signature.count { text.contains(it.lowercase()) }
        }?.takeIf { screen ->
            screen.signature.any { text.contains(it.lowercase()) }
        }
    }

    /**
     * Runtime context: abhi kis app/screen par hain + us screen ka map.
     * Sirf mutaliqa screen prompt me jati hai (tez + durust).
     */
    fun promptContext(ctx: Context): String {
        val service = MaharAccessibilityService.instance ?: return ""
        val pkg = try { service.currentPackage() } catch (e: Exception) { "" }
        if (pkg.isBlank() || pkg == ctx.packageName) return ""
        val app = appForPackage(pkg) ?: return "\nABHI SCREEN: package " +
            "$pkg (atlas me nahi hai — screen parh kar khud samjho, " +
            "tap se pehle element verify karo).\n"
        val screenText = try { service.screenText() } catch (e: Exception) { "" }
        val screen = identifyScreen(app, screenText)
        val sb = StringBuilder("\nPLATFORM ATLAS — abhi tum ")
            .append(app.name).append(" app me ho")
        if (screen != null) {
            sb.append(", screen: ").append(screen.name).append(".\n")
            sb.append("Is screen ke elements:\n")
            for (el in screen.elements) {
                sb.append("- ").append(el.label).append(" (")
                    .append(el.urdu).append(") — ").append(el.area)
                    .append(" → ").append(el.opens).append("\n")
            }
            sb.append("Rasta: ").append(screen.paths).append("\n")
        } else {
            sb.append(" (screen pehchani nahi gayi — pehle screen parho).\n")
            sb.append("App ke mashhoor rastay:\n")
            for (s in allScreens(app)) {
                sb.append("- ").append(s.name).append(": ")
                    .append(s.paths).append("\n")
            }
        }
        sb.append("Dialogs: ").append(app.dialogs).append("\n")
        val kind = AtlasExtra.composerKind(screenText)
        if (kind != "UNKNOWN") sb.append("COMPOSER PEHCHAN: ye screen ")
            .append(kind).append(" composer lagti hai — publish se pehle ")
            .append("intent gate se verify karo (poll manga tha to poll ")
            .append("composer, reel manga tha to reel editor).\n")
        learnedNote(ctx, app.name)?.let {
            sb.append("Seekha hua layout note: ").append(it).append("\n")
        }
        sb.append("QAAIDA: tap se pehle screen par expected element " +
            "verify karo. Layout map se mukhtalif mile to screen parh " +
            "kar agay barho aur note seekh lo — andaze se tap mat karo.\n")
        return sb.toString()
    }

    /** Layout mukhtalif mile to seekha note local save karo. */
    fun learnLayout(ctx: Context, appName: String, note: String) {
        try {
            ctx.getSharedPreferences("mahar_atlas", Context.MODE_PRIVATE)
                .edit().putString("note_$appName", note.take(300)).apply()
        } catch (e: Exception) { }
    }

    private fun learnedNote(ctx: Context, appName: String): String? =
        try {
            ctx.getSharedPreferences("mahar_atlas", Context.MODE_PRIVATE)
                .getString("note_$appName", null)
        } catch (e: Exception) { null }

    /** User ke hukum se platform pehchano (prompt me map bhejne ke liye). */
    fun forUserText(userText: String): String {
        val t = userText.lowercase()
        val app = APPS.firstOrNull { app ->
            t.contains(app.name.lowercase()) ||
                (app.name == "YT Studio" &&
                    (t.contains("studio") || t.contains("yt studio"))) ||
                (app.name == "YouTube" &&
                    (t.contains("youtube") || t.contains("yt "))) ||
                (app.name == "Gallery/Photos" &&
                    (t.contains("gallery") || t.contains("photos")))
        } ?: return AtlasExtra.webForText(userText)
        val sb = StringBuilder("\nPLATFORM ATLAS — ")
            .append(app.name).append(" ka map:\n")
        for (screen in allScreens(app)) {
            sb.append("Screen '").append(screen.name).append("': ")
                .append(screen.elements.joinToString(", ") {
                    it.label + " (" + it.area + ")"
                }).append(". Rasta: ").append(screen.paths).append("\n")
        }
        sb.append("Dialogs: ").append(app.dialogs).append("\n")
        sb.append(AtlasExtra.webForText(userText))
        return sb.toString()
    }
}

package os.mahar.ai

/**
 * ATLAS EXTRA — PlatformAtlas ke basic map ke upar gehra
 * UPLOAD / POST / SHARE composer map.
 *
 * Har screen: signature = us screen par asal me dikhne wale labels,
 * elements = exact English label + Roman Urdu matlab + jagah + kya khulta hai,
 * paths = numbered steps + aakhir me PUBLISHED VERIFICATION.
 *
 * QAAIDA: sirf button dabana publish nahi hota. Kaam tab mukammal
 * samjho jab verification screen par naya content asal me dikh jaye
 * (Content list, profile grid, Sent, tick marks waghera).
 * Login/password/OTP hamesha user khud dalega — agent kabhi nahi
 * mangega, kabhi type nahi karega.
 */
object AtlasExtra {

    val EXTRA_SCREENS: Map<String, List<PlatformAtlas.Screen>> = mapOf(

        // ---------------------------------------------------------- YouTube
        "YouTube" to listOf(
            PlatformAtlas.Screen(
                "Shorts editor (Create a Short)",
                listOf("Create a Short", "Add sound", "Next"),
                listOf(
                    PlatformAtlas.Element("Create a Short", "Short banao", "Create menu, center", "Shorts camera/editor"),
                    PlatformAtlas.Element("Add sound", "awaz/music lagao", "top-center", "music library"),
                    PlatformAtlas.Element("Gallery thumbnail", "gallery se video chuno", "bottom-left", "media picker"),
                    PlatformAtlas.Element("Flip / Effects / Text", "camera ulta / asar / likhai", "right side", "editor tools"),
                    PlatformAtlas.Element("Next", "agay barho", "bottom-right", "details screen: title + visibility"),
                    PlatformAtlas.Element("Done / checkmark (✓)", "ho gaya", "top-right", "clip confirm karke editor par wapas")
                ),
                "1) Create (+) bottom-center dabao. 2) 'Create a Short' chuno. " +
                    "3) Gallery thumbnail (bottom-left) se vertical video chuno ya record karo. " +
                    "4) Zaroorat ho to Add sound / Text lagao. 5) Next (bottom-right) dabao. " +
                    "VERIFY: Next ke baad title/visibility wali details screen aani chahiye; " +
                    "editor par hi ho to abhi publish nahi hua."
            ),
            PlatformAtlas.Screen(
                "Upload details (title, thumbnail, visibility)",
                listOf("Add a title", "Add a description", "Visibility", "Next"),
                listOf(
                    PlatformAtlas.Element("Add a title", "unwaan likho (lazmi)", "top, thumbnail ke neeche", "title field (100 harf tak)"),
                    PlatformAtlas.Element("Add a description", "tafseel likho", "middle", "description field, hashtags yahin"),
                    PlatformAtlas.Element("Thumbnail / pencil icon", "cover tasveer badlo", "top-left, video preview par", "thumbnail picker"),
                    PlatformAtlas.Element("Visibility", "kis ko dikhe", "middle", "Public / Unlisted / Private / Schedule"),
                    PlatformAtlas.Element("Select audience", "bachon ke liye hai ya nahi", "middle-bottom", "made for kids Yes/No"),
                    PlatformAtlas.Element("Next", "agay", "bottom-right", "audience / final upload screen")
                ),
                "1) Title khud likho (khaali title par Next aagay nahi barhta). " +
                    "2) Description + hashtags likho. 3) Visibility Public rakho jab tak user " +
                    "kuch aur na kahe. 4) Next dabao. VERIFY: audience screen aaye; " +
                    "title khaali ho to Next grey/disable dikhega."
            ),
            PlatformAtlas.Screen(
                "Visibility and schedule selector",
                listOf("Public", "Unlisted", "Private", "Schedule"),
                listOf(
                    PlatformAtlas.Element("Public", "sab ko dikhe", "list, top", "video sab ke liye shaya"),
                    PlatformAtlas.Element("Unlisted", "sirf link walon ko dikhe", "list, middle", "search/profile me nahi aati"),
                    PlatformAtlas.Element("Private", "sirf mujhe dikhe", "list, middle", "koi aur nahi dekh sakta"),
                    PlatformAtlas.Element("Schedule", "waqt tay karke shaya karo", "list, bottom", "date/time picker"),
                    PlatformAtlas.Element("Save / Done", "mehfooz karo", "top-right ya bottom", "details screen par wapas")
                ),
                "1) Visibility row dabao. 2) Aam upload ke liye Public chuno; Schedule ho to " +
                    "date/time user se confirm karo. 3) Save/Done dabao. " +
                    "VERIFY: details screen par Visibility ke neeche chuna hua lafz (masalan " +
                    "'Public') likha dikhna chahiye — andaze se mat mano."
            ),
            PlatformAtlas.Screen(
                "Community post and poll composer",
                listOf("Create post", "Add poll", "Post"),
                listOf(
                    PlatformAtlas.Element("Create post / What's on your mind", "post likho", "top", "text field"),
                    PlatformAtlas.Element("Image / Photo", "tasveer lagao", "bottom toolbar", "gallery picker"),
                    PlatformAtlas.Element("Poll / Add poll", "raaye shumari lagao", "bottom toolbar", "poll fields khulte hain"),
                    PlatformAtlas.Element("Ask a question", "sawal likho", "top field (poll me)", "poll ka sawal"),
                    PlatformAtlas.Element("Add option", "jawab ka option joro", "options ke neeche", "naya option field"),
                    PlatformAtlas.Element("Post", "shaya karo", "top-right", "community post publish")
                ),
                "1) Create (+) se Post chuno (ye option sirf eligible channels par aata hai; " +
                    "na mile to zabardasti mat dhoondo, user ko batao). 2) Text likho, ya Poll " +
                    "dabaa kar sawal + kam az kam 2 options bharo. 3) Post (top-right) dabao. " +
                    "VERIFY: channel page ke Community/Posts hisse me post abhi ke waqt ke sath " +
                    "dikhni chahiye; poll par options ke sath vote ke % aane chahiye."
            ),
            PlatformAtlas.Screen(
                "Upload progress and checks",
                listOf("Uploading", "Processing", "Checks"),
                listOf(
                    PlatformAtlas.Element("Uploading… %", "upload ho raha hai", "top banner / notification", "progress bar"),
                    PlatformAtlas.Element("Processing", "video tayyar ho rahi hai", "middle", "quality ban rahi hai, intezaar karo"),
                    PlatformAtlas.Element("Checks / Copyright", "copyright jaanch", "middle", "masla ho to yahin warning"),
                    PlatformAtlas.Element("Your videos", "meri videos", "You tab ke andar", "upload ki halat wali list")
                ),
                "1) Upload video dabane ke baad app band mat karo jab tak uploading khatam na ho. " +
                    "2) Processing ke doran video list me aa sakti hai magar quality adhoori hoti hai. " +
                    "VERIFY: 'Upload complete' ya video ka Public hona dekho; sirf % chalna " +
                    "publish hone ka saboot nahi hai."
            ),
            PlatformAtlas.Screen(
                "Published verification (Your videos / Content)",
                listOf("Your videos", "Public", "views"),
                listOf(
                    PlatformAtlas.Element("You (profile)", "tum/profile", "bottom-right", "library + Your videos"),
                    PlatformAtlas.Element("Your videos", "meri videos ki list", "middle", "sab uploads, nayi sab se upar"),
                    PlatformAtlas.Element("Public (globe icon)", "sab ko dikh rahi hai", "video title ke neeche", "visibility halat"),
                    PlatformAtlas.Element("Views / date", "kitni dafa dekhi gayi / tareekh", "video title ke neeche", "publish ka saboot"),
                    PlatformAtlas.Element("⋮ menu", "video ke options", "video row, right", "Edit / Share / Delete")
                ),
                "1) Upload ke baad You tab (bottom-right) kholo. 2) 'Your videos' me jao. " +
                    "3) Nayi video sab se upar, sahi title, Public nishan aur aaj ki tareekh/" +
                    "'just now' ke sath dikhni chahiye. 4) Video khol kar play bhi check karo. " +
                    "VERIFY: ye teeno cheezein dikhen tab hi 'publish ho gaya' bolo; " +
                    "Processing likha ho to abhi intezaar karo."
            )
        ),

        // --------------------------------------------------------- YT Studio
        "YT Studio" to listOf(
            PlatformAtlas.Screen(
                "Upload details (Studio)",
                listOf("Add details", "Title", "Description", "Next"),
                listOf(
                    PlatformAtlas.Element("Create (+) / Upload", "naya upload", "top-right ya Dashboard par", "gallery picker"),
                    PlatformAtlas.Element("Title", "unwaan", "top field", "title likho"),
                    PlatformAtlas.Element("Description", "tafseel", "middle field", "description + hashtags"),
                    PlatformAtlas.Element("Visibility / Privacy", "kis ko dikhe", "middle", "Public / Unlisted / Private"),
                    PlatformAtlas.Element("Thumbnail (pencil)", "cover badlo", "top, preview par", "custom thumbnail picker"),
                    PlatformAtlas.Element("Next", "agay", "bottom-right", "audience screen"),
                    PlatformAtlas.Element("Upload video", "upload karo", "bottom", "final publish")
                ),
                "1) Dashboard se Create (+) dabao, video chuno. 2) Title + description bharo. " +
                    "3) Visibility Public rakho. 4) Next dabao, audience me aam tor par " +
                    "'No, it's not made for kids' chuno. 5) 'Upload video' dabao. " +
                    "VERIFY: Content tab me video aani chahiye (agli screen dekho)."
            ),
            PlatformAtlas.Screen(
                "Edit video (title, thumbnail, visibility)",
                listOf("Edit video", "Save", "Visibility"),
                listOf(
                    PlatformAtlas.Element("Edit video", "video badlo", "Content list me video dabane par", "edit screen"),
                    PlatformAtlas.Element("Title field", "unwaan", "top", "title badlo"),
                    PlatformAtlas.Element("Description field", "tafseel", "middle", "description badlo"),
                    PlatformAtlas.Element("Change thumbnail", "cover tasveer badlo", "preview par pencil", "gallery se nayi tasveer"),
                    PlatformAtlas.Element("Visibility", "kis ko dikhe", "middle", "Public/Unlisted/Private badlo"),
                    PlatformAtlas.Element("Save", "mehfooz karo", "top-right", "tabdeeli lagu")
                ),
                "1) Content tab se video kholo. 2) Jo badalna hai badlo. 3) Save (top-right) " +
                    "lazmi dabao — back dabane se tabdeeli zaya ho sakti hai. " +
                    "VERIFY: Content list me naya title/thumbnail dikhna chahiye; " +
                    "na dikhe to Save nahi hua."
            ),
            PlatformAtlas.Screen(
                "Audience and monetization step",
                listOf("made for kids", "Upload video"),
                listOf(
                    PlatformAtlas.Element("Yes, it's made for kids", "bachon ke liye hai", "middle, radio option", "kids audience (comments band)"),
                    PlatformAtlas.Element("No, it's not made for kids", "bachon ke liye nahi", "middle, radio option", "aam audience"),
                    PlatformAtlas.Element("Age restriction", "umar ki pabandi", "middle-bottom", "18+ wala option"),
                    PlatformAtlas.Element("Upload video", "shaya karo", "bottom", "publish shuru")
                ),
                "1) Aam content ke liye 'No, it's not made for kids' chuno. " +
                    "2) Age restriction sirf tab jab content waqai 18+ ho. " +
                    "3) Upload video dabao. VERIFY: uploading ka ishara aaye, phir " +
                    "Content tab me video dikhe."
            ),
            PlatformAtlas.Screen(
                "Comments and community replies",
                listOf("Comments", "Reply", "Published"),
                listOf(
                    PlatformAtlas.Element("Comments tab", "tabsaray", "bottom bar", "comments ki list"),
                    PlatformAtlas.Element("Published / Held for review", "shaya / jaanch me ruke", "top tabs", "comment ki halat"),
                    PlatformAtlas.Element("Reply", "jawab do", "comment ke neeche", "reply field"),
                    PlatformAtlas.Element("Heart / Like", "pasand", "comment ke right", "comment ko heart/like")
                ),
                "1) Community/Comments tab kholo. 2) Comment dabaa kar Reply likho, send dabao. " +
                    "VERIFY: tumhara jawab usi comment ke neeche channel ke naam ke sath " +
                    "dikhna chahiye; 'Held for review' me gaya ho to publish nahi samjho."
            ),
            PlatformAtlas.Screen(
                "Published verification (Content list)",
                listOf("Content", "Videos", "Shorts", "Public"),
                listOf(
                    PlatformAtlas.Element("Content", "videos ki list", "bottom bar", "Videos / Shorts / Live tabs"),
                    PlatformAtlas.Element("Videos tab", "lambi videos", "top tabs", "aam uploads"),
                    PlatformAtlas.Element("Shorts tab", "chhoti videos", "top tabs", "Shorts uploads"),
                    PlatformAtlas.Element("Public / Private icon", "kis ko dikh rahi hai", "video row me", "visibility halat"),
                    PlatformAtlas.Element("Views / Comments / Likes", "adaad", "video row ke neeche", "publish ke baad ke number")
                ),
                "1) Upload ke baad Content tab kholo, sahi tab (Videos ya Shorts) chuno. " +
                    "2) Nayi video upar, sahi title aur Public nishan ke sath dikhni chahiye. " +
                    "3) Video khol kar date/views dekho. VERIFY: list me na mile to " +
                    "upload adhoora hai — Dashboard ke uploading ishare ko dobara check karo, " +
                    "dobara upload karne se pehle duplicate ka khayal rakho."
            )
        ),

        // ---------------------------------------------------------- Facebook
        "Facebook" to listOf(
            PlatformAtlas.Screen(
                "Create post composer",
                listOf("Create post", "What's on your mind?", "Post"),
                listOf(
                    PlatformAtlas.Element("What's on your mind?", "kya soch rahe ho — post likho", "top, profile tasveer ke sath", "composer khulta hai"),
                    PlatformAtlas.Element("Audience selector (Public/Friends)", "kis ko dikhe", "naam ke neeche, top", "Public / Friends / Only me"),
                    PlatformAtlas.Element("Photo/video", "tasveer/video lagao", "bottom list, sabz icon", "gallery picker"),
                    PlatformAtlas.Element("Tag people", "logon ko tag karo", "bottom list", "dost chuno"),
                    PlatformAtlas.Element("Feeling/activity", "ehsaas/sargarmi", "bottom list", "feeling chuno"),
                    PlatformAtlas.Element("Check in", "jagah batao", "bottom list", "location chuno"),
                    PlatformAtlas.Element("Post", "shaya karo", "top-right, neela button", "publish")
                ),
                "1) 'What's on your mind?' dabao. 2) Audience Public rakho (Page par ho to " +
                    "Page ke naam se post hogi — upar naam parh kar confirm karo). " +
                    "3) Caption likho, chaho to Photo/video lagao. 4) Post (top-right) dabao. " +
                    "VERIFY: profile/Page timeline par post 'Just now' ke sath dikhni chahiye."
            ),
            PlatformAtlas.Screen(
                "Poll composer (post / group)",
                listOf("Poll", "Add poll options", "Post"),
                listOf(
                    PlatformAtlas.Element("Poll", "raaye shumari", "composer ki bottom list", "poll fields khulte hain"),
                    PlatformAtlas.Element("Ask a question…", "sawal likho", "top field", "poll ka sawal"),
                    PlatformAtlas.Element("Option 1 / Option 2", "pehla / dusra jawab", "sawal ke neeche fields", "jawab ke options"),
                    PlatformAtlas.Element("Add option", "ek aur jawab joro", "options ke neeche", "naya option field"),
                    PlatformAtlas.Element("Allow people to add options", "logon ko option jorne do", "toggle, middle", "khula poll"),
                    PlatformAtlas.Element("Post", "shaya karo", "top-right", "poll publish")
                ),
                "1) Composer me Poll chuno (khaas tor par Groups me milta hai). " +
                    "2) Sawal likho, kam az kam 2 options bharo. 3) Post dabao. " +
                    "VERIFY: post par options vote karne ke qabil dikhen aur vote ke baad " +
                    "% / votes ki tadaad aaye — sirf fields dikhna publish nahi hai."
            ),
            PlatformAtlas.Screen(
                "Photo/video upload editor",
                listOf("Add caption", "Next", "Post"),
                listOf(
                    PlatformAtlas.Element("Gallery grid / Recents", "tasveerein chuno", "full screen grid", "media select"),
                    PlatformAtlas.Element("Add caption… / Say something about this…", "caption likho", "top ya media ke upar", "caption field"),
                    PlatformAtlas.Element("Edit (wand/crop)", "tasveer theek karo", "media par", "crop/filter/text"),
                    PlatformAtlas.Element("Album", "album chuno", "middle", "kis album me jaye"),
                    PlatformAtlas.Element("Audience selector", "kis ko dikhe", "top, naam ke neeche", "Public/Friends"),
                    PlatformAtlas.Element("Next / Post", "agay / shaya karo", "top-right", "final composer ya publish")
                ),
                "1) Photo/video se media chuno. 2) Caption likho. 3) Audience Public rakho. " +
                    "4) Next aaye to dabao, phir Post dabao. VERIFY: timeline par tasveer/" +
                    "video caption ke sath 'Just now' par dikhe; video ho to processing ke " +
                    "baad play karke bhi dekho."
            ),
            PlatformAtlas.Screen(
                "Create reel composer",
                listOf("Create reel", "Next", "Share now"),
                listOf(
                    PlatformAtlas.Element("Create reel", "reel banao", "Create (+) menu / Reels tab", "reel camera"),
                    PlatformAtlas.Element("Gallery thumbnail", "gallery se video", "bottom-left", "media picker"),
                    PlatformAtlas.Element("Add music / Audio", "music lagao", "left/top tools", "music library"),
                    PlatformAtlas.Element("Text / Effects / Stickers", "likhai / asar / sticker", "right side tools", "editor"),
                    PlatformAtlas.Element("Next", "agay", "bottom-right", "caption screen"),
                    PlatformAtlas.Element("Describe your reel…", "reel ki tafseel/caption", "caption screen, top", "caption + hashtags"),
                    PlatformAtlas.Element("Share now", "abhi shaya karo", "bottom", "reel publish")
                ),
                "1) Create reel kholo, gallery se vertical video chuno. 2) Next dabao. " +
                    "3) Caption + hashtags likho, audience Public rakho. 4) 'Share now' dabao. " +
                    "VERIFY: profile/Page ke Reels hisse me nayi reel dikhni chahiye; " +
                    "uploading ka ishara khatam hone tak intezaar karo."
            ),
            PlatformAtlas.Screen(
                "Story composer",
                listOf("Create story", "Your story", "Share to story"),
                listOf(
                    PlatformAtlas.Element("Create story / Add to story (+)", "story lagao", "feed ke upar, left", "story camera"),
                    PlatformAtlas.Element("Gallery thumbnail", "gallery se tasveer/video", "bottom-left", "media picker"),
                    PlatformAtlas.Element("Text / Music / Stickers", "likhai / music / sticker", "top tools", "story editor"),
                    PlatformAtlas.Element("Your story", "meri story", "bottom-left option", "sab doston ko dikhe"),
                    PlatformAtlas.Element("Share to story / Share now", "story shaya karo", "bottom-right", "publish")
                ),
                "1) 'Create story' dabao, media chuno. 2) Text/music lagana ho to lagao. " +
                    "3) 'Your story' chuna hua confirm karo. 4) Share dabao. " +
                    "VERIFY: feed ke upar apni story ka gola (ring) rangin dikhna chahiye " +
                    "aur kholne par wahi media chale."
            ),
            PlatformAtlas.Screen(
                "Live setup",
                listOf("Go live", "Add a title", "Live"),
                listOf(
                    PlatformAtlas.Element("Go live / Live video", "live jao", "composer list / Create menu", "live setup screen"),
                    PlatformAtlas.Element("Add a title…", "live ka unwaan", "top field", "title likho"),
                    PlatformAtlas.Element("Audience selector", "kis ko dikhe", "top, naam ke neeche", "Public/Friends"),
                    PlatformAtlas.Element("Go live (neela button)", "live shuru karo", "bottom", "broadcast shuru"),
                    PlatformAtlas.Element("Finish / End live", "live khatam karo", "live ke doran bottom", "broadcast band")
                ),
                "1) Go live kholo, title likho, audience Public rakho. 2) Camera/mic " +
                    "permission user dega. 3) 'Go live' dabao — ye foran sab ko dikhta hai, " +
                    "user ki marzi confirm karo. VERIFY: screen par LIVE ka laal nishan aur " +
                    "dekhne walon ki tadaad aani chahiye; countdown hi chale to abhi live nahi."
            ),
            PlatformAtlas.Screen(
                "Published verification (profile / Page timeline)",
                listOf("Just now", "Like", "Comment", "Share"),
                listOf(
                    PlatformAtlas.Element("Profile / Page naam", "apni profile ya Page", "top", "timeline"),
                    PlatformAtlas.Element("Just now / time stamp", "abhi shaya hua", "post ke naam ke neeche", "waqt ka saboot"),
                    PlatformAtlas.Element("Public (globe icon)", "sab ko dikh rahi hai", "waqt ke sath", "audience halat"),
                    PlatformAtlas.Element("Like / Comment / Share", "pasand / tabsara / baanto", "post ke neeche patti", "post zinda hai"),
                    PlatformAtlas.Element("View post", "post kholo", "notification se", "seedha post par")
                ),
                "1) Post ke baad apni profile ya Page ki timeline kholo (refresh karo). " +
                    "2) Nayi post sab se upar, 'Just now', sahi caption/media aur Public " +
                    "globe ke sath dikhni chahiye. VERIFY: ye na dikhe to post draft/" +
                    "processing me ho sakti hai — dobara post karne se pehle notifications " +
                    "aur timeline dobara check karo taake duplicate na bane."
            )
        ),

        // --------------------------------------------------------- Instagram
        "Instagram" to listOf(
            PlatformAtlas.Screen(
                "New post picker",
                listOf("New post", "Gallery", "Next"),
                listOf(
                    PlatformAtlas.Element("Create (+)", "naya banao", "bottom-center ya top-right", "Post / Reel / Story menu"),
                    PlatformAtlas.Element("Post", "tasveer wali post", "Create menu", "gallery picker"),
                    PlatformAtlas.Element("Gallery / Recents dropdown", "album chuno", "top-left", "folder badlo"),
                    PlatformAtlas.Element("Select multiple (stack icon)", "kai tasveerein ek sath", "middle-right", "carousel select"),
                    PlatformAtlas.Element("Camera icon", "abhi tasveer lo", "top-right", "camera"),
                    PlatformAtlas.Element("Next", "agay", "top-right, neela", "edit screen")
                ),
                "1) Create (+) dabao, Post chuno. 2) Gallery se tasveer/video chuno " +
                    "(carousel ke liye Select multiple). 3) Next (top-right) dabao. " +
                    "VERIFY: edit/filter screen aani chahiye; picker par hi ho to " +
                    "media select nahi hua."
            ),
            PlatformAtlas.Screen(
                "Edit and filter",
                listOf("Filter", "Edit", "Next"),
                listOf(
                    PlatformAtlas.Element("Filter", "rang ka asar", "bottom tabs", "filter list"),
                    PlatformAtlas.Element("Edit", "theek karo", "bottom tabs", "crop/brightness waghera"),
                    PlatformAtlas.Element("Crop / aspect ratio icon", "size kaato", "bottom-left", "1:1 / 4:5 / asal size"),
                    PlatformAtlas.Element("Next", "agay", "top-right", "caption screen")
                ),
                "1) Crop sahi rakho (4:5 portrait zyada jagah leta hai). " +
                    "2) Filter lagana ho to halka rakho. 3) Next dabao. " +
                    "VERIFY: caption wali 'New post' screen aani chahiye jahan " +
                    "'Write a caption' dikhe."
            ),
            PlatformAtlas.Screen(
                "New post caption and share",
                listOf("New post", "Write a caption", "Share"),
                listOf(
                    PlatformAtlas.Element("Write a caption…", "caption likho", "top, thumbnail ke sath", "caption + hashtags"),
                    PlatformAtlas.Element("Tag people", "logon ko tag karo", "list, middle", "tasveer par tag"),
                    PlatformAtlas.Element("Add location", "jagah joro", "list, middle", "location search"),
                    PlatformAtlas.Element("Add music", "music lagao", "list, middle", "music library"),
                    PlatformAtlas.Element("Also share to Facebook", "Facebook par bhi bhejo", "list, toggle", "cross-post"),
                    PlatformAtlas.Element("Advanced settings", "gehri settings", "list, bottom", "comments/likes band karna"),
                    PlatformAtlas.Element("Share", "shaya karo", "bottom, neela button", "publish")
                ),
                "1) Caption + hashtags khud likho. 2) Tag/location zaroorat par. " +
                    "3) Share (bottom) dabao. VERIFY: profile grid me nayi post sab se " +
                    "pehle khane me dikhni chahiye; uploading ka % chale to intezaar karo."
            ),
            PlatformAtlas.Screen(
                "New reel editor and caption",
                listOf("New reel", "Add audio", "Next", "Share"),
                listOf(
                    PlatformAtlas.Element("Reel", "reel banao", "Create (+) menu", "reel camera"),
                    PlatformAtlas.Element("Gallery thumbnail", "gallery se video", "bottom-left", "media picker"),
                    PlatformAtlas.Element("Add audio", "awaz/music lagao", "top ya left tools", "music library"),
                    PlatformAtlas.Element("Effects / Text / Stickers", "asar / likhai / sticker", "right side tools", "editor"),
                    PlatformAtlas.Element("Next", "agay", "bottom-right", "caption screen"),
                    PlatformAtlas.Element("Write a caption…", "caption likho", "caption screen, top", "caption + hashtags"),
                    PlatformAtlas.Element("Edit cover", "cover tasveer chuno", "caption screen, thumbnail par", "cover picker"),
                    PlatformAtlas.Element("Share", "shaya karo", "bottom", "reel publish")
                ),
                "1) Create (+) → Reel, gallery se vertical video chuno. 2) Add audio/" +
                    "text zaroorat par. 3) Next dabao, caption likho, cover check karo. " +
                    "4) Share dabao. VERIFY: profile ke Reels tab aur grid me reel " +
                    "views ke sath dikhni chahiye."
            ),
            PlatformAtlas.Screen(
                "Story composer (poll sticker samait)",
                listOf("Your story", "Close Friends", "Send to"),
                listOf(
                    PlatformAtlas.Element("Story / Your story (+)", "story lagao", "home ke upar left, ya Create menu", "story camera"),
                    PlatformAtlas.Element("Gallery thumbnail", "gallery se media", "bottom-left", "media picker"),
                    PlatformAtlas.Element("Text (Aa) / Music / Stickers", "likhai / music / sticker", "top tools", "editor"),
                    PlatformAtlas.Element("Poll sticker", "raaye wala sticker", "sticker tray", "sawal + do jawab (Yes/No badal sakte ho)"),
                    PlatformAtlas.Element("Question sticker", "sawal wala sticker", "sticker tray", "log jawab bhejte hain"),
                    PlatformAtlas.Element("Your story", "meri story, sab followers", "bottom-left", "audience"),
                    PlatformAtlas.Element("Close Friends", "khaas dost", "bottom, sabz", "sirf close friends"),
                    PlatformAtlas.Element("Send to → Share", "bhejo / shaya karo", "bottom-right", "publish")
                ),
                "1) Story kholo, media chuno. 2) Poll sticker lagao to sawal aur dono " +
                    "jawab bharo. 3) 'Your story' chuno (Close Friends sirf user kahe to). " +
                    "4) Share dabao. VERIFY: home par apni story ka rangin gola dikhe " +
                    "aur kholne par wahi story chale; viewers story khol kar neeche " +
                    "'Seen by' se check hote hain."
            ),
            PlatformAtlas.Screen(
                "Published verification (profile grid)",
                listOf("posts", "followers", "following"),
                listOf(
                    PlatformAtlas.Element("Profile (bottom-right)", "apni profile", "bottom-right", "grid + Reels tab"),
                    PlatformAtlas.Element("Posts / followers / following", "poston/followers ki tadaad", "profile ke upar", "account halat"),
                    PlatformAtlas.Element("Grid (pehla khana)", "nayi post", "profile, middle", "sab se nayi post upar-left"),
                    PlatformAtlas.Element("Reels tab", "reels ki list", "grid ke upar tabs", "reel + views"),
                    PlatformAtlas.Element("Caption / time (just now)", "caption aur waqt", "post kholne par neeche", "publish ka saboot")
                ),
                "1) Share ke baad Profile (bottom-right) kholo, neeche kheench kar refresh karo. " +
                    "2) Nayi post/reel grid ke pehle khane me, caption aur 'just now' ke sath " +
                    "dikhni chahiye. VERIFY: na dikhe to uploading adhoori ho sakti hai — " +
                    "dobara share karne se pehle profile aur notifications check karo."
            )
        ),

        // ------------------------------------------------------------ TikTok
        "TikTok" to listOf(
            PlatformAtlas.Screen(
                "Create camera and upload picker",
                listOf("Upload", "Effects", "Sounds"),
                listOf(
                    PlatformAtlas.Element("Create (+)", "video banao", "bottom-center, rangin +", "camera screen"),
                    PlatformAtlas.Element("Upload", "gallery se video uthao", "camera screen, bottom-right", "gallery picker"),
                    PlatformAtlas.Element("60s / 10m / Photo modes", "video ki lambai / photo mode", "bottom, mode patti", "recording mode"),
                    PlatformAtlas.Element("Add sound / Sounds", "music lagao", "top-center", "sound library"),
                    PlatformAtlas.Element("Effects", "asar", "bottom-left tools", "effects tray"),
                    PlatformAtlas.Element("Flip / Speed / Timer", "camera ulta / raftaar / timer", "right side tools", "camera tools")
                ),
                "1) (+) bottom-center dabao. 2) Tayyar video ho to 'Upload' (bottom-right) " +
                    "se gallery se chuno. 3) Video select karke Next dabao. " +
                    "VERIFY: editor screen aani chahiye jahan Text/Stickers tools dikhen."
            ),
            PlatformAtlas.Screen(
                "Video editor",
                listOf("Add sound", "Text", "Stickers", "Next"),
                listOf(
                    PlatformAtlas.Element("Add sound", "awaz/music lagao", "top-center", "sound library"),
                    PlatformAtlas.Element("Text", "likhai lagao", "right side tools", "text editor"),
                    PlatformAtlas.Element("Stickers", "sticker lagao", "right side tools", "sticker tray (poll sticker bhi yahin)"),
                    PlatformAtlas.Element("Effects / Filters", "asar / rang", "right side tools", "effects/filters"),
                    PlatformAtlas.Element("Voiceover / Voice effects", "apni awaz / awaz badlo", "right side tools", "voice tools"),
                    PlatformAtlas.Element("Next", "agay", "bottom-right, laal", "post screen")
                ),
                "1) Text/sticker/music zaroorat par lagao (poll sticker ho to sawal + " +
                    "jawab bharo). 2) Next (bottom-right) dabao. VERIFY: 'Post' wali " +
                    "screen aaye jahan description aur 'Who can watch' dikhe."
            ),
            PlatformAtlas.Screen(
                "Post composer (description, audience)",
                listOf("Add description", "Who can watch this video", "Post"),
                listOf(
                    PlatformAtlas.Element("Add description…", "caption likho", "top field", "caption + #hashtags + @mention"),
                    PlatformAtlas.Element("Hashtags / Mention buttons", "hashtag / tag joro", "caption ke neeche", "quick insert"),
                    PlatformAtlas.Element("Select cover", "cover tasveer chuno", "top-right thumbnail", "cover picker"),
                    PlatformAtlas.Element("Who can watch this video", "kon dekh sakta hai", "middle row", "Everyone / Friends / Only me"),
                    PlatformAtlas.Element("Allow comments", "tabsaray ki ijazat", "toggle, middle", "comments on/off"),
                    PlatformAtlas.Element("Allow Duet / Stitch", "duet/stitch ki ijazat", "toggles, middle", "dusre tumhari video istemal kar saken"),
                    PlatformAtlas.Element("Drafts", "draft mehfooz karo", "bottom-left", "baghair publish save"),
                    PlatformAtlas.Element("Post", "shaya karo", "bottom-right, laal button", "publish")
                ),
                "1) Description + hashtags khud likho. 2) 'Who can watch' = Everyone rakho " +
                    "(Only me ho to video kisi ko nahi dikhegi). 3) Cover check karo. " +
                    "4) Post (bottom-right) dabao — Drafts dabane se publish nahi hota. " +
                    "VERIFY: Profile ki videos me nayi video dikhni chahiye."
            ),
            PlatformAtlas.Screen(
                "Photo mode post",
                listOf("Add description", "Post", "Photo"),
                listOf(
                    PlatformAtlas.Element("Photo mode", "tasveeron wali post", "camera mode patti", "photo picker"),
                    PlatformAtlas.Element("Add description…", "caption likho", "top field", "caption + hashtags"),
                    PlatformAtlas.Element("Who can watch this post", "kon dekh sakta hai", "middle row", "Everyone/Friends/Only me"),
                    PlatformAtlas.Element("Post", "shaya karo", "bottom-right", "publish")
                ),
                "1) (+) → Photo mode → tasveerein chuno. 2) Caption likho, audience " +
                    "Everyone rakho. 3) Post dabao. VERIFY: Profile grid me photo post " +
                    "dikhni chahiye aur kholne par caption nazar aaye."
            ),
            PlatformAtlas.Screen(
                "LIVE setup",
                listOf("LIVE", "Add a title", "Go LIVE"),
                listOf(
                    PlatformAtlas.Element("LIVE", "live mode", "camera mode patti", "live setup"),
                    PlatformAtlas.Element("Add a title", "live ka unwaan", "top field", "title likho"),
                    PlatformAtlas.Element("Cover / Topic", "cover / mauzu", "middle", "live ki pehchan"),
                    PlatformAtlas.Element("Go LIVE", "live shuru karo", "bottom, laal button", "broadcast shuru")
                ),
                "1) (+) → LIVE mode. 2) Title likho. 3) 'Go LIVE' dabao — ye foran " +
                    "public hota hai, user ki marzi confirm karo (LIVE har account par " +
                    "available nahi hota). VERIFY: screen par LIVE nishan aur viewers " +
                    "ki tadaad aani chahiye."
            ),
            PlatformAtlas.Screen(
                "Published verification (profile videos)",
                listOf("Profile", "Following", "Followers", "Likes"),
                listOf(
                    PlatformAtlas.Element("Profile", "apni profile", "bottom-right", "videos grid"),
                    PlatformAtlas.Element("Following / Followers / Likes", "adaad", "profile ke upar", "account halat"),
                    PlatformAtlas.Element("Videos grid (pehla khana)", "nayi video", "profile, middle", "views ke sath thumbnail"),
                    PlatformAtlas.Element("Views count", "kitni dafa dekhi gayi", "thumbnail par", "publish ka saboot"),
                    PlatformAtlas.Element("Drafts folder", "adhoori videos", "grid ka pehla khana (ho to)", "publish NAHI hui videos")
                ),
                "1) Post ke baad Profile (bottom-right) kholo, refresh karo. " +
                    "2) Nayi video grid me views count ke sath dikhni chahiye, kholne par " +
                    "caption sahi ho. 3) Video sirf Drafts me mile to publish nahi hui. " +
                    "VERIFY: 'Uploading/Processing' ka ishara khatam hone ke baad hi " +
                    "publish mukammal bolo."
            )
        ),

        // ---------------------------------------------------------- WhatsApp
        "WhatsApp" to listOf(
            PlatformAtlas.Screen(
                "Attach sheet (share composer)",
                listOf("Gallery", "Document", "Poll"),
                listOf(
                    PlatformAtlas.Element("Attach (paperclip)", "file/media lagao", "chat ke neeche, type box me", "attach sheet"),
                    PlatformAtlas.Element("Gallery", "tasveer/video", "attach sheet, pehla gola", "media picker"),
                    PlatformAtlas.Element("Camera", "abhi tasveer lo", "attach sheet", "camera"),
                    PlatformAtlas.Element("Document", "file/dastaveez", "attach sheet", "file picker"),
                    PlatformAtlas.Element("Audio", "awaz wali file", "attach sheet", "audio picker"),
                    PlatformAtlas.Element("Location", "jagah bhejo", "attach sheet", "location picker"),
                    PlatformAtlas.Element("Contact", "rabta number bhejo", "attach sheet", "contact picker"),
                    PlatformAtlas.Element("Poll", "raaye shumari", "attach sheet", "poll composer")
                ),
                "1) Sahi chat kholo (upar naam parh kar confirm karo). 2) Paperclip dabao. " +
                    "3) Jo bhejna hai chuno. VERIFY: bhejne se pehle preview/caption screen " +
                    "par recipient ka naam dobara parho — galat chat me bhejna wapas mushkil hai."
            ),
            PlatformAtlas.Screen(
                "Poll composer",
                listOf("Create poll", "Question", "Options"),
                listOf(
                    PlatformAtlas.Element("Create poll", "poll banao", "screen ka unwaan", "poll form"),
                    PlatformAtlas.Element("Question", "sawal likho", "top field", "poll ka sawal"),
                    PlatformAtlas.Element("Options (+ Add)", "jawab ke options", "sawal ke neeche fields", "har option alag field"),
                    PlatformAtlas.Element("Add option / + ", "ek aur jawab joro", "options ke neeche", "naya field"),
                    PlatformAtlas.Element("Allow multiple answers", "kai jawab chunne do", "toggle, bottom", "ek se zyada vote"),
                    PlatformAtlas.Element("Send (green arrow)", "bhejo", "bottom-right, sabz gola", "poll chat me jata hai")
                ),
                "1) Attach → Poll. 2) Sawal likho, kam az kam 2 options bharo. " +
                    "3) Multiple answers sirf zaroorat par on karo. 4) Send dabao. " +
                    "VERIFY: chat me poll sawal + options vote karne ke qabil dikhen; " +
                    "vote ke baad % aur 'View votes' aana chahiye."
            ),
            PlatformAtlas.Screen(
                "Media caption and send",
                listOf("Add a caption", "Send"),
                listOf(
                    PlatformAtlas.Element("Recipient name", "kis ko ja raha hai", "top bar", "confirm karo"),
                    PlatformAtlas.Element("Add a caption…", "caption likho", "bottom field", "media ke sath text"),
                    PlatformAtlas.Element("Crop / Text / Draw tools", "kaato / likho / banao", "top tools", "media edit"),
                    PlatformAtlas.Element("View once (1 in circle)", "sirf ek dafa dikhe", "caption field ke sath", "ek-baar wala media"),
                    PlatformAtlas.Element("Send (green arrow)", "bhejo", "bottom-right", "media jata hai")
                ),
                "1) Upar recipient ka naam confirm karo. 2) Caption likho. " +
                    "3) Send dabao. VERIFY: chat me media caption ke sath aaye aur " +
                    "tick marks banein (ek tick = gaya, do tick = pohncha)."
            ),
            PlatformAtlas.Screen(
                "Status composer",
                listOf("My status", "Status privacy", "Send"),
                listOf(
                    PlatformAtlas.Element("Updates tab", "status wali jagah", "bottom bar", "status list"),
                    PlatformAtlas.Element("My status / + ", "meri status lagao", "top-left", "camera/gallery"),
                    PlatformAtlas.Element("Add a caption…", "caption likho", "bottom field", "status text"),
                    PlatformAtlas.Element("Status privacy / My contacts", "kis ko dikhe", "bottom-left", "My contacts / contacts except / only share with"),
                    PlatformAtlas.Element("Send (green arrow)", "shaya karo", "bottom-right", "status lagti hai")
                ),
                "1) Updates tab → My status (+). 2) Media/text chuno, caption likho. " +
                    "3) Status privacy check karo (aam tor par My contacts). 4) Send dabao. " +
                    "VERIFY: Updates me 'My status' ke gird rangin gola aur waqt dikhe; " +
                    "kholne par neeche eye icon se viewers ki tadaad milti hai."
            ),
            PlatformAtlas.Screen(
                "Channel update composer",
                listOf("Updates", "Channels", "Send"),
                listOf(
                    PlatformAtlas.Element("Channels", "channels ki list", "Updates tab, neeche", "channel chuno"),
                    PlatformAtlas.Element("Type a message / Update field", "channel post likho", "channel ke neeche (admin ho to)", "post field"),
                    PlatformAtlas.Element("Attach (paperclip)", "media lagao", "field ke sath", "gallery/document/poll"),
                    PlatformAtlas.Element("Send (green arrow)", "shaya karo", "bottom-right", "channel update jata hai")
                ),
                "1) Updates → apna Channel kholo (admin hona lazmi hai, warna likhne " +
                    "ka field nahi milega). 2) Post likho/media lagao. 3) Send dabao. " +
                    "VERIFY: channel me nayi post waqt ke sath dikhe aur reactions/" +
                    "views ka ishara aaye."
            ),
            PlatformAtlas.Screen(
                "Published verification (ticks and views)",
                listOf("Delivered", "Read", "Seen by"),
                listOf(
                    PlatformAtlas.Element("Single grey tick (✓)", "message gaya (server tak)", "message ke neeche right", "bheja gaya"),
                    PlatformAtlas.Element("Double grey ticks (✓✓)", "pohnch gaya", "message ke neeche right", "delivered"),
                    PlatformAtlas.Element("Double blue ticks", "parh liya gaya", "message ke neeche right", "read"),
                    PlatformAtlas.Element("Clock icon", "abhi gaya nahi, intezaar", "message ke neeche", "internet/masla"),
                    PlatformAtlas.Element("Seen by / eye icon", "status kis kis ne dekhi", "apni status kholne par bottom", "viewers list")
                ),
                "1) Bhejne ke baad usi chat me message dekho. 2) Ek tick = gaya, " +
                    "do grey tick = pohncha, do neelay tick = parha gaya. " +
                    "3) Ghari (clock) ka nishan ho to message abhi nahi gaya — internet " +
                    "check karo, dobara mat bhejo. VERIFY: tick ki halat parh kar hi " +
                    "'pohnch gaya' bolo; status ke liye eye icon par viewers gino."
            )
        ),

        // ------------------------------------------------------------- Daraz
        "Daraz" to listOf(
            PlatformAtlas.Screen(
                "Product share sheet",
                listOf("Share", "Copy link", "WhatsApp"),
                listOf(
                    PlatformAtlas.Element("Share (arrow icon)", "product baanto", "product page, top-right", "share sheet"),
                    PlatformAtlas.Element("Copy link", "link naqal karo", "share sheet", "clipboard me link"),
                    PlatformAtlas.Element("WhatsApp / Facebook", "us app me bhejo", "share sheet apps", "us app ka composer"),
                    PlatformAtlas.Element("Save / Wishlist (heart)", "pasandeeda me rakho", "product page", "wishlist")
                ),
                "1) Product kholo, Share (top-right) dabao. 2) Copy link ya app chuno. " +
                    "VERIFY: 'Link copied' ka ishara aaye, ya dusri app ke composer me " +
                    "product ka link/title dikhe — wahan Send/Post dabana alag qadam hai."
            ),
            PlatformAtlas.Screen(
                "Seller chat composer",
                listOf("Chat", "Type a message", "Send"),
                listOf(
                    PlatformAtlas.Element("Chat / Chat with seller", "bechne wale se baat", "product page, bottom-left", "seller chat"),
                    PlatformAtlas.Element("Type a message…", "paigham likho", "bottom field", "text field"),
                    PlatformAtlas.Element("Image attach (+ / gallery icon)", "tasveer bhejo", "field ke sath", "gallery picker"),
                    PlatformAtlas.Element("Send", "bhejo", "bottom-right", "message jata hai")
                ),
                "1) Product page se Chat dabao, seller ka naam upar confirm karo. " +
                    "2) Sawal likho, zaroorat ho to tasveer lagao. 3) Send dabao. " +
                    "VERIFY: chat me tumhara message waqt ke sath dikhe; jawab aaye to " +
                    "notification/chat list me nazar aayega."
            ),
            PlatformAtlas.Screen(
                "Write a review composer",
                listOf("Write a review", "Submit", "Add photos"),
                listOf(
                    PlatformAtlas.Element("Rate / stars", "number do (sitaray)", "top", "1-5 star rating"),
                    PlatformAtlas.Element("Write a review…", "raaye likho", "middle field", "review text"),
                    PlatformAtlas.Element("Add photos / Upload", "tasveerein lagao", "middle", "gallery picker"),
                    PlatformAtlas.Element("Submit", "jama karo", "bottom button", "review bheja jata hai")
                ),
                "1) Account → My Orders → delivered order → Review/Write a review. " +
                    "2) Stars do, sachhi raaye likho, chaho to tasveer lagao. 3) Submit dabao. " +
                    "VERIFY: 'Review submitted' ka ishara aaye aur product page ke Reviews " +
                    "me ya Account ke My Reviews me tumhari raaye dikhe."
            ),
            PlatformAtlas.Screen(
                "Checkout and place order",
                listOf("Checkout", "Place Order", "Cash on Delivery"),
                listOf(
                    PlatformAtlas.Element("Buy Now", "abhi khareedo", "product page, bottom-right", "checkout"),
                    PlatformAtlas.Element("Shipping address", "pohnchane ka pata", "checkout, top", "address chuno/badlo"),
                    PlatformAtlas.Element("Payment method / Cash on Delivery", "adaigi ka tareeqa / ghar par paisay", "checkout, middle", "COD ya card"),
                    PlatformAtlas.Element("Order total / Delivery fee", "kul raqam / delivery kharcha", "checkout, bottom", "aakhri hisaab"),
                    PlatformAtlas.Element("Place Order", "order pakka karo", "bottom-right button", "order banta hai")
                ),
                "1) Buy Now ya Cart → Checkout. 2) Address, payment (aam tor par Cash on " +
                    "Delivery) aur kul raqam parh kar user se confirm karo — paisay wala " +
                    "qadam hai. 3) Place Order dabao. VERIFY: 'Order placed' screen aur " +
                    "order number aaye; Account → My Orders me order dikhe."
            ),
            PlatformAtlas.Screen(
                "Published verification (orders and reviews)",
                listOf("My Orders", "To Ship", "My Reviews"),
                listOf(
                    PlatformAtlas.Element("Account", "mera khata", "bottom-right", "orders/reviews"),
                    PlatformAtlas.Element("My Orders", "mere orders", "account list", "order list"),
                    PlatformAtlas.Element("To Pay / To Ship / To Receive", "adaigi / bhejna / milna baqi", "orders ke tabs", "order ki halat"),
                    PlatformAtlas.Element("My Reviews", "meri raaye", "account list", "diye gaye reviews")
                ),
                "1) Account (bottom-right) kholo. 2) Order ke liye My Orders me naya order " +
                    "sahi product/raqam/halat (To Ship waghera) ke sath dekho. " +
                    "3) Review ke liye My Reviews me apni raaye dekho. " +
                    "VERIFY: list me na mile to order/review mukammal nahi hua — " +
                    "dobara Place Order/Submit karne se pehle yahin check karo."
            )
        ),

        // ------------------------------------------------------------- Gmail
        "Gmail" to listOf(
            PlatformAtlas.Screen(
                "Compose (full)",
                listOf("To", "Subject", "Compose email", "Send"),
                listOf(
                    PlatformAtlas.Element("Compose (pencil)", "naya mail likho", "inbox, bottom-right", "compose screen"),
                    PlatformAtlas.Element("To", "kis ko bhejna hai", "top field", "recipient ka email"),
                    PlatformAtlas.Element("Cc/Bcc", "naqal / chhupi naqal", "To field ke right", "cc/bcc fields"),
                    PlatformAtlas.Element("Subject", "unwaan", "middle field", "subject likho"),
                    PlatformAtlas.Element("Compose email", "mail ka asal matan", "bara field, bottom", "body likho"),
                    PlatformAtlas.Element("Attach (paperclip)", "file lagao", "top-right", "Attach file / Insert from Drive"),
                    PlatformAtlas.Element("Send (arrow)", "bhejo", "top-right", "mail jata hai")
                ),
                "1) Compose dabao. 2) To me sahi email likho (harf ba harf parho). " +
                    "3) Subject + body khud likho, file lagani ho to paperclip. " +
                    "4) Send (top-right teer) dabao — bhejna confirmation wala kaam hai. " +
                    "VERIFY: neeche 'Message sent' ke sath Undo/View message aaye aur " +
                    "mail Sent me dikhe."
            ),
            PlatformAtlas.Screen(
                "Schedule send options",
                listOf("Schedule send", "Tomorrow morning", "Pick date"),
                listOf(
                    PlatformAtlas.Element("⋮ menu (compose me)", "zyada options", "top-right", "Schedule send waghera"),
                    PlatformAtlas.Element("Schedule send", "waqt tay karke bhejo", "menu list", "waqt ke options"),
                    PlatformAtlas.Element("Tomorrow morning / Tomorrow afternoon", "kal subah / kal dopahar", "options list", "tay shuda waqt"),
                    PlatformAtlas.Element("Pick date & time", "tareekh/waqt khud chuno", "options list, bottom", "date/time picker"),
                    PlatformAtlas.Element("Schedule send (confirm)", "pakka karo", "picker ke bottom", "mail Scheduled me jata hai")
                ),
                "1) Compose me ⋮ → Schedule send. 2) Waqt chuno ya Pick date & time. " +
                    "3) Confirm karo. VERIFY: mail Scheduled label me dikhna chahiye; " +
                    "waqt aane se pehle wo Sent me nahi hoga — user ko waqt bata do."
            ),
            PlatformAtlas.Screen(
                "Attachment picker",
                listOf("Attach file", "Insert from Drive", "Recent"),
                listOf(
                    PlatformAtlas.Element("Attach file", "phone se file lagao", "paperclip menu", "file picker"),
                    PlatformAtlas.Element("Insert from Drive", "Drive se lagao", "paperclip menu", "Drive picker"),
                    PlatformAtlas.Element("Recent / Downloads", "haali / download ki hui files", "picker tabs", "file list"),
                    PlatformAtlas.Element("Attachment chip (file naam + size)", "lagi hui file", "compose me subject ke neeche", "x dabane se hat ti hai")
                ),
                "1) Paperclip → Attach file ya Insert from Drive. 2) Sahi file chuno. " +
                    "VERIFY: compose screen par file ke naam wala chip dikhna chahiye; " +
                    "chip na aaye to attachment nahi laga — Send se pehle lazmi dekho."
            ),
            PlatformAtlas.Screen(
                "Drafts (adhoora mail)",
                listOf("Drafts", "Discard draft"),
                listOf(
                    PlatformAtlas.Element("☰ Menu", "labels ki list", "inbox, top-left", "Sent/Drafts/Spam"),
                    PlatformAtlas.Element("Drafts", "adhoore mail", "menu list", "draft list"),
                    PlatformAtlas.Element("Discard draft", "draft phenk do", "compose ke ⋮ menu me", "draft delete"),
                    PlatformAtlas.Element("Save draft (back dabane par)", "draft mehfooz", "khud bakhud", "Drafts me rehta hai")
                ),
                "1) Adhoora mail back dabane se Drafts me khud save ho jata hai. " +
                    "2) Dobara khol kar mukammal karo, phir Send dabao. " +
                    "VERIFY: bhejne ke baad wo mail Drafts se gayab aur Sent me hona " +
                    "chahiye; Drafts me para mail bheja hua nahi hota."
            ),
            PlatformAtlas.Screen(
                "Published verification (Sent)",
                listOf("Sent", "To:", "Undo"),
                listOf(
                    PlatformAtlas.Element("Sent", "bheje hue mail", "☰ menu list", "sent list"),
                    PlatformAtlas.Element("To: recipient", "kis ko gaya", "mail row me", "recipient confirm"),
                    PlatformAtlas.Element("Subject + time", "unwaan aur waqt", "mail row me", "publish ka saboot"),
                    PlatformAtlas.Element("Undo / View message", "wapas lo / mail dekho", "send ke baad neeche patti", "fori tasdeeq"),
                    PlatformAtlas.Element("Outbox / Sending…", "abhi ja raha hai", "menu / notification", "internet par ruka hua")
                ),
                "1) Send ke baad ☰ → Sent kholo. 2) Naya mail upar, sahi recipient, " +
                    "subject aur abhi ke waqt ke sath dikhna chahiye. " +
                    "3) Outbox me 'Sending…' dikhe to mail abhi nahi gaya — internet " +
                    "check karo, dobara mat bhejo. VERIFY: Sent me dikhna hi asal saboot hai."
            )
        ),

        // ------------------------------------------------------------ Chrome
        "Chrome" to listOf(
            PlatformAtlas.Screen(
                "Share page sheet",
                listOf("Share", "Copy link", "QR code"),
                listOf(
                    PlatformAtlas.Element("⋮ Menu", "browser options", "top-right", "Share/History/Downloads"),
                    PlatformAtlas.Element("Share…", "page baanto", "menu list, top", "share sheet"),
                    PlatformAtlas.Element("Copy link", "link naqal karo", "share sheet", "clipboard"),
                    PlatformAtlas.Element("QR code", "QR bana kar baanto", "share sheet", "QR screen"),
                    PlatformAtlas.Element("Send to your devices", "apne dusre aale par bhejo", "share sheet", "device list"),
                    PlatformAtlas.Element("Apps list (WhatsApp/Gmail…)", "us app me bhejo", "share sheet, bottom", "us app ka composer")
                ),
                "1) Page khol kar ⋮ → Share. 2) Copy link ya app chuno. " +
                    "VERIFY: 'Link copied' aaye, ya dusri app ke composer me page ka " +
                    "link dikhe — wahan bhejna alag qadam hai."
            ),
            PlatformAtlas.Screen(
                "Website file upload picker",
                listOf("Choose file", "Upload", "Gallery"),
                listOf(
                    PlatformAtlas.Element("Choose file / Browse", "file chuno", "website ke form me", "Android file picker"),
                    PlatformAtlas.Element("Upload", "file charhao", "website ka button", "upload shuru"),
                    PlatformAtlas.Element("Gallery / Files / Camera", "tasveer / file / camera", "picker options", "source chuno"),
                    PlatformAtlas.Element("Allow / Don't allow", "ijazat do / na do", "permission popup", "camera/files ki ijazat"),
                    PlatformAtlas.Element("File name shown", "chuni hui file ka naam", "form me button ke sath", "select hone ka saboot")
                ),
                "1) Website par Upload/Choose file dabao. 2) Gallery/Files se sahi file chuno. " +
                    "3) Form me file ka naam dikhe tab website ka Upload/Post/Publish dabao. " +
                    "VERIFY: website par progress khatam ho aur file ki tasveer/naam " +
                    "page par dikhe; sirf file chunna upload nahi hota."
            ),
            PlatformAtlas.Screen(
                "Desktop site and address bar",
                listOf("Desktop site", "Search or type URL"),
                listOf(
                    PlatformAtlas.Element("Address bar (Search or type URL)", "pata likho / talaash", "top", "URL likh kar Enter"),
                    PlatformAtlas.Element("⋮ Menu", "options", "top-right", "Desktop site/History"),
                    PlatformAtlas.Element("Desktop site (checkbox)", "computer wala page dikhao", "menu list", "desktop layout"),
                    PlatformAtlas.Element("Tabs (number box)", "khule page", "top-right", "tab list / naya tab +")
                ),
                "1) Address bar me poora pata (masalan youtube.com) likho, Enter dabao. " +
                    "2) Website ka upload button mobile layout me na mile to ⋮ → Desktop site " +
                    "tick karo, page dobara load hoga. VERIFY: address bar me sahi domain " +
                    "parh kar confirm karo ke asal website par ho, nakli page par nahi."
            ),
            PlatformAtlas.Screen(
                "Download prompt and progress",
                listOf("Download", "Open", "Downloads"),
                listOf(
                    PlatformAtlas.Element("Download", "file utaro", "website / popup", "download shuru"),
                    PlatformAtlas.Element("Downloading… %", "utar raha hai", "notification / neeche patti", "progress"),
                    PlatformAtlas.Element("Open", "file kholo", "download mukammal par", "file khulti hai"),
                    PlatformAtlas.Element("⋮ → Downloads", "utari hui files", "menu list", "downloads list")
                ),
                "1) Download dabao, file ka naam/size parho. 2) Progress khatam hone do. " +
                    "VERIFY: ⋮ → Downloads me file mukammal size ke sath dikhe aur Open " +
                    "se khule; adhoori file publish/share mat karo."
            ),
            PlatformAtlas.Screen(
                "Published verification (web page par naya content)",
                listOf("Refresh", "Your post", "Published"),
                listOf(
                    PlatformAtlas.Element("Refresh (ghoomta teer)", "page taza karo", "⋮ menu / neeche kheenchna", "naya content load"),
                    PlatformAtlas.Element("Profile / Your videos / Timeline", "apna page", "website ke andar", "naya content wahan dikhe"),
                    PlatformAtlas.Element("Just now / time stamp", "abhi shaya hua", "content ke sath", "waqt ka saboot"),
                    PlatformAtlas.Element("Public / globe icon", "sab ko dikh raha hai", "content ke sath", "audience halat")
                ),
                "1) Web par Post/Publish/Upload dabane ke baad page refresh karo. " +
                    "2) Apne profile/Content/timeline par naya content sahi title/caption " +
                    "aur abhi ke waqt ke sath dekho. VERIFY: refresh ke baad bhi dikhe tab " +
                    "hi publish mukammal hai; composer khula reh jaye to post nahi hua."
            )
        ),

        // -------------------------------------------------------- Play Store
        "Play Store" to listOf(
            PlatformAtlas.Screen(
                "Rate and write a review",
                listOf("Rate this app", "Write a review", "Post"),
                listOf(
                    PlatformAtlas.Element("Rate this app (stars)", "sitaray do", "app page, middle", "rating select"),
                    PlatformAtlas.Element("Write a review", "raaye likho", "stars ke neeche", "review composer"),
                    PlatformAtlas.Element("Review text field", "raaye ka matan", "composer, middle", "text likho"),
                    PlatformAtlas.Element("Post", "shaya karo", "composer, top-right/bottom", "review publish")
                ),
                "1) App page par stars do, 'Write a review' dabao. 2) Sachhi raaye likho. " +
                    "3) Post dabao. VERIFY: app page par 'Your review' stars aur matan ke " +
                    "sath dikhna chahiye; sirf stars dena review publish nahi karta."
            ),
            PlatformAtlas.Screen(
                "Share app and wishlist",
                listOf("Share", "Add to wishlist"),
                listOf(
                    PlatformAtlas.Element("⋮ Menu (app page)", "options", "top-right", "Share/Wishlist"),
                    PlatformAtlas.Element("Share", "app baanto", "menu list", "share sheet"),
                    PlatformAtlas.Element("Add to wishlist", "pasandeeda me rakho", "menu list", "wishlist me save"),
                    PlatformAtlas.Element("Copy link", "link naqal karo", "share sheet", "clipboard")
                ),
                "1) App page par ⋮ → Share ya Add to wishlist. " +
                    "VERIFY: wishlist ke liye dil/bookmark bhara hua dikhe; share ke " +
                    "liye dusri app ke composer me app ka link aaye."
            ),
            PlatformAtlas.Screen(
                "Install and update",
                listOf("Install", "Update", "Open"),
                listOf(
                    PlatformAtlas.Element("Install", "app lagao", "app page, middle", "download + install"),
                    PlatformAtlas.Element("Update", "naya version lagao", "app page / Manage apps", "update download"),
                    PlatformAtlas.Element("Open", "app kholo", "install ke baad middle", "app chalta hai"),
                    PlatformAtlas.Element("Uninstall", "app hatao", "Open ke sath", "remove (confirmation)"),
                    PlatformAtlas.Element("Pending… / Downloading… %", "intezaar / utar raha hai", "button ki jagah", "progress")
                ),
                "1) Search se sahi app kholo (developer ka naam parho, nakli app se bacho). " +
                    "2) Install/Update dabao; paid app ho to paisay wala qadam user confirm karega. " +
                    "VERIFY: button 'Open' ban jaye aur app khul jaye tab hi install mukammal hai."
            ),
            PlatformAtlas.Screen(
                "Published verification (your review)",
                listOf("Your review", "Edit review", "Delete review"),
                listOf(
                    PlatformAtlas.Element("Your review", "tumhari raaye", "app page, ratings hisse me", "stars + matan"),
                    PlatformAtlas.Element("Edit review", "raaye badlo", "your review ke sath", "composer dobara"),
                    PlatformAtlas.Element("Delete review", "raaye mitao", "your review ke ⋮ me", "delete (confirmation)"),
                    PlatformAtlas.Element("Updated on / version", "taza tareekh / version", "About this app me", "update ka saboot")
                ),
                "1) Review Post karne ke baad app page dobara kholo/refresh karo. " +
                    "2) 'Your review' sahi stars/matan ke sath dikhna chahiye. " +
                    "VERIFY: na dikhe to review publish nahi hua; dobara likhne se pehle " +
                    "yahi hissa check karo."
            )
        ),

        // ---------------------------------------------------- Gallery/Photos
        "Gallery/Photos" to listOf(
            PlatformAtlas.Screen(
                "Share sheet (photo/video)",
                listOf("Share", "Copy link", "Create link"),
                listOf(
                    PlatformAtlas.Element("Share (arrow icon)", "baanto", "photo kholne par bottom/top", "share sheet"),
                    PlatformAtlas.Element("Apps row (WhatsApp/YouTube/Facebook/Instagram/Gmail)", "kis app me bhejo", "share sheet, middle", "us app ka composer"),
                    PlatformAtlas.Element("Copy link / Create link", "link bana kar baanto", "share sheet", "Photos ka share link"),
                    PlatformAtlas.Element("Add to album", "album me dalo", "⋮ menu", "album picker"),
                    PlatformAtlas.Element("Send (dusri app me)", "bhejo", "us app ke composer me", "asal bhejna wahan hota hai")
                ),
                "1) Photo/video kholo, Share dabao. 2) App chuno — us app ka composer " +
                    "khulega, wahan caption/audience set karke Post/Send dabao. " +
                    "VERIFY: dusri app me content publish hone ki tasdeeq wahi app ke " +
                    "profile/timeline/chat se karo; share sheet khulna bhejna nahi hai."
            ),
            PlatformAtlas.Screen(
                "Create album and add photos",
                listOf("New album", "Add title", "Done"),
                listOf(
                    PlatformAtlas.Element("Collections / Albums", "albumon ki list", "bottom bar", "albums"),
                    PlatformAtlas.Element("New album / Create album (+)", "naya album banao", "top ya + button", "album form"),
                    PlatformAtlas.Element("Add title", "album ka naam", "top field", "naam likho"),
                    PlatformAtlas.Element("Select photos", "tasveerein chuno", "grid", "media select"),
                    PlatformAtlas.Element("Done / ✓", "ho gaya", "top-right", "album banta hai"),
                    PlatformAtlas.Element("Share album / Invite", "album baanto", "album ke andar top", "link ya log joro")
                ),
                "1) Collections → New album. 2) Naam likho, tasveerein chuno, Done dabao. " +
                    "3) Baantna ho to album khol kar Share/Invite se link banao. " +
                    "VERIFY: album list me naya album sahi cover/tadaad ke sath dikhe; " +
                    "link share kiya ho to 'Link copied' ka ishara aaye."
            ),
            PlatformAtlas.Screen(
                "Edit and save copy",
                listOf("Edit", "Save copy", "Markup"),
                listOf(
                    PlatformAtlas.Element("Edit (pencil/sliders)", "tasveer theek karo", "photo ke neeche patti", "editor"),
                    PlatformAtlas.Element("Crop / Filters / Markup", "kaato / rang / likho-banao", "editor ke bottom tools", "edit tools"),
                    PlatformAtlas.Element("Save copy", "nayi naqal mehfooz karo", "editor, top-right/bottom", "asal tasveer mehfooz rehti hai"),
                    PlatformAtlas.Element("Save", "mehfooz karo", "editor button", "tabdeeli lagu")
                ),
                "1) Photo kholo, Edit dabao. 2) Crop/filter/text lagao. " +
                    "3) 'Save copy' dabao taake asal tasveer kharab na ho. " +
                    "VERIFY: gallery me nayi edited tasveer sab se upar dikhni chahiye; " +
                    "back dabane se edit zaya ho sakta hai."
            ),
            PlatformAtlas.Screen(
                "Backup status",
                listOf("Backed up", "Backup complete", "Turn on backup"),
                listOf(
                    PlatformAtlas.Element("Profile (top-right)", "khata/backup halat", "top-right", "backup panel"),
                    PlatformAtlas.Element("Backed up / Backup complete (checkmark)", "mehfooz ho gaya", "profile panel / photo par", "cloud me save"),
                    PlatformAtlas.Element("Backing up… items left", "mehfooz ho raha hai", "profile panel", "progress"),
                    PlatformAtlas.Element("Turn on backup", "backup chalao", "profile panel", "backup settings")
                ),
                "1) Profile (top-right) dabaa kar backup halat parho. " +
                    "VERIFY: 'Backup complete' ya checkmark dikhe tab hi tasveer cloud me " +
                    "mehfooz hai; 'items left' likha ho to abhi intezaar karo, phone se " +
                    "delete mat karo."
            ),
            PlatformAtlas.Screen(
                "Published verification (shared / album / backup)",
                listOf("Shared album", "Link copied", "Backed up"),
                listOf(
                    PlatformAtlas.Element("Shared album / Sharing tab", "baanta hua album", "bottom bar / collections", "share ki halat"),
                    PlatformAtlas.Element("Link copied", "link naqal ho gaya", "neeche ka ishara", "link tayyar"),
                    PlatformAtlas.Element("Album cover + photo count", "album aur tadaad", "collections grid", "album banne ka saboot"),
                    PlatformAtlas.Element("Backed up checkmark", "cloud me mehfooz", "photo/profile par", "backup saboot")
                ),
                "1) Share/album ke baad Collections ya Sharing hisse me naya album/link dekho. " +
                    "2) Kisi app me bheja ho to tasdeeq usi app se karo. " +
                    "VERIFY: album sahi tadaad ke sath dikhe ya 'Link copied' aaye tab hi " +
                    "share mukammal bolo."
            )
        )
    )

    /**
     * Browser me khulne wali websites ka map. pkg ki jagah domain hai.
     * Har site: Home, Upload/Composer, Login, Published verification.
     * Login gatekeeper: login page aye to RUK jao — email/password/OTP
     * user khud dalega (takeover), agent kabhi password nahi mangega,
     * kabhi type nahi karega, kabhi save nahi karega.
     */
    val WEB_SITES: List<PlatformAtlas.AppMap> = listOf(

        PlatformAtlas.AppMap("youtube.com", "YouTube Web (youtube.com)", listOf(
            PlatformAtlas.Screen(
                "Home (web)",
                listOf("Search", "Create", "Sign in"),
                listOf(
                    PlatformAtlas.Element("Search box", "talaash likho", "top-center", "search results"),
                    PlatformAtlas.Element("Create (+ Create)", "naya banao/upload", "top-right", "Upload video / Go live / Create post menu"),
                    PlatformAtlas.Element("Sign in", "login karo", "top-right (login na ho to)", "Google login page"),
                    PlatformAtlas.Element("Profile avatar", "mera channel/khata", "top-right (login ho to)", "Your channel / YouTube Studio / Sign out"),
                    PlatformAtlas.Element("Home / Shorts / Subscriptions", "ghar / chhoti videos / follow kiye channel", "left side ya bottom", "feeds")
                ),
                "1) Address bar me youtube.com likho. 2) Upar right par profile avatar " +
                    "dikhe to login hai; 'Sign in' dikhe to login gatekeeper hai — ruk jao, " +
                    "user khud login karega. VERIFY: avatar dabaa kar channel ka naam parho " +
                    "ke sahi channel par ho."
            ),
            PlatformAtlas.Screen(
                "Upload video wizard (web / Studio)",
                listOf("Upload video", "Details", "Visibility", "Publish"),
                listOf(
                    PlatformAtlas.Element("Create → Upload video", "video upload karo", "top-right menu", "file chunne ki window"),
                    PlatformAtlas.Element("Select files", "file chuno", "window ke center", "Android file picker"),
                    PlatformAtlas.Element("Title (required)", "unwaan, lazmi", "Details step, top field", "title likho"),
                    PlatformAtlas.Element("Description", "tafseel", "Details step, bara field", "description + hashtags"),
                    PlatformAtlas.Element("Thumbnail / Upload thumbnail", "cover tasveer", "Details step, middle", "custom thumbnail"),
                    PlatformAtlas.Element("Audience: No, it's not made for kids", "bachon ke liye nahi", "Details step, radio", "aam audience"),
                    PlatformAtlas.Element("Next", "agay", "window ke bottom-right", "Video elements → Checks → Visibility"),
                    PlatformAtlas.Element("Visibility: Public", "sab ko dikhe", "aakhri step, radio", "Public/Unlisted/Private/Schedule"),
                    PlatformAtlas.Element("Publish", "shaya karo", "window ke bottom-right", "video publish"),
                    PlatformAtlas.Element("Save", "mehfooz karo", "edit karte waqt bottom-right", "tabdeeli lagu")
                ),
                "1) Create → Upload video → Select files se video chuno. " +
                    "2) Details: title/description/thumbnail/audience bharo. " +
                    "3) Next, Next (Checks me copyright warning parho), Visibility me " +
                    "Public chuno. 4) Publish dabao. VERIFY: 'Video published' wali " +
                    "window me video ka link aaye, phir Studio ke Content me video dekho."
            ),
            PlatformAtlas.Screen(
                "Login page (gatekeeper)",
                listOf("Sign in", "Email or phone", "Next"),
                listOf(
                    PlatformAtlas.Element("Sign in", "login ka unwaan", "page ke center, upar", "Google login"),
                    PlatformAtlas.Element("Email or phone", "email ya number", "center field", "user khud likhega"),
                    PlatformAtlas.Element("Next", "agay", "field ke neeche right, neela", "password page"),
                    PlatformAtlas.Element("Enter your password", "password likho", "center field", "user khud likhega"),
                    PlatformAtlas.Element("Forgot password?", "password bhool gaye", "field ke neeche", "recovery — user ka kaam")
                ),
                "1) Ye screen dikhe to RUK jao. 2) User ko takeover do, wo khud email/" +
                    "password/OTP dalega. 3) Agent password kabhi nahi mangega, type nahi " +
                    "karega, 'Save password' par user ka faisla hoga. VERIFY: login ke baad " +
                    "youtube.com par profile avatar aur sahi channel naam dikhe tab agay barho."
            ),
            PlatformAtlas.Screen(
                "Published verification (Studio Content, web)",
                listOf("Channel content", "Visibility", "Date", "Views"),
                listOf(
                    PlatformAtlas.Element("YouTube Studio", "channel chalane ki jagah", "avatar menu me", "studio.youtube.com"),
                    PlatformAtlas.Element("Content", "videos ki list", "left menu", "Videos/Shorts/Live tabs"),
                    PlatformAtlas.Element("Visibility column (Public)", "kis ko dikh rahi hai", "video row me", "Public/Unlisted/Private"),
                    PlatformAtlas.Element("Date / Views columns", "tareekh / kitni dafa dekhi", "video row me", "publish ka saboot"),
                    PlatformAtlas.Element("Video link / Watch page", "video ka page", "title dabane par", "play karke check")
                ),
                "1) Avatar → YouTube Studio → Content kholo. 2) Nayi video upar, Public " +
                    "visibility, aaj ki date ke sath dikhni chahiye. 3) Title dabaa kar " +
                    "video play karo. VERIFY: ye sab dikhe tab hi publish mukammal bolo; " +
                    "'Processing' likha ho to intezaar karo."
            )
        ), "Login gatekeeper: Sign in page aye to ruk jao, user khud login karega; " +
            "password/OTP kabhi mat mango, mat likho. Dialogs: 'Discard upload?' = " +
            "upload adhoora chhodna; copyright check ka result Publish se pehle parho."),

        PlatformAtlas.AppMap("facebook.com", "Facebook Web (facebook.com)", listOf(
            PlatformAtlas.Screen(
                "Home feed (web)",
                listOf("What's on your mind", "Home", "Watch"),
                listOf(
                    PlatformAtlas.Element("What's on your mind, …?", "post likho", "feed ke upar, center", "Create post window"),
                    PlatformAtlas.Element("Live video / Photo/video / Feeling", "live / media / ehsaas", "composer ke neeche patti", "seedha wohi composer"),
                    PlatformAtlas.Element("Search Facebook", "talaash", "top-left", "search"),
                    PlatformAtlas.Element("Home / Watch / Marketplace / Groups", "ghar / videos / bazaar / groups", "top bar icons", "sections"),
                    PlatformAtlas.Element("Notifications (bell) / Messenger", "ittila / paigham", "top-right", "alerts/chats"),
                    PlatformAtlas.Element("Profile avatar / Menu", "meri profile / menu", "top-right", "Pages, settings, log out")
                ),
                "1) facebook.com kholo. 2) Upar apna naam/avatar dikhe to login hai; " +
                    "login form dikhe to gatekeeper hai — ruk jao. 3) Page par post karna " +
                    "ho to pehle Page par switch karo, composer ke upar naam parh kar " +
                    "confirm karo. VERIFY: sahi profile/Page par hona hi pehla qadam hai."
            ),
            PlatformAtlas.Screen(
                "Create post window (web, poll samait)",
                listOf("Create post", "What's on your mind?", "Post"),
                listOf(
                    PlatformAtlas.Element("What's on your mind?", "post ka matan", "window ke center field", "caption/text likho"),
                    PlatformAtlas.Element("Audience (Public/Friends dropdown)", "kis ko dikhe", "naam ke neeche, top", "Public/Friends/Only me"),
                    PlatformAtlas.Element("Add to your post: Photo/video", "tasveer/video lagao", "window ke bottom patti", "file picker"),
                    PlatformAtlas.Element("Add to your post: Poll (… More)", "raaye shumari", "bottom patti ke … me (khaas tor par group)", "poll fields"),
                    PlatformAtlas.Element("Ask a question / Option fields", "sawal aur jawab", "poll fields", "sawal + options"),
                    PlatformAtlas.Element("Tag people / Check in / Feeling", "tag / jagah / ehsaas", "bottom patti", "extra maloomat"),
                    PlatformAtlas.Element("Post", "shaya karo", "window ke bottom, neela button", "publish")
                ),
                "1) 'What's on your mind?' dabao. 2) Audience Public rakho, caption likho, " +
                    "media/poll lagao (poll ho to sawal + 2 options lazmi). 3) Post dabao. " +
                    "VERIFY: apni profile/Page timeline par post 'Just now' aur Public " +
                    "globe ke sath dikhni chahiye."
            ),
            PlatformAtlas.Screen(
                "Login page (gatekeeper)",
                listOf("Log in", "Email or phone number", "Password"),
                listOf(
                    PlatformAtlas.Element("Email or phone number", "email ya number", "login box, top field", "user khud likhega"),
                    PlatformAtlas.Element("Password", "password", "login box, dusra field", "user khud likhega"),
                    PlatformAtlas.Element("Log in", "andar jao", "login box, neela button", "login"),
                    PlatformAtlas.Element("Forgot password?", "password bhool gaye", "button ke neeche", "recovery — user ka kaam"),
                    PlatformAtlas.Element("Create new account", "naya khata banao", "login box, sabz button", "signup — user ka faisla")
                ),
                "1) Login box dikhe to RUK jao, user khud login karega (takeover). " +
                    "2) Password/OTP kabhi mat mango, mat likho. 3) 'Save login info' " +
                    "par user ka faisla. VERIFY: login ke baad feed aur upar apna naam/" +
                    "avatar dikhe tab agay barho."
            ),
            PlatformAtlas.Screen(
                "Published verification (timeline, web)",
                listOf("Just now", "Like", "Comment", "Share"),
                listOf(
                    PlatformAtlas.Element("Profile / Page timeline", "apni deewar", "avatar/naam dabane par", "posts ki list"),
                    PlatformAtlas.Element("Just now", "abhi shaya hua", "post ke naam ke neeche", "waqt ka saboot"),
                    PlatformAtlas.Element("Public globe icon", "sab ko dikh rahi hai", "waqt ke sath", "audience halat"),
                    PlatformAtlas.Element("Like / Comment / Share", "pasand / tabsara / baanto", "post ke neeche", "post zinda hai"),
                    PlatformAtlas.Element("View post (notification)", "post kholo", "bell notification se", "seedha post")
                ),
                "1) Post ke baad profile/Page timeline refresh karo. 2) Nayi post upar, " +
                    "'Just now', sahi caption/media ke sath dekho. VERIFY: na dikhe to " +
                    "dobara post karne se pehle timeline aur notifications check karo — " +
                    "duplicate post aam ghalti hai."
            )
        ), "Login gatekeeper: Log in box aye to ruk jao, user khud login karega; " +
            "password/OTP kabhi mat mango, mat likho. Dialogs: 'Save as draft?' back " +
            "par; checkpoint/identity verification aye to user ka kaam hai, ruk jao."),

        PlatformAtlas.AppMap("instagram.com", "Instagram Web (instagram.com)", listOf(
            PlatformAtlas.Screen(
                "Home (web)",
                listOf("Instagram", "Search", "Create"),
                listOf(
                    PlatformAtlas.Element("Instagram logo", "ghar", "top-left / left menu", "home feed"),
                    PlatformAtlas.Element("Home / Search / Explore / Reels", "ghar / talaash / dhoondo / reels", "left menu", "sections"),
                    PlatformAtlas.Element("Messages", "paigham", "left menu", "DMs"),
                    PlatformAtlas.Element("Create", "naya banao", "left menu", "Create new post window"),
                    PlatformAtlas.Element("Profile", "meri profile", "left menu, bottom", "grid"),
                    PlatformAtlas.Element("Log in / Sign up", "login / naya khata", "top-right (login na ho to)", "login page")
                ),
                "1) instagram.com kholo. 2) Left menu me Profile aur apna username dikhe " +
                    "to login hai; 'Log in' dikhe to gatekeeper — ruk jao, user khud login " +
                    "karega. VERIFY: Profile khol kar username parho ke sahi khata hai."
            ),
            PlatformAtlas.Screen(
                "Create new post window (web)",
                listOf("Create new post", "Select from computer", "Next", "Share"),
                listOf(
                    PlatformAtlas.Element("Create", "naya banao", "left menu", "upload window"),
                    PlatformAtlas.Element("Select from computer", "phone/computer se file chuno", "window ke center, neela button", "file picker"),
                    PlatformAtlas.Element("Crop / aspect ratio", "size kaato", "window ke bottom-left", "1:1 / 4:5 / 16:9"),
                    PlatformAtlas.Element("Next", "agay", "window ke top-right, neela", "edit → caption steps"),
                    PlatformAtlas.Element("Write a caption…", "caption likho", "aakhri step, right field", "caption + hashtags"),
                    PlatformAtlas.Element("Add location / Accessibility", "jagah / alt text", "caption ke neeche rows", "extra maloomat"),
                    PlatformAtlas.Element("Share", "shaya karo", "window ke top-right, neela", "publish")
                ),
                "1) Create → Select from computer se tasveer/video chuno. 2) Crop theek " +
                    "karo, Next dabao (edit step), phir caption likho. 3) Share (top-right) " +
                    "dabao. VERIFY: 'Your post has been shared' ka ishara aaye aur profile " +
                    "grid me post dikhe. Note: web se reel ki kuch sahulatain app se kam hoti hain."
            ),
            PlatformAtlas.Screen(
                "Login page (gatekeeper)",
                listOf("Log in", "Phone number, username, or email", "Password"),
                listOf(
                    PlatformAtlas.Element("Phone number, username, or email", "number/username/email", "login box, top field", "user khud likhega"),
                    PlatformAtlas.Element("Password", "password", "login box, dusra field", "user khud likhega"),
                    PlatformAtlas.Element("Log in", "andar jao", "login box, neela button", "login"),
                    PlatformAtlas.Element("Forgot password?", "password bhool gaye", "button ke neeche", "recovery — user ka kaam"),
                    PlatformAtlas.Element("Save your login info?", "login yaad rakhoon", "login ke baad popup", "user ka faisla")
                ),
                "1) Login box dikhe to RUK jao, user khud login karega. 2) Password/OTP/" +
                    "security code kabhi mat mango, mat likho. VERIFY: login ke baad feed " +
                    "aur Profile me sahi username dikhe tab agay barho."
            ),
            PlatformAtlas.Screen(
                "Published verification (profile grid, web)",
                listOf("posts", "followers", "following"),
                listOf(
                    PlatformAtlas.Element("Profile grid", "poston ka jaal", "profile page, middle", "nayi post pehle khane me"),
                    PlatformAtlas.Element("posts / followers / following", "adaad", "profile ke upar", "khata halat"),
                    PlatformAtlas.Element("Caption + time", "caption aur waqt", "post kholne par right side", "publish ka saboot"),
                    PlatformAtlas.Element("Reels tab", "reels ki list", "grid ke upar tabs", "reel + views")
                ),
                "1) Share ke baad Profile kholo, page refresh karo. 2) Nayi post grid ke " +
                    "pehle khane me, caption sahi ke sath dekho. VERIFY: na dikhe to " +
                    "uploading adhoori ho sakti hai — dobara share se pehle profile check karo."
            )
        ), "Login gatekeeper: Log in box aye to ruk jao, user khud login karega; " +
            "password/security code kabhi mat mango, mat likho. Dialogs: 'Discard post?' " +
            "band karne par; suspicious login warning aye to user ka kaam hai."),

        PlatformAtlas.AppMap("tiktok.com", "TikTok Web (tiktok.com)", listOf(
            PlatformAtlas.Screen(
                "Home / For You (web)",
                listOf("For You", "Upload", "Log in"),
                listOf(
                    PlatformAtlas.Element("For You / Following / Explore", "tumhare liye / follow kiye / dhoondo", "left menu", "feeds"),
                    PlatformAtlas.Element("Search", "talaash", "top-center", "search"),
                    PlatformAtlas.Element("Upload (+ Upload)", "video charhao", "top-right", "upload page"),
                    PlatformAtlas.Element("Log in", "login karo", "top-right (login na ho to)", "login window"),
                    PlatformAtlas.Element("Profile avatar", "meri profile", "top-right (login ho to)", "profile/videos")
                ),
                "1) tiktok.com kholo. 2) Upar 'Upload' ke sath avatar dikhe to login hai; " +
                    "'Log in' dikhe to gatekeeper — ruk jao, user khud login karega. " +
                    "VERIFY: avatar se profile khol kar username parho."
            ),
            PlatformAtlas.Screen(
                "Upload page (web composer)",
                listOf("Upload video", "Select video", "Caption", "Post"),
                listOf(
                    PlatformAtlas.Element("Upload (+ Upload)", "upload page kholo", "top-right", "composer"),
                    PlatformAtlas.Element("Select video / Select files", "video chuno", "page ke center, laal button", "file picker"),
                    PlatformAtlas.Element("Caption field", "caption likho", "upload ke baad field", "caption + #hashtags"),
                    PlatformAtlas.Element("Cover", "cover tasveer", "caption ke neeche", "cover chuno"),
                    PlatformAtlas.Element("Who can watch this video", "kon dekh sakta hai", "radio options", "Everyone / Friends / Only you"),
                    PlatformAtlas.Element("Allow comments / Duet / Stitch", "tabsaray/duet/stitch ki ijazat", "checkboxes", "on/off"),
                    PlatformAtlas.Element("Post", "shaya karo", "page ke bottom, laal button", "publish"),
                    PlatformAtlas.Element("Discard", "chhod do", "Post ke sath", "upload cancel")
                ),
                "1) Upload → Select video se file chuno, uploading % khatam hone do. " +
                    "2) Caption + hashtags likho, cover chuno, 'Who can watch' = Everyone. " +
                    "3) Post dabao. VERIFY: profile ki videos me nayi video views ke sath " +
                    "dikhni chahiye; processing chale to intezaar karo."
            ),
            PlatformAtlas.Screen(
                "Login window (gatekeeper)",
                listOf("Log in to TikTok", "Use phone / email / username", "Password"),
                listOf(
                    PlatformAtlas.Element("Log in to TikTok", "login ka unwaan", "window ke top", "login options"),
                    PlatformAtlas.Element("Use phone / email / username", "number/email/username se login", "window ki list", "login form"),
                    PlatformAtlas.Element("Password", "password", "form ka field", "user khud likhega"),
                    PlatformAtlas.Element("Log in", "andar jao", "form ka laal button", "login"),
                    PlatformAtlas.Element("Forgot password?", "password bhool gaye", "field ke neeche", "recovery — user ka kaam")
                ),
                "1) Login window dikhe to RUK jao, user khud login karega (QR/code bhi " +
                    "usi ka kaam hai). 2) Password/OTP kabhi mat mango, mat likho. " +
                    "VERIFY: login ke baad upar avatar aur profile me sahi username dikhe."
            ),
            PlatformAtlas.Screen(
                "Published verification (profile, web)",
                listOf("Following", "Followers", "Likes", "Videos"),
                listOf(
                    PlatformAtlas.Element("Profile", "meri profile", "avatar menu", "videos grid"),
                    PlatformAtlas.Element("Following / Followers / Likes", "adaad", "profile ke upar", "khata halat"),
                    PlatformAtlas.Element("Videos tab + grid", "videos ki list", "profile, middle", "nayi video pehle"),
                    PlatformAtlas.Element("Views count", "kitni dafa dekhi gayi", "thumbnail par", "publish ka saboot")
                ),
                "1) Post ke baad Profile kholo, refresh karo. 2) Nayi video grid me views " +
                    "ke sath, caption sahi dekho. VERIFY: video 'Only you' par ho to dusron " +
                    "ko nahi dikhegi — privacy dobara parho; processing me ho to intezaar karo."
            )
        ), "Login gatekeeper: Log in window aye to ruk jao, user khud login karega; " +
            "password/OTP kabhi mat mango, mat likho. Dialogs: copyrighted sound ki " +
            "warning Post se pehle parho; 'Discard' se upload zaya ho jata hai."),

        PlatformAtlas.AppMap("daraz.pk", "Daraz Web (daraz.pk)", listOf(
            PlatformAtlas.Screen(
                "Home (web)",
                listOf("Search in Daraz", "Cart", "Login"),
                listOf(
                    PlatformAtlas.Element("Search in Daraz", "product talaash karo", "top-center bara field", "search results"),
                    PlatformAtlas.Element("Cart (tokri icon)", "tokri", "top-right", "cart page"),
                    PlatformAtlas.Element("Login / Sign Up", "login / naya khata", "top bar, right (login na ho to)", "login page"),
                    PlatformAtlas.Element("Account naam / Manage My Account", "mera khata", "top bar (login ho to)", "orders/address"),
                    PlatformAtlas.Element("Categories", "qismein", "left / top menu", "category list"),
                    PlatformAtlas.Element("Sell on Daraz", "Daraz par becho", "top bar", "seller center (alag khata)")
                ),
                "1) daraz.pk kholo. 2) Upar naam dikhe to login hai; Login/Sign Up dikhe " +
                    "to gatekeeper — order/review ke liye user khud login karega. " +
                    "VERIFY: address bar me daraz.pk parho ke asal site hai."
            ),
            PlatformAtlas.Screen(
                "Product, share and checkout (web)",
                listOf("Buy Now", "Add to Cart", "Share"),
                listOf(
                    PlatformAtlas.Element("Add to Cart", "tokri me dalo", "product page, middle", "cart me shamil"),
                    PlatformAtlas.Element("Buy Now", "abhi khareedo", "product page, Add to Cart ke sath", "checkout"),
                    PlatformAtlas.Element("Share (icon)", "product baanto", "title ke sath", "share options / copy link"),
                    PlatformAtlas.Element("Chat Now / Chat with seller", "bechne wale se baat", "seller hisse me", "seller chat"),
                    PlatformAtlas.Element("Proceed to Checkout", "checkout par jao", "cart page, right", "address/payment"),
                    PlatformAtlas.Element("Place Order", "order pakka karo", "checkout ke bottom-right", "order banta hai")
                ),
                "1) Product kholo, price/delivery parho. 2) Share karna ho to Share se " +
                    "link copy karo. 3) Kharidna ho to Buy Now → address/payment (Cash on " +
                    "Delivery) confirm karke Place Order — paisay wala qadam user confirm karega. " +
                    "VERIFY: order number aaye aur Manage My Account → My Orders me order dikhe. " +
                    "Note: product upload buyer site se nahi hota; seller ke liye Seller Center alag hai."
            ),
            PlatformAtlas.Screen(
                "Login page (gatekeeper)",
                listOf("Login", "Phone Number or Email", "Password"),
                listOf(
                    PlatformAtlas.Element("Phone Number or Email", "number ya email", "login box, top field", "user khud likhega"),
                    PlatformAtlas.Element("Password", "password", "login box, dusra field", "user khud likhega"),
                    PlatformAtlas.Element("LOGIN", "andar jao", "login box, narangi button", "login"),
                    PlatformAtlas.Element("Forgot Password?", "password bhool gaye", "button ke neeche", "recovery — user ka kaam"),
                    PlatformAtlas.Element("Login with SMS / OTP", "code se login", "login box ke options", "OTP user khud dalega")
                ),
                "1) Login box dikhe to RUK jao, user khud login karega. 2) Password/OTP " +
                    "kabhi mat mango, mat likho, kisi ko mat batao. VERIFY: login ke baad " +
                    "upar naam aur Manage My Account dikhe tab agay barho."
            ),
            PlatformAtlas.Screen(
                "Published verification (orders/reviews, web)",
                listOf("My Orders", "My Reviews", "Manage My Account"),
                listOf(
                    PlatformAtlas.Element("Manage My Account", "mera khata chalao", "naam ke menu me", "account page"),
                    PlatformAtlas.Element("My Orders", "mere orders", "left menu", "order list + halat"),
                    PlatformAtlas.Element("My Reviews", "meri raaye", "left menu", "diye gaye reviews"),
                    PlatformAtlas.Element("Order number / status", "order number / halat", "order row me", "publish/order ka saboot")
                ),
                "1) Naam ke menu se Manage My Account kholo. 2) My Orders me naya order " +
                    "number/halat ke sath, ya My Reviews me apni raaye dekho. " +
                    "VERIFY: list me na mile to order/review mukammal nahi — dobara " +
                    "Place Order karne se pehle yahin check karo."
            )
        ), "Login gatekeeper: Login box aye to ruk jao, user khud login karega; " +
            "password/OTP kabhi mat mango, mat likho. Dialogs: voucher popup band kar " +
            "sakte ho; payment page par card ki maloomat user khud dalega."),

        PlatformAtlas.AppMap("mail.google.com", "Gmail Web (mail.google.com)", listOf(
            PlatformAtlas.Screen(
                "Inbox (web)",
                listOf("Search mail", "Compose", "Inbox"),
                listOf(
                    PlatformAtlas.Element("Search mail", "mail talaash karo", "top-center bara field", "search"),
                    PlatformAtlas.Element("Compose", "naya mail likho", "left menu, top button", "compose window"),
                    PlatformAtlas.Element("Inbox / Starred / Sent / Drafts", "aaye hue / nishan wale / bheje hue / adhoore", "left menu", "labels"),
                    PlatformAtlas.Element("Profile avatar", "mera khata", "top-right", "khata badlo/sign out"),
                    PlatformAtlas.Element("Settings (gear)", "settings", "top-right", "Gmail settings")
                ),
                "1) mail.google.com kholo. 2) Inbox aur upar avatar dikhe to login hai; " +
                    "Sign in page aye to gatekeeper — ruk jao. 3) Avatar dabaa kar email " +
                    "parho ke sahi khata hai. VERIFY: galat khate se mail bhejna aam ghalti hai."
            ),
            PlatformAtlas.Screen(
                "Compose window (web)",
                listOf("New Message", "Recipients", "Subject", "Send"),
                listOf(
                    PlatformAtlas.Element("New Message", "naya paigham", "window ke top bar", "compose window"),
                    PlatformAtlas.Element("Recipients / To", "kis ko bhejna hai", "top field", "email likho, Enter"),
                    PlatformAtlas.Element("Cc / Bcc", "naqal / chhupi naqal", "To field ke right", "cc/bcc fields"),
                    PlatformAtlas.Element("Subject", "unwaan", "dusra field", "subject likho"),
                    PlatformAtlas.Element("Body field", "mail ka matan", "bara khaali hissa", "body likho"),
                    PlatformAtlas.Element("Attach files (paperclip)", "file lagao", "bottom toolbar", "file picker"),
                    PlatformAtlas.Element("Send", "bhejo", "window ke bottom-left, neela", "mail jata hai"),
                    PlatformAtlas.Element("Schedule send (Send ke sath teer)", "waqt tay karke bhejo", "Send button ke right chhota teer", "waqt ke options"),
                    PlatformAtlas.Element("Discard draft (trash)", "draft phenko", "bottom-right", "draft delete")
                ),
                "1) Compose dabao. 2) To me sahi email, Subject aur body bharo, file " +
                    "lagani ho to paperclip. 3) Send (bottom-left) dabao — bhejna " +
                    "confirmation wala kaam hai. VERIFY: neeche 'Message sent' ke sath " +
                    "Undo/View message aaye aur mail Sent label me dikhe."
            ),
            PlatformAtlas.Screen(
                "Login page (gatekeeper)",
                listOf("Sign in", "Email or phone", "Next"),
                listOf(
                    PlatformAtlas.Element("Sign in", "login ka unwaan", "page ke center", "Google login"),
                    PlatformAtlas.Element("Email or phone", "email ya number", "center field", "user khud likhega"),
                    PlatformAtlas.Element("Next", "agay", "field ke neeche right, neela", "password page"),
                    PlatformAtlas.Element("Enter your password", "password likho", "center field", "user khud likhega"),
                    PlatformAtlas.Element("Forgot password?", "password bhool gaye", "field ke neeche", "recovery — user ka kaam")
                ),
                "1) Sign in page dikhe to RUK jao, user khud login karega. 2) Password/OTP " +
                    "kabhi mat mango, mat likho. VERIFY: login ke baad Inbox aaye aur avatar " +
                    "par sahi email dikhe tab compose karo."
            ),
            PlatformAtlas.Screen(
                "Published verification (Sent, web)",
                listOf("Sent", "To:", "Message sent"),
                listOf(
                    PlatformAtlas.Element("Sent label", "bheje hue mail", "left menu", "sent list"),
                    PlatformAtlas.Element("To: recipient + Subject", "kis ko, kya unwaan", "mail row me", "tasdeeq"),
                    PlatformAtlas.Element("Message sent / Undo / View message", "mail gaya / wapas lo / dekho", "send ke baad bottom-left patti", "fori saboot"),
                    PlatformAtlas.Element("Scheduled label", "waqt par jane wale mail", "left menu", "schedule ki tasdeeq")
                ),
                "1) Send ke baad left menu se Sent kholo. 2) Naya mail upar, sahi " +
                    "recipient/subject/waqt ke sath dekho. 3) Schedule kiya ho to Scheduled " +
                    "label me dekho. VERIFY: Sent me dikhna hi asal saboot hai; Drafts me " +
                    "para mail bheja hua nahi hota."
            )
        ), "Login gatekeeper: Sign in page aye to ruk jao, user khud login karega; " +
            "password/OTP kabhi mat mango, mat likho. Dialogs: 'Discard draft?' band " +
            "karne par; attachment bhoolne ki warning parho."),

        PlatformAtlas.AppMap("google.com", "Google Search Web (google.com)", listOf(
            PlatformAtlas.Screen(
                "Search home (web)",
                listOf("Google Search", "I'm Feeling Lucky", "Sign in"),
                listOf(
                    PlatformAtlas.Element("Search box", "talaash likho", "page ke center", "sawal/lafz likho"),
                    PlatformAtlas.Element("Google Search", "talaash karo", "search box ke neeche button", "results page"),
                    PlatformAtlas.Element("I'm Feeling Lucky", "seedha pehla result", "search button ke sath", "pehli website"),
                    PlatformAtlas.Element("Search by voice (mic)", "bol kar talaash", "search box ke right", "voice search"),
                    PlatformAtlas.Element("Search by image (camera)", "tasveer se talaash", "search box ke right", "image search"),
                    PlatformAtlas.Element("Sign in", "login karo", "top-right (login na ho to)", "Google login"),
                    PlatformAtlas.Element("Gmail / Images", "mail / tasveerein", "top-right links", "Gmail/Images")
                ),
                "1) google.com kholo, search box me sawal likho, Enter ya Google Search dabao. " +
                    "2) Yahan post/upload nahi hota — ye sirf talaash hai; kisi website par " +
                    "post karna ho to result se usi site par jao. VERIFY: results page par " +
                    "tumhara likha sawal upar dikhna chahiye."
            ),
            PlatformAtlas.Screen(
                "Search results (web)",
                listOf("All", "Images", "Videos", "News"),
                listOf(
                    PlatformAtlas.Element("Search box (upar)", "talaash badlo", "top", "naya sawal"),
                    PlatformAtlas.Element("All / Images / Videos / News tabs", "sab / tasveerein / videos / khabrein", "search box ke neeche", "result ki qism"),
                    PlatformAtlas.Element("Result title (neela link)", "website ka unwaan", "results list", "website khulti hai"),
                    PlatformAtlas.Element("Site domain (chhota pata)", "website ka asal pata", "title ke upar", "nakli site pehchano"),
                    PlatformAtlas.Element("Tools / time filter", "waqt ke hisaab se chhano", "tabs ke right", "taaza results")
                ),
                "1) Result kholne se pehle domain parho (masalan youtube.com, daraz.pk) " +
                    "ke asal site hai. 2) Taaza maloomat ke liye Tools se time filter lagao. " +
                    "VERIFY: khuli website ke address bar me wahi domain ho jo result me tha."
            ),
            PlatformAtlas.Screen(
                "Login page (gatekeeper)",
                listOf("Sign in", "Email or phone", "Next"),
                listOf(
                    PlatformAtlas.Element("Sign in", "login karo", "top-right button", "Google login page"),
                    PlatformAtlas.Element("Email or phone", "email ya number", "center field", "user khud likhega"),
                    PlatformAtlas.Element("Next", "agay", "field ke neeche right, neela", "password page"),
                    PlatformAtlas.Element("Enter your password", "password likho", "center field", "user khud likhega")
                ),
                "1) Talaash ke liye login lazmi nahi. 2) Sign in page aye aur login " +
                    "zaroori ho to RUK jao, user khud login karega; password/OTP kabhi " +
                    "mat mango, mat likho. VERIFY: login ke baad top-right par avatar dikhe."
            ),
            PlatformAtlas.Screen(
                "Verification (sahi result / sahi site)",
                listOf("About this result", "domain"),
                listOf(
                    PlatformAtlas.Element("Domain in address bar", "asal pata", "browser ke top", "site ki pehchan"),
                    PlatformAtlas.Element("Result date", "result ki tareekh", "result ke sath", "taaza hai ya purana"),
                    PlatformAtlas.Element("About this result (⋮)", "is result ke baare me", "result ke right", "site ki maloomat")
                ),
                "1) Koi maloomat aagay bhejne se pehle source site aur tareekh parho. " +
                    "2) Login/post wali site ho to domain harf ba harf milao. " +
                    "VERIFY: sahi domain + taaza tareekh dikhe tab hi result par bharosa karo."
            )
        ), "Login gatekeeper: talaash baghair login ke hoti hai; Sign in aye to user " +
            "khud login karega, password/OTP kabhi mat mango, mat likho. Dialogs: " +
            "cookies/location ki ijazat par user ka faisla; ishtehaar (Sponsored) ko " +
            "asal result samajh kar mat kholo.")
    )

    // ------------------------------------------------------------ Helpers

    /** Chhota, saaf text: lowercase, apostrophe gayab, nishan space ban jate hain. */
    private fun norm(s: String): String =
        " " + s.lowercase()
            .replace("'", "")
            .replace("’", "")
            .replace("&", " and ")
            .replace(Regex("[^a-z0-9%✓]+"), " ")
            .trim() + " "

    private fun has(t: String, vararg phrases: String): Boolean =
        phrases.any { t.contains(it) }

    /**
     * Screen par dikhne wale labels se composer ki qism pehchano.
     * Sirf labels par faisla hota hai (pure function, koi side effect nahi).
     * Wapas: POLL / REEL / VIDEO_UPLOAD / PHOTO_POST / TEXT_POST /
     * STORY / LIVE / MESSAGE / LOGIN / UNKNOWN
     */
    fun composerKind(screenText: String): String {
        val t = norm(screenText)
        if (t.isBlank()) return "UNKNOWN"

        // Login gatekeeper sab se pehle: password field + Log in/Sign in.
        if (has(t, "password") &&
            has(t, "log in", "login", "sign in", "forgot password")) return "LOGIN"
        if (has(t, "email or phone", "phone number username or email") &&
            has(t, "sign in", "log in", "next")) return "LOGIN"

        // Poll: sawal + option fields.
        if (has(t, "create poll", "add poll", "poll sticker") ||
            (has(t, "option 1") && has(t, "option 2")) ||
            (has(t, "ask a question") && has(t, "option")) ||
            (has(t, "add option") && has(t, "question", "poll", "option"))) return "POLL"

        // Live setup: Go live ke sath title/audience.
        if (has(t, "you are live", "go live now") ||
            (has(t, "go live") &&
                has(t, "add a title", "add title", "audience", "who can watch", "title"))) return "LIVE"

        // Reel editor: reel + Add audio / cover / describe.
        if (has(t, "new reel", "create reel", "describe your reel", "reel editor") ||
            (has(t, "reel") && has(t, "add audio", "edit cover", "add music"))) return "REEL"

        // Story / Status composer.
        if (has(t, "create story", "share to story", "add to story") ||
            (has(t, "your story") && has(t, "close friends", "send to", "share")) ||
            (has(t, "my status") && has(t, "status privacy", "send", "add a caption"))) return "STORY"

        // Message: chat field, email compose, seller chat, media kisi ko bhejna.
        if (has(t, "type a message", "compose email") ||
            (has(t, "subject") && has(t, "compose", "new message", "recipients")) ||
            (has(t, "add a caption") && has(t, "recipient")) ||
            (has(t, "document") && has(t, "gallery") &&
                has(t, "attach", "poll", "contact", "location"))) return "MESSAGE"

        // Photo post: caption + Share/Post, gallery picker, photo mode.
        if ((has(t, "write a caption") && has(t, "share", "new post")) ||
            (has(t, "add caption", "add a caption") && has(t, "post", "next")) ||
            (has(t, "new post") && has(t, "gallery", "select", "next")) ||
            has(t, "select from computer", "create new post") ||
            (has(t, "add description") && has(t, "photo"))) return "PHOTO_POST"

        // Video upload: title/visibility/audience, who can watch, checks.
        if (has(t, "upload video", "uploading", "create a short", "video details") ||
            (has(t, "add a title", "title") && has(t, "visibility", "audience", "made for kids")) ||
            (has(t, "who can watch") && has(t, "post", "everyone")) ||
            (has(t, "checks") && has(t, "visibility")) ||
            (has(t, "add sound") && has(t, "next", "stickers", "text")) ||
            (has(t, "select video", "select files") && has(t, "caption", "post", "upload"))) return "VIDEO_UPLOAD"

        // Text post / review: sirf likhne wala composer.
        if (has(t, "whats on your mind", "create post", "write something",
                "say something about this", "write a review", "rate this app")) return "TEXT_POST"

        return "UNKNOWN"
    }

    /**
     * Publish hone ka saboot screen par hai ya nahi (pure function).
     * intent: user ka maqsad, masalan "youtube upload", "facebook post",
     * "instagram reel", "tiktok video", "whatsapp message", "gmail",
     * "poll", "story", "live", "daraz order", "review".
     * Composer ke button (Post/Share/Upload) akelay saboot NAHI hain —
     * verification nishan chahiye: Content list, profile grid, Just now,
     * tick marks, Sent, votes waghera.
     */
    fun publishSign(intent: String, screenText: String): Boolean {
        val i = norm(intent)
        val t = norm(screenText)
        val raw = screenText.lowercase()
        if (t.isBlank()) return false

        // Nakami / adhoora kaam kabhi publish nahi hota.
        if (has(t, "upload failed", "post failed", "failed to send", "couldnt post",
                "couldnt upload", "message failed", "not sent", "saved to drafts",
                "draft saved", "error uploading")) return false
        val completePhrase = has(t, "video published", "upload complete",
            "post published", "message sent", "your post has been shared",
            "post shared", "reel shared", "story posted", "order placed",
            "review submitted", "download complete", "backup complete")
        if (!completePhrase &&
            has(t, "uploading", "processing", "sending", "backing up")) return false

        return when {
            has(i, "poll") ->
                has(t, "view votes", "votes", "%") &&
                    has(t, "option", "question", "poll") &&
                    !has(t, "create poll", "add option")

            has(i, "story", "status") ->
                completePhrase ||
                    (has(t, "your story", "my status") &&
                        has(t, "views", "seen by", "just now", "viewers"))

            has(i, "live") ->
                has(t, "you are live", "live now", "viewers watching") ||
                    (has(t, "live") && has(t, "viewers", "end live", "finish"))

            has(i, "whatsapp") ->
                raw.contains("✓✓") ||
                    has(t, "delivered", "read", "seen by", "double blue tick",
                        "double grey tick", "message sent")

            has(i, "gmail", "email", "mail") ->
                has(t, "message sent") ||
                    (has(t, " sent ") && (raw.contains("to:") || has(t, "subject", "view message")))

            has(i, "facebook", " fb ") ->
                has(t, "post published", "your post") ||
                    (has(t, "just now") && has(t, "like", "comment", "share")) ||
                    (has(t, "view post") && has(t, "like", "comment", "share"))

            has(i, "instagram", " insta ", " ig ", "reel") ->
                has(t, "your post has been shared", "post shared", "reel shared", "your reel") ||
                    (has(t, "posts") && has(t, "followers") && has(t, "following")) ||
                    (has(t, "just now") && has(t, "caption", "views", "like"))

            has(i, "tiktok", "tik tok") ->
                has(t, "video posted", "posted successfully") ||
                    (has(t, "following") && has(t, "followers") && has(t, "likes")) ||
                    (has(t, "profile") && has(t, "views") && has(t, "videos"))

            has(i, "youtube", " yt ", "short", "video", "upload") ->
                has(t, "video published", "upload complete",
                    "your video is now public", "video is now public") ||
                    (has(t, "your videos", "channel content", "content") &&
                        has(t, "public", "unlisted") &&
                        has(t, "views", "date", "just now", "videos", "shorts")) ||
                    (has(t, "public") && has(t, "views") && has(t, "just now", "ago"))

            has(i, "daraz", "order") ->
                has(t, "order placed") ||
                    (has(t, "my orders") && has(t, "to ship", "to pay", "to receive", "order")) ||
                    (has(t, "my reviews") && has(t, "review"))

            has(i, "review") ->
                has(t, "review submitted", "your review", "my reviews")

            has(i, "gallery", "photos", "album", "backup", "share link") ->
                has(t, "link copied", "backed up", "backup complete", "shared album")

            has(i, "download") ->
                has(t, "download complete", "downloaded") ||
                    (has(t, "downloads") && has(t, "open"))

            has(i, "message", "chat") ->
                raw.contains("✓✓") ||
                    has(t, "message sent", "delivered", "read", "seen by")

            else ->
                completePhrase ||
                    (has(t, "just now") && has(t, "like", "comment", "share", "views")) ||
                    (has(t, "public") && has(t, "views")) ||
                    has(t, "link copied", "backed up", "order placed")
        }
    }

    /**
     * User ke hukum me website/domain/platform-web ka zikr ho to us site
     * ka map prompt ke liye wapas karo, warna khaali string.
     * Sirf "YouTube par upload karo" par ye khaali rahega (wo app ka kaam
     * hai); "youtube.com", "browser me YouTube", "Facebook website" par
     * web map milega.
     */
    fun webForText(userText: String): String {
        val raw = userText.lowercase()
        val t = norm(userText)

        // Domain seedha likha ho to wahi site pakki hai.
        val byDomain = when {
            raw.contains("mail.google.com") || raw.contains("gmail.com") -> "mail.google.com"
            raw.contains("youtube.com") -> "youtube.com"
            raw.contains("facebook.com") -> "facebook.com"
            raw.contains("instagram.com") -> "instagram.com"
            raw.contains("tiktok.com") -> "tiktok.com"
            raw.contains("daraz.pk") -> "daraz.pk"
            raw.contains("google.com") -> "google.com"
            else -> null
        }
        val domain = byDomain ?: run {
            // "Google search" khud web talaash hai, alag ishara nahi chahiye.
            if (has(t, "google search")) return sitePrompt(
                WEB_SITES.first { it.pkg == "google.com" })
            // Warna web ka ishara + platform ka naam, dono lazmi hain.
            val webHint = has(t, "web", "website", "browser", "chrome",
                "desktop site", "site par", "site kholo", "site me")
            if (!webHint) return ""
            when {
                has(t, "gmail", "mail google") -> "mail.google.com"
                has(t, "youtube", " yt ") -> "youtube.com"
                has(t, "facebook", " fb ") -> "facebook.com"
                has(t, "instagram", " insta ", " ig ") -> "instagram.com"
                has(t, "tiktok", "tik tok") -> "tiktok.com"
                has(t, "daraz") -> "daraz.pk"
                has(t, "google search", "google") -> "google.com"
                else -> return ""
            }
        }
        val site = WEB_SITES.firstOrNull { it.pkg == domain } ?: return ""
        return sitePrompt(site)
    }

    private fun sitePrompt(site: PlatformAtlas.AppMap): String {
        val sb = StringBuilder("\nWEB ATLAS — ")
            .append(site.name).append(" ka map (browser me):\n")
        for (screen in site.screens) {
            sb.append("Screen '").append(screen.name).append("': ")
                .append(screen.elements.joinToString(", ") {
                    it.label + " (" + it.area + ")"
                }).append(". Rasta: ").append(screen.paths).append("\n")
        }
        sb.append("Dialogs: ").append(site.dialogs).append("\n")
        sb.append("QAAIDA: address bar me domain parh kar confirm karo, login page " +
            "aye to ruk jao (user khud login karega), aur publish ke baad " +
            "verification screen par naya content dekh kar hi mukammal bolo.\n")
        return sb.toString()
    }
}

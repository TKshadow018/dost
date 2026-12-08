package com.snigtus.dost

import androidx.compose.ui.unit.LayoutDirection
import java.util.Locale

enum class AppLanguage(
    val storageCode: String,
    val nativeName: String,
    val isRightToLeft: Boolean,
    val aiLanguageName: String
) {
    ENGLISH("en", "English", false, "English"),
    BANGLA("bn", "বাংলা", false, "Bangla"),
    HINDI("hi", "हिन्दी", false, "Hindi"),
    JAPANESE("ja", "日本語", false, "Japanese"),
    URDU("ur", "اردو", true, "Urdu");

    companion object {
        fun fromStorageCode(code: String?): AppLanguage? =
            entries.firstOrNull { it.storageCode == code }
    }
}

internal data class LocalizedCopy(
    val english: String,
    val bangla: String,
    val hindi: String,
    val japanese: String,
    val urdu: String
) {
    fun resolve(language: AppLanguage): String = when (language) {
        AppLanguage.ENGLISH -> english
        AppLanguage.BANGLA -> bangla
        AppLanguage.HINDI -> hindi
        AppLanguage.JAPANESE -> japanese
        AppLanguage.URDU -> urdu
    }
}

internal object AppLocalizations {
    private val strings = mapOf(
        "The app owner needs to configure Firebase to enable sign-in." to LocalizedCopy(
            "The app owner needs to configure Firebase to enable sign-in.",
            "সাইন ইন চালু করতে অ্যাপের মালিককে Firebase কনফিগার করতে হবে।",
            "साइन-इन चालू करने के लिए ऐप के मालिक को Firebase कॉन्फ़िगर करना होगा।",
            "サインインを有効にするには、アプリの管理者がFirebaseを設定する必要があります。",
            "سائن اِن فعال کرنے کے لیے ایپ کے مالک کو Firebase ترتیب دینا ہوگا۔"
        ),
        "Enter a valid email address." to LocalizedCopy(
            "Enter a valid email address.",
            "সঠিক ইমেইল ঠিকানা লিখুন।",
            "सही ईमेल पता दर्ज करें।",
            "正しいメールアドレスを入力してください。",
            "درست ای میل پتہ درج کریں۔"
        ),
        "Enter your password." to LocalizedCopy(
            "Enter your password.",
            "আপনার পাসওয়ার্ড লিখুন।",
            "अपना पासवर्ड दर्ज करें।",
            "パスワードを入力してください。",
            "اپنا پاس ورڈ درج کریں۔"
        ),
        "Use a password with at least 6 characters." to LocalizedCopy(
            "Use a password with at least 6 characters.",
            "পাসওয়ার্ড অন্তত ৬ অক্ষরের হতে হবে।",
            "पासवर्ड कम से कम 6 अक्षरों का होना चाहिए।",
            "パスワードは6文字以上にしてください。",
            "پاس ورڈ کم از کم 6 حروف کا ہونا چاہیے۔"
        ),
        "Dost logo" to LocalizedCopy(
            "Dost logo",
            "Dost-এর লোগো",
            "Dost का लोगो",
            "Dostロゴ",
            "Dost کا لوگو"
        ),
        "Reset your password" to LocalizedCopy(
            "Reset your password",
            "পাসওয়ার্ড রিসেট করুন",
            "पासवर्ड रीसेट करें",
            "パスワードを再設定",
            "پاس ورڈ ری سیٹ کریں"
        ),
        "We’ll email a reset link." to LocalizedCopy(
            "We’ll email a reset link.",
            "আপনার ইমেইলে একটি রিসেট লিংক পাঠানো হবে।",
            "आपके ईमेल पर रीसेट लिंक भेजा जाएगा।",
            "リセット用リンクをメールで送信します。",
            "آپ کے ای میل پر ری سیٹ لنک بھیج دیا جائے گا۔"
        ),
        "Verify your email" to LocalizedCopy(
            "Verify your email",
            "ইমেইল যাচাই করুন",
            "ईमेल सत्यापित करें",
            "メールアドレスの確認",
            "ای میل کی تصدیق کریں"
        ),
        "Link sent to %s. Verify it, then return here." to LocalizedCopy(
            "Link sent to %s. Verify it, then return here.",
            "%s ঠিকানায় লিংক পাঠানো হয়েছে। যাচাই করে এখানে ফিরে আসুন।",
            "%s पर लिंक भेजा गया है। सत्यापित करके यहाँ लौटें।",
            "%s にリンクを送信しました。確認後、こちらに戻ってください。",
            "%s پر لنک بھیج دیا گیا ہے۔ تصدیق کے بعد یہاں واپس آئیں۔"
        ),
        "Welcome back" to LocalizedCopy(
            "Welcome back",
            "আবার স্বাগতম",
            "वापस स्वागत है",
            "おかえりなさい",
            "خوش آمدید"
        ),
        "Create account" to LocalizedCopy(
            "Create account",
            "অ্যাকাউন্ট তৈরি করুন",
            "खाता बनाएँ",
            "アカウント作成",
            "اکاؤنٹ بنائیں"
        ),
        "Chats stay separate for each account on this device." to LocalizedCopy(
            "Chats stay separate for each account on this device.",
            "এই ডিভাইসে প্রতিটি অ্যাকাউন্টের চ্যাট আলাদাভাবে সংরক্ষিত থাকে।",
            "इस डिवाइस पर हर खाते की चैट अलग रहती है।",
            "この端末では、アカウントごとにチャットが分けて保存されます。",
            "اس آلے پر ہر اکاؤنٹ کی چیٹس الگ رہتی ہیں۔"
        ),
        "Continue with Google" to LocalizedCopy(
            "Continue with Google",
            "Google দিয়ে চালিয়ে যান",
            "Google से जारी रखें",
            "Googleで続行",
            "Google کے ساتھ جاری رکھیں"
        ),
        "Google sign-in is unavailable." to LocalizedCopy(
            "Google sign-in is unavailable.",
            "এই মুহূর্তে Google সাইন-ইন ব্যবহার করা যাচ্ছে না।",
            "अभी Google साइन-इन उपलब्ध नहीं है।",
            "現在Googleサインインは利用できません。",
            "اس وقت Google سائن اِن دستیاب نہیں ہے۔"
        ),
        "or email" to LocalizedCopy(
            "or email",
            "অথবা ইমেইল",
            "या ईमेल",
            "またはメール",
            "یا ای میل"
        ),
        "Email address" to LocalizedCopy(
            "Email address",
            "ইমেইল ঠিকানা",
            "ईमेल पता",
            "メールアドレス",
            "ای میل پتہ"
        ),
        "Password" to LocalizedCopy(
            "Password",
            "পাসওয়ার্ড",
            "पासवर्ड",
            "パスワード",
            "پاس ورڈ"
        ),
        "Hide" to LocalizedCopy(
            "Hide",
            "লুকান",
            "छिपाएँ",
            "隠す",
            "چھپائیں"
        ),
        "Show" to LocalizedCopy(
            "Show",
            "দেখান",
            "दिखाएँ",
            "表示",
            "دکھائیں"
        ),
        "Email sign-in is unavailable." to LocalizedCopy(
            "Email sign-in is unavailable.",
            "এই মুহূর্তে ইমেইল সাইন-ইন ব্যবহার করা যাচ্ছে না।",
            "अभी ईमेल साइन-इन उपलब्ध नहीं है।",
            "現在メールでのサインインは利用できません。",
            "اس وقت ای میل سائن اِن دستیاب نہیں ہے۔"
        ),
        "Sign in" to LocalizedCopy(
            "Sign in",
            "সাইন ইন",
            "साइन इन करें",
            "サインイン",
            "سائن اِن"
        ),
        "Send reset link" to LocalizedCopy(
            "Send reset link",
            "রিসেট লিংক পাঠান",
            "रीसेट लिंक भेजें",
            "リセットリンクを送信",
            "ری سیٹ لنک بھیجیں"
        ),
        "I've verified my email" to LocalizedCopy(
            "I've verified my email",
            "ইমেইল যাচাই করেছি",
            "मैंने ईमेल सत्यापित कर लिया है",
            "メールを確認しました",
            "میں نے ای میل کی تصدیق کر لی"
        ),
        "Forgot password?" to LocalizedCopy(
            "Forgot password?",
            "পাসওয়ার্ড ভুলে গেছেন?",
            "पासवर्ड भूल गए?",
            "パスワードをお忘れですか？",
            "پاس ورڈ بھول گئے؟"
        ),
        "New here? Create an account" to LocalizedCopy(
            "New here? Create an account",
            "নতুন? অ্যাকাউন্ট তৈরি করুন",
            "नए हैं? खाता बनाएँ",
            "初めてですか？アカウントを作成",
            "نئے ہیں؟ اکاؤنٹ بنائیں"
        ),
        "Back to sign in" to LocalizedCopy(
            "Back to sign in",
            "সাইন ইন-এ ফিরুন",
            "साइन इन पर वापस जाएँ",
            "サインインに戻る",
            "سائن اِن پر واپس جائیں"
        ),
        "Resend verification email" to LocalizedCopy(
            "Resend verification email",
            "যাচাই ইমেইল আবার পাঠান",
            "सत्यापन ईमेल दोबारा भेजें",
            "確認メールを再送",
            "تصدیقی ای میل دوبارہ بھیجیں"
        ),
        "Already have an account? Sign in" to LocalizedCopy(
            "Already have an account? Sign in",
            "আগে থেকেই অ্যাকাউন্ট আছে? সাইন ইন করুন",
            "पहले से खाता है? साइन इन करें",
            "すでにアカウントをお持ちですか？サインイン",
            "پہلے سے اکاؤنٹ ہے؟ سائن اِن کریں"
        ),
        "Create your profile" to LocalizedCopy(
            "Create your profile",
            "প্রোফাইল তৈরি করুন",
            "अपनी प्रोफ़ाइल बनाएँ",
            "プロフィールを作成",
            "پروفائل بنائیں"
        ),
        "Tell us a little about yourself." to LocalizedCopy(
            "Tell us a little about yourself.",
            "নিজের সম্পর্কে কিছু তথ্য দিন।",
            "अपने बारे में थोड़ी जानकारी दें।",
            "あなたについて簡単に教えてください。",
            "اپنے بارے میں تھوڑا سا بتائیں۔"
        ),
        "Name" to LocalizedCopy(
            "Name",
            "নাম",
            "नाम",
            "名前",
            "نام"
        ),
        "Please wait…" to LocalizedCopy(
            "Please wait…",
            "অপেক্ষা করুন…",
            "कृपया प्रतीक्षा करें…",
            "お待ちください…",
            "براہِ کرم انتظار کریں…"
        ),
        "Finish" to LocalizedCopy(
            "Finish",
            "সম্পন্ন করুন",
            "पूरा करें",
            "完了",
            "مکمل کریں"
        ),
        "Dost" to LocalizedCopy(
            "Dost",
            "Dost",
            "Dost",
            "Dost",
            "Dost"
        ),
        "A little closer, every day." to LocalizedCopy(
            "A little closer, every day.",
            "প্রতিদিন একটু আরও কাছে।",
            "हर दिन, थोड़ा और करीब।",
            "毎日、少しずつ近くに。",
            "ہر روز، تھوڑا اور قریب۔"
        ),
        "A warm space for the conversations that matter." to LocalizedCopy(
            "A warm space for the conversations that matter.",
            "গুরুত্বপূর্ণ কথোপকথনের জন্য একটি আন্তরিক জায়গা।",
            "ज़रूरी बातों के लिए एक अपनापन भरी जगह।",
            "大切な会話のための、あたたかな場所。",
            "اہم بات چیت کے لیے ایک پُرخلوص جگہ۔"
        ),
        "Check your inbox" to LocalizedCopy(
            "Check your inbox",
            "ইনবক্স চেক করুন",
            "अपना इनबॉक्स देखें",
            "受信トレイを確認してください",
            "اپنا ان باکس چیک کریں"
        ),
        "Create your account" to LocalizedCopy(
            "Create your account",
            "অ্যাকাউন্ট তৈরি করুন",
            "अपना खाता बनाएँ",
            "アカウントを作成してください",
            "اپنا اکاؤنٹ بنائیں"
        ),
        "Email" to LocalizedCopy(
            "Email",
            "ইমেইল",
            "ईमेल",
            "メール",
            "ای میل"
        ),
        "  or  " to LocalizedCopy(
            "  or  ",
            "  অথবা  ",
            "  या  ",
            "  または  ",
            "  یا  "
        ),
        "New to Dost? Create an account" to LocalizedCopy(
            "New to Dost? Create an account",
            "Dost-এ নতুন? অ্যাকাউন্ট তৈরি করুন",
            "Dost पर नए हैं? खाता बनाएँ",
            "Dostは初めてですか？アカウントを作成",
            "Dost پر نئے ہیں؟ اکاؤنٹ بنائیں"
        ),
        "Use at least 6 characters for your password." to LocalizedCopy(
            "Use at least 6 characters for your password.",
            "পাসওয়ার্ড অন্তত ৬ অক্ষরের রাখুন।",
            "पासवर्ड कम से कम 6 अक्षरों का रखें।",
            "パスワードは6文字以上にしてください。",
            "پاس ورڈ کم از کم 6 حروف کا رکھیں۔"
        ),
        "Female" to LocalizedCopy(
            "Female",
            "নারী",
            "महिला",
            "女性",
            "خاتون"
        ),
        "Male" to LocalizedCopy(
            "Male",
            "পুরুষ",
            "पुरुष",
            "男性",
            "مرد"
        ),
        "Non-binary" to LocalizedCopy(
            "Non-binary",
            "নন-বাইনারি",
            "नॉन-बाइनरी",
            "ノンバイナリー",
            "نان بائنری"
        ),
        "Prefer not to say" to LocalizedCopy(
            "Prefer not to say",
            "বলতে চাই না",
            "नहीं बताना चाहते",
            "回答しない",
            "نہیں بتانا چاہتے"
        ),
        "Gender" to LocalizedCopy(
            "Gender",
            "লিঙ্গ",
            "लिंग",
            "性別",
            "صنف"
        ),
        "Dost is intended for people aged 13 and older." to LocalizedCopy(
            "Dost is intended for people aged 13 and older.",
            "Dost ১৩ বছর বা তার বেশি বয়সীদের জন্য তৈরি।",
            "Dost 13 वर्ष और उससे अधिक उम्र के लोगों के लिए है।",
            "Dostは13歳以上の方を対象としています。",
            "Dost 13 سال اور اس سے زائد عمر کے افراد کے لیے ہے۔"
        ),
        "Enter the friend's age as a whole number from 18 to 120." to LocalizedCopy(
            "Enter the friend's age as a whole number from 18 to 120.",
            "বন্ধুর বয়স ১৮ থেকে ১২০-এর মধ্যে একটি পূর্ণ সংখ্যা লিখুন।",
            "दोस्त की उम्र 18 से 120 के बीच एक पूरी संख्या में लिखें।",
            "友だちの年齢を18〜120の整数で入力してください。",
            "دوست کی عمر 18 سے 120 کے درمیان پورے عدد میں درج کریں۔"
        ),
        "This friend is under 18, so the love meter stays off." to LocalizedCopy(
            "This friend is under 18, so the love meter stays off.",
            "এই বন্ধুর বয়স ১৮-এর কম, তাই লাভ মিটার বন্ধ থাকবে।",
            "यह दोस्त 18 वर्ष से कम उम्र का है, इसलिए लव मीटर बंद रहेगा।",
            "この友だちは18歳未満のため、ラブメーターはオフのままです。",
            "یہ دوست 18 سال سے کم عمر ہے، اس لیے لو میٹر بند رہے گا۔"
        ),
        "You are under 18, so the love meter stays off with every friend." to LocalizedCopy(
            "You are under 18, so the love meter stays off with every friend.",
            "আপনার বয়স ১৮-এর কম, তাই কোনো বন্ধুর সাথেই লাভ মিটার চালু হবে না।",
            "आपकी उम्र 18 वर्ष से कम है, इसलिए किसी भी दोस्त के साथ लव मीटर नहीं चलेगा।",
            "あなたは18歳未満のため、すべての友だちとのラブメーターはオフになります。",
            "آپ کی عمر 18 سال سے کم ہے، اس لیے کسی بھی دوست کے ساتھ لو میٹر آن نہیں ہوگا۔"
        ),
        "Your profile and chats stay on this device." to LocalizedCopy(
            "Your profile and chats stay on this device.",
            "আপনার প্রোফাইল ও চ্যাট এই ডিভাইসেই সংরক্ষিত থাকে।",
            "आपकी प्रोफ़ाइल और चैट इसी डिवाइस पर रहते हैं।",
            "プロフィールとチャットはこの端末に保存されます。",
            "آپ کا پروفائل اور چیٹس اسی آلے پر رہتے ہیں۔"
        )
    )

    fun getString(language: AppLanguage, key: String, vararg arguments: Any): String {
        val copy = strings[key] ?: throw IllegalArgumentException("Missing localized string key: $key")
        val text = copy.resolve(language)
        return if (arguments.isEmpty()) text else String.format(Locale.ROOT, text, *arguments)
    }
}

internal fun layoutDirectionFor(language: AppLanguage): LayoutDirection =
    if (language.isRightToLeft) LayoutDirection.Rtl else LayoutDirection.Ltr

internal enum class LocalizedText(
    private val english: String,
    private val bangla: String,
    private val hindi: String,
    private val japanese: String,
    private val urdu: String
) {
    ADD_FRIEND_TITLE("Add a friend", "বন্ধু যোগ করুন", "दोस्त जोड़ें", "友だちを追加", "دوست شامل کریں"),
    FRIEND_NAME("Name", "নাম", "नाम", "名前", "نام"),
    FRIEND_AGE("Age", "বয়স", "उम्र", "年齢", "عمر"),
    FRIEND_TIMEZONE("Friend timezone", "বন্ধুর সময় অঞ্চল", "दोस्त का टाइम ज़ोन", "友だちのタイムゾーン", "دوست کا ٹائم زون"),
    DAILY_BUSY_SCHEDULE("Daily busy schedule", "দৈনিক ব্যস্ত সময়", "रोज़ाना व्यस्त समय", "毎日の忙しい時間帯", "روزانہ مصروف اوقات"),
    SCHOOL("School", "স্কুল", "स्कूल", "学校", "اسکول"),
    WORK("Work", "কাজ", "काम", "仕事", "کام"),
    SCHEDULE_STARTS("Starts %s", "%s থেকে শুরু", "%s से शुरू", "%sから開始", "%s سے شروع"),
    SCHEDULE_DURATION("%dh", "%d ঘণ্টা", "%d घंटे", "%d時間", "%d گھنٹے"),
    SCHEDULE_HOURS("%d hours", "%d ঘণ্টা", "%d घंटे", "%d時間", "%d گھنٹے"),
    SCHEDULE_UNTIL("until %s", "%s পর্যন্ত", "%s तक", "%sまで", "%s تک"),
    BUSY_SCHEDULE_NOTE(
        "Busy times use %s local time. Replies resume 30 minutes after the busy window.",
        "ব্যস্ত সময় %s স্থানীয় সময় অনুযায়ী নির্ধারিত। ব্যস্ত সময় শেষ হওয়ার ৩০ মিনিট পর রিপ্লাই আবার শুরু হবে।",
        "व्यस्त समय %s के स्थानीय समय के अनुसार है। व्यस्त समय समाप्त होने के 30 मिनट बाद जवाब फिर शुरू होंगे।",
        "忙しい時間は%sの現地時間で設定されます。終了から30分後に返信が再開します。",
        "مصروف اوقات %s کے مقامی وقت کے مطابق ہیں۔ مصروف وقت ختم ہونے کے 30 منٹ بعد جوابات دوبارہ شروع ہوں گے۔"
    ),
    NO_PHOTO_SELECTED("No photo selected", "কোনো ছবি বাছাই করা হয়নি", "कोई फ़ोटो नहीं चुनी गई", "写真が未選択です", "کوئی تصویر منتخب نہیں کی گئی"),
    PHOTO_SELECTED("Photo selected", "ছবি বাছাই হয়েছে", "फ़ोटो चुनी गई", "写真を選択済み", "تصویر منتخب کر لی گئی"),
    CHOOSE_PHOTO("Choose photo", "ছবি বাছুন", "फ़ोटो चुनें", "写真を選ぶ", "تصویر چنیں"),
    CHANGE_PHOTO("Change photo", "ছবি পরিবর্তন করুন", "फ़ोटो बदलें", "写真を変更", "تصویر تبدیل کریں"),
    REMOVE("Remove", "সরান", "हटाएँ", "削除", "ہٹائیں"),
    ADD("Add", "যোগ করুন", "जोड़ें", "追加", "شامل کریں"),
    CANCEL("Cancel", "বাতিল", "रद्द करें", "キャンセル", "منسوخ کریں"),
    CLOSE("Close", "বন্ধ করুন", "बंद करें", "閉じる", "بند کریں"),
    YOUR_TIMEZONE("Your timezone", "আপনার সময় অঞ্চল", "आपका टाइम ज़ोन", "あなたのタイムゾーン", "آپ کا ٹائم زون"),
    AI_PROVIDER_MODEL("AI provider and model", "AI প্রোভাইডার ও মডেল", "AI प्रदाता और मॉडल", "AIプロバイダーとモデル", "AI فراہم کنندہ اور ماڈل"),
    CHAT_ARCHIVE_NOTICE(
        "Chat messages and AI replies are saved in a private server archive.",
        "চ্যাট মেসেজ ও AI-এর রিপ্লাই একটি প্রাইভেট সার্ভার আর্কাইভে সংরক্ষিত হয়।",
        "चैट संदेश और AI के जवाब एक निजी सर्वर आर्काइव में सहेजे जाते हैं।",
        "チャットメッセージとAIの返信は、非公開のサーバーアーカイブに保存されます。",
        "چیٹ پیغامات اور AI کے جوابات ایک نجی سرور آرکائیو میں محفوظ ہوتے ہیں۔"
    ),
    OPENROUTER_API_KEY("Optional personal OpenRouter API key", "ব্যক্তিগত OpenRouter API কী (ঐচ্ছিক)", "व्यक्तिगत OpenRouter API कुंजी (वैकल्पिक)", "個人用OpenRouter APIキー（任意）", "ذاتی OpenRouter API کلید (اختیاری)"),
    SERVER_KEY_PLACEHOLDER(
        "Leave blank to use Dost's configured server key",
        "Dost-এর সার্ভার কী ব্যবহার করতে খালি রাখুন",
        "Dost की सर्वर कुंजी इस्तेमाल करने के लिए खाली छोड़ें",
        "Dostのサーバーキーを使う場合は空欄のままにしてください",
        "Dost کی سرور کلید استعمال کرنے کے لیے خالی چھوڑ دیں"
    ),
    API_KEY_GUIDANCE(
        "Optional. Dost's configured server key is used unless you save a personal key here.",
        "ঐচ্ছিক। এখানে নিজের কী সেভ না করলে Dost-এর নির্ধারিত সার্ভার কী ব্যবহার হবে।",
        "वैकल्पिक। यहाँ अपनी कुंजी सेव न करने पर Dost की सर्वर कुंजी इस्तेमाल होगी।",
        "任意です。個人用キーを保存しない場合は、Dostのサーバーキーが使われます。",
        "اختیاری ہے۔ یہاں ذاتی کلید محفوظ نہ کرنے پر Dost کی سرور کلید استعمال ہوگی۔"
    ),
    HIDE("Hide", "লুকান", "छिपाएँ", "隠す", "چھپائیں"),
    SHOW("Show", "দেখান", "दिखाएँ", "表示", "دکھائیں"),
    PREFERRED_MODEL("Preferred OpenRouter model", "পছন্দের OpenRouter মডেল", "पसंदीदा OpenRouter मॉडल", "優先するOpenRouterモデル", "ترجیحی OpenRouter ماڈل"),
    MODEL_MAY_BE_SLOW("(may be slow)", "(ধীর হতে পারে)", "(धीमा हो सकता है)", "（時間がかかる場合があります）", "(سست ہو سکتا ہے)"),
    MODEL_GUIDANCE(
        "Choose a model from the list or type any OpenRouter model ID. Your choice is saved as the preferred model. Photos require a vision-capable model. Paid or custom models require your own key; the key is encrypted on this device and never written to logs.",
        "তালিকা থেকে মডেল বেছে নিন অথবা যেকোনো OpenRouter মডেল আইডি লিখুন। আপনার পছন্দ পছন্দের মডেল হিসেবে সেভ থাকবে। ছবি পাঠাতে ভিশন-সাপোর্টেড মডেল লাগবে। পেইড বা কাস্টম মডেলের জন্য নিজের কী প্রয়োজন; কীটি এই ডিভাইসে এনক্রিপ্টেড থাকে এবং কখনো লগে লেখা হয় না।",
        "सूची से मॉडल चुनें या OpenRouter की कोई भी मॉडल ID लिखें। आपकी पसंद पसंदीदा मॉडल के रूप में सेव रहेगी। फ़ोटो के लिए विज़न-सक्षम मॉडल ज़रूरी है। सशुल्क या कस्टम मॉडल के लिए अपनी कुंजी चाहिए; यह कुंजी इस डिवाइस पर एन्क्रिप्ट रहती है और लॉग में कभी नहीं लिखी जाती।",
        "一覧からモデルを選ぶか、OpenRouterのモデルIDを入力してください。選択内容は優先モデルとして保存されます。写真の送信には画像対応モデルが必要です。有料・カスタムモデルには個人用キーが必要で、キーは端末内で暗号化されログには記録されません。",
        "فہرست سے ماڈل منتخب کریں یا OpenRouter کی کوئی بھی ماڈل ID درج کریں۔ آپ کا انتخاب ترجیحی ماڈل کے طور پر محفوظ رہے گا۔ تصاویر کے لیے وژن سپورٹ والا ماڈل ضروری ہے۔ بامعاوضہ یا کسٹم ماڈلز کے لیے اپنی کلید درکار ہے؛ کلید اس ڈیوائس پر انکرپٹ رہتی ہے اور لاگز میں کبھی نہیں لکھی جاتی۔"
    ),
    MODEL_FORMAT_ERROR(
        "Enter a model ID in provider/model format.",
        "মডেল আইডি provider/model ফরম্যাটে লিখুন।",
        "मॉडल ID को provider/model फ़ॉर्मेट में लिखें।",
        "モデルIDは provider/model 形式で入力してください。",
        "ماڈل ID کو provider/model فارمیٹ میں درج کریں۔"
    ),
    SAVE("Save", "সেভ করুন", "सेव करें", "保存", "محفوظ کریں"),
    SEARCH("Search", "খুঁজুন", "खोजें", "検索", "تلاش کریں"),
    EXPORT_CHAT("Export chat", "চ্যাট এক্সপোর্ট করুন", "चैट एक्सपोर्ट करें", "チャットを書き出し", "چیٹ ایکسپورٹ کریں"),
    YOUR_PROFILE("Your profile", "আপনার প্রোফাইল", "आपकी प्रोफ़ाइल", "プロフィール", "آپ کا پروفائل"),
    SESSION_SUMMARIES("Session summaries", "সেশনের সারসংক্ষেপ", "सत्रों का सारांश", "セッション要約", "سیشن کے خلاصے"),
    MINIMIZE_CHAT("Minimize chat", "চ্যাট ছোট করুন", "चैट छोटा करें", "チャットを最小化", "چیٹ چھوٹی کریں"),
    COPY("Copy", "কপি", "कॉपी करें", "コピー", "کاپی کریں"),
    REPLY_DIFFERENTLY("Reply differently", "অন্যভাবে রিপ্লাই দিন", "दूसरे अंदाज़ में जवाब दें", "別の返信を試す", "مختلف انداز میں جواب دیں"),
    ADD_FRIEND_FIRST("Add a friend in Dost first", "আগে Dost-এ একজন বন্ধু যোগ করুন", "पहले Dost में एक दोस्त जोड़ें", "先にDostで友だちを追加してください", "پہلے Dost میں کوئی دوست شامل کریں"),
    CHAT_WITH_FRIEND("Chat with %s", "%s-এর সাথে চ্যাট", "%s से चैट करें", "%sとチャット", "%s سے چیٹ کریں"),
    FRIENDSHIP_SCORE("%s · %s/100", "%s · %s/১০০", "%s · %s/१००", "%s · %s/100", "%s · %s/100"),
    DRAG_TO_CLOSE("Drag here to close", "বন্ধ করতে এখানে টানুন", "बंद करने के लिए यहाँ खींचें", "閉じるにはここへドラッグ", "بند کرنے کے لیے یہاں ڈریگ کریں"),
    MESSAGE("Message", "মেসেজ", "संदेश", "メッセージ", "پیغام"),
    SEND("Send", "পাঠান", "भेजें", "送信", "بھیجیں"),
    FLOATING_CHAT_TITLE("Dost floating chat", "Dost ফ্লোটিং চ্যাট", "Dost फ़्लोटिंग चैट", "Dostフローティングチャット", "Dost فلوٹنگ چیٹ"),
    LOAD_FRIENDS_FAILED("Could not load friends.", "বন্ধুদের তালিকা লোড করা যায়নি।", "दोस्तों की सूची लोड नहीं हो सकी।", "友だちを読み込めませんでした。", "دوستوں کی فہرست لوڈ نہیں ہو سکی۔"),
    INVALID_FRIEND_CATALOG("The friends catalog returned invalid data.", "বন্ধুদের তালিকায় ভুল তথ্য এসেছে।", "दोस्तों की सूची में अमान्य डेटा मिला।", "友だちカタログのデータが正しくありません。", "دوستوں کی فہرست کا ڈیٹا درست نہیں ہے۔"),
    ADD_SYSTEM_FRIEND_FAILED("Could not add this friend.", "এই বন্ধুকে যোগ করা যায়নি।", "इस दोस्त को जोड़ा नहीं जा सका।", "この友だちを追加できませんでした。", "یہ دوست شامل نہیں ہو سکا۔"),
    INVALID_SYSTEM_FRIEND("This friend profile is invalid.", "এই বন্ধুর প্রোফাইল সঠিক নয়।", "इस दोस्त की प्रोफ़ाइल अमान्य है।", "この友だちプロフィールは無効です。", "دوست کا یہ پروفائل درست نہیں ہے۔"),
    LANGUAGE_SETUP_TITLE("Choose your languages to get started", "শুরু করতে আপনার ভাষা বেছে নিন", "शुरू करने के लिए अपनी भाषाएँ चुनें", "始める前に言語を選んでください", "شروع کرنے کے لیے اپنی زبانیں منتخب کریں"),
    LANGUAGE_SETUP_DESCRIPTION(
        "The app and your AI friend's replies can use different languages.",
        "অ্যাপের মেনু এবং AI বন্ধুর রিপ্লাইয়ের জন্য আলাদা ভাষা বেছে নিতে পারেন।",
        "ऐप और आपके AI दोस्त के जवाबों के लिए अलग-अलग भाषाएँ चुनी जा सकती हैं।",
        "アプリの表示とAIの友だちの返信で、別々の言語を設定できます。",
        "ایپ کے مینو اور آپ کے AI دوست کے جوابات کے لیے الگ زبانیں منتخب کی جا سکتی ہیں۔"
    ),
    CONTINUE("Continue", "চালিয়ে যান", "जारी रखें", "次へ", "جاری رکھیں"),
    CONVERSATION_STARTER_BEST_PART("What was the best part of your day?", "আজকের দিনের সবচেয়ে ভালো মুহূর্ত কী ছিল?", "आज के दिन का सबसे अच्छा पल क्या रहा?", "今日いちばん良かったことは何ですか？", "آج کے دن کا سب سے اچھا لمحہ کون سا رہا؟"),
    CONVERSATION_STARTER_LEARNING("What have you learned recently?", "সম্প্রতি নতুন কী শিখেছ?", "हाल में क्या नया सीखा?", "最近、新しく学んだことはある？", "آپ نے حال ہی میں کیا نیا سیکھا؟"),
    CONVERSATION_STARTER_THINKING("What have you been thinking about lately?", "আজকাল কী নিয়ে ভাবছ?", "इन दिनों किस बारे में सोच रहे हो?", "最近、どんなことを考えている？", "آج کل کس بارے میں سوچ رہے ہیں؟"),
    CONVERSATION_STARTER_INTEREST("What do you enjoy most about %s?", "%s-এর কোন দিকটা তোমার সবচেয়ে ভালো লাগে?", "%s की कौन-सी बात तुम्हें सबसे अच्छी लगती है?", "%sのどんなところが一番好き？", "آپ کو %s میں سب سے زیادہ کیا اچھا لگتا ہے؟"),
    PROFILE_CREATE_FAILED("Couldn't create their profile", "প্রোফাইল তৈরি করা যায়নি", "प्रोफ़ाइल नहीं बन सकी", "プロフィールを作成できませんでした", "پروفائل نہیں بن سکا"),
    FRIENDSHIP_LEVEL_UNKNOWN("Complete stranger", "সম্পূর্ণ অপরিচিত", "बिल्कुल अजनबी", "まったく知らない人", "بالکل اجنبی"),
    FRIENDSHIP_LEVEL_STRANGER("Stranger", "অপরিচিত", "अजनबी", "知らない人", "اجنبی"),
    FRIENDSHIP_LEVEL_ACQUAINTANCE("Acquaintance", "পরিচিত", "जान-पहचान", "知り合い", "واقف کار"),
    FRIENDSHIP_LEVEL_CASUAL("Casual friend", "চেনা বন্ধু", "सामान्य दोस्त", "気軽な友だち", "عام دوست"),
    FRIENDSHIP_LEVEL_FRIEND("Friend", "বন্ধু", "दोस्त", "友だち", "دوست"),
    FRIENDSHIP_LEVEL_GOOD("Good friend", "ভালো বন্ধু", "अच्छा दोस्त", "仲の良い友だち", "اچھا دوست"),
    FRIENDSHIP_LEVEL_CLOSE("Close friend", "ঘনিষ্ঠ বন্ধু", "करीबी दोस्त", "親しい友だち", "قریبی دوست"),
    FRIENDSHIP_LEVEL_TRUSTED("Trusted friend", "বিশ্বস্ত বন্ধু", "भरोसेमंद दोस्त", "信頼できる友だち", "قابلِ اعتماد دوست"),
    FRIENDSHIP_LEVEL_VERY_CLOSE("Very close friend", "খুব ঘনিষ্ঠ বন্ধু", "बेहद करीबी दोस्त", "とても親しい友だち", "بہت قریبی دوست"),
    FRIENDSHIP_LEVEL_BEST("Best friend", "সবচেয়ে কাছের বন্ধু", "सबसे अच्छा दोस्त", "親友", "بہترین دوست"),
    LOVE_LEVEL_NOT_THERE("A spark is not there yet", "এখনও সেই স্পার্ক তৈরি হয়নি", "अभी वह चिंगारी नहीं जगी", "まだ恋心は芽生えていません", "ابھی وہ چنگاری نہیں جاگی"),
    LOVE_LEVEL_CURIOUS("Curious feelings", "কৌতূহল জাগছে", "जिज्ञासा जगी है", "気になり始めた気持ち", "تجسس جاگ رہا ہے"),
    LOVE_LEVEL_CRUSH("A gentle crush", "হালকা ক্রাশ", "हल्का क्रश", "ほのかな恋心", "ہلکا سا کرش"),
    LOVE_LEVEL_GROWING("Growing affection", "ভালো লাগা বাড়ছে", "लगाव बढ़ रहा है", "深まる好意", "لگاؤ بڑھ رہا ہے"),
    LOVE_LEVEL_INTEREST("Romantic interest", "রোমান্টিক আগ্রহ", "रोमांटिक दिलचस्पी", "恋愛感情", "رومانوی دلچسپی"),
    LOVE_LEVEL_WARM("Warm affection", "আন্তরিক টান", "गहरा स्नेह", "温かな愛情", "گرم جوش محبت"),
    LOVE_LEVEL_STRONG("Strong romantic feelings", "গভীর ভালোবাসার অনুভূতি", "गहरी रोमांटिक भावनाएँ", "強い恋愛感情", "گہرے رومانوی جذبات"),
    LOVE_LEVEL_DEEP("Deep romantic connection", "গভীর ভালোবাসার সম্পর্ক", "गहरा रोमांटिक जुड़ाव", "深い恋愛関係", "گہرا رومانوی تعلق"),
    LOVE_LEVEL_DEVOTED("Devoted love", "নিবেদিত ভালোবাসা", "समर्पित प्यार", "深い献身的な愛", "سچی لگن بھری محبت"),
    LOVE_LEVEL_PROFOUND("Profound love", "অগাধ ভালোবাসা", "बेहद गहरा प्यार", "揺るぎない深い愛", "بے حد گہری محبت"),
    SIGN_IN_FOR_ADULT_FEATURE("Sign in to Firebase to use this 18+ feature.", "১৮+ ফিচার ব্যবহার করতে Firebase-এ সাইন ইন করুন।", "18+ सुविधा इस्तेमाल करने के लिए Firebase में साइन इन करें।", "この18歳以上向け機能を使うには、Firebaseにサインインしてください。", "اس 18+ فیچر کو استعمال کرنے کے لیے Firebase میں سائن اِن کریں۔"),
    AGE_ELIGIBILITY_FAILED("The age-eligibility check failed.", "বয়স যাচাই করা যায়নি।", "आयु-पात्रता जाँच पूरी नहीं हो सकी।", "年齢条件の確認に失敗しました。", "عمر کی اہلیت کی جانچ مکمل نہیں ہو سکی۔"),
    ENTER_VALID_BIRTH_MONTH_YEAR("Enter a valid birth month and year.", "জন্মের সঠিক মাস ও বছর লিখুন।", "जन्म का सही महीना और साल दर्ज करें।", "正しい生年月（月と年）を入力してください。", "پیدائش کا درست مہینہ اور سال درج کریں۔"),
    ADULT_FEATURE_MINIMUM_AGE("This feature requires you to be 18 or older.", "এই ফিচারের জন্য আপনার বয়স ১৮ বছর বা তার বেশি হতে হবে।", "इस सुविधा के लिए आपकी उम्र 18 वर्ष या उससे अधिक होनी चाहिए।", "この機能は18歳以上の方が対象です。", "اس فیچر کے لیے آپ کی عمر کم از کم 18 سال ہونی چاہیے۔"),
    CIRCLE_SIGN_IN_TO_SHOW_GROUPS("Sign in to Firebase to show Circle groups.", "Circle গ্রুপ দেখতে Firebase-এ সাইন ইন করুন।", "Circle ग्रुप देखने के लिए Firebase में साइन इन करें।", "Circleグループを表示するには、Firebaseにサインインしてください。", "Circle گروپس دیکھنے کے لیے Firebase میں سائن اِن کریں۔"),
    EMAIL_VERIFICATION_SENT_AGAIN("Verification email sent again.", "যাচাই ইমেইল আবার পাঠানো হয়েছে।", "सत्यापन ईमेल दोबारा भेज दिया गया है।", "確認メールを再送信しました。", "تصدیقی ای میل دوبارہ بھیج دی گئی ہے۔"),
    EMAIL_NOT_VERIFIED("Your email is not verified yet. Open the link from your email and try again.", "ইমেইল এখনও যাচাই করা হয়নি। ইমেইলের লিংক খুলে আবার চেষ্টা করুন।", "ईमेल अभी सत्यापित नहीं हुआ है। ईमेल का लिंक खोलकर दोबारा कोशिश करें।", "メールアドレスが確認されていません。メール内のリンクを開いてから再度お試しください。", "آپ کے ای میل کی ابھی تصدیق نہیں ہوئی۔ ای میل کا لنک کھول کر دوبارہ کوشش کریں۔"),
    PASSWORD_RESET_IF_EXISTS("If an account exists, a reset link has been sent to that email.", "অ্যাকাউন্ট থাকলে ওই ইমেইলে রিসেট লিংক পাঠানো হয়েছে।", "खाता मौजूद होने पर उस ईमेल पर रीसेट लिंक भेज दिया गया है।", "アカウントが存在する場合は、そのメールアドレスにリセットリンクを送信しました。", "اگر اکاؤنٹ موجود ہے تو اس ای میل پر ری سیٹ لنک بھیج دیا گیا ہے۔"),
    VERIFY_EMAIL_TO_FINISH_SIGN_IN("Verify your email to finish signing in.", "সাইন ইন সম্পন্ন করতে ইমেইল যাচাই করুন।", "साइन इन पूरा करने के लिए ईमेल सत्यापित करें।", "サインインを完了するには、メールアドレスを確認してください。", "سائن اِن مکمل کرنے کے لیے ای میل کی تصدیق کریں۔"),
    GOOGLE_SIGN_IN_UNAVAILABLE("Google sign-in isn't available from this screen.", "এই স্ক্রিন থেকে Google সাইন-ইন করা যাচ্ছে না।", "इस स्क्रीन से Google साइन-इन उपलब्ध नहीं है।", "この画面からはGoogleサインインを利用できません。", "اس اسکرین سے Google سائن اِن دستیاب نہیں ہے۔"),
    NOTIFICATION_PERMISSION_DENIED(
        "Notification permission is off. People, Circle, and Posts alerts remain disabled until you enable notifications in Android settings.",
        "নোটিফিকেশন অনুমতি বন্ধ আছে। Android সেটিংস থেকে চালু না করা পর্যন্ত People, Circle ও Posts-এর অ্যালার্ট বন্ধ থাকবে।",
        "सूचना की अनुमति बंद है। Android सेटिंग में चालू करने तक People, Circle और Posts के अलर्ट बंद रहेंगे।",
        "通知がオフになっています。Androidの設定で通知をオンにするまで、People・Circle・Postsの通知は届きません。",
        "نوٹیفکیشن کی اجازت بند ہے۔ Android سیٹنگز میں آن کرنے تک People، Circle اور Posts کے الرٹس بند رہیں گے۔"
    ),
    DOST_NOTIFICATIONS_DISABLED(
        "Dost notifications are off. You can still chat; turn them on in Android notification settings whenever you want alerts.",
        "Dost-এর নোটিফিকেশন বন্ধ। তবুও চ্যাট করতে পারবেন; অ্যালার্ট চাইলে Android নোটিফিকেশন সেটিংস থেকে চালু করুন।",
        "Dost की सूचनाएँ बंद हैं। आप चैट कर सकते हैं; अलर्ट चाहिए तो Android सूचना सेटिंग में चालू करें।",
        "Dostの通知はオフですが、チャットはそのまま使えます。通知を受け取りたいときはAndroidの通知設定からオンにしてください。",
        "Dost کی اطلاعات بند ہیں۔ آپ چیٹ جاری رکھ سکتے ہیں؛ الرٹس درکار ہوں تو Android نوٹیفکیشن سیٹنگز میں آن کریں۔"
    ),
    ACCESS_CHECKING_TITLE("Checking access", "অ্যাক্সেস যাচাই হচ্ছে", "पहुँच की जाँच हो रही है", "アクセスを確認中", "رسائی چیک کی جا رہی ہے"),
    ACCESS_CHECK_FAILED_TITLE("Access check failed", "অ্যাক্সেস যাচাই ব্যর্থ", "पहुँच की जाँच विफल", "アクセス確認に失敗しました", "رسائی کی جانچ ناکام"),
    ACCESS_CHECK_CONNECTING(
        "Connecting to Google Play to verify access to People.",
        "People ব্যবহারের অ্যাক্সেস যাচাই করতে Google Play-এর সাথে সংযোগ করা হচ্ছে।",
        "People की पहुँच सत्यापित करने के लिए Google Play से जोड़ा जा रहा है।",
        "Peopleの利用権限を確認するため、Google Playに接続しています。",
        "People تک رسائی کی تصدیق کے لیے Google Play سے منسلک کیا جا رہا ہے۔"
    ),
    ACCESS_CHECK_RETRY_GUIDANCE(
        "Check your connection and make sure this app was installed from Google Play, then try again.",
        "ইন্টারনেট সংযোগ পরীক্ষা করুন এবং অ্যাপটি Google Play থেকে ইনস্টল করা আছে কি না দেখে আবার চেষ্টা করুন।",
        "कनेक्शन जाँचें और सुनिश्चित करें कि ऐप Google Play से इंस्टॉल किया गया है, फिर दोबारा कोशिश करें।",
        "通信環境と、Google Playからインストールされたアプリであることをご確認のうえ、もう一度お試しください。",
        "انٹرنیٹ کنکشن چیک کریں اور تصدیق کریں کہ ایپ Google Play سے انسٹال کی گئی ہے، پھر دوبارہ کوشش کریں۔"
    ),
    OK("OK", "ঠিক আছে", "ठीक है", "OK", "ٹھیک ہے"),
    ADULT_AGE_DIALOG_TITLE("Age eligibility for 18+ features", "১৮+ ফিচারের জন্য বয়স যাচাই", "18+ सुविधाओं के लिए आयु पात्रता", "18歳以上向け機能の年齢確認", "18+ فیچرز کے لیے عمر کی اہلیت"),
    ADULT_AGE_DIALOG_DESCRIPTION(
        "Enter your birth month and year only for adult-only features. This supports an age-eligibility check; it is not independent proof of age. Age is not requested for general app access.",
        "শুধু প্রাপ্তবয়স্কদের ফিচারের জন্য জন্মের মাস ও বছর দিন। এটি বয়স যাচাইয়ে সহায়তা করে, বয়সের স্বাধীন প্রমাণ নয়। সাধারণ অ্যাপ ব্যবহারে বয়স চাওয়া হয় না।",
        "केवल वयस्क सुविधाओं के लिए जन्म का महीना और साल दर्ज करें। यह आयु पात्रता जाँच में मदद करता है, उम्र का स्वतंत्र प्रमाण नहीं है। सामान्य ऐप उपयोग के लिए उम्र नहीं पूछी जाती।",
        "成人向け機能を利用する場合のみ、生年月（月と年）を入力してください。これは年齢条件の確認用であり、公的な年齢証明ではありません。通常のアプリ利用では年齢を尋ねません。",
        "صرف بالغوں کے فیچرز کے لیے پیدائش کا مہینہ اور سال درج کریں۔ یہ عمر کی اہلیت کی جانچ میں مدد دیتا ہے، عمر کا آزاد ثبوت نہیں۔ عام ایپ استعمال کے لیے عمر نہیں مانگی جاتی۔"
    ),
    CIRCLE_COHORT_CHANGE_WARNING(
        "Continuing may change your Circle age group. You can still read your existing contacts, chats, and groups, but you can only message people in your new age group.",
        "এগিয়ে গেলে আপনার Circle বয়স গ্রুপ বদলাতে পারে। আগের কন্টাক্ট, চ্যাট ও গ্রুপ পড়তে পারবেন, তবে শুধু নতুন বয়স গ্রুপের সদস্যদের মেসেজ পাঠাতে পারবেন।",
        "आगे बढ़ने पर आपका Circle आयु समूह बदल सकता है। आप मौजूदा संपर्क, चैट और ग्रुप पढ़ सकेंगे, लेकिन संदेश केवल नए आयु समूह के लोगों को भेज पाएँगे।",
        "続行するとCircleの年齢グループが変わる場合があります。既存の連絡先・チャット・グループは引き続き閲覧できますが、メッセージを送れるのは新しい年齢グループの人だけになります。",
        "جاری رکھنے سے آپ کا Circle عمر گروپ بدل سکتا ہے۔ آپ موجودہ رابطے، چیٹس اور گروپس پڑھ سکیں گے، مگر پیغام صرف نئے عمر گروپ کے افراد کو بھیج سکیں گے۔"
    ),
    AGE_SIGNAL_UNKNOWN_ATTEST(
        "Google Play could not confirm your age range. To continue, confirm below that you are 18 or older. This is a self-declaration, not identity verification.",
        "Google Play আপনার বয়সসীমা নিশ্চিত করতে পারেনি। চালিয়ে যেতে নিচে নিশ্চিত করুন যে আপনার বয়স ১৮ বা তার বেশি। এটি স্ব-ঘোষণা, পরিচয় যাচাই নয়।",
        "Google Play आपकी आयु सीमा की पुष्टि नहीं कर सका। जारी रखने के लिए नीचे पुष्टि करें कि आपकी उम्र 18 वर्ष या उससे अधिक है। यह स्व-घोषणा है, पहचान सत्यापन नहीं।",
        "Google Playで年齢層を確認できませんでした。続行するには、18歳以上であることを下で確認してください。これは自己申告であり、本人確認ではありません。",
        "Google Play آپ کی عمر کی حد کی تصدیق نہیں کر سکا۔ جاری رکھنے کے لیے نیچے تصدیق کریں کہ آپ کی عمر 18 سال یا اس سے زیادہ ہے۔ یہ خود اعلان ہے، شناختی تصدیق نہیں۔"
    ),
    AGE_SELF_ATTESTATION(
        "I confirm I am 18 or older. Accounts found to be under 18 lose access to 18+ features.",
        "আমি নিশ্চিত করছি আমার বয়স ১৮ বা তার বেশি। ১৮ বছরের কম বয়স প্রমাণিত হলে অ্যাকাউন্ট ১৮+ ফিচারের অ্যাক্সেস হারাবে।",
        "मैं पुष्टि करता/करती हूँ कि मेरी उम्र 18 वर्ष या उससे अधिक है। 18 से कम उम्र पाए जाने पर खाते की 18+ सुविधाओं तक पहुँच समाप्त हो जाएगी।",
        "18歳以上であることを確認します。18歳未満と判明した場合、18歳以上向け機能は利用できなくなります。",
        "میں تصدیق کرتا/کرتی ہوں کہ میری عمر 18 سال یا اس سے زیادہ ہے۔ 18 سال سے کم عمر ثابت ہونے پر اکاؤنٹ 18+ فیچرز تک رسائی کھو دے گا۔"
    ),
    FLOATING_CHAT_STOP("Close bubble", "বাবল বন্ধ করুন", "बबल बंद करें", "バブルを閉じる", "ببل بند کریں"),
    BIRTH_MONTH_LABEL("Birth month (1–12)", "জন্মের মাস (১–১২)", "जन्म का महीना (1–12)", "誕生月（1〜12）", "پیدائش کا مہینہ (1–12)"),
    BIRTH_YEAR_LABEL("Birth year", "জন্মের বছর", "जन्म का वर्ष", "誕生年", "پیدائش کا سال"),
    NOT_NOW("Not now", "এখন নয়", "अभी नहीं", "後で", "ابھی نہیں"),
    CIRCLE_NOTIFICATION_TITLE("People, Circle & Posts alerts", "People, Circle ও Posts অ্যালার্ট", "People, Circle और Posts अलर्ट", "People・Circle・Postsの通知", "People، Circle اور Posts الرٹس"),
    CIRCLE_NOTIFICATION_RATIONALE(
        "Allow Dost notifications for People and Circle messages plus Likes, mentions, and comments on Posts. Alerts do not show message or post content or names.",
        "People ও Circle মেসেজ এবং Posts-এর লাইক, মেনশন ও কমেন্টের অ্যালার্ট পেতে Dost নোটিফিকেশন চালু করুন। অ্যালার্টে মেসেজ/পোস্টের বিষয়বস্তু বা নাম দেখানো হয় না।",
        "People और Circle संदेशों तथा Posts के लाइक, मेंशन और कमेंट अलर्ट के लिए Dost सूचनाएँ चालू करें। अलर्ट में संदेश/पोस्ट की सामग्री या नाम नहीं दिखते।",
        "PeopleとCircleのメッセージ、Postsのいいね・メンション・コメント通知を受け取るにはDostの通知を許可してください。通知にメッセージ本文や投稿内容、名前は表示されません。",
        "People اور Circle کے پیغامات اور Posts کے لائکس، مینشنز اور تبصروں کے الرٹس کے لیے Dost نوٹیفکیشنز کی اجازت دیں۔ الرٹس میں پیغام یا پوسٹ کا متن یا نام نہیں دکھایا جاتا۔"
    ),
    ALLOW_NOTIFICATIONS("Allow notifications", "নোটিফিকেশন চালু করুন", "सूचनाएँ चालू करें", "通知を許可", "نوٹیفکیشنز کی اجازت دیں"),
    MESSAGING_STYLE("Messaging style", "মেসেজিং স্টাইল", "मैसेजिंग स्टाइल", "メッセージスタイル", "پیغام رسانی کا انداز"),
    APP_LANGUAGE_LABEL("App language", "অ্যাপের ভাষা", "ऐप की भाषा", "アプリの言語", "ایپ کی زبان"),
    CHAT_LANGUAGE_LABEL("Chat language", "চ্যাটের ভাষা", "चैट की भाषा", "チャットの言語", "چیٹ کی زبان"),
    CHAT_LANGUAGE_HELP(
        "This changes reply language across all AI chats, not the app menu language.",
        "এটি সব AI চ্যাটের রিপ্লাইয়ের ভাষা বদলায়, অ্যাপ মেনুর ভাষা নয়।",
        "इससे सभी AI चैट के जवाबों की भाषा बदलती है, ऐप मेनू की नहीं।",
        "すべてのAIチャットの返信言語を変更します。アプリメニューの言語は変わりません。",
        "یہ تمام AI چیٹس کے جوابات کی زبان بدلتا ہے، ایپ مینو کی نہیں۔"
    ),
    AI_CHAT_LANGUAGE_TITLE("AI chat language", "AI চ্যাটের ভাষা", "AI चैट की भाषा", "AIチャットの言語", "AI چیٹ کی زبان"),
    AI_CHAT_LANGUAGE_HELP(
        "Applies to all AI chats. App menus keep your app language.",
        "সব AI চ্যাটে প্রযোজ্য। অ্যাপ মেনুতে আপনার নির্বাচিত অ্যাপের ভাষাই থাকবে।",
        "सभी AI चैट पर लागू होता है। ऐप मेनू में आपकी चुनी हुई ऐप भाषा ही रहेगी।",
        "すべてのAIチャットに適用されます。アプリメニューは選択したアプリ言語のままです。",
        "تمام AI چیٹس پر لاگو ہوتا ہے۔ ایپ مینو میں آپ کی منتخب کردہ ایپ زبان ہی رہے گی۔"
    ),
    SHOW_FRIEND_COUNT("Show friend count", "বন্ধুর সংখ্যা দেখান", "दोस्तों की संख्या दिखाएँ", "友だち数を表示", "دوستوں کی تعداد دکھائیں"),
    PEOPLE_VIDEO_CALL("People video call", "People ভিডিও কল", "People वीडियो कॉल", "Peopleビデオ通話", "People ویڈیو کال"),
    PEOPLE_AUDIO_CALL("People audio call", "People অডিও কল", "People ऑडियो कॉल", "People音声通話", "People آڈیو کال"),
    CIRCLE_VIDEO_CALL("Video call", "ভিডিও কল", "वीडियो कॉल", "ビデオ通話", "ویڈیو کال"),
    CIRCLE_AUDIO_CALL("Voice call", "ভয়েস কল", "वॉइस कॉल", "音声通話", "وائس کال"),
    CALL_LOADING("Loading call…", "কল লোড হচ্ছে…", "कॉल लोड हो रही है…", "通話を読み込み中…", "کال لوڈ ہو رہی ہے…"),
    CALL_INCOMING("Incoming call", "ইনকামিং কল", "इनकमिंग कॉल", "着信中", "آنے والی کال"),
    CALL_STARTING("Starting call…", "কল শুরু হচ্ছে…", "कॉल शुरू हो रही है…", "発信中…", "کال شروع ہو رہی ہے…"),
    CALL_RINGING("Ringing…", "রিং হচ্ছে…", "रिंग हो रही है…", "呼び出し中…", "گھنٹی بج رہی ہے…"),
    CALL_CONNECTING("Connecting…", "কানেক্ট হচ্ছে…", "कनेक्ट हो रहा है…", "接続中…", "منسلک ہو رہا ہے…"),
    CALL_ENDED("Call ended", "কল শেষ হয়েছে", "कॉल समाप्त हुई", "通話が終了しました", "کال ختم ہو گئی"),
    CALL_SETUP_TITLE("Call options", "কলের বিকল্প", "कॉल विकल्प", "通話オプション", "کال کے اختیارات"),
    CALL_START_BUTTON("Start call", "কল শুরু করুন", "कॉल शुरू करें", "通話を開始", "کال شروع کریں"),
    CALL_DURATION_EXTENDED(
        "Long call (up to 4 hours)",
        "দীর্ঘ কল (সর্বোচ্চ ৪ ঘণ্টা)",
        "लंबी कॉल (अधिकतम 4 घंटे)",
        "長時間通話（最長4時間）",
        "طویل کال (زیادہ سے زیادہ 4 گھنٹے)"
    ),
    CALL_RECORDING_PREMIUM(
        "Record this call (Premium)",
        "এই কল রেকর্ড করুন (Premium)",
        "यह कॉल रिकॉर्ड करें (Premium)",
        "この通話を録音（Premium）",
        "یہ کال ریکارڈ کریں (Premium)"
    ),
    CALL_RECORDING_NOT_AVAILABLE(
        "Recording requires Premium and both people’s consent for this contact.",
        "রেকর্ডিংয়ের জন্য Premium এবং এই পরিচিতির দুজনের সম্মতি প্রয়োজন।",
        "रिकॉर्डिंग के लिए Premium और इस संपर्क के दोनों लोगों की सहमति आवश्यक है।",
        "録音にはPremiumと、この連絡先の双方の同意が必要です。",
        "ریکارڈنگ کے لیے Premium اور اس رابطے کے دونوں افراد کی رضامندی ضروری ہے۔"
    ),
    CALL_RECORDING_INCOMING_NOTICE(
        "The caller requested recording. It starts only if you allow it.",
        "কলকারী রেকর্ডিং চেয়েছেন। আপনি অনুমতি দিলেই এটি শুরু হবে।",
        "कॉलर ने रिकॉर्डिंग का अनुरोध किया है। यह केवल आपकी अनुमति से शुरू होगी।",
        "発信者が録音を希望しています。あなたが許可した場合にのみ開始します。",
        "کال کرنے والے نے ریکارڈنگ کی درخواست کی ہے۔ یہ صرف آپ کی اجازت سے شروع ہوگی۔"
    ),
    CALL_RECORDING_WAITING(
        "Recording is waiting for the other person’s consent.",
        "অন্য ব্যক্তির সম্মতির অপেক্ষায় রেকর্ডিং বন্ধ আছে।",
        "रिकॉर्डिंग दूसरे व्यक्ति की सहमति की प्रतीक्षा में है।",
        "相手の同意を待っているため、録音は開始されていません。",
        "ریکارڈنگ دوسرے شخص کی رضامندی کی منتظر ہے۔"
    ),
    CALL_RECORDING_ACTIVE(
        "This call is being recorded on the caller’s device.",
        "কলকারীর ডিভাইসে এই কলটি রেকর্ড করা হচ্ছে।",
        "कॉलर के डिवाइस पर यह कॉल रिकॉर्ड हो रही है।",
        "発信者の端末にこの通話を録音しています。",
        "کال کرنے والے کے ڈیوائس پر یہ کال ریکارڈ ہو رہی ہے۔"
    ),
    CALL_RECORDING_ALLOWED(
        "You allowed recording for this call. The caller records it on their device.",
        "আপনি এই কলে রেকর্ডিংয়ের অনুমতি দিয়েছেন। কলকারী নিজের ডিভাইসে রেকর্ড করবেন।",
        "आपने इस कॉल की रिकॉर्डिंग की अनुमति दी है। कॉलर इसे अपने डिवाइस पर रिकॉर्ड करेगा।",
        "この通話の録音を許可しました。発信者の端末に録音されます。",
        "آپ نے اس کال کی ریکارڈنگ کی اجازت دی ہے۔ کال کرنے والا اپنے ڈیوائس پر ریکارڈ کرے گا۔"
    ),
    CALL_RECORDING_NOT_ALLOWED(
        "Recording will not start because one or both people did not consent.",
        "একজন বা দুজনের সম্মতি না থাকায় রেকর্ডিং শুরু হবে না।",
        "एक या दोनों लोगों की सहमति न होने के कारण रिकॉर्डिंग शुरू नहीं होगी।",
        "一方または双方の同意がないため、録音は開始されません。",
        "ایک یا دونوں افراد کی رضامندی نہ ہونے کی وجہ سے ریکارڈنگ شروع نہیں ہوگی۔"
    ),
    CALL_RECORDING_FINALIZING(
        "Saving recording…",
        "রেকর্ডিং সংরক্ষণ হচ্ছে…",
        "रिकॉर्डिंग सेव हो रही है…",
        "録音を保存中…",
        "ریکارڈنگ محفوظ ہو رہی ہے…"
    ),
    CALL_RECORDING_ALLOW_THIS_CALL(
        "Allow recording for this call",
        "এই কলে রেকর্ডিংয়ের অনুমতি দিন",
        "इस कॉल के लिए रिकॉर्डिंग की अनुमति दें",
        "この通話の録音を許可",
        "اس کال کے لیے ریکارڈنگ کی اجازت دیں"
    ),
    CALL_RECORDING_CONTACT_DISABLED(
        "Recording is unavailable because you did not allow it for this contact.",
        "এই পরিচিতির জন্য অনুমতি না দেওয়ায় রেকর্ডিং করা যাবে না।",
        "इस संपर्क के लिए अनुमति न होने के कारण रिकॉर्डिंग उपलब्ध नहीं है।",
        "この連絡先の録音を許可していないため、録音できません。",
        "اس رابطے کے لیے اجازت نہ ہونے کی وجہ سے ریکارڈنگ دستیاب نہیں۔"
    ),
    CALL_RECORDING_STOP("Stop recording", "রেকর্ডিং বন্ধ করুন", "रिकॉर्डिंग रोकें", "録音を停止", "ریکارڈنگ روکیں"),
    CALL_RECORDING_SHARE("Share recording", "রেকর্ডিং শেয়ার করুন", "रिकॉर्डिंग शेयर करें", "録音を共有", "ریکارڈنگ شیئر کریں"),
    CALL_RECORDING_DELETE("Delete recording", "রেকর্ডিং মুছুন", "रिकॉर्डिंग हटाएँ", "録音を削除", "ریکارڈنگ حذف کریں"),
    CALL_RECORDING_DELETE_CONFIRM(
        "Delete this recording from this device? This cannot be undone.",
        "এই ডিভাইস থেকে রেকর্ডিং মুছে ফেলবেন? এটি ফিরিয়ে আনা যাবে না।",
        "इस डिवाइस से रिकॉर्डिंग हटाएँ? इसे वापस नहीं लाया जा सकता।",
        "この端末から録音を削除しますか？元に戻せません。",
        "اس ڈیوائس سے ریکارڈنگ حذف کریں؟ اسے واپس نہیں کیا جا سکتا۔"
    ),
    CALL_FULLSCREEN("Full screen", "পূর্ণ পর্দা", "फ़ुल स्क्रीन", "全画面", "پوری اسکرین"),
    CALL_FULLSCREEN_EXIT("Exit full screen", "পূর্ণ পর্দা থেকে বের হন", "फ़ुल स्क्रीन से बाहर जाएँ", "全画面を終了", "پوری اسکرین سے باہر جائیں"),
    DOST_USER("Dost user", "Dost ইউজার", "Dost यूज़र", "Dostユーザー", "Dost صارف"),
    DECLINE("Decline", "ডিক্লাইন", "अस्वीकार करें", "拒否", "مسترد کریں"),
    ANSWER("Answer", "উত্তর দিন", "जवाब दें", "応答", "جواب دیں"),
    UNMUTE("Unmute", "আনমিউট", "अनम्यूट करें", "ミュート解除", "ان میوٹ کریں"),
    MUTE("Mute", "মিউট", "म्यूट करें", "ミュート", "میوٹ کریں"),
    EARPIECE("Earpiece", "ইয়ারপিস", "ईयरपीस", "受話口", "ایئر پیس"),
    SPEAKER("Speaker", "স্পিকার", "स्पीकर", "スピーカー", "اسپیکر"),
    CAMERA_OFF("Camera off", "ক্যামেরা বন্ধ", "कैमरा बंद", "カメラオフ", "کیمرہ بند"),
    CAMERA_ON("Camera on", "ক্যামেরা চালু", "कैमरा चालू", "カメラオン", "کیمرہ آن"),
    END_CALL("End call", "কল কাটুন", "कॉल समाप्त करें", "通話終了", "کال ختم کریں"),
    DONE("Done", "ডান", "हो गया", "完了", "ہو گیا");

    fun resolve(language: AppLanguage, vararg arguments: Any): String {
        val copy = LocalizedCopy(english, bangla, hindi, japanese, urdu)
        val text = copy.resolve(language)
        return if (arguments.isEmpty()) text else String.format(Locale.ROOT, text, *arguments)
    }
}

private val MEMORY_CATEGORY_TRANSLATIONS = mapOf(
    AppLanguage.BANGLA to mapOf(
        "family" to "পরিবার",
        "relatives" to "আত্মীয়স্বজন",
        "address" to "ঠিকানা",
        "contact" to "যোগাযোগ",
        "profile" to "প্রোফাইল",
        "preferences" to "পছন্দ",
        "interests" to "আগ্রহ",
        "goals" to "লক্ষ্য",
        "routines" to "দৈনন্দিন রুটিন",
        "important_dates" to "গুরুত্বপূর্ণ তারিখ",
        "relationships" to "সম্পর্ক",
        "health" to "স্বাস্থ্য",
        "work_or_study" to "কাজ বা পড়াশোনা",
        "education" to "শিক্ষা",
        "finances" to "আর্থিক বিষয়",
        "travel" to "ভ্রমণ",
        "other" to "অন্যান্য"
    ),
    AppLanguage.HINDI to mapOf(
        "family" to "परिवार",
        "relatives" to "रिश्तेदार",
        "address" to "पता",
        "contact" to "संपर्क",
        "profile" to "प्रोफ़ाइल",
        "preferences" to "पसंद",
        "interests" to "रुचियाँ",
        "goals" to "लक्ष्य",
        "routines" to "दिनचर्या",
        "important_dates" to "ज़रूरी तारीखें",
        "relationships" to "रिश्ते",
        "health" to "सेहत",
        "work_or_study" to "काम या पढ़ाई",
        "education" to "शिक्षा",
        "finances" to "पैसा-कौड़ी",
        "travel" to "यात्रा",
        "other" to "अन्य"
    ),
    AppLanguage.JAPANESE to mapOf(
        "family" to "家族",
        "relatives" to "親戚",
        "address" to "住所",
        "contact" to "連絡先",
        "profile" to "プロフィール",
        "preferences" to "好み",
        "interests" to "興味",
        "goals" to "目標",
        "routines" to "日課",
        "important_dates" to "大切な日",
        "relationships" to "人間関係",
        "health" to "健康",
        "work_or_study" to "仕事・勉強",
        "education" to "学業",
        "finances" to "お金",
        "travel" to "旅行",
        "other" to "その他"
    ),
    AppLanguage.URDU to mapOf(
        "family" to "خاندان",
        "relatives" to "رشتہ دار",
        "address" to "پتہ",
        "contact" to "رابطہ",
        "profile" to "پروفائل",
        "preferences" to "ترجیحات",
        "interests" to "دلچسپیاں",
        "goals" to "اہداف",
        "routines" to "معمولات",
        "important_dates" to "اہم تاریخیں",
        "relationships" to "تعلقات",
        "health" to "صحت",
        "work_or_study" to "کام یا پڑھائی",
        "education" to "تعلیم",
        "finances" to "مالیات",
        "travel" to "سفر",
        "other" to "دیگر"
    )
)

internal fun localizedMemoryCategory(language: AppLanguage, key: String): String? =
    MEMORY_CATEGORY_TRANSLATIONS[language]?.get(key)
    
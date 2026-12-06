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
            "The app owner needs to configure Firebase to enable sign-in.", "সাইন ইন চালু করতে অ্যাপ-মালিককে Firebase সেট আপ করতে হবে।",
            "साइन-इन चालू करने के लिए ऐप के मालिक को Firebase सेट अप करना होगा।", "サインインを有効にするには、アプリの所有者がFirebaseを設定する必要があります。", "سائن اِن فعال کرنے کے لیے ایپ کے مالک کو Firebase ترتیب دینا ہوگا。"
        ),
        "Enter a valid email address." to LocalizedCopy("Enter a valid email address.", "সঠিক ইমেইল লিখুন।", "मान्य ईमेल पता लिखें।", "有効なメールアドレスを入力してください。", "درست ای میل پتہ درج کریں۔"),
        "Enter your password." to LocalizedCopy("Enter your password.", "আপনার পাসওয়ার্ড লিখুন।", "अपना पासवर्ड लिखें।", "パスワードを入力してください。", "اپنا پاس ورڈ درج کریں۔"),
        "Use a password with at least 6 characters." to LocalizedCopy("Use a password with at least 6 characters.", "পাসওয়ার্ড কমপক্ষে ৬ অক্ষরের হতে হবে।", "पासवर्ड कम से कम 6 अक्षरों का होना चाहिए。", "6文字以上のパスワードを使用してください。", "کم از کم 6 حروف کا پاس ورڈ استعمال کریں۔"),
        "Dost logo" to LocalizedCopy("Dost logo", "দোস্তের লোগো", "दोस्त का लोगो", "Dostのロゴ", "Dost کا لوگو"),
        "Reset your password" to LocalizedCopy("Reset your password", "পাসওয়ার্ড রিসেট", "पासवर्ड रीसेट करें", "パスワードをリセット", "اپنا پاس ورڈ ری سیٹ کریں"),
        "We’ll email a reset link." to LocalizedCopy("We’ll email a reset link.", "ইমেইলে রিসেট লিংক পাঠাব।", "ईमेल पर रीसेट लिंक भेजेंगे।", "リセットリンクをメールで送信します。", "ہم آپ کو ای میل کے ذریعے ری سیٹ لنک بھیجیں گے۔"),
        "Verify your email" to LocalizedCopy("Verify your email", "ইমেইল যাচাই করুন", "ईमेल सत्यापित करें", "メールアドレスを確認", "اپنے ای میل کی تصدیق کریں"),
        "Link sent to %s. Verify it, then return here." to LocalizedCopy("Link sent to %s. Verify it, then return here.", "%s-এ লিংক পাঠানো হয়েছে। যাচাই করে এখানে ফিরে আসুন।", "%s पर लिंक भेजा है। सत्यापित करके लौटें।", "%sにリンクを送信しました。確認後、ここに戻ってください。", "%s پر لنک بھیج دیا گیا ہے۔ تصدیق کے بعد یہاں واپس آئیں۔"),
        "Welcome back" to LocalizedCopy("Welcome back", "আবার স্বাগতম", "वापस स्वागत है", "おかえりなさい", "خوش آمدید"),
        "Create account" to LocalizedCopy("Create account", "অ্যাকাউন্ট তৈরি করুন", "खाता बनाएँ", "アカウントを作成", "اکاؤنٹ بنائیں"),
        "Chats stay separate for each account on this device." to LocalizedCopy("Chats stay separate for each account on this device.", "এই ডিভাইসে প্রতিটি অ্যাকাউন্টের চ্যাট আলাদা থাকে।", "इस डिवाइस पर हर खाते की चैट अलग रहती हैं।", "この端末ではアカウントごとにチャットが分かれて保存されます。", "اس آلے پر ہر اکاؤنٹ کی چیٹس الگ رہتی ہیں۔"),
        "Continue with Google" to LocalizedCopy("Continue with Google", "Google দিয়ে চালিয়ে যান", "Google से जारी रखें", "Googleで続行", "Google کے ساتھ جاری رکھیں"),
        "Google sign-in is unavailable." to LocalizedCopy("Google sign-in is unavailable.", "Google সাইন-ইন চালু নেই।", "Google साइन-इन उपलब्ध नहीं है।", "Googleサインインは利用できません。", "Google سائن اِن دستیاب نہیں ہے۔"),
        "or email" to LocalizedCopy("or email", "অথবা ইমেইল", "या ईमेल", "またはメール", "یا ای میل"),
        "Email address" to LocalizedCopy("Email address", "ইমেইল", "ईमेल", "メールアドレス", "ای میل پتہ"),
        "Password" to LocalizedCopy("Password", "পাসওয়ার্ড", "पासवर्ड", "パスワード", "پاس ورڈ"),
        "Hide" to LocalizedCopy("Hide", "লুকান", "छिपाएँ", "非表示", "چھپائیں"),
        "Show" to LocalizedCopy("Show", "দেখুন", "दिखाएँ", "表示", "دکھائیں"),
        "Email sign-in is unavailable." to LocalizedCopy("Email sign-in is unavailable.", "ইমেইল সাইন-ইন চালু নেই।", "ईमेल साइन-इन उपलब्ध नहीं है।", "メールでのサインインは利用できません。", "ای میل سائن اِن دستیاب نہیں ہے۔"),
        "Sign in" to LocalizedCopy("Sign in", "লগ ইন করুন", "लॉग इन करें", "サインイン", "سائن اِن"),
        "Send reset link" to LocalizedCopy("Send reset link", "রিসেট লিংক পাঠান", "रीसेट लिंक भेजें", "リセットリンクを送信", "ری سیٹ لنک بھیجیں"),
        "I've verified my email" to LocalizedCopy("I've verified my email", "আমি যাচাই করেছি", "मैंने सत्यापित किया", "メールを確認しました", "میں نے اپنے ای میل کی تصدیق کر لی ہے"),
        "Forgot password?" to LocalizedCopy("Forgot password?", "পাসওয়ার্ড ভুলে গেছ?", "पासवर्ड भूल गए?", "パスワードをお忘れですか？", "پاس ورڈ بھول گئے؟"),
        "New here? Create an account" to LocalizedCopy("New here? Create an account", "নতুন? অ্যাকাউন্ট তৈরি করুন", "नए हैं? खाता बनाएँ", "初めてですか？アカウントを作成", "نئے ہیں؟ اکاؤنٹ بنائیں"),
        "Back to sign in" to LocalizedCopy("Back to sign in", "লগ ইন-এ ফিরে যান", "लॉग इन पर वापस जाएँ", "サインインに戻る", "سائن اِن پر واپس جائیں"),
        "Resend verification email" to LocalizedCopy("Resend verification email", "যাচাইকরণ ইমেইল আবার পাঠান", "सत्यापन ईमेल फिर भेजें", "確認メールを再送信", "تصدیقی ای میل دوبارہ بھیجیں"),
        "Already have an account? Sign in" to LocalizedCopy("Already have an account? Sign in", "অ্যাকাউন্ট আছে? লগ ইন", "खाता है? साइन इन करें", "アカウントをお持ちですか？サインイン", "پہلے سے اکاؤنٹ ہے؟ سائن اِن کریں"),
        "Create your profile" to LocalizedCopy("Create your profile", "আপনার প্রোফাইল তৈরি করুন", "अपनी प्रोफ़ाइल बनाएं", "プロフィールを作成", "اپنا پروفائل بنائیں"),
        "Tell us a little about yourself." to LocalizedCopy("Tell us a little about yourself.", "নিজের সম্পর্কে কিছু তথ্য দিন।", "अपने बारे में कुछ जानकारी दें।", "あなたについて少し教えてください。", "اپنے بارے میں کچھ بتائیں۔"),
        "Name" to LocalizedCopy("Name", "নাম", "नाम", "名前", "نام"),
        "Please wait…" to LocalizedCopy("Please wait…", "অপেক্ষা করুন…", "कृपया प्रतीक्षा करें…", "お待ちください…", "براہِ کرم انتظار کریں…"),
        "Finish" to LocalizedCopy("Finish", "শেষ করুন", "पूरा करें", "完了", "مکمل کریں"),
        "Dost" to LocalizedCopy("Dost", "Dost", "Dost", "Dost", "Dost"),
        "A little closer, every day." to LocalizedCopy("A little closer, every day.", "প্রতিদিন একটু কাছে।", "हर दिन, थोड़ा और करीब।", "毎日、少しずつ近くに。", "ہر روز، تھوڑا اور قریب۔"),
        "A warm space for the conversations that matter." to LocalizedCopy("A warm space for the conversations that matter.", "গুরুত্বপূর্ণ কথাগুলোর জন্য একটি আপন জায়গা।", "ज़रूरी बातों के लिए एक अपनापन भरी जगह।", "大切な会話のための、あたたかな場所。", "اہم گفتگو کے لیے ایک پُرسکون جگہ۔"),
        "Check your inbox" to LocalizedCopy("Check your inbox", "আপনার ইনবক্স দেখুন", "अपना इनबॉक्स देखें", "受信トレイを確認してください", "اپنا ان باکس دیکھیں"),
        "Create your account" to LocalizedCopy("Create your account", "আপনার অ্যাকাউন্ট তৈরি করুন", "अपना खाता बनाएँ", "アカウントを作成してください", "اپنا اکاؤنٹ بنائیں"),
        "Email" to LocalizedCopy("Email", "ইমেইল", "ईमेल", "メール", "ای میل"),
        "  or  " to LocalizedCopy("  or  ", "  অথবা  ", "  या  ", "  または  ", "  یا  "),
        "New to Dost? Create an account" to LocalizedCopy("New to Dost? Create an account", "দোস্তে নতুন? অ্যাকাউন্ট তৈরি করুন", "Dost पर नए हैं? खाता बनाएँ", "Dostは初めてですか？アカウントを作成", "Dost پر نئے ہیں؟ اکاؤنٹ بنائیں"),
        "Use at least 6 characters for your password." to LocalizedCopy("Use at least 6 characters for your password.", "পাসওয়ার্ড কমপক্ষে ৬ অক্ষরের হতে হবে।", "पासवर्ड कम से कम 6 अक्षरों का होना चाहिए।", "パスワードは6文字以上にしてください。", "پاس ورڈ کم از کم 6 حروف کا ہونا چاہیے۔"),
        "Female" to LocalizedCopy("Female", "নারী", "महिला", "女性", "عورت"),
        "Male" to LocalizedCopy("Male", "পুরুষ", "पुरुष", "男性", "مرد"),
        "Non-binary" to LocalizedCopy("Non-binary", "নন-বাইনারি", "नॉन-बाइनरी", "ノンバイナリー", "نان بائنری"),
        "Prefer not to say" to LocalizedCopy("Prefer not to say", "বলতে চাই না", "बताना पसंद नहीं", "回答しない", "بتانا پسند نہیں"),
        "Gender" to LocalizedCopy("Gender", "লিঙ্গ", "लिंग", "性別", "صنف"),
        "Dost is intended for people aged 13 and older." to LocalizedCopy("Dost is intended for people aged 13 and older.", "দোস্ত ১৩ বছর বা তার বেশি বয়সীদের জন্য উপযোগী।", "दोस्त 13 वर्ष और उससे अधिक उम्र के लोगों के लिए बनाया गया है।", "Dostは13歳以上の方を対象としています。", "Dost 13 سال یا اس سے زیادہ عمر کے افراد کے لیے ہے।"),
        "Enter the friend's age as a whole number from 18 to 120." to LocalizedCopy("Enter the friend's age as a whole number from 18 to 120.", "বন্ধুর বয়স ১৮ থেকে ১২০-এর মধ্যে একটি পুরো সংখ্যা লিখুন।", "दोस्त की उम्र 18 से 120 के बीच एक पूरी संख्या लिखें।", "友だちの年齢を18～120の整数で入力してください。", "دوست کی عمر 18 سے 120 کے درمیان پورے عدد میں درج کریں۔"),
        "This friend is under 18, so the love meter stays off." to LocalizedCopy("This friend is under 18, so the love meter stays off.", "এই বন্ধুর বয়স ১৮-এর কম, তাই ভালোবাসার মাপকাঠি বন্ধ থাকবে।", "इस दोस्त की उम्र 18 से कम है, इसलिए प्रेम मीटर बंद रहेगा।", "この友だちは18歳未満のため、ラブメーターはオフのままです。", "یہ دوست 18 سال سے کم عمر ہے، اس لیے محبت کا میٹر بند رہے گا۔"),
        "You are under 18, so the love meter stays off with every friend." to LocalizedCopy("You are under 18, so the love meter stays off with every friend.", "তোমার বয়স ১৮-এর কম, তাই সব বন্ধুর সঙ্গে ভালোবাসার মাপকাঠি বন্ধ থাকবে।", "आपकी उम्र 18 से कम है, इसलिए हर दोस्त के साथ प्रेम मीटर बंद रहेगा।", "あなたは18歳未満のため、すべての友だちとのラブメーターはオフです。", "آپ کی عمر 18 سال سے کم ہے، اس لیے ہر دوست کے ساتھ محبت کا میٹر بند رہے گا।"),
        "Your profile and chats stay on this device." to LocalizedCopy("Your profile and chats stay on this device.", "আপনার প্রোফাইল ও কথোপকথন এই ডিভাইসেই থাকবে।", "आपकी प्रोफ़ाइल और चैट इसी डिवाइस पर रहेंगी।", "プロフィールとチャットはこの端末に保存されます।", "آپ کا پروفائل اور چیٹس اسی آلے پر رہیں گی۔")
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
    ADD_FRIEND_TITLE("Add a friend", "একজন বন্ধু যোগ করুন", "एक दोस्त जोड़ें", "友だちを追加", "دوست شامل کریں"),
    FRIEND_NAME("Name", "নাম", "नाम", "名前", "نام"),
    FRIEND_AGE("Age", "বয়স", "उम्र", "年齢", "عمر"),
    FRIEND_TIMEZONE("Friend timezone", "বন্ধুর সময় অঞ্চল", "दोस्त का समय क्षेत्र", "友だちのタイムゾーン", "دوست کا ٹائم زون"),
    DAILY_BUSY_SCHEDULE("Daily busy schedule", "দৈনিক ব্যস্ততার সময়সূচি", "दैनिक व्यस्त समय-सारणी", "毎日の忙しい時間", "روزانہ مصروف اوقات"),
    SCHOOL("School", "স্কুল", "स्कूल", "学校", "اسکول"),
    WORK("Work", "কাজ", "काम", "仕事", "کام"),
    SCHEDULE_STARTS("Starts %s", "%s-এ শুরু", "%s पर शुरू", "%sから開始", "%s پر شروع"),
    SCHEDULE_DURATION("%dh", "%d ঘণ্টা", "%d घंटे", "%d時間", "%d گھنٹے"),
    SCHEDULE_HOURS("%d hours", "%d ঘণ্টা", "%d घंटे", "%d時間", "%d گھنٹے"),
    SCHEDULE_UNTIL("until %s", "%s পর্যন্ত", "%s तक", "%sまで", "%s تک"),
    BUSY_SCHEDULE_NOTE("Busy times use %s local time. Replies resume 30 minutes after the busy window.", "ব্যস্ততার সময় %s স্থানীয় সময় অনুযায়ী। ব্যস্ততার সময় শেষ হওয়ার ৩০ মিনিট পর উত্তর আবার শুরু হবে।", "व्यस्त समय %s स्थानीय समय के अनुसार है। व्यस्त अवधि समाप्त होने के 30 मिनट बाद जवाब फिर से आने लगेंगे।", "忙しい時間は%sの現地時間で設定されます。時間帯の終了から30分後に返信が再開します。", "مصروف اوقات %s کے مقامی وقت کے مطابق ہیں۔ مصروف وقت ختم ہونے کے 30 منٹ بعد جوابات دوبارہ شروع ہوں گے۔"),
    NO_PHOTO_SELECTED("No photo selected", "কোনো ছবি নির্বাচন করা হয়নি", "कोई फ़ोटो नहीं चुनी गई", "写真が選択されていません", "کوئی تصویر منتخب نہیں"),
    PHOTO_SELECTED("Photo selected", "ছবি নির্বাচন করা হয়েছে", "फ़ोटो चुनी गई", "写真を選択しました", "تصویر منتخب ہو گئی"),
    CHOOSE_PHOTO("Choose photo", "ছবি বেছে নিন", "फ़ोटो चुनें", "写真を選択", "تصویر منتخب کریں"),
    CHANGE_PHOTO("Change photo", "ছবি বদলান", "फ़ोटो बदलें", "写真を変更", "تصویر تبدیل کریں"),
    REMOVE("Remove", "সরান", "हटाएँ", "削除", "ہٹائیں"),
    ADD("Add", "যোগ করুন", "जोड़ें", "追加", "شامل کریں"),
    CANCEL("Cancel", "বাতিল", "रद्द करें", "キャンセル", "منسوخ کریں"),
    CLOSE("Close", "বন্ধ করুন", "बंद करें", "閉じる", "بند کریں"),
    YOUR_TIMEZONE("Your timezone", "আপনার সময় অঞ্চল", "आपका समय क्षेत्र", "あなたのタイムゾーン", "آپ کا ٹائم زون"),
    AI_PROVIDER_MODEL("AI provider and model", "AI প্রদানকারী ও মডেল", "AI प्रदाता और मॉडल", "AIプロバイダーとモデル", "AI فراہم کنندہ اور ماڈل"),
    CHAT_ARCHIVE_NOTICE("Chat messages and AI replies are saved in a private server archive.", "চ্যাটের বার্তা এবং AI-এর উত্তর একটি ব্যক্তিগত সার্ভার আর্কাইভে সংরক্ষণ করা হয়।", "चैट संदेश और AI के जवाब निजी सर्वर संग्रह में सहेजे जाते हैं।", "チャットメッセージとAIの返信は、非公開のサーバーアーカイブに保存されます。", "چیٹ کے پیغامات اور AI کے جوابات نجی سرور آرکائیو میں محفوظ ہوتے ہیں۔"),
    OPENROUTER_API_KEY("Optional personal OpenRouter API key", "ঐচ্ছিক ব্যক্তিগত OpenRouter API কী", "वैकल्पिक निजी OpenRouter API कुंजी", "任意の個人用OpenRouter APIキー", "ذاتی OpenRouter API کلید اختیاری ہے"),
    SERVER_KEY_PLACEHOLDER("Leave blank to use Dost's configured server key", "Dost-এর সার্ভার কী ব্যবহার করতে খালি রাখুন", "Dost की सर्वर कुंजी इस्तेमाल करने के लिए खाली छोड़ें", "Dostのサーバーキーを使う場合は空欄にしてください", "Dost کی سرور کلید استعمال کرنے کے لیے خالی چھوڑیں"),
    API_KEY_GUIDANCE("Optional. Dost's configured server key is used unless you save a personal key here.", "ঐচ্ছিক। এখানে ব্যক্তিগত কী সংরক্ষণ না করলে Dost-এর সার্ভার কী ব্যবহার হবে।", "वैकल्पिक। यहाँ निजी कुंजी सेव न करने पर Dost की सर्वर कुंजी इस्तेमाल होगी।", "任意です。個人用キーをここに保存しない場合、Dostに設定されたサーバーキーが使われます。", "اختیاری ہے۔ یہاں ذاتی کلید محفوظ نہ کرنے پر Dost کی سرور کلید استعمال ہوگی۔"),
    HIDE("Hide", "লুকান", "छिपाएँ", "非表示", "چھپائیں"),
    SHOW("Show", "দেখান", "दिखाएँ", "表示", "دکھائیں"),
    PREFERRED_MODEL("Preferred OpenRouter model", "পছন্দের OpenRouter মডেল", "पसंदीदा OpenRouter मॉडल", "優先するOpenRouterモデル", "ترجیحی OpenRouter ماڈل"),
    MODEL_MAY_BE_SLOW("(may be slow)", "(ধীর হতে পারে)", "(धीमा हो सकता है)", "(時間がかかる場合があります)", "(سست ہو سکتا ہے)"),
    MODEL_GUIDANCE("Choose a model from the list or type any OpenRouter model ID. Your choice is saved as the preferred model. Photos require a vision-capable model. Paid or custom models require your own key; the key is encrypted on this device and never written to logs.", "তালিকা থেকে একটি মডেল বেছে নিন অথবা যেকোনো OpenRouter মডেল আইডি লিখুন। আপনার পছন্দের মডেলটি সংরক্ষণ করা হবে। ছবি ব্যবহারের জন্য ছবি বুঝতে পারে এমন মডেল দরকার। পেইড বা কাস্টম মডেলের জন্য আপনার নিজস্ব কী লাগবে; কীটি এই ডিভাইসে এনক্রিপ্ট করে রাখা হয় এবং কখনো লগে লেখা হয় না।", "सूची से मॉडल चुनें या OpenRouter का कोई भी मॉडल ID लिखें। आपकी पसंद को पसंदीदा मॉडल के रूप में सहेजा जाएगा। फ़ोटो के विश्लेषण के लिए विज़न-सक्षम मॉडल ज़रूरी है। सशुल्क या कस्टम मॉडल के लिए आपकी अपनी कुंजी चाहिए; यह कुंजी इस डिवाइस पर एन्क्रिप्ट होती है और लॉग में कभी नहीं लिखी जाती।", "一覧からモデルを選ぶか、OpenRouterのモデルIDを入力してください。写真には画像対応モデルが必要です。有料またはカスタムモデルには個人用キーが必要です。キーはこの端末で暗号化され、ログには記録されません。", "فہرست سے ماڈل منتخب کریں یا OpenRouter ماڈل ID درج کریں۔ تصاویر کے لیے تصویری صلاحیت والا ماڈل ضروری ہے۔ بامعاوضہ یا حسبِ ضرورت ماڈل کے لیے اپنی کلید درکار ہے؛ کلید اس آلے پر خفیہ ہوتی ہے اور لاگز میں نہیں لکھی جاتی۔"),
    MODEL_FORMAT_ERROR("Enter a model ID in provider/model format.", "provider/model ফরম্যাটে একটি মডেল আইডি লিখুন।", "provider/model फ़ॉर्मेट में मॉडल ID लिखें।", "provider/model形式でモデルIDを入力してください。", "ماڈل ID کو provider/model فارمیٹ میں درج کریں۔"),
    SAVE("Save", "সংরক্ষণ", "सहेजें", "保存", "محفوظ کریں"),
    SEARCH("Search", "খুঁজুন", "खोजें", "検索", "تلاش"),
    EXPORT_CHAT("Export chat", "চ্যাট রপ্তানি করুন", "चैट निर्यात करें", "チャットをエクスポート", "چیٹ برآمد کریں"),
    YOUR_PROFILE("Your profile", "আপনার প্রোফাইল", "आपकी प्रोफ़ाइल", "あなたのプロフィール", "آپ کا پروفائل"),
    SESSION_SUMMARIES("Session summaries", "সেশনের সারাংশ", "सत्रों का सारांश", "セッションの要約", "سیشن کے خلاصے"),
    MINIMIZE_CHAT("Minimize chat", "চ্যাট মিনিমাইজ করুন", "चैट छोटा करें", "チャットを最小化", "چیٹ کو چھوٹا کریں"),
    COPY("Copy", "কপি করুন", "कॉपी करें", "コピー", "کاپی کریں"),
    REPLY_DIFFERENTLY("Reply differently", "অন্যভাবে উত্তর দিন", "अलग तरीके से जवाब दें", "別の返信を生成", "مختلف جواب دیں"),
    ADD_FRIEND_FIRST("Add a friend in Dost first", "আগে Dost-এ একজন বন্ধু যোগ করুন", "पहले Dost में एक दोस्त जोड़ें", "先にDostで友だちを追加してください", "پہلے Dost میں دوست شامل کریں"),
    CHAT_WITH_FRIEND("Chat with %s", "%s-এর সঙ্গে চ্যাট", "%s के साथ चैट", "%sとチャット", "%s کے ساتھ چیٹ"),
    FRIENDSHIP_SCORE("%s · %s/100", "%s · %s/১০০", "%s · %s/१००", "%s · %s/100", "%s · %s/100"),
    DRAG_TO_CLOSE("Drag here to close", "বন্ধ করতে এখানে টানুন", "बंद करने के लिए यहाँ खींचें", "閉じるにはここへドラッグ", "بند کرنے کے لیے یہاں کھینچیں"),
    MESSAGE("Message", "বার্তা", "संदेश", "メッセージ", "پیغام"),
    SEND("Send", "পাঠান", "भेजें", "送信", "بھیجیں"),
    FLOATING_CHAT_TITLE("Dost floating chat", "Dost ভাসমান চ্যাট", "Dost फ़्लोटिंग चैट", "Dostフローティングチャット", "Dost فلوٹنگ چیٹ"),
    LOAD_FRIENDS_FAILED("Could not load friends.", "বন্ধুদের তালিকা আনা যায়নি।", "दोस्तों की सूची लोड नहीं हो सकी।", "友だちを読み込めませんでした。", "دوست لوڈ نہیں ہو سکے۔"),
    INVALID_FRIEND_CATALOG("The friends catalog returned invalid data.", "বন্ধুদের তালিকায় ভুল তথ্য এসেছে।", "दोस्तों की सूची में अमान्य जानकारी मिली।", "友だちカタログから無効なデータが返されました。", "دوستوں کی فہرست سے غلط معلومات موصول ہوئیں۔"),
    ADD_SYSTEM_FRIEND_FAILED("Could not add this friend.", "এই বন্ধুকে যোগ করা যায়নি।", "इस दोस्त को नहीं जोड़ा जा सका।", "この友だちを追加できませんでした。", "یہ دوست شامل نہیں ہو سکا۔"),
    INVALID_SYSTEM_FRIEND("This friend profile is invalid.", "এই বন্ধুর প্রোফাইলটি সঠিক নয়।", "इस दोस्त की प्रोफ़ाइल अमान्य है।", "この友だちプロフィールは無効です。", "دوست کا یہ پروفائل درست نہیں ہے۔"),
    LANGUAGE_SETUP_TITLE("Choose your languages to get started", "শুরু করার আগে আপনার ভাষা বেছে নিন", "शुरू करने से पहले अपनी भाषाएँ चुनें", "開始する前に言語を選んでください", "شروع کرنے کے لیے اپنی زبانیں منتخب کریں"),
    LANGUAGE_SETUP_DESCRIPTION("The app and your AI friend's replies can use different languages.", "অ্যাপের ভাষা ও AI বন্ধুর চ্যাটের ভাষা আলাদাভাবে বেছে নিতে পারেন।", "ऐप और आपके AI दोस्त के जवाबों के लिए अलग-अलग भाषाएँ चुन सकते हैं।", "アプリとAIの友だちの返信で、別々の言語を選べます。", "آپ ایپ اور اپنے AI دوست کے جوابات کے لیے الگ زبانیں منتخب کر سکتے ہیں۔"),
    CONTINUE("Continue", "চালিয়ে যান", "जारी रखें", "続行", "جاری رکھیں"),
    CONVERSATION_STARTER_BEST_PART("What was the best part of your day?", "আজকের দিনের সেরা অংশ কী ছিল?", "आज के दिन का सबसे अच्छा हिस्सा क्या था?", "今日いちばん良かったことは何ですか？", "آج کے دن کا سب سے اچھا حصہ کیا تھا؟"),
    CONVERSATION_STARTER_LEARNING("What have you learned recently?", "সম্প্রতি কী শিখেছ?", "हाल में क्या नया सीखा?", "最近、新しく学んだことはありますか？", "آپ نے حال ہی میں کیا نیا سیکھا؟"),
    CONVERSATION_STARTER_THINKING("What have you been thinking about lately?", "এখন কোন বিষয়টি নিয়ে ভাবছ?", "इन दिनों किस बारे में सोच रहे हो?", "最近、どんなことを考えていますか？", "آپ آج کل کس بارے میں سوچ رہے ہیں؟"),
    CONVERSATION_STARTER_INTEREST("What do you enjoy most about %s?", "%s নিয়ে তোমার সবচেয়ে ভালো লাগার বিষয় কী?", "%s के बारे में तुम्हें सबसे ज़्यादा क्या पसंद है?", "%sのどんなところがいちばん好きですか？", "آپ کو %s میں سب سے زیادہ کیا پسند ہے؟"),
    PROFILE_CREATE_FAILED("Couldn't create their profile", "প্রোফাইল তৈরি করা যায়নি", "प्रोफ़ाइल नहीं बन सकी", "プロフィールを作成できませんでした", "ان کا پروفائل نہیں بنایا جا سکا"),
    FRIENDSHIP_LEVEL_UNKNOWN("Complete stranger", "সম্পূর্ণ অপরিচিত", "बिल्कुल अजनबी", "まったく知らない人", "بالکل اجنبی"),
    FRIENDSHIP_LEVEL_STRANGER("Stranger", "অপরিচিত", "अजनबी", "知らない人", "اجنبی"),
    FRIENDSHIP_LEVEL_ACQUAINTANCE("Acquaintance", "পরিচিত", "जान-पहचान", "知り合い", "واقف کار"),
    FRIENDSHIP_LEVEL_CASUAL("Casual friend", "সাধারণ বন্ধু", "सामान्य दोस्त", "気軽な友だち", "عام دوست"),
    FRIENDSHIP_LEVEL_FRIEND("Friend", "বন্ধু", "दोस्त", "友だち", "دوست"),
    FRIENDSHIP_LEVEL_GOOD("Good friend", "ভালো বন্ধু", "अच्छा दोस्त", "仲の良い友だち", "اچھا دوست"),
    FRIENDSHIP_LEVEL_CLOSE("Close friend", "ঘনিষ্ঠ বন্ধু", "करीबी दोस्त", "親しい友だち", "قریبی دوست"),
    FRIENDSHIP_LEVEL_TRUSTED("Trusted friend", "বিশ্বস্ত বন্ধু", "भरोसेमंद दोस्त", "信頼できる友だち", "قابلِ اعتماد دوست"),
    FRIENDSHIP_LEVEL_VERY_CLOSE("Very close friend", "খুব ঘনিষ্ঠ বন্ধু", "बहुत करीबी दोस्त", "とても親しい友だち", "بہت قریبی دوست"),
    FRIENDSHIP_LEVEL_BEST("Best friend", "সবচেয়ে ভালো বন্ধু", "सबसे अच्छा दोस्त", "親友", "بہترین دوست"),
    LOVE_LEVEL_NOT_THERE("A spark is not there yet", "এখনও ভালোবাসার অনুভূতি তৈরি হয়নি", "अभी प्यार की चिंगारी नहीं जगी", "まだ恋の気持ちは芽生えていません", "ابھی محبت کی چنگاری پیدا نہیں ہوئی"),
    LOVE_LEVEL_CURIOUS("Curious feelings", "কৌতূহলী অনুভূতি", "जिज्ञासा भरे एहसास", "気になり始めた気持ち", "تجسس بھرے احساسات"),
    LOVE_LEVEL_CRUSH("A gentle crush", "মৃদু ভালো লাগা", "हल्का-सा क्रश", "ほのかな恋心", "ہلکی سی پسند"),
    LOVE_LEVEL_GROWING("Growing affection", "বাড়তে থাকা অনুরাগ", "बढ़ता हुआ लगाव", "深まる好意", "بڑھتا ہوا لگاؤ"),
    LOVE_LEVEL_INTEREST("Romantic interest", "রোমান্টিক আগ্রহ", "रोमांटिक रुचि", "恋愛感情", "رومانوی دلچسپی"),
    LOVE_LEVEL_WARM("Warm affection", "উষ্ণ অনুরাগ", "गहरा स्नेह", "温かな愛情", "گرم جوشی بھرا پیار"),
    LOVE_LEVEL_STRONG("Strong romantic feelings", "গভীর রোমান্টিক অনুভূতি", "मज़बूत रोमांटिक भावनाएँ", "強い恋愛感情", "گہرے رومانوی جذبات"),
    LOVE_LEVEL_DEEP("Deep romantic connection", "গভীর রোমান্টিক বন্ধন", "गहरा रोमांटिक जुड़ाव", "深い恋愛関係", "گہرا رومانوی تعلق"),
    LOVE_LEVEL_DEVOTED("Devoted love", "নিবেদিত ভালোবাসা", "समर्पित प्यार", "深く献身的な愛", "وفادار محبت"),
    LOVE_LEVEL_PROFOUND("Profound love", "অতল ভালোবাসা", "बेहद गहरा प्यार", "揺るぎない深い愛", "بے حد گہری محبت"),
    SIGN_IN_FOR_ADULT_FEATURE("Sign in to Firebase to use this 18+ feature.", "১৮+ সুবিধা ব্যবহার করতে Firebase-এ সাইন ইন করুন।", "18+ सुविधा के लिए Firebase में साइन इन करें।", "この18歳以上向け機能を使うにはFirebaseにサインインしてください。", "اس 18+ سہولت کے لیے Firebase میں سائن اِن کریں۔"),
    AGE_ELIGIBILITY_FAILED("The age-eligibility check failed.", "বয়স-যোগ্যতা যাচাই করা যায়নি।", "आयु-पात्रता की जांच विफल हुई।", "年齢条件の確認に失敗しました。", "عمر کی اہلیت کی جانچ ناکام رہی۔"),
    ENTER_VALID_BIRTH_MONTH_YEAR("Enter a valid birth month and year.", "জন্মের সঠিক মাস ও বছর লিখুন।", "जन्म का सही महीना और वर्ष दर्ज करें।", "正しい生年月（月と年）を入力してください。", "پیدائش کا درست مہینہ اور سال درج کریں۔"),
    ADULT_FEATURE_MINIMUM_AGE("This feature requires you to be 18 or older.", "এই সুবিধার জন্য আপনার বয়স ১৮ বছর বা তার বেশি হতে হবে।", "इस सुविधा के लिए आपकी उम्र 18 वर्ष या उससे अधिक होनी चाहिए।", "この機能は18歳以上の方が対象です。", "اس سہولت کے لیے آپ کی عمر کم از کم 18 سال ہونی چاہیے۔"),
    CIRCLE_SIGN_IN_TO_SHOW_GROUPS("Sign in to Firebase to show Circle groups.", "Circle গ্রুপ দেখতে Firebase-এ সাইন ইন করুন।", "Circle समूह देखने के लिए Firebase में साइन इन करें।", "Circleグループを表示するにはFirebaseにサインインしてください。", "Circle گروپس دیکھنے کے لیے Firebase میں سائن اِن کریں۔"),
    EMAIL_VERIFICATION_SENT_AGAIN("Verification email sent again.", "যাচাইকরণ ইমেইল আবার পাঠানো হয়েছে।", "सत्यापन ईमेल फिर भेजा गया है।", "確認メールを再送信しました。", "تصدیقی ای میل دوبارہ بھیج دی گئی ہے۔"),
    EMAIL_NOT_VERIFIED("Your email is not verified yet. Open the link from your email and try again.", "ইমেইল যাচাই করা হয়নি। ইমেইলের লিংক খুলে আবার চেষ্টা করুন।", "ईमेल सत्यापित नहीं हुआ। ईमेल का लिंक खोलकर फिर कोशिश करें।", "メールアドレスはまだ確認されていません。メール内のリンクを開いて、もう一度お試しください。", "آپ کے ای میل کی ابھی تصدیق نہیں ہوئی۔ ای میل کا لنک کھول کر دوبارہ کوشش کریں۔"),
    PASSWORD_RESET_IF_EXISTS("If an account exists, a reset link has been sent to that email.", "অ্যাকাউন্ট থাকলে ইমেইলে রিসেট লিংক পাঠানো হয়েছে।", "यदि खाता मौजूद है, तो ईमेल पर रीसेट लिंक भेज दिया गया है।", "アカウントが存在する場合、リセットリンクをメールで送信しました。", "اگر اس ای میل سے اکاؤنٹ موجود ہے تو ری سیٹ لنک بھیج دیا گیا ہے۔"),
    VERIFY_EMAIL_TO_FINISH_SIGN_IN("Verify your email to finish signing in.", "সাইন ইন শেষ করতে ইমেইল যাচাই করুন।", "साइन इन पूरा करने के लिए अपना ईमेल सत्यापित करें।", "サインインを完了するにはメールアドレスを確認してください。", "سائن اِن مکمل کرنے کے لیے اپنے ای میل کی تصدیق کریں۔"),
    GOOGLE_SIGN_IN_UNAVAILABLE("Google sign-in isn't available from this screen.", "এই স্ক্রিনে Google সাইন-ইন চালু করা যায়নি।", "इस स्क्रीन पर Google साइन-इन उपलब्ध नहीं है।", "この画面ではGoogleサインインを利用できません。", "اس اسکرین سے Google سائن اِن دستیاب نہیں ہے۔"),
    NOTIFICATION_PERMISSION_DENIED("Notification permission is off. Circle message alerts remain disabled until you enable notifications in Android settings.", "নোটিফিকেশনের অনুমতি বন্ধ। Android সেটিংস থেকে চালু না করা পর্যন্ত Circle বার্তার সতর্কতা বন্ধ থাকবে।", "सूचना की अनुमति बंद है। Android सेटिंग से चालू करने तक Circle संदेश अलर्ट बंद रहेंगे।", "通知が許可されていません。Androidの設定で通知を有効にするまでCircleのメッセージ通知は届きません。", "اطلاع کی اجازت بند ہے۔ Android کی ترتیبات میں فعال کرنے تک Circle پیغام الرٹس بند رہیں گے۔"),
    DOST_NOTIFICATIONS_DISABLED("Dost notifications are off. You can still chat; turn them on in Android notification settings whenever you want alerts.", "Dost-এর নোটিফিকেশন বন্ধ। আপনি চ্যাট চালিয়ে যেতে পারেন; সতর্কবার্তা চাইলে Android নোটিফিকেশন সেটিংস থেকে চালু করুন।", "Dost की सूचनाएँ बंद हैं। आप चैट जारी रख सकते हैं; अलर्ट चाहिए तो Android सूचना सेटिंग में चालू करें।", "Dostの通知はオフです。チャットは続けられます。通知が必要なときはAndroidの通知設定から有効にしてください。", "Dost کی اطلاعات بند ہیں۔ آپ چیٹ جاری رکھ سکتے ہیں؛ الرٹس کے لیے Android کی اطلاع کی ترتیبات میں انہیں فعال کریں۔"),
    ACCESS_CHECKING_TITLE("Checking access", "অ্যাক্সেস যাচাই", "पहुंच की जांच", "アクセスを確認しています", "رسائی کی جانچ جاری ہے"),
    ACCESS_CHECK_FAILED_TITLE("Access check failed", "যাচাই করা যায়নি", "जांच पूरी नहीं हुई", "アクセスを確認できませんでした", "رسائی کی جانچ ناکام ہوئی"),
    ACCESS_CHECK_CONNECTING("Connecting to Google Play to verify access to People.", "নিরাপদে People ব্যবহার করার জন্য Google Play-এর সাথে সংযোগ করা হচ্ছে।", "People को सुरक्षित रूप से उपयोग करने के लिए Google Play से जुड़ा जा रहा है।", "Peopleを安全に使うため、Google Playに接続しています。", "People کو محفوظ طریقے سے استعمال کرنے کے لیے Google Play سے منسلک ہو رہا ہے۔"),
    ACCESS_CHECK_RETRY_GUIDANCE("Check your connection and make sure this app was installed from Google Play, then try again.", "ইন্টারনেট সংযোগ এবং Play Store থেকে ইনস্টল করা অ্যাপটি পরীক্ষা করে আবার চেষ্টা করুন।", "इंटरनेट कनेक्शन और Play Store से इंस्टॉल किए गए ऐप की जांच करके फिर कोशिश करें।", "通信環境とGoogle Playからインストールされたアプリであることを確認して、もう一度お試しください。", "اپنا انٹرنیٹ کنکشن اور Google Play سے انسٹال کردہ ایپ چیک کر کے دوبارہ کوشش کریں۔"),
    OK("OK", "ঠিক আছে", "ठीक है", "OK", "ٹھیک ہے"),
    ADULT_AGE_DIALOG_TITLE("Age eligibility for 18+ features", "১৮+ সুবিধার জন্য বয়স-যোগ্যতা", "18+ सुविधाओं के लिए आयु-पात्रता", "18歳以上向け機能の年齢条件", "18+ سہولتوں کے لیے عمر کی اہلیت"),
    ADULT_AGE_DIALOG_DESCRIPTION("Enter your birth month and year only for adult-only features. This supports an age-eligibility check; it is not independent proof of age. Age is not requested for general app access.", "শুধু প্রাপ্তবয়স্কদের জন্য নির্দিষ্ট সুবিধা ব্যবহার করতে জন্মের মাস ও বছর দিন। এটি বয়স-যোগ্যতা যাচাইয়ে সহায়তা করে, তবে বয়সের স্বাধীন প্রমাণ নয়। সাধারণ অ্যাপ ব্যবহারের জন্য বয়স চাওয়া হয় না।", "केवल वयस्कों के लिए उपलब्ध सुविधाओं हेतु जन्म का महीना और वर्ष दर्ज करें। यह आयु-पात्रता जांच में मदद करता है, लेकिन उम्र का स्वतंत्र प्रमाण नहीं है। सामान्य ऐप उपयोग के लिए उम्र नहीं पूछी जाती।", "成人向け機能を使う場合に限り、生まれた月と年を入力してください。これは年齢条件の確認に役立ちますが、年齢を独立して証明するものではありません。通常のアプリ利用では年齢を尋ねません。", "صرف بالغوں کے لیے مخصوص سہولتوں کی خاطر پیدائش کا مہینہ اور سال درج کریں۔ یہ عمر کی اہلیت جانچنے میں مدد دیتا ہے، مگر عمر کا آزاد ثبوت نہیں۔ عام ایپ استعمال کے لیے عمر نہیں پوچھی جاتی۔"),
    CIRCLE_COHORT_CHANGE_WARNING("Continuing may change your Circle age group. You can still read your existing contacts, chats, and groups, but you can only message people in your new age group.", "এগোলে আপনার Circle বয়সের গ্রুপ বদলাতে পারে। আগের পরিচিতি, চ্যাট ও গ্রুপ পড়তে পারবেন, তবে বার্তা পাঠাতে পারবেন শুধু নতুন বয়সের গ্রুপের মানুষদের।", "आगे बढ़ने पर आपका Circle आयु समूह बदल सकता है। आप मौजूदा संपर्क, चैट और ग्रुप पढ़ सकेंगे, लेकिन संदेश केवल अपने नए आयु समूह के लोगों को भेज पाएँगे।", "続行するとCircleの年齢グループが変わる場合があります。既存の連絡先、チャット、グループは引き続き閲覧できますが、メッセージを送れるのは新しい年齢グループの人だけになります。", "جاری رکھنے سے آپ کا Circle عمر گروپ بدل سکتا ہے۔ آپ اپنے موجودہ رابطے، چیٹس اور گروپس پڑھ سکیں گے، لیکن پیغام صرف اپنے نئے عمر گروپ کے لوگوں کو بھیج سکیں گے۔"),
    AGE_SIGNAL_UNKNOWN_ATTEST("Google Play could not confirm your age range. To continue, confirm below that you are 18 or older. This is a self-declaration, not identity verification.", "Google Play আপনার বয়সসীমা নিশ্চিত করতে পারেনি। চালিয়ে যেতে নিচে নিশ্চিত করুন যে আপনার বয়স ১৮ বা তার বেশি। এটি নিজের ঘোষণা, পরিচয় যাচাই নয়।", "Google Play आपकी आयु सीमा की पुष्टि नहीं कर सका। आगे बढ़ने के लिए नीचे पुष्टि करें कि आपकी उम्र 18 वर्ष या उससे अधिक है। यह स्व-घोषणा है, पहचान सत्यापन नहीं।", "Google Playで年齢層を確認できませんでした。続行するには、18歳以上であることを下で確認してください。これは自己申告であり、本人確認ではありません。", "Google Play آپ کی عمر کی حد کی تصدیق نہیں کر سکا۔ جاری رکھنے کے لیے نیچے تصدیق کریں کہ آپ کی عمر 18 سال یا اس سے زیادہ ہے۔ یہ خود اعلان ہے، شناختی تصدیق نہیں۔"),
    AGE_SELF_ATTESTATION("I confirm I am 18 or older. Accounts found to be under 18 lose access to 18+ features.", "আমি নিশ্চিত করছি আমার বয়স ১৮ বা তার বেশি। ১৮ বছরের কম বয়সী প্রমাণিত অ্যাকাউন্ট ১৮+ ফিচার ব্যবহার করতে পারবে না।", "मैं पुष्टि करता/करती हूँ कि मेरी उम्र 18 वर्ष या उससे अधिक है। 18 से कम उम्र पाए गए खाते 18+ सुविधाओं तक पहुँच खो देते हैं।", "18歳以上であることを確認します。18歳未満と判明したアカウントは18歳以上向け機能を利用できなくなります。", "میں تصدیق کرتا/کرتی ہوں کہ میری عمر 18 سال یا اس سے زیادہ ہے۔ 18 سال سے کم پائے جانے والے اکاؤنٹس 18+ فیچرز تک رسائی کھو دیتے ہیں۔"),
    FLOATING_CHAT_STOP("Close bubble", "বাবল বন্ধ করুন", "बबल बंद करें", "バブルを閉じる", "ببل بند کریں"),
    BIRTH_MONTH_LABEL("Birth month (1–12)", "জন্মের মাস (১–১২)", "जन्म का महीना (1–12)", "生まれた月（1～12）", "پیدائش کا مہینہ (1–12)"),
    BIRTH_YEAR_LABEL("Birth year", "জন্মের বছর", "जन्म का वर्ष", "生まれた年", "پیدائش کا سال"),
    NOT_NOW("Not now", "এখন নয়", "अभी नहीं", "今はしない", "ابھی نہیں"),
    CIRCLE_NOTIFICATION_TITLE("Circle message notifications", "Circle বার্তার সতর্কতা", "Circle संदेश सूचनाएँ", "Circleのメッセージ通知", "Circle پیغام کی اطلاعات"),
    CIRCLE_NOTIFICATION_RATIONALE("Circle message alerts are on by default. Allow Dost notifications to be alerted to new messages. Message text is not shown on the lock screen.", "Circle বার্তার সতর্কতা ডিফল্টভাবে চালু থাকে। নতুন বার্তা পেতে Dost-এর নোটিফিকেশন অনুমতি দিন। লক-স্ক্রিনে বার্তার বিষয়বস্তু দেখানো হয় না।", "Circle संदेश अलर्ट डिफ़ॉल्ट रूप से चालू रहते हैं। नए संदेशों के लिए Dost को सूचना अनुमति दें। लॉक स्क्रीन पर संदेश का पाठ नहीं दिखाया जाता।", "Circleのメッセージ通知は初期設定でオンです。新着通知を受け取るにはDostの通知を許可してください。ロック画面にメッセージ本文は表示されません。", "Circle پیغام الرٹس پہلے سے فعال ہیں۔ نئے پیغامات کی اطلاع کے لیے Dost کی اطلاعات کی اجازت دیں۔ لاک اسکرین پر پیغام کا متن نہیں دکھایا جاتا۔"),
    ALLOW_NOTIFICATIONS("Allow notifications", "অনুমতি দিন", "अनुमति दें", "通知を許可", "اطلاعات کی اجازت دیں"),
    MESSAGING_STYLE("Messaging style", "চ্যাটের ধরন", "चैट शैली", "メッセージのスタイル", "پیغام رسانی کا انداز"),
    APP_LANGUAGE_LABEL("App language", "অ্যাপের ভাষা", "ऐप की भाषा", "アプリの言語", "ایپ کی زبان"),
    CHAT_LANGUAGE_LABEL("Chat language", "চ্যাটের ভাষা", "चैट की भाषा", "チャットの言語", "چیٹ کی زبان"),
    CHAT_LANGUAGE_HELP("This changes reply language across all AI chats, not the app menu language.", "এই পছন্দটি সব AI চ্যাটের উত্তরের ভাষা বদলায়, অ্যাপের মেনুর ভাষা নয়।", "यह विकल्प सभी AI चैट के जवाबों की भाषा बदलता है, ऐप के मेनू की नहीं।", "この設定はアプリのメニューではなく、すべてのAIチャットの返信言語を変更します。", "یہ ترتیب ایپ کے مینو کی نہیں بلکہ تمام AI چیٹس کے جوابات کی زبان بدلتی ہے۔"),
    AI_CHAT_LANGUAGE_TITLE("AI chat language", "AI চ্যাটের ভাষা", "AI चैट की भाषा", "AIチャットの言語", "AI چیٹ کی زبان"),
    AI_CHAT_LANGUAGE_HELP("Applies to all AI chats. App menus keep your app language.", "সব AI চ্যাটে এই ভাষা প্রযোজ্য। অ্যাপের মেনু অ্যাপের ভাষাতেই থাকবে।", "यह सभी AI चैट पर लागू होती है। ऐप के मेनू ऐप की भाषा में ही रहेंगे।", "すべてのAIチャットに適用されます。アプリのメニューはアプリの言語のままです。", "یہ تمام AI چیٹس پر لاگو ہوتی ہے۔ ایپ کے مینو ایپ کی منتخب زبان میں رہیں گے۔"),
    SHOW_FRIEND_COUNT("Show friend count", "বন্ধুর সংখ্যা দেখান", "दोस्तों की संख्या दिखाएँ", "友だちの数を表示", "دوستوں کی تعداد دکھائیں"),
    PEOPLE_VIDEO_CALL("People video call", "পিপল ভিডিও কল", "पीपल वीडियो कॉल", "Peopleビデオ通話", "People ویڈیو کال"),
    PEOPLE_AUDIO_CALL("People audio call", "পিপল অডিও কল", "पीपल ऑडियो कॉल", "People音声通話", "People آڈیو کال"),
    CIRCLE_VIDEO_CALL("Video call", "ভিডিও কল", "वीडियो कॉल", "ビデオ通話", "ویڈیو کال"),
    CIRCLE_AUDIO_CALL("Voice call", "ভয়েস কল", "वॉइस कॉल", "音声通話", "وائس کال"),
    CALL_LOADING("Loading call…", "কল লোড হচ্ছে…", "कॉल लोड हो रही है…", "通話を読み込み中…", "کال لوڈ ہو رہی ہے…"),
    CALL_INCOMING("Incoming call", "ইনকামিং কল", "इनकमिंग कॉल", "着信中", "آنے والی کال"),
    CALL_STARTING("Starting call…", "কল শুরু হচ্ছে…", "कॉल शुरू हो रही है…", "通話を開始中…", "کال شروع ہو رہی ہے…"),
    CALL_RINGING("Ringing…", "রিং হচ্ছে…", "रिंग हो रही है…", "呼び出し中…", "گھنٹی بج رہی ہے…"),
    CALL_CONNECTING("Connecting…", "সংযোগ হচ্ছে…", "कनेक्ट हो रहा है…", "接続中…", "منسلک ہو رہا ہے…"),
    CALL_ENDED("Call ended", "কল শেষ হয়েছে", "कॉल समाप्त हुई", "通話が終了しました", "کال ختم ہو گئی"),
    DOST_USER("Dost user", "দোস্ত ব্যবহারকারী", "दोस्त उपयोगकर्ता", "Dostユーザー", "Dost صارف"),
    DECLINE("Decline", "প্রত্যাখ্যান", "अस्वीकार", "拒否", "مسترد کریں"),
    ANSWER("Answer", "উত্তর দিন", "उत्तर दें", "応答", "جواب دیں"),
    UNMUTE("Unmute", "আনমিউট", "अनम्यूट", "ミュート解除", "آواز بحال کریں"),
    MUTE("Mute", "মিউট", "म्यूट", "ミュート", "آواز بند کریں"),
    EARPIECE("Earpiece", "ইয়ারপিস", "ईयरपीस", "受話口", "ایئر پیس"),
    SPEAKER("Speaker", "স্পিকার", "स्पीकर", "スピーカー", "اسپیکر"),
    CAMERA_OFF("Camera off", "ক্যামেরা বন্ধ", "कैमरा बंद", "カメラオフ", "کیمرہ بند"),
    CAMERA_ON("Camera on", "ক্যামেরা চালু", "कैमरा चालू", "カメラオン", "کیمرہ آن"),
    END_CALL("End call", "কল শেষ করুন", "कॉल समाप्त करें", "通話を終了", "کال ختم کریں"),
    DONE("Done", "সম্পন্ন", "हो गया", "完了", "ہو گیا");

    fun resolve(language: AppLanguage, vararg arguments: Any): String {
        val copy = LocalizedCopy(english, bangla, hindi, japanese, urdu)
        val text = copy.resolve(language)
        return if (arguments.isEmpty()) text else String.format(Locale.ROOT, text, *arguments)
    }
}

private val MEMORY_CATEGORY_TRANSLATIONS = mapOf(
    AppLanguage.BANGLA to mapOf("family" to "পরিবার", "relatives" to "আত্মীয়", "address" to "ঠিকানা", "contact" to "যোগাযোগ", "profile" to "প্রোফাইল", "preferences" to "পছন্দ", "interests" to "আগ্রহ", "goals" to "লক্ষ্য", "routines" to "রুটিন", "important_dates" to "গুরুত্বপূর্ণ তারিখ", "relationships" to "সম্পর্ক", "health" to "স্বাস্থ্য", "work_or_study" to "কাজ বা পড়াশোনা", "education" to "শিক্ষা", "finances" to "আর্থিক", "travel" to "ভ্রমণ", "other" to "অন্যান্য"),
    AppLanguage.HINDI to mapOf("family" to "परिवार", "relatives" to "रिश्तेदार", "address" to "पता", "contact" to "संपर्क", "profile" to "प्रोफ़ाइल", "preferences" to "पसंद", "interests" to "रुचियाँ", "goals" to "लक्ष्य", "routines" to "दिनचर्या", "important_dates" to "ज़रूरी तारीखें", "relationships" to "रिश्ते", "health" to "सेहत", "work_or_study" to "काम या पढ़ाई", "education" to "शिक्षा", "finances" to "पैसा", "travel" to "यात्रा", "other" to "अन्य"),
    AppLanguage.JAPANESE to mapOf("family" to "家族", "relatives" to "親戚", "address" to "住所", "contact" to "連絡先", "profile" to "プロフィール", "preferences" to "好み", "interests" to "興味", "goals" to "目標", "routines" to "日課", "important_dates" to "大切な日付", "relationships" to "人間関係", "health" to "健康", "work_or_study" to "仕事・勉強", "education" to "教育", "finances" to "お金", "travel" to "旅行", "other" to "その他"),
    AppLanguage.URDU to mapOf("family" to "خاندان", "relatives" to "رشتہ دار", "address" to "پتہ", "contact" to "رابطہ", "profile" to "پروفائل", "preferences" to "پسند", "interests" to "دلچسپیاں", "goals" to "اہداف", "routines" to "معمولات", "important_dates" to "اہم تاریخیں", "relationships" to "تعلقات", "health" to "صحت", "work_or_study" to "کام یا پڑھائی", "education" to "تعلیم", "finances" to "مالیات", "travel" to "سفر", "other" to "دیگر")
)

internal fun localizedMemoryCategory(language: AppLanguage, key: String): String? =
    MEMORY_CATEGORY_TRANSLATIONS[language]?.get(key)

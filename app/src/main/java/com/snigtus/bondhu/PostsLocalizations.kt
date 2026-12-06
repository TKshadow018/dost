package com.snigtus.dost

import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val postCopies = listOf(
    LocalizedCopy("Posts", "পোস্ট", "पोस्ट", "投稿", "پوسٹس"),
    LocalizedCopy("Refresh posts", "পোস্ট রিফ্রেশ করুন", "पोस्ट रीफ़्रेश करें", "投稿を更新", "پوسٹس تازہ کریں"),
    LocalizedCopy("Add post", "পোস্ট যোগ করুন", "पोस्ट जोड़ें", "投稿を追加", "پوسٹ شامل کریں"),
    LocalizedCopy("All", "সব", "सभी", "すべて", "سب"),
    LocalizedCopy("Circle", "Circle", "Circle", "Circle", "Circle"),
    LocalizedCopy("Public", "সবার জন্য", "सार्वजनिक", "公開", "عوامی"),
    LocalizedCopy("Retry", "আবার চেষ্টা করুন", "फिर कोशिश करें", "再試行", "دوبارہ کوشش کریں"),
    LocalizedCopy("No visible posts on this page.", "এই পাতায় দেখার মতো কোনো পোস্ট নেই।", "इस पृष्ठ पर दिखाने के लिए कोई पोस्ट नहीं है।", "このページに表示できる投稿はありません。", "اس صفحے پر دکھانے کے لیے کوئی پوسٹ نہیں۔"),
    LocalizedCopy("No Circle posts yet.", "এখনও Circle-এ কোনো পোস্ট নেই।", "अभी तक Circle पर कोई पोस्ट नहीं है।", "Circleの投稿はまだありません。", "ابھی Circle پر کوئی پوسٹ نہیں۔"),
    LocalizedCopy("No posts yet.", "এখনও কোনো পোস্ট নেই।", "अभी तक कोई पोस्ट नहीं है।", "投稿はまだありません。", "ابھی کوئی پوسٹ نہیں۔"),
    LocalizedCopy("Loading…", "লোড হচ্ছে…", "लोड हो रहा है…", "読み込み中…", "لوڈ ہو رہا ہے…"),
    LocalizedCopy("Load older posts", "আগের পোস্টগুলো লোড করুন", "पुरानी पोस्ट लोड करें", "過去の投稿を読み込む", "پرانی پوسٹس لوڈ کریں"),
    LocalizedCopy("Sign in with Firebase to use Posts.", "Posts ব্যবহার করতে Firebase-এ সাইন ইন করুন।", "Posts इस्तेमाल करने के लिए Firebase में साइन इन करें।", "Postsを使うにはFirebaseにサインインしてください。", "Posts استعمال کرنے کے لیے Firebase میں سائن اِن کریں۔"),
    LocalizedCopy("Complete age setup before using Posts. Teens can post in Circle; Public is limited to eligible adults.", "Posts ব্যবহার করার আগে বয়সের তথ্য সেট করুন। কিশোররা শুধু Circle-এ পোস্ট করতে পারে; Public শুধু যোগ্য প্রাপ্তবয়স্কদের জন্য।", "Posts इस्तेमाल करने से पहले उम्र की जानकारी पूरी करें। किशोर केवल Circle में पोस्ट कर सकते हैं; Public केवल पात्र वयस्कों के लिए है।", "Postsを使う前に年齢設定を完了してください。10代のユーザーはCircleのみ投稿でき、Publicは条件を満たす成人に限られます。", "Posts استعمال کرنے سے پہلے عمر کی معلومات مکمل کریں۔ نوعمر صرف Circle میں پوسٹ کر سکتے ہیں؛ Public صرف اہل بالغوں کے لیے ہے۔"),
    LocalizedCopy("Public posts require current adult eligibility.", "Public পোস্টের জন্য بالغ হওয়ার বর্তমান اہلیت ضروری۔", "Public पोस्ट के लिए वर्तमान वयस्क पात्रता आवश्यक है।", "Public投稿には現在有効な成人資格が必要です。", "Public پوسٹس کے لیے بالغ ہونے کی موجودہ اہلیت ضروری ہے۔"),
    LocalizedCopy("A saved Public draft can only be continued by an adult-eligible account.", "সংরক্ষিত Public খসড়া শুধু প্রাপ্তবয়স্ক হওয়ার যোগ্য অ্যাকাউন্ট থেকে চালিয়ে যাওয়া যাবে।", "सहेजे गए Public ड्राफ़्ट को केवल वयस्क-पात्र खाता ही जारी रख सकता है।", "保存済みのPublic下書きは、成人資格のあるアカウントでのみ続行できます。", "محفوظ Public مسودہ صرف بالغ اہلیت والے اکاؤنٹ سے جاری کیا جا سکتا ہے۔"),
    LocalizedCopy("Visible to eligible adults; only your public profile name is shown.", "যোগ্য প্রাপ্তবয়স্করা দেখতে পারবেন; শুধু আপনার Public profile নাম দেখানো হবে।", "पात्र वयस्क देख सकते हैं; केवल आपका Public profile नाम दिखेगा।", "条件を満たす成人が閲覧でき、Publicプロフィール名のみ表示されます。", "اہل بالغ دیکھ سکتے ہیں؛ صرف آپ کا Public پروفائل نام دکھایا جائے گا۔"),
    LocalizedCopy("Could not load posts. Try again.", "পোস্ট লোড করা যায়নি। আবার চেষ্টা করুন।", "पोस्ट लोड नहीं हो सकीं। फिर कोशिश करें।", "投稿を読み込めませんでした。もう一度お試しください。", "پوسٹس لوڈ نہیں ہو سکیں۔ دوبارہ کوشش کریں۔"),
    LocalizedCopy("Could not load older posts. Try again.", "আগের পোস্টগুলো লোড করা যায়নি। আবার চেষ্টা করুন।", "पुरानी पोस्ट लोड नहीं हो सकीं। फिर कोशिश करें।", "過去の投稿を読み込めませんでした。もう一度お試しください。", "پرانی پوسٹس لوڈ نہیں ہو سکیں۔ دوبارہ کوشش کریں۔"),
    LocalizedCopy("Post options", "পোস্টের বিকল্প", "पोस्ट विकल्प", "投稿のオプション", "پوسٹ کے اختیارات"),
    LocalizedCopy("Edit text", "লেখা সম্পাদনা করুন", "टेक्स्ट संपादित करें", "テキストを編集", "متن میں ترمیم کریں"),
    LocalizedCopy("Delete post", "পোস্ট মুছুন", "पोस्ट हटाएँ", "投稿を削除", "پوسٹ حذف کریں"),
    LocalizedCopy("Report post", "পোস্ট রিপোর্ট করুন", "पोस्ट की शिकायत करें", "投稿を報告", "پوسٹ کی رپورٹ کریں"),
    LocalizedCopy("Mute author", "লেখকের পোস্ট লুকান", "लेखक की पोस्ट म्यूट करें", "投稿者をミュート", "مصنف کی پوسٹس خاموش کریں"),
    LocalizedCopy("Block author", "লেখককে ব্লক করুন", "लेखक को ब्लॉक करें", "投稿者をブロック", "مصنف کو بلاک کریں"),
    LocalizedCopy("Like", "লাইক", "पसंद करें", "いいね", "پسند کریں"),
    LocalizedCopy("Liked", "লাইক করেছেন", "पसंद किया", "いいね済み", "پسند کیا"),
    LocalizedCopy("Comments", "মন্তব্য", "टिप्पणियाँ", "コメント", "تبصرے"),
    LocalizedCopy("Save", "সংরক্ষণ", "सहेजें", "保存", "محفوظ کریں"),
    LocalizedCopy("Saved", "সংরক্ষিত", "सहेजा गया", "保存済み", "محفوظ"),
    LocalizedCopy("Could not load post actions.", "পোস্টের কাজগুলো লোড করা যায়নি।", "पोस्ट के विकल्प लोड नहीं हो सके।", "投稿の操作を読み込めませんでした。", "پوسٹ کے اختیارات لوڈ نہیں ہو سکے۔"),
    LocalizedCopy("Could not mute this author.", "এই লেখকের পোস্ট লুকানো যায়নি।", "इस लेखक की पोस्ट म्यूट नहीं हो सकीं।", "この投稿者をミュートできませんでした。", "اس مصنف کی پوسٹس خاموش نہیں ہو سکیں۔"),
    LocalizedCopy("Could not update your like.", "আপনার লাইক আপডেট করা যায়নি।", "आपकी पसंद अपडेट नहीं हो सकी।", "いいねを更新できませんでした。", "آپ کا لائک اپ ڈیٹ نہیں ہو سکا۔"),
    LocalizedCopy("Could not update your saved posts.", "সংরক্ষিত পোস্ট আপডেট করা যায়নি।", "सहेजी गई पोस्ट अपडेट नहीं हो सकीं।", "保存した投稿を更新できませんでした。", "محفوظ پوسٹس اپ ڈیٹ نہیں ہو سکیں۔"),
    LocalizedCopy("Thanks. Your report was submitted.", "ধন্যবাদ। আপনার রিপোর্ট পাঠানো হয়েছে।", "धन्यवाद। आपकी शिकायत भेज दी गई।", "ありがとうございます。報告を送信しました。", "شکریہ۔ آپ کی رپورٹ بھیج دی گئی۔"),
    LocalizedCopy("Delete this post?", "এই পোস্টটি মুছবেন?", "यह पोस्ट हटाएँ?", "この投稿を削除しますか？", "یہ پوسٹ حذف کریں؟"),
    LocalizedCopy("This also removes its media and comments. This action cannot be undone.", "এতে পোস্টের ছবি/মিডিয়া ও মন্তব্যও মুছে যাবে। এই কাজটি ফিরিয়ে নেওয়া যাবে না।", "इससे पोस्ट का मीडिया और टिप्पणियाँ भी हट जाएँगी। इसे वापस नहीं किया जा सकता।", "メディアとコメントも削除されます。この操作は取り消せません。", "اس کے ساتھ میڈیا اور تبصرے بھی حذف ہوں گے۔ یہ عمل واپس نہیں ہو سکتا۔"),
    LocalizedCopy("Delete", "মুছুন", "हटाएँ", "削除", "حذف کریں"),
    LocalizedCopy("Cancel", "বাতিল", "रद्द करें", "キャンセル", "منسوخ کریں"),
    LocalizedCopy("Could not delete the post.", "পোস্টটি মুছে ফেলা যায়নি।", "पोस्ट हटाई नहीं जा सकी।", "投稿を削除できませんでした。", "پوسٹ حذف نہیں ہو سکی۔"),
    LocalizedCopy("Block this author?", "এই লেখককে ব্লক করবেন?", "इस लेखक को ब्लॉक करें?", "この投稿者をブロックしますか？", "اس مصنف کو بلاک کریں؟"),
    LocalizedCopy("Their posts will be hidden from you, and they will no longer see your posts.", "তাঁর পোস্ট আপনি দেখতে পাবেন না এবং তিনিও আপনার পোস্ট দেখতে পাবেন না।", "आपको उनकी पोस्ट नहीं दिखेंगी और उन्हें आपकी पोस्ट नहीं दिखेंगी।", "相手の投稿は表示されなくなり、相手にもあなたの投稿が表示されなくなります。", "آپ کو ان کی پوسٹس نظر نہیں آئیں گی اور انہیں آپ کی پوسٹس نظر نہیں آئیں گی۔"),
    LocalizedCopy("Block", "ব্লক করুন", "ब्लॉक करें", "ブロック", "بلاک کریں"),
    LocalizedCopy("Could not block this author.", "এই লেখককে ব্লক করা যায়নি।", "इस लेखक को ब्लॉक नहीं किया जा सका।", "この投稿者をブロックできませんでした。", "اس مصنف کو بلاک نہیں کیا جا سکا۔"),
    LocalizedCopy("This image format cannot be displayed on this device.", "এই ডিভাইসে ছবির এই ফরম্যাট দেখানো যায় না।", "इस डिवाइस पर यह इमेज फ़ॉर्मैट नहीं दिखाया जा सकता।", "この画像形式はこの端末で表示できません。", "اس آلے پر تصویر کا یہ فارمیٹ نہیں دکھایا جا سکتا۔"),
    LocalizedCopy("Could not load this image.", "ছবিটি লোড করা যায়নি।", "यह इमेज लोड नहीं हो सकी।", "画像を読み込めませんでした。", "یہ تصویر لوڈ نہیں ہو سکی۔"),
    LocalizedCopy("Post image", "পোস্টের ছবি", "पोस्ट की इमेज", "投稿画像", "پوسٹ کی تصویر"),
    LocalizedCopy("Image unavailable.", "ছবিটি পাওয়া যাচ্ছে না।", "इमेज उपलब्ध नहीं है।", "画像を利用できません。", "تصویر دستیاب نہیں۔"),
    LocalizedCopy("Images · %1\$s", "ছবি · %1\$s", "इमेज · %1\$s", "画像 · %1\$s", "تصویر · %1\$s"),
    LocalizedCopy("Audio · %1\$s", "অডিও · %1\$s", "ऑडियो · %1\$s", "音声 · %1\$s", "آڈیو · %1\$s"),
    LocalizedCopy("Video · %1\$s", "ভিডियो · %1\$s", "वीडियो · %1\$s", "動画 · %1\$s", "ویڈیو · %1\$s"),
    LocalizedCopy("Audio clip · %1\$s", "অডিও ক্লিপ · %1\$s", "ऑडियो क्लिप · %1\$s", "音声クリップ · %1\$s", "آڈیو کلپ · %1\$s"),
    LocalizedCopy("Loading", "লোড হচ্ছে", "लोड हो रहा है", "読み込み中", "لوڈ ہو رہا ہے"),
    LocalizedCopy("Pause", "বিরতি", "रोकें", "一時停止", "روکیں"),
    LocalizedCopy("Play", "চালান", "चलाएँ", "再生", "چلائیں"),
    LocalizedCopy("Loaded", "লোড হয়েছে", "लोड हो गया", "読み込み済み", "لوڈ ہو گیا"),
    LocalizedCopy("Could not load this attachment.", "সংযুক্ত ফাইলটি লোড করা যায়নি।", "यह अटैचमेंट लोड नहीं हो सका।", "添付ファイルを読み込めませんでした。", "یہ منسلکہ لوڈ نہیں ہو سکا۔"),
    LocalizedCopy("This audio format cannot be played on this device.", "এই ডিভাইসে অডিওর এই ফরম্যাট চালানো যায় না।", "इस डिवाइस पर यह ऑडियो फ़ॉर्मैट नहीं चलाया जा सकता।", "この音声形式はこの端末で再生できません。", "اس آلے پر آڈیو کا یہ فارمیٹ نہیں چلایا جا سکتا۔"),
    LocalizedCopy("Could not open this link.", "লিংকটি খোলা যায়নি।", "यह लिंक नहीं खुल सका।", "リンクを開けませんでした。", "یہ لنک نہیں کھل سکا۔"),
    LocalizedCopy("Close comments", "মন্তব্য বন্ধ করুন", "टिप्पणियाँ बंद करें", "コメントを閉じる", "تبصرے بند کریں"),
    LocalizedCopy("No comments yet.", "এখনও কোনো মন্তব্য নেই।", "अभी तक कोई टिप्पणी नहीं है।", "コメントはまだありません。", "ابھی کوئی تبصرہ نہیں۔"),
    LocalizedCopy("Delete your comment", "আপনার মন্তব্য মুছুন", "अपनी टिप्पणी हटाएँ", "自分のコメントを削除", "اپنا تبصرہ حذف کریں"),
    LocalizedCopy("Could not load comments.", "মন্তব্য লোড করা যায়নি।", "टिप्पणियाँ लोड नहीं हो सकीं।", "コメントを読み込めませんでした。", "تبصرے لوڈ نہیں ہو سکے۔"),
    LocalizedCopy("Could not delete your comment.", "আপনার মন্তব্য মুছে ফেলা যায়নি।", "आपकी टिप्पणी हटाई नहीं जा सकी।", "コメントを削除できませんでした。", "آپ کا تبصرہ حذف نہیں ہو سکا۔"),
    LocalizedCopy("Write a comment", "মন্তব্য লিখুন", "टिप्पणी लिखें", "コメントを書く", "تبصرہ لکھیں"),
    LocalizedCopy("Use @handle to mention a Circle contact.", "Circle-এর কাউকে উল্লেখ করতে @handle ব্যবহার করুন।", "Circle संपर्क को मेंशन करने के लिए @handle लिखें।", "Circleの連絡先にメンションするには@handleを使います。", "Circle رابطے کو مینشن کرنے کے لیے @handle استعمال کریں۔"),
    LocalizedCopy("Could not post your comment.", "আপনার মন্তব্য পোস্ট করা যায়নি।", "आपकी टिप्पणी पोस्ट नहीं हो सकी।", "コメントを投稿できませんでした。", "آپ کا تبصرہ پوسٹ نہیں ہو سکا۔"),
    LocalizedCopy("Comment posted, but its notification could not be sent.", "মন্তব্য পোস্ট হয়েছে, কিন্তু তার নোটিফিকেশন পাঠানো যায়নি।", "टिप्पणी पोस्ट हो गई, लेकिन सूचना नहीं भेजी जा सकी।", "コメントを投稿しましたが、通知を送信できませんでした。", "تبصرہ پوسٹ ہو گیا، مگر اس کی اطلاع نہیں بھیجی جا سکی۔"),
    LocalizedCopy("Send", "পাঠান", "भेजें", "送信", "بھیجیں"),
    LocalizedCopy("Tell us why this post should be reviewed.", "এই পোস্টটি কেন পর্যালোচনা করা উচিত তা জানান।", "बताएँ कि इस पोस्ट की समीक्षा क्यों होनी चाहिए।", "この投稿を確認すべき理由をお知らせください。", "بتائیں کہ اس پوسٹ کا جائزہ کیوں لیا جانا چاہیے۔"),
    LocalizedCopy("Reason", "কারণ", "कारण", "理由", "وجہ"),
    LocalizedCopy("Could not submit the report.", "রিপোর্ট পাঠানো যায়নি।", "शिकायत भेजी नहीं जा सकी।", "報告を送信できませんでした。", "رپورٹ جمع نہیں ہو سکی۔"),
    LocalizedCopy("Sending…", "পাঠানো হচ্ছে…", "भेजा जा रहा है…", "送信中…", "بھیجا جا رہا ہے…"),
    LocalizedCopy("Submit", "জমা দিন", "जमा करें", "送信", "جمع کریں"),
    LocalizedCopy("The audio clip was too short or could not be recorded.", "অডিও ক্লিপটি খুব ছোট ছিল বা রেকর্ড করা যায়নি।", "ऑडियो क्लिप बहुत छोटी थी या रिकॉर्ड नहीं हो सकी।", "音声が短すぎるか、録音できませんでした。", "آڈیو کلپ بہت مختصر تھا یا ریکارڈ نہیں ہو سکا۔"),
    LocalizedCopy("Sign in with Firebase to create a post.", "পোস্ট তৈরি করতে Firebase-এ সাইন ইন করুন।", "पोस्ट बनाने के लिए Firebase में साइन इन करें।", "投稿を作成するにはFirebaseにサインインしてください。", "پوسٹ بنانے کے لیے Firebase میں سائن اِن کریں۔"),
    LocalizedCopy("Could not start audio recording. Check microphone permission and try again.", "অডিও রেকর্ডিং শুরু করা যায়নি। মাইক্রোফোনের অনুমতি দেখে আবার চেষ্টা করুন।", "ऑडियो रिकॉर्डिंग शुरू नहीं हो सकी। माइक्रोफ़ोन अनुमति जाँचकर फिर कोशिश करें।", "録音を開始できませんでした。マイクの権限を確認して、もう一度お試しください。", "آڈیو ریکارڈنگ شروع نہیں ہو سکی۔ مائیکروفون کی اجازت دیکھ کر دوبارہ کوشش کریں۔"),
    LocalizedCopy("Could not start audio recording.", "অডিও রেকর্ডিং শুরু করা যায়নি।", "ऑडियो रिकॉर्डिंग शुरू नहीं हो सकी।", "録音を開始できませんでした。", "آڈیو ریکارڈنگ شروع نہیں ہو سکی۔"),
    LocalizedCopy("Microphone permission is required to record audio.", "অডিও রেকর্ড করতে মাইক্রোফোনের অনুমতি প্রয়োজন।", "ऑडियो रिकॉर्ड करने के लिए माइक्रोफ़ोन अनुमति ज़रूरी है।", "録音にはマイクの権限が必要です。", "آڈیو ریکارڈ کرنے کے لیے مائیکروفون کی اجازت درکار ہے۔"),
    LocalizedCopy("Close composer", "পোস্ট লেখার পর্দা বন্ধ করুন", "पोस्ट लिखने की स्क्रीन बंद करें", "投稿作成画面を閉じる", "پوسٹ لکھنے کی اسکرین بند کریں"),
    LocalizedCopy("New post", "নতুন পোস্ট", "नई पोस्ट", "新しい投稿", "نئی پوسٹ"),
    LocalizedCopy("Edit post", "পোস্ট সম্পাদনা", "पोस्ट संपादित करें", "投稿を編集", "پوسٹ میں ترمیم کریں"),
    LocalizedCopy("Post", "পোস্ট করুন", "पोस्ट करें", "投稿", "پوسٹ کریں"),
    LocalizedCopy("Add text or media before posting.", "পোস্ট করার আগে লেখা বা মিডিয়া যোগ করুন।", "पोस्ट करने से पहले टेक्स्ट या मीडिया जोड़ें।", "投稿する前にテキストかメディアを追加してください。", "پوسٹ کرنے سے پہلے متن یا میڈیا شامل کریں۔"),
    LocalizedCopy("Could not publish the post. Retry.", "পোস্ট প্রকাশ করা যায়নি। আবার চেষ্টা করুন।", "पोस्ट प्रकाशित नहीं हो सकी। फिर कोशिश करें।", "投稿を公開できませんでした。もう一度お試しください。", "پوسٹ شائع نہیں ہو سکی۔ دوبارہ کوشش کریں۔"),
    LocalizedCopy("Write something…", "কিছু লিখুন…", "कुछ लिखें…", "何か書いてください…", "کچھ لکھیں…"),
    LocalizedCopy("%1\$d/%2\$d characters · Emoji and links are supported.", "%1\$d/%2\$d অক্ষর · ইমোজি ও লিংক ব্যবহার করা যায়।", "%1\$d/%2\$d अक्षर · इमोजी और लिंक समर्थित हैं।", "%1\$d/%2\$d文字 · 絵文字とリンクを使えます。", "%1\$d/%2\$d حروف · ایموجی اور لنکس استعمال کیے جا سکتے ہیں۔"),
    LocalizedCopy("Posts can contain up to %1\$d characters.", "পোস্টে সর্বোচ্চ %1\$dটি অক্ষর থাকতে পারে।", "पोस्ट में अधिकतम %1\$d अक्षर हो सकते हैं।", "投稿は最大%1\$d文字です。", "پوسٹ میں زیادہ سے زیادہ %1\$d حروف ہو سکتے ہیں۔"),
    LocalizedCopy("Privacy is fixed after publishing. Attached media cannot be changed while editing.", "প্রকাশের পর গোপনীয়তার সেটিং বদলানো যায় না। সম্পাদনার সময় সংযুক্ত মিডিয়া পরিবর্তন করা যায় না।", "प्रकाशित होने के बाद गोपनीयता नहीं बदली जा सकती। संपादन के दौरान मीडिया नहीं बदला जा सकता।", "公開後に公開範囲は変更できません。編集中に添付メディアは変更できません。", "شائع ہونے کے بعد رازداری تبدیل نہیں ہو سکتی۔ ترمیم کے دوران منسلک میڈیا نہیں بدلا جا سکتا۔"),
    LocalizedCopy("Who can see this post?", "এই পোস্টটি কে দেখতে পারবেন?", "यह पोस्ट कौन देख सकता है?", "この投稿を見られるのは誰ですか？", "یہ پوسٹ کون دیکھ سکتا ہے؟"),
    LocalizedCopy("Visible to your accepted Circle contacts.", "আপনার গৃহীত Circle যোগাযোগেরা এটি দেখতে পারবেন।", "आपके स्वीकार किए गए Circle संपर्क इसे देख सकते हैं।", "承認済みのCircle連絡先に表示されます。", "آپ کے منظور شدہ Circle رابطے اسے دیکھ سکتے ہیں۔"),
    LocalizedCopy("Visible to signed-in Dost users. Only your public profile name is shown.", "সাইন-ইন করা Dost ব্যবহারকারীরা দেখতে পারবেন। শুধু আপনার পাবলিক প্রোফাইলের নাম দেখানো হবে।", "साइन-इन किए हुए Dost उपयोगकर्ता इसे देख सकते हैं। केवल सार्वजनिक प्रोफ़ाइल का नाम दिखेगा।", "Dostにサインインしているユーザーに表示されます。公開プロフィール名のみ表示されます。", "سائن اِن Dost صارفین اسے دیکھ سکتے ہیں۔ صرف آپ کے عوامی پروفائل کا نام دکھایا جائے گا۔"),
    LocalizedCopy("Images", "ছবি", "इमेज", "画像", "تصاویر"),
    LocalizedCopy("Audio", "অডিও", "ऑडियो", "音声", "آڈیو"),
    LocalizedCopy("Video", "ভিডিও", "वीडियो", "動画", "ویڈیو"),
    LocalizedCopy("Could not attach the selected image.", "নির্বাচিত ছবিটি যোগ করা যায়নি।", "चुनी गई इमेज संलग्न नहीं हो सकी।", "選択した画像を添付できませんでした。", "منتخب تصویر منسلک نہیں ہو سکی۔"),
    LocalizedCopy("Could not attach the audio file.", "অডিও ফাইলটি যোগ করা যায়নি।", "ऑडियो फ़ाइल संलग्न नहीं हो सकी।", "音声ファイルを添付できませんでした。", "آڈیو فائل منسلک نہیں ہو سکی۔"),
    LocalizedCopy("Could not attach the video file.", "ভিডিও ফাইলটি যোগ করা যায়নি।", "वीडियो फ़ाइल संलग्न नहीं हो सकी।", "動画ファイルを添付できませんでした。", "ویڈیو فائل منسلک نہیں ہو سکی۔"),
    LocalizedCopy("No camera app is available to record video.", "ভিডিও রেকর্ড করার জন্য কোনো ক্যামেরা অ্যাপ নেই।", "वीडियो रिकॉर्ड करने के लिए कोई कैमरा ऐप उपलब्ध नहीं है।", "動画を録画できるカメラアプリがありません。", "ویڈیو ریکارڈ کرنے کے لیے کوئی کیمرہ ایپ دستیاب نہیں۔"),
    LocalizedCopy("Record video", "ভিডিও রেকর্ড করুন", "वीडियो रिकॉर्ड करें", "動画を撮影", "ویڈیو ریکارڈ کریں"),
    LocalizedCopy("Stop audio", "অডিও থামান", "ऑडियो रोकें", "録音を停止", "آڈیو روکیں"),
    LocalizedCopy("Record audio", "অডিও রেকর্ড করুন", "ऑडियो रिकॉर्ड करें", "音声を録音", "آڈیو ریکارڈ کریں"),
    LocalizedCopy("Upload interrupted. Retry Post to resume, or discard this draft to change its attachments. Server uploads expire after 30 days of inactivity; your local draft remains.", "আপলোড থেমে গেছে। আবার পোস্ট করে চালিয়ে যান, অথবা সংযুক্তি বদলাতে খসড়াটি মুছুন। ৩০ দিন নিষ্ক্রিয় থাকলে সার্ভারের আপলোড মেয়াদ শেষ হবে; স্থানীয় খসড়াটি থাকবে।", "अपलोड रुक गया। जारी रखने के लिए पोस्ट फिर करें, या अटैचमेंट बदलने हेतु ड्राफ़्ट हटाएँ। 30 दिन निष्क्रिय रहने पर सर्वर अपलोड समाप्त होगा; आपका स्थानीय ड्राफ़्ट रहेगा।", "アップロードが中断されました。投稿を再試行して再開するか、添付を変更するため下書きを破棄してください。30日間操作がないとサーバー上のアップロードは期限切れになりますが、端末の下書きは残ります。", "اپ لوڈ رک گیا۔ جاری رکھنے کے لیے پوسٹ دوبارہ کریں، یا منسلکات بدلنے کے لیے مسودہ حذف کریں۔ 30 دن غیر فعال رہنے پر سرور اپ لوڈ ختم ہو جائے گا؛ مقامی مسودہ برقرار رہے گا۔"),
    LocalizedCopy("Attachments (%1\$d)", "সংযুক্তি (%1\$d)", "अटैचमेंट (%1\$d)", "添付ファイル（%1\$d）", "منسلکات (%1\$d)"),
    LocalizedCopy("Remove attachment", "সংযুক্তি সরান", "अटैचमेंट हटाएँ", "添付ファイルを削除", "منسلکہ ہٹائیں"),
    LocalizedCopy("This edit keeps the attached media unchanged.", "এই সম্পাদনায় সংযুক্ত মিডিয়া অপরিবর্তিত থাকবে।", "इस संपादन में संलग्न मीडिया नहीं बदलेगा।", "この編集では添付メディアは変更されません。", "اس ترمیم میں منسلک میڈیا تبدیل نہیں ہوگا۔"),
    LocalizedCopy("Recording audio · Maximum %1\$d seconds", "অডিও রেকর্ড হচ্ছে · সর্বোচ্চ %1\$d সেকেন্ড", "ऑडियो रिकॉर्ड हो रहा है · अधिकतम %1\$d सेकंड", "録音中 · 最大%1\$d秒", "آڈیو ریکارڈ ہو رہا ہے · زیادہ سے زیادہ %1\$d سیکنڈ"),
    LocalizedCopy("Discard draft", "খসড়া মুছুন", "ड्राफ़्ट हटाएँ", "下書きを破棄", "مسودہ حذف کریں"),
    LocalizedCopy("Discard this draft?", "এই খসড়াটি মুছবেন?", "यह ड्राफ़्ट हटाएँ?", "この下書きを破棄しますか？", "یہ مسودہ حذف کریں؟"),
    LocalizedCopy("The saved text and attached files will be removed.", "সংরক্ষিত লেখা ও সংযুক্ত ফাইল মুছে যাবে।", "सहेजा गया टेक्स्ट और अटैच की गई फ़ाइलें हट जाएँगी।", "保存したテキストと添付ファイルが削除されます。", "محفوظ متن اور منسلک فائلیں حذف ہو جائیں گی۔"),
    LocalizedCopy("Discard", "মুছুন", "हटाएँ", "破棄", "حذف کریں"),
    LocalizedCopy("Keep draft", "খসড়া রাখুন", "ड्राफ़्ट रखें", "下書きを残す", "مسودہ رکھیں"),
    LocalizedCopy("Could not discard the post draft.", "পোস্টের খসড়াটি মুছে ফেলা যায়নি।", "पोस्ट का ड्राफ़्ट हटाया नहीं जा सका।", "投稿の下書きを破棄できませんでした。", "پوسٹ کا مسودہ حذف نہیں ہو سکا۔"),
    LocalizedCopy("Could not save the post draft.", "পোস্টের খসড়া সংরক্ষণ করা যায়নি।", "पोस्ट का ड्राफ़्ट सहेजा नहीं जा सका।", "投稿の下書きを保存できませんでした。", "پوسٹ کا مسودہ محفوظ نہیں ہو سکا۔"),
    LocalizedCopy("Could not load the post draft.", "পোস্টের খসড়া লোড করা যায়নি।", "पोस्ट का ड्राफ़्ट लोड नहीं हो सका।", "投稿の下書きを読み込めませんでした。", "پوسٹ کا مسودہ لوڈ نہیں ہو سکا۔"),
    LocalizedCopy("Could not create an audio recording file.", "অডিও রেকর্ডিং ফাইল তৈরি করা যায়নি।", "ऑडियो रिकॉर्डिंग फ़ाइल नहीं बनाई जा सकी।", "録音ファイルを作成できませんでした。", "آڈیو ریکارڈنگ فائل نہیں بن سکی۔"),
    LocalizedCopy("People, Circle & Posts alerts", "People, Circle ও Posts-এর সতর্কতা", "People, Circle और Posts अलर्ट", "People・Circle・Postsの通知", "People، Circle اور Posts کے الرٹس"),
    LocalizedCopy("Optional, for this device. This switch controls People and Circle message alerts plus Likes, mentions, and comments on Posts. Alerts do not show message or post content or names.", "ঐচ্ছিক, শুধু এই ডিভাইসের জন্য। এই সুইচ People ও Circle বার্তার সতর্কতা এবং Posts-এর লাইক, উল্লেখ ও মন্তব্য নিয়ন্ত্রণ করে। সতর্কতায় বার্তা/পোস্টের লেখা বা নাম দেখানো হয় না।", "वैकल्पिक, केवल इस डिवाइस के लिए। यह स्विच People और Circle संदेश अलर्ट तथा Posts पर लाइक, उल्लेख और टिप्पणियों को नियंत्रित करता है। अलर्ट में संदेश/पोस्ट का पाठ या नाम नहीं दिखता।", "任意設定（この端末のみ）。PeopleとCircleのメッセージ通知、およびPostsのいいね・メンション・コメント通知をまとめて制御します。通知にメッセージや投稿の内容、名前は表示されません。", "اختیاری، صرف اس آلے کے لیے۔ یہ سوئچ People اور Circle کے پیغام الرٹس اور Posts کے لائکس، مینشنز اور تبصروں کو کنٹرول کرتا ہے۔ الرٹس میں پیغام یا پوسٹ کا متن یا نام نہیں دکھایا جاتا۔"),
    LocalizedCopy("Messenger-inspired blue feed and spacious cards", "মেসেঞ্জার-অনুপ্রাণিত নীল ফিড ও প্রশস্ত কার্ড", "मैसेंजर से प्रेरित नीली फ़ीड और खुले कार्ड", "Messenger風の青いフィードとゆったりしたカード", "Messenger سے متاثر نیلی فیڈ اور کشادہ کارڈ"),
    LocalizedCopy("Viber-inspired violet feed with outlined cards", "ভাইবার-অনুপ্রাণিত বেগুনি ফিড ও রেখাযুক্ত কার্ড", "Viber से प्रेरित बैंगनी फ़ीड और किनारे वाले कार्ड", "Viber風の紫色フィードと縁取りカード", "Viber سے متاثر جامنی فیڈ اور بارڈر والے کارڈ"),
    LocalizedCopy("WhatsApp-inspired green header and compact cards", "হোয়াটসঅ্যাপ-অনুপ্রাণিত সবুজ হেডার ও ছোট কার্ড", "WhatsApp से प्रेरित हरा हेडर और कॉम्पैक्ट कार्ड", "WhatsApp風の緑色ヘッダーとコンパクトなカード", "WhatsApp سے متاثر سبز ہیڈر اور مختصر کارڈ"),
    LocalizedCopy("Pure black feed with quiet monochrome cards", "গভীর কালো ফিড ও সরল একরঙা কার্ড", "गहरी काली फ़ीड और सादे मोनोक्रोम कार्ड", "ピュアブラックのフィードと控えめなモノクロカード", "گہری سیاہ فیڈ اور سادہ یک رنگی کارڈ"),
    LocalizedCopy("Apple Messages-inspired grouped cards and blue actions", "অ্যাপল মেসেজেস-অনুপ্রাণিত সাজানো কার্ড ও নীল অ্যাকশন", "Apple Messages से प्रेरित समूहित कार्ड और नीले एक्शन", "Apple Messages風のグループカードと青い操作", "Apple Messages سے متاثر گروپ کارڈز اور نیلے ایکشن"),
    LocalizedCopy("Could not remove this attachment.", "সংযুক্ত ফাইলটি সরানো যায়নি।", "यह अटैचमेंट हटाया नहीं जा सका।", "添付ファイルを削除できませんでした。", "یہ منسلکہ ہٹایا نہیں جا سکا۔"),
    LocalizedCopy("Just now", "এইমাত্র", "अभी", "たった今", "ابھی"),
    LocalizedCopy("Open Dost to view it.", "دেখতে Dost খুলুন।", "देखने के लिए Dost खोलें।", "Dostを開いて確認してください。", "دیکھنے کے لیے Dost کھولیں۔"),
    LocalizedCopy("Post activity", "পোস্টের কার্যকলাপ", "पोस्ट गतिविधि", "投稿のアクティビティ", "پوسٹ کی سرگرمی"),
    LocalizedCopy("Comment and mention alerts for posts", "পোস্টের মন্তব্য ও উল্লেখের সতর্কতা", "पोस्ट पर टिप्पणी और उल्लेख के अलर्ट", "投稿へのコメントとメンションの通知", "پوسٹس پر تبصروں اور مینشنز کے الرٹس"),
    LocalizedCopy("People and Circle messages", "People ও Circle-এর বার্তা", "People और Circle संदेश", "PeopleとCircleのメッセージ", "People اور Circle کے پیغامات"),
    LocalizedCopy("New People and Circle message alerts", "People ও Circle-এর নতুন বার্তার সতর্কতা", "People और Circle के नए संदेशों के अलर्ट", "PeopleとCircleの新着メッセージ通知", "People اور Circle کے نئے پیغامات کے الرٹس")
).associateBy(LocalizedCopy::english)

internal fun postsText(language: AppLanguage, english: String, vararg arguments: Any): String {
    val copy = postCopies[english]
        ?: throw IllegalArgumentException("Missing Posts translation: $english")
    val translated = copy.resolve(language)
    return if (arguments.isEmpty()) translated
    else String.format(Locale.forLanguageTag(language.storageCode), translated, *arguments)
}

internal fun postsTextKeys(): Set<String> = postCopies.keys

internal fun postsFailure(language: AppLanguage, error: Exception, fallback: String): String {
    val message = postsText(language, fallback)
    val detail = error.message?.takeIf { it.isNotBlank() && it != fallback }
    return if (detail == null) message else "$message\n$detail"
}

internal fun postTimeLabel(timestamp: Long, language: AppLanguage, timeZoneId: String): String {
    if (timestamp <= 0L) return postsText(language, "Just now")
    val locale = Locale.forLanguageTag(language.storageCode)
    val timeZone = if (TimeZone.getAvailableIDs().contains(timeZoneId)) {
        TimeZone.getTimeZone(timeZoneId)
    } else {
        TimeZone.getDefault()
    }
    return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale)
        .apply { this.timeZone = timeZone }
        .format(Date(timestamp))
}

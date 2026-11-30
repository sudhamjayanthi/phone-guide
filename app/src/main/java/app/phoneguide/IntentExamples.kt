package app.phoneguide

// English, Telugu, and Hindi examples used to fit the local classifier.
internal val intentExamples = mapOf(
    GuideTask.PLAY_VIDEO to listOf(
        "watch a video", "play a YouTube video", "play videos", "watch YouTube",
        "యూట్యూబ్ వీడియో చూద్దాం", "వీడియో చూడాలి", "వీడియో ప్లే చేయండి",
        "यूट्यूब पर वीडियो चलाओ", "वीडियो देखना है", "वीडियो चलाना है",
    ),
    GuideTask.SEARCH_YOUTUBE to listOf(
        "find a video", "search YouTube", "look up a video",
        "యూట్యూబ్‌లో వెతకండి", "వీడియో వెతకాలి", "యూట్యూబ్‌లో వీడియో కోసం వెతకండి",
        "यूट्यूब पर खोजो", "वीडियो खोजें", "यूट्यूब पर वीडियो ढूँढना है",
    ),
    GuideTask.WHATSAPP_MESSAGE to listOf(
        "send a WhatsApp message", "write a message on WhatsApp", "text someone on WhatsApp",
        "వాట్సాప్ సందేశం పంపండి", "మెసేజ్ పంపాలి", "వాట్సాప్‌లో మెసేజ్ రాయండి",
        "व्हाट्सऐप संदेश भेजो", "मैसेज भेजना है", "व्हाट्सऐप पर संदेश लिखें",
    ),
    GuideTask.TAKE_PHOTO to listOf(
        "take a photo", "snap a picture", "open the camera for a photo",
        "ఫోటో తీయండి", "కెమెరాతో ఫోటో తీయాలి", "ఫొటో తీసుకోండి",
        "फ़ोटो खींचो", "तस्वीर लें", "कैमरे से फोटो लेना है",
    ),
    GuideTask.RECORD_VIDEO to listOf(
        "record a video", "shoot a video with the camera", "start filming",
        "వీడియో రికార్డ్ చేయండి", "కెమెరాతో వీడియో తీయాలి", "వీడియో రికార్డింగ్ మొదలుపెట్టండి",
        "वीडियो रिकॉर्ड करो", "कैमरे से वीडियो बनाना है", "रिकॉर्डिंग शुरू करो",
    ),
    GuideTask.INCREASE_TEXT to listOf(
        "make text bigger", "the writing looks small", "increase the font size",
        "make the letters larger", "small text is hard to read",
        "అక్షరాలు పెద్దగా చేయండి", "రాత చిన్నగా ఉంది", "ఫాంట్ పరిమాణం పెంచండి",
        "చిన్న అక్షరాలు చదవడం కష్టం",
        "अक्षर बड़े करें", "लिखाई छोटी दिखती है", "फ़ॉन्ट का आकार बढ़ाएँ",
        "छोटे अक्षर पढ़ना मुश्किल है",
    ),
)

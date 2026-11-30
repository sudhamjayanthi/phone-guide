package app.phoneguide

import android.app.Activity
import android.content.ClipData
import androidx.core.content.FileProvider
import java.io.File
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.provider.Settings

private fun localized(lang: String, en: String, te: String, hi: String): String =
    when (lang.substringBefore('-').substringBefore('_')) {
        "te" -> te
        "hi" -> hi
        else -> en
    }

enum class GuideTask(val id: String) {
    PLAY_VIDEO("youtube_play"),
    SEARCH_YOUTUBE("youtube_search"),
    WHATSAPP_MESSAGE("whatsapp"),
    TAKE_PHOTO("photo"),
    RECORD_VIDEO("video"),
    INCREASE_TEXT("larger_text");

    fun title(lang: String): String = when (this) {
        PLAY_VIDEO -> localized(lang, "Watch YouTube", "YouTube వీడియో చూడండి", "YouTube वीडियो चलाएँ")
        SEARCH_YOUTUBE -> localized(lang, "Search YouTube", "YouTube లో వెతకండి", "YouTube पर खोजें")
        WHATSAPP_MESSAGE -> localized(lang, "Message on WhatsApp", "WhatsApp సందేశం పంపండి", "WhatsApp संदेश भेजें")
        TAKE_PHOTO -> localized(lang, "Take a photo", "ఫోటో తీయండి", "फ़ोटो लें")
        RECORD_VIDEO -> localized(lang, "Record a video", "వీడియో రికార్డ్ చేయండి", "वीडियो रिकॉर्ड करें")
        INCREASE_TEXT -> localized(lang, "Make text bigger", "అక్షరాల పరిమాణం పెంచండి", "अक्षर बड़े करें")
    }

    fun instruction(lang: String): String = when (this) {
        PLAY_VIDEO -> localized(lang,
            "Open YouTube. Tap any video you want to watch.",
            "YouTube తెరవండి. చూడాలనుకున్న వీడియోపై నొక్కండి.",
            "YouTube खोलें। जो वीडियो देखना चाहते हैं, उस पर टैप करें।")
        SEARCH_YOUTUBE -> localized(lang,
            "Enter your search to see the results in YouTube.",
            "మీరు వెతకాలనుకున్నది రాయండి. ఫలితాలు YouTubeలో కనిపిస్తాయి.",
            "आप जो ढूँढना चाहते हैं, उसे लिखें। नतीजे YouTube में दिखेंगे।")
        WHATSAPP_MESSAGE -> localized(lang,
            "Write your message. In WhatsApp, choose a contact, review the message, then tap Send.",
            "సందేశం రాయండి. WhatsApp లో పరిచయాన్ని ఎంచుకుని, సందేశాన్ని చూసి పంపండి.",
            "संदेश लिखें। WhatsApp में संपर्क चुनें, संदेश जाँचें और भेजें पर टैप करें।")
        TAKE_PHOTO -> localized(lang, "In the camera, take a photo and confirm to save it.", "కెమెరాలో ఫోటో తీసి, సేవ్ చేయడానికి నిర్ధారించండి.", "कैमरे में फ़ोटो लें और सहेजने की पुष्टि करें।")
        RECORD_VIDEO -> localized(lang, "In the camera, start recording, stop, and confirm to save it.", "కెమెరాలో రికార్డింగ్ ప్రారంభించి, ఆపి, సేవ్ చేయడానికి నిర్ధారించండి.", "कैमरे में रिकॉर्डिंग शुरू करें, रोकें और सहेजने की पुष्टि करें।")
        INCREASE_TEXT -> localized(lang,
            "Open Display settings. Find Font size and move the slider toward the larger text.",
            "డిస్‌ప్లే సెట్టింగ్‌లు తెరవండి. అక్షర పరిమాణాన్ని ఎంచుకుని స్లయిడర్‌ను పెద్ద అక్షరాల వైపు జరపండి.",
            "डिस्प्ले सेटिंग खोलें। फ़ॉन्ट का आकार ढूँढें और स्लाइडर बड़े अक्षरों की ओर खिसकाएँ।")
    }

    fun inputLabel(lang: String): String? = when (this) {
        SEARCH_YOUTUBE -> localized(lang, "Search term", "వెతకాల్సిన పదం", "क्या खोजना है")
        WHATSAPP_MESSAGE -> localized(lang, "Your message", "మీ సందేశం", "आपका संदेश")
        PLAY_VIDEO, TAKE_PHOTO, RECORD_VIDEO, INCREASE_TEXT -> null
    }

    fun hint(lang: String): String = when (this) {
        SEARCH_YOUTUBE -> localized(lang, "Try cooking or music", "వంట లేదా సంగీతం అని రాయండి", "खाना बनाना या संगीत लिखकर देखें")
        WHATSAPP_MESSAGE -> localized(lang, "Type the message you want to send", "మీరు పంపాలనుకునే సందేశం రాయండి", "भेजने के लिए संदेश लिखें")
        PLAY_VIDEO, TAKE_PHOTO, RECORD_VIDEO, INCREASE_TEXT -> ""
    }
}

class WorkflowFailure(private val reason: Reason) : Exception(reason.name) {
    enum class Reason {
        INPUT_REQUIRED, APP_UNAVAILABLE, YOUTUBE_UNAVAILABLE, WHATSAPP_UNAVAILABLE,
        CAMERA_UNAVAILABLE, STORAGE_UNAVAILABLE
    }
    fun text(lang: String): String = when (reason) {
        Reason.INPUT_REQUIRED -> localized(lang, "Please enter some text first.", "ముందుగా కొంత వచనం రాయండి.", "पहले कुछ लिखें।")
        Reason.APP_UNAVAILABLE -> localized(lang, "Please install the required app and try again.", "అవసరమైన యాప్‌ను ఇన్‌స్టాల్ చేసి మళ్లీ ప్రయత్నించండి.", "ज़रूरी ऐप इंस्टॉल करें और फिर कोशिश करें।")
        Reason.YOUTUBE_UNAVAILABLE -> localized(lang, "Open YouTube with the YouTube app or a web browser.", "YouTube యాప్ లేదా వెబ్ బ్రౌజర్‌తో YouTube తెరవండి.", "YouTube ऐप या वेब ब्राउज़र से YouTube खोलें।")
        Reason.WHATSAPP_UNAVAILABLE -> localized(lang, "Install WhatsApp to send a message.", "సందేశం పంపడానికి WhatsApp ఇన్‌స్టాల్ చేయండి.", "संदेश भेजने के लिए WhatsApp इंस्टॉल करें।")
        Reason.CAMERA_UNAVAILABLE -> localized(lang, "No camera app is available.", "కెమెరా యాప్ అందుబాటులో లేదు.", "कैमरा ऐप उपलब्ध नहीं है।")
        Reason.STORAGE_UNAVAILABLE -> localized(lang, "Could not create the photo or video. Please try again.", "ఫోటో లేదా వీడియో సృష్టించలేకపోయాము. మళ్లీ ప్రయత్నించండి.", "फ़ोटो या वीडियो नहीं बना सके। फिर कोशिश करें।")
    }
}

data class LaunchPlan(val intent: Intent, val packageName: String?, val output: Uri? = null)

object WorkflowLauncher {
    fun prepare(context: Context, task: GuideTask, input: String): LaunchPlan = when (task) {
        GuideTask.PLAY_VIDEO -> youtube(context, topic = null)
        GuideTask.SEARCH_YOUTUBE -> youtube(context, topic = requiredInput(input))
        GuideTask.WHATSAPP_MESSAGE -> {
            val intent = Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, requiredInput(input))
            val target = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull {
                intent.setPackage(it).resolveActivity(context.packageManager) != null
            } ?: throw WorkflowFailure(WorkflowFailure.Reason.WHATSAPP_UNAVAILABLE)
            LaunchPlan(intent.setPackage(target), target)
        }
        GuideTask.TAKE_PHOTO, GuideTask.RECORD_VIDEO -> camera(context, task == GuideTask.RECORD_VIDEO)
        GuideTask.INCREASE_TEXT -> {
            val intent = Intent(Settings.ACTION_DISPLAY_SETTINGS)
            val target = resolveHandler(context, intent, WorkflowFailure.Reason.APP_UNAVAILABLE)
            LaunchPlan(intent, target.takeUnless { it == "android" })
        }
    }

    private fun requiredInput(input: String): String = input.trim().ifEmpty {
        throw WorkflowFailure(WorkflowFailure.Reason.INPUT_REQUIRED)
    }

    private fun youtube(context: Context, topic: String?): LaunchPlan {
        val youtubePackage = "com.google.android.youtube"
        val home = Uri.parse("https://www.youtube.com/")
        val packages = context.packageManager
        if (topic == null) {
            packages.getLaunchIntentForPackage(youtubePackage)?.let { return LaunchPlan(it, youtubePackage) }
        }
        val destination = if (topic == null) home else home.buildUpon()
            .appendPath("results").appendQueryParameter("search_query", topic).build()
        val intent = Intent(Intent.ACTION_VIEW, destination).addCategory(Intent.CATEGORY_BROWSABLE)
        if (topic != null) {
            val native = Intent(intent).setPackage(youtubePackage)
            if (native.resolveActivity(packages) != null) return LaunchPlan(native, youtubePackage)
        }
        val target = resolveHandler(context, intent, WorkflowFailure.Reason.YOUTUBE_UNAVAILABLE)
        return LaunchPlan(intent, target.takeUnless { it == "android" })
    }

    private fun resolveHandler(context: Context, intent: Intent, reason: WorkflowFailure.Reason): String =
        intent.resolveActivity(context.packageManager)?.packageName ?: throw WorkflowFailure(reason)

    private fun camera(context: Context, video: Boolean): LaunchPlan {
        val intent = Intent(if (video) MediaStore.ACTION_VIDEO_CAPTURE else MediaStore.ACTION_IMAGE_CAPTURE)
        val target = resolveHandler(context, intent, WorkflowFailure.Reason.CAMERA_UNAVAILABLE)
        val output = try {
            val directory = File(context.cacheDir, "captures").apply { mkdirs() }
            val staging = File.createTempFile("PhoneGuide_", if (video) ".mp4" else ".jpg", directory)
            FileProvider.getUriForFile(context, context.packageName + ".captures", staging)
        } catch (_: Exception) {
            throw WorkflowFailure(WorkflowFailure.Reason.STORAGE_UNAVAILABLE)
        }
        intent.putExtra(MediaStore.EXTRA_OUTPUT, output)
        intent.clipData = ClipData.newRawUri("Camera output", output)
        intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return LaunchPlan(intent, target.takeUnless { it == "android" }, output)
    }

    fun finish(context: Context, output: Uri?, resultCode: Int): Boolean {
        if (output == null) return resultCode == Activity.RESULT_OK
        val resolver = context.contentResolver
        var destination: Uri? = null
        try {
            if (resultCode != Activity.RESULT_OK) return false
            val name = output.lastPathSegment ?: return false
            val video = name.endsWith(".mp4")
            val collection = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, if (video) "video/mp4" else "image/jpeg")
                put(MediaStore.MediaColumns.RELATIVE_PATH, if (video) "Movies/PhoneGuide" else "Pictures/PhoneGuide")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(collection, values) ?: return false
            destination = uri
            val size = resolver.openInputStream(output)?.use { source ->
                resolver.openOutputStream(uri)?.use { target -> source.copyTo(target) }
            } ?: 0L
            if (size == 0L) return false
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            if (resolver.update(uri, values, null, null) != 1) return false
            destination = null
            return true
        } catch (_: Exception) {
            return false
        } finally {
            abandon(context, destination)
            abandon(context, output)
        }
    }

    fun abandon(context: Context, output: Uri?) {
        if (output != null) {
            try { context.contentResolver.delete(output, null, null) } catch (_: Exception) { /* Best effort cleanup. */ }
        }
    }
}

package app.phoneguide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalIntentClassifierTest {
    private val heldOut = mapOf(
        "English" to listOf(
            "Could we watch YouTube now?" to GuideTask.PLAY_VIDEO,
            "Could you look up videos about gardening?" to GuideTask.SEARCH_YOUTUBE,
            "Help me write to my daughter on WhatsApp" to GuideTask.WHATSAPP_MESSAGE,
            "I'd like to take a picture" to GuideTask.TAKE_PHOTO,
            "Can you start recording a video?" to GuideTask.RECORD_VIDEO,
            "The writing is too small" to GuideTask.INCREASE_TEXT,
        ),
        "Telugu" to listOf(
            "నాకు యూట్యూబ్ వీడియో చూడాలని ఉంది" to GuideTask.PLAY_VIDEO,
            "యూట్యూబ్‌లో వంట వీడియో వెతకాలి" to GuideTask.SEARCH_YOUTUBE,
            "వాట్సాప్‌లో మా అబ్బాయికి మెసేజ్ పంపాలి" to GuideTask.WHATSAPP_MESSAGE,
            "ఈ పువ్వు ఫోటో తీయాలి" to GuideTask.TAKE_PHOTO,
            "ఈ కార్యక్రమం వీడియో రికార్డ్ చేయాలి" to GuideTask.RECORD_VIDEO,
            "ఫోన్‌లో రాత చాలా చిన్నగా ఉంది" to GuideTask.INCREASE_TEXT,
        ),
        "Hindi" to listOf(
            "मुझे यूट्यूब पर वीडियो देखना है" to GuideTask.PLAY_VIDEO,
            "यूट्यूब पर खाना बनाने का वीडियो खोजो" to GuideTask.SEARCH_YOUTUBE,
            "व्हाट्सऐप से बेटे को मैसेज भेजना है" to GuideTask.WHATSAPP_MESSAGE,
            "इस फूल की तस्वीर लो" to GuideTask.TAKE_PHOTO,
            "इस कार्यक्रम का वीडियो रिकॉर्ड करना है" to GuideTask.RECORD_VIDEO,
            "फ़ोन में लिखाई बहुत छोटी है" to GuideTask.INCREASE_TEXT,
        ),
    )

    @Test fun reportsPrecisionAndCoverageOnHeldOutParaphrases() {
        val training = intentExamples.values.flatten().toSet()
        for ((language, cases) in heldOut) {
            var correct = 0
            var accepted = 0
            for ((request, expected) in cases) {
                assertFalse("Training overlap: $request", request in training)
                val actual = LocalIntentClassifier.classify(request)
                if (actual != null) {
                    accepted++
                    assertEquals(request, expected, actual)
                    correct++
                }
                if (expected == GuideTask.INCREASE_TEXT) assertEquals(request, expected, actual)
            }
            println("$language: accepted $accepted/${cases.size}, precision $correct/$accepted")
            assertTrue("$language should accept at least four of six paraphrases", accepted >= 4)
        }
    }

    @Test fun abstainsOnUnrelatedReversedNegatedAndAmbiguousRequests() {
        val requests = listOf(
            "",
            "Where is the nearest bus stop?",
            "Turn up the brightness",
            "Make the font smaller",
            "Do not send a WhatsApp message",
            "Take a photo or record a video",
            "Take a photo, open YouTube search",
            "బస్సు ఎప్పుడు వస్తుంది",
            "అక్షరాల పరిమాణం తగ్గించండి",
            "ఫోటో తీయడం వద్దు",
            "ఫోటో తీయండి లేదా వీడియో రికార్డ్ చేయండి",
            "आज मौसम कैसा है",
            "फ़ॉन्ट का आकार छोटा करो",
            "व्हाट्सऐप संदेश मत भेजो",
            "फ़ोटो खींचो या वीडियो रिकॉर्ड करो",
        )
        for (request in requests) assertNull(request, LocalIntentClassifier.classify(request))
        println("Abstained on all ${requests.size} negative and ambiguous requests")
    }
}

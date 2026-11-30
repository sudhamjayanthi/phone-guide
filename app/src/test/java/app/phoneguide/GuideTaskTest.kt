package app.phoneguide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideTaskTest {
    @Test fun matchesCommonSpokenRequests() {
        val requests = mapOf(
            "Watch a video" to GuideTask.PLAY_VIDEO,
            "వీడియో చూడాలి" to GuideTask.PLAY_VIDEO,
            "Find a video" to GuideTask.SEARCH_YOUTUBE,
            "वीडियो खोजो" to GuideTask.SEARCH_YOUTUBE,
            "WhatsApp సందేశం పంపండి" to GuideTask.WHATSAPP_MESSAGE,
            "तस्वीर लो" to GuideTask.TAKE_PHOTO,
            "వీడియో రికార్డ్ చేయండి" to GuideTask.RECORD_VIDEO,
        )
        for ((phrase, expected) in requests) assertEquals(phrase, expected, taskFromSpeech(phrase))
    }

    @Test fun leavesAmbiguousAndUnknownRequestsForTheUserToChoose() {
        assertNull(taskFromSpeech("Take a photo or record a video"))
        assertNull(taskFromSpeech("Search YouTube and send a WhatsApp message"))
        assertNull(taskFromSpeech("Turn up the brightness"))
    }

    @Test fun onlyYouTubeSearchRequiresAnInput() {
        for (language in listOf("en", "te", "hi")) {
            assertNull(GuideTask.PLAY_VIDEO.inputLabel(language))
            assertTrue(GuideTask.PLAY_VIDEO.hint(language).isEmpty())
            assertTrue(GuideTask.SEARCH_YOUTUBE.inputLabel(language).orEmpty().isNotBlank())
            assertTrue(GuideTask.SEARCH_YOUTUBE.hint(language).isNotBlank())
        }
    }
}

package app.phoneguide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuideDecisionTest {
    @Test fun acceptsOnlyBoundedGoalInterpretations() {
        assertEquals(GuideGoal.Objective("Increase text size."), parseGuideGoal("Increase text size."))
        assertEquals(GuideGoal.Unclear, parseGuideGoal("UNCLEAR"))
        assertNull(parseGuideGoal(""))
        assertNull(parseGuideGoal("One step\nAnother step"))
        assertNull(parseGuideGoal("x".repeat(221)))
    }

    @Test fun acceptsAVisibleControlOrManualInstruction() {
        assertEquals(
            GuideDecision(7, "Tap Display."),
            parseGuideDecision("""{"candidate_id":7,"instruction":"Tap Display.","done":false}""", setOf(7)),
        )
        assertEquals(
            GuideDecision(null, "The text is bigger."),
            parseGuideDecision("""{"candidate_id":null,"instruction":"The text is bigger.","done":true}""", setOf(7)),
        )
    }

    @Test fun rejectsMalformedAnswersAndUnverifiedControls() {
        val invalidAnswers = listOf(
            """{"candidate_id":8,"instruction":"Tap Display.","done":false}""",
            """{"candidate_id":"7","instruction":"Tap Display.","done":false}""",
            """{"candidate_id":7,"instruction":"Tap Display.","done":true}""",
            """{"candidate_id":7,"instruction":"   ","done":false}""",
            """{"candidate_id":7,"instruction":"Tap Display."}""",
            """{"candidate_id":7,"instruction":"Tap Display.","done":false,"action":"tap"}""",
            """{'candidate_id':7,'instruction':'Tap Display.','done':false}""",
        )
        for (answer in invalidAnswers) assertNull(answer, parseGuideDecision(answer, setOf(7)))
    }
}

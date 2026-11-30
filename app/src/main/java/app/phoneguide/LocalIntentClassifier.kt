package app.phoneguide

import java.text.Normalizer
import java.util.Locale
import kotlin.math.sqrt

/** A nearest-example text classifier. All features and comparisons run on this phone. */
internal object LocalIntentClassifier {
    private const val minimumScore = 0.33
    private const val minimumGap = 0.055
    private val words = Regex("[\\p{L}\\p{M}\\p{N}]+")
    private val negation = Regex(
        "(?:^| )(?:no|not|never|dont|don t|do not|without|avoid|नहीं|नही|मत|వద్దు|చేయకు|కాదు)(?= |$)"
    )
    private val clauseBoundary = Regex("[,;/\\n]+")
    private val alternatives = Regex(" (?:and|or|then|और|या|फिर|లేదా|మరియు|తర్వాత) ")
    private val decrease = Regex(
        "smaller|tinier|shrink|reduce|decrease|lower|too (?:large|big)|छोट[ाेी] (?:कर|बन)|कम कर|घटा|बहुत बड़|చిన్నగా (?:చేయ|మార్చ)|తగ్గించ|చాలా పెద్ద"
    )

    private val prototypes by lazy {
        intentExamples.mapValues { (_, examples) -> examples.map { vector(normalize(it)) } }
    }

    fun classify(phrase: String): GuideTask? {
        if (phrase.length > 240) return null
        val text = normalize(phrase)
        if (negation.containsMatchIn(text)) return null
        val parts = clauseBoundary.split(phrase).flatMap { alternatives.split(normalize(it)) }
        if (parts.size > 1 && parts.mapNotNull(::predict).distinct().size > 1) return null
        val task = predict(text)
        if (task == GuideTask.INCREASE_TEXT && decrease.containsMatchIn(text)) return null
        return task
    }

    private fun normalize(phrase: String): String =
        words.findAll(Normalizer.normalize(phrase.lowercase(Locale.ROOT), Normalizer.Form.NFKC))
            .joinToString(" ") { it.value }

    private fun predict(text: String): GuideTask? {
        val query = vector(text)
        if (query.isEmpty()) return null
        val scores = prototypes.map { (task, examples) ->
            task to examples.maxOf { sample -> query.entries.sumOf { (term, weight) ->
                weight * (sample[term] ?: 0.0)
            } }
        }.sortedByDescending { it.second }
        val (task, score) = scores.first()
        return task.takeIf { score >= minimumScore && score - scores[1].second >= minimumGap }
    }

    private fun vector(text: String): Map<String, Double> {
        val features = mutableMapOf<String, Double>()
        for (word in text.split(' ').filter(String::isNotEmpty)) {
            val padded = "^${word}$"
            features["word:$word"] = 2.0
            for (length in 2..4) {
                for (index in 0..padded.length - length) {
                    features.putIfAbsent(padded.substring(index, index + length), length * 0.35)
                }
            }
        }
        val magnitude = sqrt(features.values.sumOf { it * it })
        return features.mapValues { (_, weight) -> weight / magnitude }
    }
}

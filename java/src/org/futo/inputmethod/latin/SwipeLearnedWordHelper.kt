package org.futo.inputmethod.latin

/**
 * Decodes 2-letter Learned Words from Slide Typing gestures when the gesture spans
 * at least two distinct keys, and applies preferred casing to Slide Typing output.
 */
object SwipeLearnedWordHelper {
    data class Point(val x: Float, val y: Float)

    fun decodeTwoLetterLearnedWords(
        points: List<Point>,
        layoutLetters: String,
        layoutXs: List<Float>,
        layoutYs: List<Float>,
        learnedWords: Collection<String>
    ): List<String> {
        if (points.size < 2 ||
            layoutLetters.isEmpty() ||
            layoutXs.size != layoutLetters.length ||
            layoutYs.size != layoutLetters.length ||
            learnedWords.isEmpty()
        ) {
            return emptyList()
        }

        val distinctKeys = LinkedHashSet<Char>()
        var startKey: Char? = null
        var endKey: Char? = null

        for (point in points) {
            val key = nearestKey(point.x, point.y, layoutLetters, layoutXs, layoutYs)
            distinctKeys.add(key)
            if (startKey == null) {
                startKey = key
            }
            endKey = key
        }

        if (distinctKeys.size < 2 || startKey == null || endKey == null || startKey == endKey) {
            return emptyList()
        }

        val seenLower = HashSet<String>()
        val matches = ArrayList<String>()
        for (word in learnedWords) {
            if (word.length != 2) continue
            val lower = word.lowercase()
            if (lower[0] == startKey && lower[1] == endKey && seenLower.add(lower)) {
                matches.add(word)
            }
        }
        return matches
    }

    fun mergeSwipeCandidates(
        decoderOutputs: List<String>,
        twoLetterMatches: List<String>,
        preferredCasing: (String) -> String
    ): List<String> {
        val merged = ArrayList<String>(twoLetterMatches.size + decoderOutputs.size)
        val seenLower = HashSet<String>()
        for (word in twoLetterMatches) {
            val cased = preferredCasing(word)
            if (seenLower.add(cased.lowercase())) {
                merged.add(cased)
            }
        }
        for (word in decoderOutputs) {
            val cased = preferredCasing(word)
            if (seenLower.add(cased.lowercase())) {
                merged.add(cased)
            }
        }
        return merged
    }

    private fun nearestKey(
        px: Float,
        py: Float,
        layoutLetters: String,
        layoutXs: List<Float>,
        layoutYs: List<Float>
    ): Char {
        var bestIdx = 0
        var bestDistSq = Float.MAX_VALUE
        for (i in layoutLetters.indices) {
            val dx = px - layoutXs[i]
            val dy = py - layoutYs[i]
            val distSq = dx * dx + dy * dy
            if (distSq < bestDistSq) {
                bestDistSq = distSq
                bestIdx = i
            }
        }
        return layoutLetters[bestIdx].lowercaseChar()
    }
}

package org.futo.inputmethod.latin

/**
 * Decodes 2-letter Learned Words from Slide Typing gestures when the gesture stays on
 * exactly two distinct keys, and merges them with neural decoder outputs.
 */
object SwipeLearnedWordHelper {
    data class Point(val x: Float, val y: Float)

    data class SwipeKeyLayout(
        val letters: String,
        val xs: List<Float>,
        val ys: List<Float>
    )

    fun decodeTwoLetterLearnedWords(
        points: List<Point>,
        layout: SwipeKeyLayout,
        learnedWords: Collection<String>
    ): List<String> {
        if (points.size < 2 ||
            layout.letters.isEmpty() ||
            layout.xs.size != layout.letters.length ||
            layout.ys.size != layout.letters.length ||
            learnedWords.isEmpty()
        ) {
            return emptyList()
        }

        val distinctKeys = LinkedHashSet<Char>()
        var startKey: Char? = null
        var endKey: Char? = null

        for (point in points) {
            val key = nearestKey(point.x, point.y, layout)
            distinctKeys.add(key)
            if (startKey == null) {
                startKey = key
            }
            endKey = key
        }

        if (distinctKeys.size != 2 || startKey == null || endKey == null || startKey == endKey) {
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
        preferredCasing: (String) -> String = { it }
    ): List<String> {
        val merged = ArrayList<String>(decoderOutputs.size + twoLetterMatches.size)
        val seenLower = HashSet<String>()
        for (word in decoderOutputs) {
            val cased = preferredCasing(word)
            if (seenLower.add(cased.lowercase())) {
                merged.add(cased)
            }
        }
        for (word in twoLetterMatches) {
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
        layout: SwipeKeyLayout
    ): Char {
        var bestIdx = 0
        var bestDistSq = Float.MAX_VALUE
        for (i in layout.letters.indices) {
            val dx = px - layout.xs[i]
            val dy = py - layout.ys[i]
            val distSq = dx * dx + dy * dy
            if (distSq < bestDistSq) {
                bestDistSq = distSq
                bestIdx = i
            }
        }
        return layout.letters[bestIdx].lowercaseChar()
    }
}

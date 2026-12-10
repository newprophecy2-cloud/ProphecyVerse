package com.example.core.search

import org.junit.Assert.*
import org.junit.Test

class UnifiedSmartSearchEngineTest {

    @Test
    fun `exact title match ranks higher than partial and fuzzy matches`() {
        val exact = UnifiedSmartSearchEngine.scoreMatch("One Piece", listOf("One Piece"))
        val prefix = UnifiedSmartSearchEngine.scoreMatch("One Piece", listOf("One Piece Film Red"))
        val fuzzy = UnifiedSmartSearchEngine.scoreMatch("One Peice", listOf("One Piece"))
        assertTrue(exact > prefix)
        assertTrue(fuzzy > 0)
    }

    @Test
    fun `levenshtein handles minor typos`() {
        assertEquals(0, UnifiedSmartSearchEngine.levenshtein("saiyaara", "saiyaara"))
        assertEquals(1, UnifiedSmartSearchEngine.levenshtein("saiyara", "saiyaara"))
        assertEquals(1, UnifiedSmartSearchEngine.levenshtein("naruto", "narotu".replace("ot", "to")) )
    }

    @Test
    fun `romanized and alternate title matching works`() {
        val score = UnifiedSmartSearchEngine.scoreMatch(
            "Shingeki no Kyojin",
            listOf("Attack on Titan", "Shingeki no Kyojin")
        )
        assertEquals(1000, score)
    }
}

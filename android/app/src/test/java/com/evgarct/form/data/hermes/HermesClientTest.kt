package com.evgarct.form.data.hermes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HermesClientTest {

    @Test
    fun splitFactsExtractsTrailingFactsAndCleansMarkdown() {
        val raw = """
            **Поправил** запись в ужине на 50 г.
            ::facts
            - Сыр Eidam 30% | 50 г · 132 ккал
            Итого за день | 1 289 ккал
        """.trimIndent()

        val (body, facts) = HermesClient.splitFacts(raw, done = true)
        assertEquals("Поправил запись в ужине на 50 г.", body)
        assertEquals(2, facts.size)
        assertEquals("Сыр Eidam 30%", facts[0].label)
        assertEquals("50 г · 132 ккал", facts[0].value)
        assertEquals("Итого за день", facts[1].label)
        assertEquals("1 289 ккал", facts[1].value)
    }

    @Test
    fun splitFactsHidesPartialMarkerWhileStreaming() {
        val (body, facts) = HermesClient.splitFacts("Записал ужин ::fa", done = false)
        assertEquals("Записал ужин", body)
        assertTrue(facts.isEmpty())
    }

    @Test
    fun classifyToolMapsFormToolsToHumanCategories() {
        assertEquals(
            HermesClient.Companion.ToolCategory.WRITING_FORM,
            HermesClient.classifyTool("mcp__Evgenii_Hub__form_record_food")
        )
        assertEquals(
            HermesClient.Companion.ToolCategory.READING_NUTRITION,
            HermesClient.classifyTool("mcp__Evgenii_Hub__form_list_food_entries")
        )
        assertEquals(
            HermesClient.Companion.ToolCategory.READING_WORKOUT,
            HermesClient.classifyTool("mcp__Evgenii_Hub__form_get_muscle_volume")
        )
        assertEquals(
            HermesClient.Companion.ToolCategory.VISION,
            HermesClient.classifyTool("vision_analyze")
        )
    }
}

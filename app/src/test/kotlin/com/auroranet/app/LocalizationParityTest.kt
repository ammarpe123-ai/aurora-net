package com.auroranet.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Guards the one thing a missing translation silently breaks: a string that exists in English and not
 * in Persian renders the English text (or crashes when it has format arguments), and nobody notices
 * until a Persian user reaches that screen.
 *
 * Only `app_name` is allowed to differ: it is a brand name and is marked untranslatable.
 */
class LocalizationParityTest {

    private val english = strings("values")
    private val persian = strings("values-fa")

    @Test
    fun `both locales define exactly the same keys`() {
        val englishOnly = english.keys - persian.keys
        val persianOnly = persian.keys - english.keys

        assertEquals("keys missing in values-fa", setOf("app_name"), englishOnly)
        assertEquals("keys missing in values", emptySet<String>(), persianOnly)
    }

    @Test
    fun `every translated string keeps the same format arguments`() {
        val mismatched = english.keys.intersect(persian.keys).filter { key ->
            key != "app_name" && placeholders(english.getValue(key)) != placeholders(persian.getValue(key))
        }

        assertTrue("format arguments differ in: $mismatched", mismatched.isEmpty())
    }

    @Test
    fun `no user-facing string is blank`() {
        val blank = english.filterValues { it.isBlank() }.keys + persian.filterValues { it.isBlank() }.keys

        assertTrue("blank strings: $blank", blank.isEmpty())
    }

    @Test
    fun `the new features are translated, not left in english`() {
        val required = listOf(
            "stability_title",
            "stability_advice_dns_body",
            "advisor_title",
            "advisor_comparison_body",
            "dns_ranking_title",
            "budget_title",
            "limit_resolver_unstable",
            "optimize_narrative_none",
            "settings_probe_budget",
            "msg_budget_exceeded",
        )

        required.forEach { key ->
            assertTrue("missing $key", english.containsKey(key) && persian.containsKey(key))
        }
    }

    /**
     * Persian strings use the Arabic percent sign (٪) for typography, which is not a format specifier.
     * It is normalised to the escaped percent so both locales are compared on real arguments only.
     */
    private fun placeholders(value: String): List<String> =
        Regex("%(\\d+\\$)?[a-zA-Z%]")
            .findAll(value.replace("٪", "%%"))
            .map { it.value }
            .sorted()
            .toList()

    private fun strings(directory: String): Map<String, String> {
        val file = listOf(
            File("src/main/res/$directory/strings.xml"),
            File("app/src/main/res/$directory/strings.xml"),
        ).firstOrNull { it.exists() } ?: error("strings.xml not found for $directory")

        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = document.getElementsByTagName("string")
        return buildMap {
            for (index in 0 until nodes.length) {
                val element = nodes.item(index)
                val name = element.attributes.getNamedItem("name")?.nodeValue ?: continue
                put(name, element.textContent ?: "")
            }
        }
    }
}

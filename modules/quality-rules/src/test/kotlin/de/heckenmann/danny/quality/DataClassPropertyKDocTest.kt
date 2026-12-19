/*
 * SPDX-FileCopyrightText: 2026 heckenmann
 * SPDX-License-Identifier: MIT
 * Repository: https://github.com/heckenmann/danny
 */

package de.heckenmann.danny.quality

import dev.detekt.api.Config
import dev.detekt.test.lint
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Exercises the property documentation rule through Detekt's Kotlin parser. */
class DataClassPropertyKDocTest {
    @Test
    fun `accepts named constructor tags and direct comments`() {
        val code =
            """
            /**
             * Options sent for a request.
             * @property limit Maximum accepted entries.
             */
            data class Options(
                val limit: Int,
                /** Whether to retry on failure. */
                private val retry: Boolean,
            ) {
                /** Number of attempts so far. */
                var attempts: Int = 0
            }
            """.trimIndent()

        assertTrue(DataClassPropertyKDoc(Config.empty).lint(code).isEmpty())
    }

    @Test
    fun `reports distinct blank missing and mismatched field documentation`() {
        val code =
            """
            /**
             * A summary is not a property description.
             * @property limit
             * @property spelledWrong A mismatched name.
             */
            data class Options(val limit: Int, private val enabled: Boolean) {
                /** */
                val count: Int = 2
            }
            """.trimIndent()

        val names = DataClassPropertyKDoc(Config.empty).lint(code).map { it.message.substringAfter("'").substringBefore("'") }
        assertEquals(listOf("limit", "enabled", "count"), names)
    }

    @Test
    fun `does not inspect ordinary classes or inherited fields`() {
        val code =
            """
            interface Parent { val enabled: Boolean get() = true }
            class Ordinary(val name: String)
            /**
             * A customer-facing name option.
             * @property name A consumer-facing name.
             */
            data class Options(val name: String) : Parent
            """.trimIndent()

        assertTrue(DataClassPropertyKDoc(Config.empty).lint(code).isEmpty())
    }

    @Test
    fun `root Detekt source set excludes generated Kotlin files`() {
        val generatedPath = "generated/GeneratedKDocFixture.kt"
        val handwrittenPath = "de/heckenmann/danny/quality/DataClassPropertyKDocTest.kt"
        val selectedSources = requireNotNull(System.getProperty("quality.rules.detekt.test.sources")).lines()

        assertTrue(Files.isRegularFile(Path.of("src/test/kotlin", generatedPath)))
        assertTrue(handwrittenPath in selectedSources)
        assertFalse(generatedPath in selectedSources)
    }

    @Test
    fun `requires class-level KDoc for internal data classes`() {
        val code =
            """
            internal data class Options(val limit: Int)
            """.trimIndent()

        val findings = DataClassPropertyKDoc(Config.empty).lint(code)

        assertEquals(2, findings.size)
        assertTrue(findings.any { it.message.contains("Data class 'Options'") })
        assertTrue(findings.any { it.message.contains("property 'limit'") })
    }

    @Test
    fun `accepts documented internal data classes`() {
        val code =
            """
            /** Coordinates retained while rendering a conversation row. */
            internal data class RowPosition(
                /** Position of the row in the rendered sequence. */
                val index: Int,
            )
            """.trimIndent()

        assertTrue(DataClassPropertyKDoc(Config.empty).lint(code).isEmpty())
    }

    @Test
    fun `rejects blank class-level KDoc even when properties are documented`() {
        val code =
            """
            /** @property limit Maximum accepted entries. */
            data class Options(val limit: Int)
            """.trimIndent()

        val findings = DataClassPropertyKDoc(Config.empty).lint(code)

        assertEquals(1, findings.size)
        assertTrue(findings.single().message.contains("non-blank class-level KDoc"))
    }

    @Test
    fun `requires KDoc for non-public properties declared in the class body`() {
        val code =
            """
            /** Options retained for this rule test. */
            data class Options(
                /** Display name used by this test fixture. */
                val name: String,
            ) {
                private var cachedValue: String? = null
            }
            """.trimIndent()

        val findings = DataClassPropertyKDoc(Config.empty).lint(code)

        assertEquals(1, findings.size)
        assertTrue(findings.single().message.contains("cachedValue"))
    }
}

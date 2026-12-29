package gg.modl.build.mods

import groovy.json.JsonSlurper
import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class JsonSchemaSubsetTest {
    @Test
    fun aMatchingDocumentHasNoProblems() {
        assertEquals(emptyList<String>(), problems("""{"name":"a","count":2,"tags":["x"]}"""))
    }

    @Test
    fun everyProblemNamesItsPath() {
        assertEquals(
            listOf("the document has no name", "the document has the unknown field extra", "count is 0, below 1", "tags has fewer than 1 entries"),
            problems("""{"count":0,"tags":[],"extra":true}"""),
        )
    }

    @Test
    fun aWrongTypeIsReportedOnce() {
        assertEquals(listOf("tags[0] is not text"), problems("""{"name":"a","tags":[3]}"""))
    }

    @Test
    fun aPatternIsSearchedLikeJsonSchemaDoes() {
        assertEquals(listOf("name 'A' does not match ^[a-z]+$"), problems("""{"name":"A"}"""))
    }

    @Test
    fun aDollarAnchorsAtTheEndOfTheTextLikeEcmaScript() {
        assertEquals(listOf("name 'a\n' does not match ^[a-z]+$"), problems("""{"name":"a\n"}"""))
    }

    @Test
    fun aDollarInAClassOrEscapedStaysALiteralDollar() {
        val schema = JsonSchemaSubset.parse("""{"type":"string","pattern":"^[$]\\$$"}""", "s.json")

        assertEquals(emptyList<String>(), schema.problems("$$"))
        assertEquals(listOf("the document '$$\n' does not match ^[$]\\$$"), schema.problems("$$\n"))
    }

    @Test
    fun aDiscriminatedFormReportsTheProblemsOfTheFormItNames() {
        val schema = JsonSchemaSubset.parse(FORMS, "forms.json")

        assertEquals(emptyList<String>(), schema.problems(json("""{"kind":"b","reason":"r"}""")))
        assertEquals(listOf("the document has no reason"), schema.problems(json("""{"kind":"b"}""")))
        assertEquals(listOf("the document matches none of its allowed forms (kind 'a'; kind 'b')"), schema.problems(json("""{"kind":"c"}""")))
    }

    @Test
    fun aKeywordItDoesNotCheckIsRefused() {
        val failure = assertThrows<GradleException> { JsonSchemaSubset.parse("""{"type":"object","properties":{"a":{"type":"string","format":"uri"}}}""", "s.json") }

        assertTrue(failure.message.orEmpty().contains("keywords [format]"), failure.message)
    }

    @Test
    fun openObjectsAreRefused() {
        val failure = assertThrows<GradleException> { JsonSchemaSubset.parse("""{"type":"object","additionalProperties":true}""", "s.json") }

        assertTrue(failure.message.orEmpty().contains("additionalProperties"), failure.message)
    }

    private fun problems(document: String): List<String> = JsonSchemaSubset.parse(SCHEMA, "s.json").problems(json(document))

    private fun json(text: String): Any = JsonSlurper().parseText(text)

    private companion object {
        const val SCHEMA = """{
            "type": "object",
            "properties": {
                "name": {"type": "string", "minLength": 1, "pattern": "^[a-z]+$"},
                "count": {"type": "integer", "minimum": 1, "maximum": 9},
                "tags": {"type": "array", "minItems": 1, "items": {"type": "string"}}
            },
            "required": ["name"],
            "additionalProperties": false
        }"""

        const val FORMS = """{
            "oneOf": [
                {"type": "object", "properties": {"kind": {"type": "string", "const": "a"}}, "required": ["kind"], "additionalProperties": false},
                {"type": "object", "properties": {"kind": {"type": "string", "const": "b"}, "reason": {"type": "string"}}, "required": ["kind", "reason"], "additionalProperties": false}
            ]
        }"""
    }
}

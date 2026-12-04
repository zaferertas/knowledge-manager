package com.knowledgehub.shared

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpStatusCode
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertNotNull

class OpenApiContractTest {
    private val id = "00000000-0000-4000-8000-000000000001"
    private val spec = File(checkNotNull(System.getProperty("knowledgeHub.openApiSpec")))
        .readText()
        .let { Json.parseToJsonElement(it).jsonObject }
    private val paths = spec.obj("paths")
    private val schemas = spec.obj("components").obj("schemas")

    @Test
    fun repositoriesMatchVersionedOperations() = runTest {
        val visited = mutableSetOf<Pair<String, String>>()
        withApi(MockEngine { request ->
            val path = request.url.encodedPath.replace(id, "{id}")
            val method = request.method.value.lowercase()
            val operation = paths.obj(path).obj(method)
            assertTrue(visited.add(path to method), "Duplicate operation: $method $path")

            val expectedQuery = operation["parameters"]?.jsonArray.orEmpty()
                .filter { it.jsonObject["in"]?.jsonPrimitive?.content == "query" }
                .map { it.jsonObject.getValue("name").jsonPrimitive.content }
                .toSet()
            assertEquals(expectedQuery, request.url.parameters.names(), "$method $path query parameters")

            val requestBody = operation["requestBody"]?.jsonObject
            val body = request.body.toByteArray().decodeToString()
            if (requestBody == null) {
                assertEquals("", body)
            } else {
                val schema = resolve(requestBody.payloadSchema())
                val fields = Json.parseToJsonElement(body).jsonObject
                assertTrue(fields.keys.all { it in schema.obj("properties") }, "$method $path body fields")
                assertTrue(schema.requiredFields().all { it in fields }, "$method $path required body fields")
            }

            val (status, response) = operation.obj("responses").entries.single { it.key.startsWith("2") }
            val payload = if (status == "204") "" else example(response.jsonObject.payloadSchema()).toString()
            val headers = if (path.endsWith("/login") || path.endsWith("/register")) {
                headersOf(HttpHeaders.SetCookie, syntheticCookie())
            } else {
                headersOf()
            }
            respond(payload, HttpStatusCode.fromValue(status.toInt()), headers)
        }) { api ->
            val credentials = Credentials("test@example.invalid", "synthetic-password")
            api.register(credentials)
            api.login(credentials)
            api.me()
            api.notes(tagId = id)
            api.note(id)
            api.createNote(CreateNote("Synthetic title"))
            api.updateNote(id, UpdateNote(title = "Updated synthetic title"))
            api.assignTags(id, listOf(id))
            api.reindexNote(id)
            api.deleteNote(id)
            api.tags()
            api.createTag("Synthetic tag")
            api.renameTag(id, "Updated synthetic tag")
            api.deleteTag(id)
            assertNotNull(api.ask("Synthetic question?") as? AskResult.Answered)
            api.logout()
        }
        val expected = paths.filterKeys { !it.startsWith("/api/v1/health") }.flatMap { (path, operations) ->
            operations.jsonObject.keys.map { path to it }
        }.toSet()
        assertEquals(expected, visited)
    }

    private fun JsonObject.payloadSchema(): JsonObject = obj("content").obj("application/json").obj("schema")

    private fun resolve(schema: JsonObject): JsonObject =
        schema["\$ref"]?.jsonPrimitive?.content?.substringAfterLast('/')?.let { schemas.obj(it) } ?: schema

    private fun example(raw: JsonObject): JsonElement {
        val schema = resolve(raw)
        schema["oneOf"]?.jsonArray?.firstOrNull()?.let { return example(it.jsonObject) }
        schema["enum"]?.jsonArray?.firstOrNull()?.let { return it }
        if (schema["pattern"]?.jsonPrimitive?.content == "^[A-Za-z0-9_-]{43}$") return JsonPrimitive(syntheticCsrf)
        if (schema["nullable"]?.jsonPrimitive?.booleanOrNull == true) return JsonNull
        return when (schema.getValue("type").jsonPrimitive.content) {
            "object" -> JsonObject(schema.requiredFields().associateWith { example(schema.obj("properties").obj(it)) })
            "array" -> JsonArray(listOf(example(schema.obj("items"))))
            "integer" -> JsonPrimitive(schema["minimum"]?.jsonPrimitive?.intOrNull ?: 1)
            "string" -> JsonPrimitive(when (schema["format"]?.jsonPrimitive?.content) {
                "uuid" -> id
                "email" -> "test@example.invalid"
                "date-time" -> "2026-01-01T00:00:00Z"
                else -> "synthetic value"
            })
            else -> error("Unsupported schema type: ${schema["type"]}")
        }
    }

    private fun JsonObject.requiredFields() = this["required"]?.jsonArray.orEmpty().map { it.jsonPrimitive.content }

    private fun JsonObject.obj(key: String) = getValue(key).jsonObject
}

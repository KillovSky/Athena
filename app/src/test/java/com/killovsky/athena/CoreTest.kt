package com.killovsky.athena

import com.killovsky.athena.core.Catalog
import com.killovsky.athena.core.DynamicCommand
import com.killovsky.athena.core.Json
import com.killovsky.athena.core.Params
import com.killovsky.athena.core.bot.BotConfig
import com.killovsky.athena.core.bot.IncomingMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File

class CoreTest {
    @Test
    fun jsonKeepsUnicodeAndEscapes() {
        val value = mapOf("texto" to "ação 🏓 \"x\"\n\\", "n" to 3L, "lista" to listOf(true, null))
        assertEquals(value, Json.parse(Json.write(value)))
        assertEquals(value, Json.parse(Json.write(value, pretty = true)))
    }

    @Test
    fun jsonRejectsTrailingContent() {
        assertThrows(IllegalArgumentException::class.java) { Json.parse("{} x") }
    }

    @Test
    fun catalogCoversTheApi() {
        val catalog = Catalog(File("src/main/assets/endpoints.json").readText())
        assertEquals(47, catalog.actions.size)
        assertEquals("exec", catalog["exec"].permission)
    }

    @Test
    fun commandValidationFollowsIris() {
        assertNull(DynamicCommand("oi", reply = "olá").problem())
        assertNotNull(DynamicCommand("com espaço", reply = "x").problem())
        assertNotNull(DynamicCommand("vazio").problem())
    }

    @Test
    fun commandListKeepsUnknownFields() {
        val source = """[{"command":"a","reply":"b","_comment":"nota","enabled":false}]"""
        val commands = DynamicCommand.parseList(source)
        assertEquals(Json.parse(source), Json.parse(DynamicCommand.writeList(commands)))
    }

    @Test
    fun previewReplacesKnownVariablesOnce() {
        val values = mapOf("user" to "{{args}}", "args" to "não")
        assertEquals("{{args}} {{nada}}", DynamicCommand.preview("{{ user }} {{nada}}", values))
    }

    @Test
    fun messageSplitsCommandAndRecognizesOwner() {
        val config = BotConfig(owners = listOf("55"))
        val data = mapOf("body" to "/Api send  {\"a\": 1}", "senderId" to "55:3@s.whatsapp.net")
        val message = IncomingMessage.parse(data, config)
        assertEquals("api", message.command)
        assertEquals("send  {\"a\": 1}", message.arg)
        assertEquals(true, message.isOwner)
    }

    @Test
    fun botConfigSurvivesStorage() {
        val config = BotConfig(listOf("."), listOf("55"), unknownReply = true, fromMe = true, allowAdmin = true)
        assertEquals(config, BotConfig.fromMap(Json.parseObject(Json.write(config.toMap()))))
    }

    @Test
    fun formValuesGetTheirTypes() {
        assertEquals(true, Params.convert("ptt", "true"))
        assertEquals(40L, Params.convert("limit", " 40 "))
        assertEquals(listOf("a", "b"), Params.convert("mentions", "a, b"))
        assertNull(Params.convert("text", "  "))
        assertThrows(IllegalArgumentException::class.java) { Params.convert("count", "muitos") }
    }
}

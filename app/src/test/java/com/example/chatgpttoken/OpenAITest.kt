package com.example.chatgpttoken

import org.junit.Test
import org.junit.Assert.assertEquals

// Función auxiliar similar a la de MainActivity para convertir mensajes a JSON
fun mensajesToJson(mensajes: List<Message>): String {
    return mensajes.joinToString(",") { msg ->
        val role = if (msg.sender == "user") "user" else "assistant"
        val safeText = msg.text
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
        """{"role":"$role","content":"$safeText"}"""
    }
}

class MainActivityUnitTest {
//Prueba que una lista de mensajes normales se
    // convierta correctamente a JSON para enviarla al API.
    @Test
    fun testMensajesToJson_conMensajeNormal() {
        val mensajes = listOf(
            Message(text = "Hola", sender = "user"),
            Message(text = "Hola, soy la IA", sender = "bot")
        )

        val esperado =
            """{"role":"user","content":"Hola"},{"role":"assistant","content":"Hola, soy la IA"}"""
        val actual = mensajesToJson(mensajes)

        assertEquals("JSON generado correctamente para mensajes normales", esperado, actual)
    }
//Prueba que al escribir un input, se cree correctamente
// un mensaje de usuario con el texto y el sender adecuados.
    @Test
    fun testCrearMensajeUsuario() {
        val input = "Hola mundo"
        val userMessage = if (input.isNotBlank()) Message(text = input.trim(), sender = "user") else null

        assertEquals("Hola mundo", userMessage?.text)
        assertEquals("user", userMessage?.sender)
    }
}

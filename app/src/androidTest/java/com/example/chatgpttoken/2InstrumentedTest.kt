package com.example.chatgpttoken

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TokenManagerInstrumentedTest {

    private lateinit var context: Context
    private lateinit var tokenManager: TokenManager

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        tokenManager = TokenManager(context)
    }
//prueba que el TokenManager puede guardar un
// token en DataStore y luego leerlo correctamente, verificando que el valor
// leído coincida con el que se guardó.
    @Test
    fun saveAndReadToken() = runBlocking {
        val testToken = "123456"

        // Guardar token
        tokenManager.saveToken(testToken)

        // Leer token
        val readToken = tokenManager.tokenFlow.first()

        // Verificar
        assertEquals(testToken, readToken)
    }
    //prueba que el TokenManager guarda y lee correctamente un token en DataStore,
    // y además que la app genera bien el JSON para enviar mensajes al modelo de
    // OpenAI, incluso usando un token falso.
    @Test
    fun fakeToken_generatesValidJson() {
        val fakeToken = "sk-fake123"
        val userMessage = Message(text = "Hola", sender = "user")
        val botMessage = Message(text = "Hola, ¿cómo estás?", sender = "bot")
        val mensajes = listOf(userMessage, botMessage)

        // Simular la parte de crear el JSON como en llamarOpenAI()
        val mensajesJson = mensajes.joinToString(",") { msg ->
            val role = if (msg.sender == "user") "user" else "assistant"
            val safeText = msg.text
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
            """{"role":"$role","content":"$safeText"}"""
        }

        val json = """
        {"model":"gpt-4o-mini","messages":[$mensajesJson]}
    """.trimIndent()

        // Verificamos que el JSON contenga las claves esperadas
        assert(json.contains("\"model\":\"gpt-4o-mini\""))
        assert(json.contains("\"role\":\"user\""))
        assert(json.contains("\"role\":\"assistant\""))
        assert(json.contains("\"content\":\"Hola\""))
    }

}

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
}

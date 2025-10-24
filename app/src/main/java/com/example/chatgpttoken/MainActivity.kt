package com.example.chatgpttoken

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.room.Room
import com.example.chatgpttoken.ui.theme.ChatGptTokenTheme
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
// aqui poner el token ******************************************************************************************************************************************************************************************
    private val token = "aqui se pone el token"

    // Contador para messageNumber
    private var contador = 1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Inicializamos la base de datos Room
        val db = Room.databaseBuilder(
            applicationContext,
            AppDatabase::class.java,
            "chat.db"
        )
            .fallbackToDestructiveMigration()
            .build()
        val dao = db.messageDao()

        setContent {
            ChatGptTokenTheme {
                var respuesta by rememberSaveable { mutableStateOf("Escribe algo y presiona el botón") }
                var userInput by rememberSaveable { mutableStateOf("") }
                var mostrarHistorial by rememberSaveable { mutableStateOf(false) }

                val scrollState = rememberScrollState()
                val sdf = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                        .verticalScroll(scrollState)
                        .navigationBarsPadding(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    TextField(
                        value = userInput,
                        onValueChange = { userInput = it },
                        label = { Text("Escribe tu mensaje") },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Box(
                        modifier = Modifier
                            .heightIn(min = 100.dp, max = 400.dp)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(8.dp)
                    ) {
                        Text(
                            text = respuesta,
                            fontSize = 18.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Button(onClick = {
                        if (userInput.isNotBlank()) {
                            respuesta = "Llamando a la API..."
                            mostrarHistorial = false

                            llamarOpenAI(userInput) { resultado ->
                                respuesta = resultado

                                // Guardar mensaje usando text y response
                                CoroutineScope(Dispatchers.IO).launch {
                                    dao.insertMessage(
                                        Message(
                                            text = userInput,
                                            response = resultado,
                                            timestamp = System.currentTimeMillis(),
                                            messageNumber = contador++
                                        )
                                    )
                                }
                            }
                        } else {
                            respuesta = "⚠️ Escribe algo antes de enviar"
                        }
                    }) {
                        Text(text = "Enviar")
                    }

                    Spacer(modifier = Modifier.height(32.dp))

                    Button(onClick = {
                        if (!mostrarHistorial) {
                            CoroutineScope(Dispatchers.IO).launch {
                                val mensajes = dao.getAllMessages()
                                withContext(Dispatchers.Main) {
                                    respuesta = if (mensajes.isEmpty()) {
                                        "Historial vacío 🕳️"
                                    } else {
                                        mensajes.joinToString("\n\n") { msg ->
                                            val hora = sdf.format(Date(msg.timestamp))
                                            "🧑‍💬 ${msg.text}\n🤖 ${msg.response}\n🕒 $hora\n#${msg.messageNumber}"
                                        }
                                    }
                                    mostrarHistorial = true
                                }
                            }
                        } else {
                            respuesta = "Escribe algo y presiona el botón"
                            mostrarHistorial = false
                        }
                    }) {
                        Text(if (mostrarHistorial) "Ocultar historial" else "Ver historial")
                    }
                }
            }
        }
    }

    private fun llamarOpenAI(mensaje: String, onResult: (String) -> Unit) {
        val client = OkHttpClient()
        val mediaType = "application/json".toMediaType()
        val json = """
        {
          "model": "gpt-4o-mini",
          "messages": [{"role": "user", "content": "$mensaje"}]
        }
        """.trimIndent()

        val request = Request.Builder()
            .url("https://api.openai.com/v1/chat/completions")
            .header("Authorization", "Bearer $token")
            .header("Content-Type", "application/json")
            .post(json.toRequestBody(mediaType))
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                onResult("Error: ${e.message}")
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    val raw = it.body?.string().orEmpty()
                    if (!it.isSuccessful) {
                        onResult("Error HTTP: ${it.code}")
                        return
                    }
                    try {
                        val jsonObject = JSONObject(raw)
                        val content = jsonObject
                            .getJSONArray("choices")
                            .getJSONObject(0)
                            .getJSONObject("message")
                            .getString("content")
                        onResult(content)
                    } catch (e: Exception) {
                        onResult(raw)
                    }
                }
            }
        })
    }
}

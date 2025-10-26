package com.example.chatgpttoken

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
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

    private var contador = 1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val db = Room.databaseBuilder(
            applicationContext,
            AppDatabase::class.java,
            "chat.db"
        ).fallbackToDestructiveMigration().build()
        val dao = db.messageDao()

        val tokenManager = TokenManager(applicationContext)

        setContent {
            ChatGptTokenTheme {
                val token by tokenManager.tokenFlow.collectAsState(initial = null)
                var tempToken by remember { mutableStateOf("") }

                // Si aún no hay token, pedirlo al usuario
                if (token.isNullOrBlank()) {
                    Scaffold(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.systemBars)
                    ) { inner ->
                        Column(
                            modifier = Modifier
                                .padding(inner)
                                .fillMaxSize()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text("Introduce tu token de OpenAI", fontSize = 18.sp)
                            Spacer(Modifier.height(12.dp))
                            OutlinedTextField(
                                value = tempToken,
                                onValueChange = { tempToken = it },
                                placeholder = { Text("sk-...") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(16.dp))
                            Button(onClick = {
                                CoroutineScope(Dispatchers.IO).launch {
                                    tokenManager.saveToken(tempToken.trim())
                                }
                            }) {
                                Text("Guardar token")
                            }
                        }
                    }
                } else {
                    // ✅ Si el token ya existe, mostrar el chat normalmente
                    var userInput by remember { mutableStateOf("") }
                    var mensajes by remember { mutableStateOf(listOf<Message>()) }

                    LaunchedEffect(Unit) {
                        mensajes = withContext(Dispatchers.IO) { dao.getAllMessages() }
                    }

                    Scaffold(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.systemBars),
                        bottomBar = {
                            Box(
                                Modifier
                                    .windowInsetsPadding(WindowInsets.navigationBars)
                                    .background(Color(0xFFF0F0F0))
                            ) {
                                ChatInputBar(
                                    userInput = userInput,
                                    onValueChange = { userInput = it },
                                    onSend = {
                                        if (userInput.isNotBlank()) {
                                            val input = userInput.trim()
                                            userInput = ""

                                            val userMessage = Message(
                                                text = input,
                                                sender = "user"
                                            )

                                            mensajes = mensajes + userMessage

                                            CoroutineScope(Dispatchers.IO).launch {
                                                dao.insertMessage(userMessage)
                                            }

                                            llamarOpenAI(input, token!!) { resultado ->
                                                val botMessage = Message(
                                                    text = resultado,
                                                    sender = "bot"
                                                )

                                                mensajes = mensajes + botMessage

                                                CoroutineScope(Dispatchers.IO).launch {
                                                    dao.insertMessage(botMessage)
                                                }
                                            }
                                        }
                                    }

                                )
                            }
                        }
                    ) { innerPadding ->
                        ChatScreen(
                            modifier = Modifier
                                .padding(innerPadding)
                                .fillMaxSize(),
                            mensajes = mensajes
                        )
                    }
                }
            }
        }
    }

    private fun llamarOpenAI(mensaje: String, token: String, onResult: (String) -> Unit) {
        val client = OkHttpClient()
        val mediaType = "application/json".toMediaType()

        val safeMessage = mensaje
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")

        val json = """
            {
              "model": "gpt-4o-mini",
              "messages": [{"role": "user", "content": "$safeMessage"}]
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
                onResult("❌ Error: ${e.message}")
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








@Composable
fun ChatScreen(modifier: Modifier = Modifier, mensajes: List<Message>) {
    val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
    val listState = rememberLazyListState()

    // Auto-scroll al último mensaje
    LaunchedEffect(mensajes.size) {
        if (mensajes.isNotEmpty()) {
            listState.animateScrollToItem(mensajes.size - 1)
        }
    }

    Column(
        modifier = modifier
            .background(Color(0xFFECE5DD))
            .fillMaxSize()
    ) {
        // ✅ Encabezado fijo (nunca desaparece)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF075E54))
                .padding(vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Token chat",
                color = Color.White,
                fontSize = 20.sp
            )
        }

        // ✅ Lista de mensajes scrolleable debajo del encabezado
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            state = listState,
            reverseLayout = false
        ) {
            items(mensajes) { msg ->
                ChatBubble(
                    texto = msg.text,
                    hora = sdf.format(Date(msg.timestamp)),
                    isUser = msg.sender == "user"
                )
            }
        }
    }
}



@Composable
fun ChatBubble(texto: String, hora: String, isUser: Boolean) {
    val background = if (isUser) Color(0xFFDCF8C6) else Color.White
    val alignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
    val shape = if (isUser)
        RoundedCornerShape(topStart = 16.dp, topEnd = 0.dp, bottomEnd = 16.dp, bottomStart = 16.dp)
    else
        RoundedCornerShape(topStart = 0.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 16.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
    ) {
        Column(
            modifier = Modifier
                .align(alignment)
                .background(background, shape)
                .padding(10.dp)
        ) {
            Text(texto, fontSize = 16.sp)
            Text(
                text = hora,
                fontSize = 11.sp,
                color = Color.Gray,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}


@Composable
fun ChatInputBar(userInput: String, onValueChange: (String) -> Unit, onSend: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFFF0F0F0))
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextField(
            value = userInput,
            onValueChange = onValueChange,
            placeholder = { Text("Escribe un mensaje") },
            modifier = Modifier.weight(1f),
            maxLines = 3
        )
        IconButton(onClick = onSend) {
            Icon(Icons.Default.Send, contentDescription = "Enviar", tint = Color(0xFF25D366))
        }
    }
}
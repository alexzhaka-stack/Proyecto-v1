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
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.room.Room
import coil.compose.AsyncImage
import com.example.chatgpttoken.ui.theme.ChatGptTokenTheme
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.*
import android.util.Base64
import android.provider.MediaStore
import android.content.ContentValues
import androidx.compose.ui.draw.clip


class MainActivity : ComponentActivity() {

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
                    var userInput by remember { mutableStateOf("") }
                    var mensajes by remember { mutableStateOf(listOf<Message>()) }
                    var selectedModel by remember { mutableStateOf("gpt-4o-mini") }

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
                                            CoroutineScope(Dispatchers.IO).launch { dao.insertMessage(userMessage) }

                                            if (selectedModel == "gpt-image-1" || selectedModel == "gpt-image-1-mini") {
                                                generarImagen(input, token!!,selectedModel) { url ->
                                                    val botMessage = Message(
                                                        text = url,
                                                        sender = "bot"
                                                    )
                                                    mensajes = mensajes + botMessage
                                                    CoroutineScope(Dispatchers.IO).launch { dao.insertMessage(botMessage) }
                                                }
                                            } else {
                                                llamarOpenAI(mensajes, token!!, selectedModel) { resultado ->
                                                    val botMessage = Message(
                                                        text = resultado,
                                                        sender = "bot"
                                                    )
                                                    mensajes = mensajes + botMessage
                                                    CoroutineScope(Dispatchers.IO).launch { dao.insertMessage(botMessage) }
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
                            mensajes = mensajes,
                            onDeleteAll = {
                                CoroutineScope(Dispatchers.IO).launch { dao.clearAllMessages() }
                                mensajes = emptyList()
                            },
                            selectedModel = selectedModel,
                            onModelChange = { selectedModel = it }
                        )
                    }
                }
            }
        }
    }

    private fun llamarOpenAI(mensajes: List<Message>, token: String, modelo: String, onResult: (String) -> Unit) {
        val client = OkHttpClient()
        val mediaType = "application/json".toMediaType()

        val mensajesJson = mensajes.joinToString(",") { msg ->
            val role = if (msg.sender == "user") "user" else "assistant"
            val safeText = msg.text
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
            """{"role":"$role","content":"$safeText"}"""
        }

        val json = """
        {"model":"$modelo","messages":[$mensajesJson]}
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




    private fun generarImagen(prompt: String, token: String, modelo: String, onResult: (String) -> Unit) {
        val client = OkHttpClient.Builder()
            .connectTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(300, java.util.concurrent.TimeUnit.SECONDS)
            .writeTimeout(300, java.util.concurrent.TimeUnit.SECONDS)
            .build()

        try {
            // ✅ Construir JSON de forma segura (evita errores 400)
            val jsonObject = JSONObject().apply {
                put("model", modelo)
                put("prompt", prompt)
                put("size", "1024x1024")
            }

            val requestBody = jsonObject.toString().toRequestBody("application/json".toMediaType())

            val request = Request.Builder()
                .url("https://api.openai.com/v1/images/generations")
                .header("Authorization", "Bearer $token")
                .header("Content-Type", "application/json")
                .post(requestBody)
                .build()

            client.newCall(request).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    onResult("❌ Error de conexión: ${e.message}")
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        val raw = it.body?.string().orEmpty()

                        if (!it.isSuccessful) {
                            onResult("❌ Error HTTP ${it.code}: $raw")
                            return
                        }

                        try {
                            val jsonObject = JSONObject(raw)
                            val b64Image = jsonObject
                                .getJSONArray("data")
                                .getJSONObject(0)
                                .getString("b64_json")

                            // 🔹 Decodificar imagen Base64
                            val imageBytes = android.util.Base64.decode(b64Image, android.util.Base64.DEFAULT)

                            // 🔹 Guardar en galería
                            val filename = "imagen_${System.currentTimeMillis()}.png"
                            val values = android.content.ContentValues().apply {
                                put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, filename)
                                put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
                                put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/ChatGptToken")
                            }

                            val resolver = applicationContext.contentResolver
                            val uri = resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)

                            if (uri != null) {
                                resolver.openOutputStream(uri)?.use { outStream ->
                                    outStream.write(imageBytes)
                                }
                                if (uri != null) {
                                    resolver.openOutputStream(uri)?.use { outStream ->
                                        outStream.write(imageBytes)
                                    }

                                    // 🔹 Enviar la URI real de la imagen al chat para mostrarla
                                    onResult(uri.toString())
                                } else {
                                    onResult("❌ No se pudo guardar la imagen en la galería")
                                }

                            } else {
                                onResult("❌ No se pudo guardar la imagen en la galería")
                            }

                        } catch (e: Exception) {
                            onResult("❌ Error procesando respuesta: ${e.message}\nRespuesta: $raw")
                        }
                    }
                }
            })
        } catch (e: Exception) {
            onResult("❌ Error construyendo JSON: ${e.message}")
        }
    }




}

// ----------- UI COMPOSABLES -----------

@Composable
fun ChatScreen(
    modifier: Modifier = Modifier,
    mensajes: List<Message>,
    onDeleteAll: () -> Unit,
    selectedModel: String,
    onModelChange: (String) -> Unit
) {
    val sdf = SimpleDateFormat("HH:mm", Locale.getDefault())
    val listState = rememberLazyListState()

    LaunchedEffect(mensajes.size) {
        if (mensajes.isNotEmpty()) listState.animateScrollToItem(mensajes.size - 1)
    }

    Column(
        modifier = modifier
            .background(Color(0xFFECE5DD))
            .fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF075E54))
                .padding(vertical = 14.dp, horizontal = 8.dp)
        ) {
            Text(
                text = "Token chat",
                color = Color.White,
                fontSize = 20.sp,
                modifier = Modifier.align(Alignment.Center)
            )
            IconButton(
                onClick = onDeleteAll,
                modifier = Modifier.align(Alignment.CenterEnd)
            ) {
                Icon(Icons.Default.Delete, contentDescription = "Eliminar historial", tint = Color.White)
            }
        }

        // Dropdown para seleccionar modelo
        ModelDropdown(selectedModel, onModelChange)

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            state = listState
        ) {
            items(mensajes) { msg ->
                val hora = sdf.format(Date(msg.timestamp))
                ChatBubble(msg.text, hora, msg.sender == "user")
            }
        }
    }
}

@Composable
fun ModelDropdown(selectedModel: String, onModelChange: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val modelos = listOf("gpt-4o-mini", "gpt-4o","gpt-5", "gpt-image-1","gpt-image-1-mini")

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp)
    ) {
        OutlinedTextField(
            value = selectedModel,
            onValueChange = {},
            readOnly = true,
            label = { Text("Modelo") },
            trailingIcon = {
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        contentDescription = null,
                        modifier = Modifier.rotate(if (expanded) 180f else 0f)
                    )
                }
            },
            modifier = Modifier.fillMaxWidth()
        )

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.fillMaxWidth()
        ) {
            modelos.forEach { model ->
                DropdownMenuItem(
                    text = { Text(model) },
                    onClick = {
                        onModelChange(model)
                        expanded = false
                    }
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
        RoundedCornerShape(topStart = 16.dp, bottomEnd = 16.dp, bottomStart = 16.dp)
    else
        RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 16.dp)

    Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Column(
            Modifier
                .align(alignment)
                .background(background, shape)
                .padding(10.dp)
        ) {
            if (texto.startsWith("content://") || texto.startsWith("file://")) {
                // Imagen guardada localmente (galería)
                AsyncImage(
                    model = texto,
                    contentDescription = "Imagen generada",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(250.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            } else if (texto.startsWith("http") && texto.contains("openai")) {
                // Imagen desde URL (por si en el futuro vuelves a usar URLs directas)
                AsyncImage(
                    model = texto,
                    contentDescription = "Imagen generada",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(250.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            } else {
                // Texto normal
                Text(
                    text = texto,
                    fontSize = 16.sp,
                    color = Color.Black
                )
            }


            Text(
                text = hora,
                fontSize = 11.sp,
                color = Color.Black,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun ChatInputBar(userInput: String, onValueChange: (String) -> Unit, onSend: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Color(0xFFF0F0F0)).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextField(
            value = userInput,
            onValueChange = onValueChange,
            placeholder = { Text("Escribe un mensaje o prompt") },
            modifier = Modifier.weight(1f),
            maxLines = 3
        )
        IconButton(onClick = onSend) {
            Icon(Icons.Default.Send, contentDescription = "Enviar", tint = Color(0xFF25D366))
        }
    }
}
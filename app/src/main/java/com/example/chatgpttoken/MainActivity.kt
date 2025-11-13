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
        val tokenInicial = kotlinx.coroutines.runBlocking {
            tokenManager.getToken()
        }

        setContent {
            ChatGptTokenTheme {
                var token by remember { mutableStateOf(tokenInicial) }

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
                                    withContext(Dispatchers.Main) {
                                        token = tempToken.trim() // 👈 actualiza el estado y cambia a la pantalla del chat
                                    }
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
                    var isGeneratingImage by remember { mutableStateOf(false) }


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

                                                isGeneratingImage = true

                                                // Burbuja falsa con loading
                                                val loadingMsg = Message(
                                                    text = "loading_image",
                                                    sender = "bot"
                                                )

                                                mensajes = mensajes + loadingMsg

                                                generarImagen(applicationContext, input, token!!, selectedModel) { url ->

                                                    // Quitar la burbuja de loading
                                                    mensajes = mensajes.filter { it.text != "loading_image" }

                                                    // Agregar la imagen real
                                                    val botMessage = Message(text = url, sender = "bot")
                                                    mensajes = mensajes + botMessage
                                                    CoroutineScope(Dispatchers.IO).launch { dao.insertMessage(botMessage) }

                                                    isGeneratingImage = false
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
                            onModelChange = { selectedModel = it },
                            onChangeToken = {
                                CoroutineScope(Dispatchers.IO).launch {
                                    tokenManager.clearToken()
                                    withContext(Dispatchers.Main) {
                                        token = null // 👈 vuelve a la pantalla de ingresar token
                                    }
                                }
                            }

                        )

                    }
                }
            }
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
    onModelChange: (String) -> Unit,
    onChangeToken: () -> Unit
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
            // Botón nuevo (lado izquierdo)
            IconButton(
                onClick = onChangeToken,
                modifier = Modifier.align(Alignment.CenterStart)
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowDropDown, // puedes cambiar el icono si quieres
                    contentDescription = "Cambiar token",
                    tint = Color.White
                )
            }

            // Título centrado
            Text(
                text = "Token chat",
                color = Color.White,
                fontSize = 20.sp,
                modifier = Modifier.align(Alignment.Center)
            )

            // Botón eliminar (derecha)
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

    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
    ) {
        Column(
            Modifier
                .align(alignment)
                .background(background, shape)
                .padding(10.dp)
        ) {

            // 🔥 ESTA ES LA PARTE DEL LOADING — correcta
            if (texto == "loading_image") {

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(250.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFE0E0E0)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }

                Text(
                    text = hora,
                    fontSize = 11.sp,
                    color = Color.Black,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )

                // 👇 ESTA ES LA ÚNICA COSA QUE CAMBIÉ
                return@Column
            }

            // 🔥 EXACTAMENTE como estaba antes
            if (texto.startsWith("content://") || texto.startsWith("file://")) {

                AsyncImage(
                    model = texto,
                    contentDescription = "Imagen generada",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(250.dp)
                        .clip(RoundedCornerShape(12.dp))
                )

            } else if (texto.startsWith("http") && texto.contains("openai")) {

                AsyncImage(
                    model = texto,
                    contentDescription = "Imagen generada",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(250.dp)
                        .clip(RoundedCornerShape(12.dp))
                )

            } else {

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
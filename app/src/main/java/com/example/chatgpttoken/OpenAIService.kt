package com.example.chatgpttoken

import android.content.Context
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException

fun llamarOpenAI(mensajes: List<Message>, token: String, modelo: String, onResult: (String) -> Unit) {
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



fun generarImagen(context: Context, prompt: String, token: String, modelo: String, onResult: (String) -> Unit) {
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

                        val resolver = context.contentResolver

                        val uri = resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)

                        if (uri != null) {
                            resolver.openOutputStream(uri)?.use { outStream ->
                                outStream.write(imageBytes)
                            }
                            onResult(uri.toString())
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

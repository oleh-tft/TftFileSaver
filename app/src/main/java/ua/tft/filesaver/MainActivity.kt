package ua.tft.filesaver

import android.content.ContentValues
import android.content.Context
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

private enum class FolderDestination(
    val title: String,
    val buttonLabel: String,
    val folderBadge: String,
    val placeholder: String,
    val emoji: String,
    val accent: Color,
    val softBg: Color,
    val fallbackMime: String,
    val fallbackExt: String
) {
    DOWNLOADS(
        title = "Завантаження",
        buttonLabel = "Зберегти в Завантаження",
        folderBadge = "Download/",
        placeholder = "https://.../document.pdf",
        emoji = "📥",
        accent = Color(0xFF336699),
        softBg = Color(0xFFEAF2FA),
        fallbackMime = "application/octet-stream",
        fallbackExt = "bin"
    ),
    MUSIC(
        title = "Музика",
        buttonLabel = "Зберегти в Музику",
        folderBadge = "Music/",
        placeholder = "https://.../track.mp3",
        emoji = "🎵",
        accent = Color(0xFF7D538C),
        softBg = Color(0xFFF3ECF7),
        fallbackMime = "audio/mpeg",
        fallbackExt = "mp3"
    ),
    PICTURES(
        title = "Зображення",
        buttonLabel = "Зберегти в Зображення",
        folderBadge = "Pictures/",
        placeholder = "https://.../photo.jpg",
        emoji = "🖼️",
        accent = Color(0xFF2F7D57),
        softBg = Color(0xFFE8F5EE),
        fallbackMime = "image/jpeg",
        fallbackExt = "jpg"
    )
}

private data class FolderTaskState(
    val isLoading: Boolean = false,
    val progress: Float? = null,
    val status: String = "",
    val isSuccess: Boolean = false,
    val isError: Boolean = false
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        )
        setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                FileSaverScreen()
            }
        }
    }
}

@Composable
fun FileSaverScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val urlInputs = remember {
        mutableStateMapOf<FolderDestination, String>().apply {
            FolderDestination.entries.forEach { put(it, "") }
        }
    }
    val taskStates = remember {
        mutableStateMapOf<FolderDestination, FolderTaskState>().apply {
            FolderDestination.entries.forEach { put(it, FolderTaskState()) }
        }
    }

    val screenBg = Color(0xFFF6F4F0)
    val cardBg = Color(0xFFFFFFFF)
    val borderCol = Color(0xFFE6E1D9)
    val textDark = Color(0xFF1F2421)
    val textMuted = Color(0xFF6B7280)
    val errorRed = Color(0xFFC53929)

    fun handleSave(dest: FolderDestination) {
        if (taskStates[dest]?.isLoading == true) return
        val rawUrl = urlInputs[dest]?.trim().orEmpty()

        if (rawUrl.isBlank()) {
            taskStates[dest] = FolderTaskState(
                status = "⚠️ Встав посилання у поле вище",
                isError = true
            )
            return
        }
        if (!rawUrl.startsWith("http://") && !rawUrl.startsWith("https://")) {
            taskStates[dest] = FolderTaskState(
                status = "⚠️ URL має починатися з http:// або https://",
                isError = true
            )
            return
        }

        taskStates[dest] = FolderTaskState(
            isLoading = true,
            progress = 0f,
            status = "⏳ Підключення до сервера..."
        )

        scope.launch {
            val result = downloadToExternalFolder(
                context = context,
                urlString = rawUrl,
                dest = dest,
                onProgress = { progress, kb ->
                    taskStates[dest] = FolderTaskState(
                        isLoading = true,
                        progress = progress,
                        status = if (progress != null) {
                            "⏳ Завантаження: ${(progress * 100).toInt()}% ($kb КБ)"
                        } else {
                            "⏳ Завантажено $kb КБ..."
                        }
                    )
                }
            )

            result.onSuccess { path ->
                taskStates[dest] = FolderTaskState(
                    isLoading = false,
                    progress = 1f,
                    status = "✅ Збережено: $path",
                    isSuccess = true
                )
                Toast.makeText(context, "Файл збережено у ${dest.folderBadge}", Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Помилка завантаження"
                taskStates[dest] = FolderTaskState(
                    isLoading = false,
                    status = "❌ Помилка: $msg",
                    isError = true
                )
                Toast.makeText(context, "Помилка: $msg", Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(screenBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Шапка
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "📂 Збереження файлів",
                color = textDark,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = "Встав пряме посилання на файл у потрібну теку та натисни кнопку збереження.",
                color = textMuted,
                fontSize = 13.sp,
                lineHeight = 18.sp
            )
        }

        // Список із 3 пунктів (по одному полю URL на кожну теку)
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(bottom = 12.dp)
        ) {
            itemsIndexed(FolderDestination.entries) { index, dest ->
                val currentUrl = urlInputs[dest].orEmpty()
                val state = taskStates[dest] ?: FolderTaskState()

                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = cardBg,
                    border = BorderStroke(
                        width = if (state.isSuccess || state.isError) 1.5.dp else 1.dp,
                        color = when {
                            state.isError -> errorRed.copy(alpha = 0.6f)
                            state.isSuccess -> dest.accent.copy(alpha = 0.7f)
                            else -> borderCol
                        }
                    ),
                    shadowElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Заголовок картки
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(dest.softBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(text = dest.emoji, fontSize = 20.sp)
                                }

                                Column {
                                    Text(
                                        text = "${index + 1}. ${dest.title}",
                                        color = textDark,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Зовнішня тека ${dest.folderBadge}",
                                        color = textMuted,
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = dest.softBg
                            ) {
                                Text(
                                    text = dest.folderBadge,
                                    color = dest.accent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                        }

                        // Поле введення URL для цієї теки
                        OutlinedTextField(
                            value = currentUrl,
                            onValueChange = {
                                urlInputs[dest] = it
                                if (state.isError) {
                                    taskStates[dest] = FolderTaskState()
                                }
                            },
                            placeholder = {
                                Text(
                                    text = dest.placeholder,
                                    color = textMuted.copy(alpha = 0.6f),
                                    fontSize = 13.sp
                                )
                            },
                            trailingIcon = {
                                if (currentUrl.isNotEmpty() && !state.isLoading) {
                                    Text(
                                        text = "✕",
                                        color = textMuted,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable {
                                                urlInputs[dest] = ""
                                                taskStates[dest] = FolderTaskState()
                                            }
                                            .padding(8.dp)
                                    )
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = dest.accent,
                                unfocusedBorderColor = borderCol,
                                focusedContainerColor = screenBg.copy(alpha = 0.5f),
                                unfocusedContainerColor = screenBg.copy(alpha = 0.5f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Кнопка збереження
                        Button(
                            onClick = { handleSave(dest) },
                            enabled = !state.isLoading,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = dest.accent,
                                contentColor = Color.White,
                                disabledContainerColor = dest.accent.copy(alpha = 0.45f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                        ) {
                            Text(
                                text = if (state.isLoading) "Завантаження..." else "${dest.emoji}  ${dest.buttonLabel}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        // Прогрес-бар під час завантаження
                        if (state.isLoading) {
                            if (state.progress != null) {
                                LinearProgressIndicator(
                                    progress = { state.progress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50)),
                                    color = dest.accent,
                                    trackColor = dest.softBg
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(50)),
                                    color = dest.accent,
                                    trackColor = dest.softBg
                                )
                            }
                        }

                        // Статус виконання
                        if (state.status.isNotEmpty()) {
                            Text(
                                text = state.status,
                                color = when {
                                    state.isError -> errorRed
                                    state.isSuccess -> dest.accent
                                    else -> textMuted
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

private suspend fun downloadToExternalFolder(
    context: Context,
    urlString: String,
    dest: FolderDestination,
    onProgress: (progress: Float?, loadedKb: Long) -> Unit
): Result<String> = withContext(Dispatchers.IO) {
    var connection: HttpURLConnection? = null
    try {
        connection = openUrlWithRedirects(urlString)
        val code = connection.responseCode
        if (code !in 200..299) {
            return@withContext Result.failure(Exception("Сервер повернув HTTP $code"))
        }

        val serverMime = connection.contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        val finalMime = resolveSafeMime(dest, serverMime)
        val fileName = buildFileName(connection.url.path, finalMime, dest)
        val totalBytes = connection.contentLengthLong

        val input = connection.inputStream
        val buffer = ByteArray(8 * 1024)
        var copied = 0L
        val savedPath: String

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val (collectionUri, relativeDir) = when (dest) {
                FolderDestination.DOWNLOADS -> MediaStore.Downloads.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_DOWNLOADS
                FolderDestination.MUSIC -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_MUSIC
                FolderDestination.PICTURES -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_PICTURES
            }

            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, finalMime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }

            val resolver = context.contentResolver
            val itemUri: Uri = resolver.insert(collectionUri, values)
                ?: return@withContext Result.failure(Exception("Не вдалося створити файл у $relativeDir"))

            try {
                resolver.openOutputStream(itemUri)?.use { output ->
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                        copied += read
                        val prog = if (totalBytes > 0) (copied.toFloat() / totalBytes).coerceIn(0f, 1f) else null
                        withContext(Dispatchers.Main) {
                            onProgress(prog, copied / 1024)
                        }
                    }
                } ?: return@withContext Result.failure(Exception("Помилка запису файлу"))

                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)
                savedPath = "$relativeDir/$fileName"
            } catch (e: Exception) {
                resolver.delete(itemUri, null, null)
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val dirType = when (dest) {
                FolderDestination.DOWNLOADS -> Environment.DIRECTORY_DOWNLOADS
                FolderDestination.MUSIC -> Environment.DIRECTORY_MUSIC
                FolderDestination.PICTURES -> Environment.DIRECTORY_PICTURES
            }
            @Suppress("DEPRECATION")
            val dir = Environment.getExternalStoragePublicDirectory(dirType)
            if (!dir.exists()) dir.mkdirs()
            val outFile = File(dir, fileName)
            FileOutputStream(outFile).use { output ->
                var read: Int
                while (input.read(buffer).also { read = it } != -1) {
                    output.write(buffer, 0, read)
                    copied += read
                    val prog = if (totalBytes > 0) (copied.toFloat() / totalBytes).coerceIn(0f, 1f) else null
                    withContext(Dispatchers.Main) {
                        onProgress(prog, copied / 1024)
                    }
                }
            }
            savedPath = outFile.absolutePath
        }

        input.close()
        Result.success(savedPath)
    } catch (e: Exception) {
        Result.failure(e)
    } finally {
        connection?.disconnect()
    }
}

private fun resolveSafeMime(dest: FolderDestination, serverMime: String): String {
    return when (dest) {
        FolderDestination.DOWNLOADS -> serverMime.ifBlank { dest.fallbackMime }
        FolderDestination.MUSIC -> if (serverMime.startsWith("audio/")) serverMime else dest.fallbackMime
        FolderDestination.PICTURES -> if (serverMime.startsWith("image/")) serverMime else dest.fallbackMime
    }
}

private fun buildFileName(urlPath: String, mime: String, dest: FolderDestination): String {
    val rawName = urlPath.substringAfterLast('/').substringBefore('?').trim()
    val cleanName = rawName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
    val stamp = System.currentTimeMillis() % 100000

    if (cleanName.isNotBlank() && cleanName.contains('.') && cleanName.length <= 60) {
        return "${stamp}_$cleanName"
    }
    val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: dest.fallbackExt
    return "${dest.name.lowercase()}_$stamp.$ext"
}

private fun openUrlWithRedirects(startUrl: String): HttpURLConnection {
    var current = URL(startUrl)
    repeat(5) {
        val conn = (current.openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Android)")
        }
        val code = conn.responseCode
        if (code in listOf(301, 302, 303, 307, 308)) {
            val location = conn.getHeaderField("Location") ?: return conn
            conn.disconnect()
            current = URL(current, location)
        } else {
            return conn
        }
    }
    throw Exception("Забагато перенаправлень URL")
}
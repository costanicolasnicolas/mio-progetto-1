package it.voxlibro.app.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.voxlibro.app.App
import it.voxlibro.app.data.Book
import it.voxlibro.app.engine.Catalog
import it.voxlibro.app.net.ModelSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable fun app() = LocalContext.current.applicationContext as App

@Composable
fun availableModels() = app().let { a -> remember { Catalog.models.filter { ModelSource.available(a, it) } } }

fun clock(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }
fun span(ms: Long): String { val m = ms / 60000; return when { m < 1 -> "meno di 1 min"; m < 60 -> "$m min"; else -> "${m / 60} h ${m % 60} min" } }
fun mb(b: Long) = if (b < 1 shl 20) "${b / 1024} KB" else "${b / (1 shl 20)} MB"
fun speedLabel(s: Float) = ("%.2f".format(s)).trimEnd('0').trimEnd(',', '.').replace('.', ',') + "x"

private val covers = listOf(0xFF17493B to 0xFFF2A074, 0xFF5B2E3F to 0xFFE9C6A0, 0xFF22405E to 0xFFF0C987, 0xFF6A4A1C to 0xFFF3E3C2, 0xFF3C3A5C to 0xFFE8A9A0)

@Composable
fun Cover(book: Book, width: Dp, modifier: Modifier = Modifier) {
    val bmp by produceState<ImageBitmap?>(null, book.cover) { value = book.cover?.let { withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(it)?.asImageBitmap() }.getOrNull() } } }
    val m = modifier.width(width).aspectRatio(0.68f).clip(RoundedCornerShape(topStart = 3.dp, bottomStart = 3.dp, topEnd = 8.dp, bottomEnd = 8.dp))
    val b = bmp
    if (b != null) Image(b, null, m, contentScale = ContentScale.Crop)
    else {
        val (bg, fg) = covers[(book.title.hashCode() and 0x7fffffff) % covers.size]
        Box(m.background(Color(bg))) {
            Box(Modifier.fillMaxHeight().width(width * 0.05f).background(Color.Black.copy(alpha = .18f)))
            Column(Modifier.fillMaxSize().padding(start = width * 0.13f, end = width * 0.08f, top = width * 0.12f, bottom = width * 0.1f)) {
                val s = (width.value * 0.115f).coerceIn(7f, 24f)
                Text(book.title, color = Color(fg), fontFamily = Literata, fontSize = s.sp, lineHeight = (s * 1.2f).sp, maxLines = 5, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.weight(1f))
                book.author?.let { Text(it, color = Color(fg).copy(alpha = .8f), fontSize = (s * .66f).sp, lineHeight = (s * .85f).sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

@Composable
fun Empty(icon: ImageVector, title: String, text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.height(16.dp)); Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp)); Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(20.dp)); Button(onAction) { Text(action) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}, content: @Composable (PaddingValues) -> Unit) {
    Scaffold(
        topBar = { TopAppBar(title = { Text(title, style = MaterialTheme.typography.headlineSmall) }, navigationIcon = { if (onBack != null) BackButton(onBack) }, actions = actions, windowInsets = TopAppBarDefaults.windowInsets) },
        contentWindowInsets = WindowInsets(0), content = content,
    )
}

@Composable fun BackButton(onBack: () -> Unit) { IconButton(onBack) { Icon(androidx.compose.material.icons.Icons.AutoMirrored.Rounded.ArrowBack, "Indietro") } }

package com.dosyagozdesi

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path as NativePath
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Ink = Color(0xFF211A38)
private val Violet = Color(0xFF7957F5)
private val CanvasBg = Color(0xFFF6F4FC)
private val Night = Color(0xFF171326)
private val CardNight = Color(0xFF26213A)
private data class PdfMark(val page: Int, val points: List<Pair<Float,Float>>, val color: Int, val width: Float)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { DosyaGozdesi(this) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DosyaGozdesi(activity: MainActivity) {
    var currentUri by remember { mutableStateOf<Uri?>(null) }
    var fileName by remember { mutableStateOf("") }
    var ext by remember { mutableStateOf("") }
    var editorText by remember { mutableStateOf("") }
    var pdfPages by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var imageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var dark by remember { mutableStateOf(false) }
    var markColor by remember { mutableIntStateOf(android.graphics.Color.RED) }
    var markWidth by remember { mutableFloatStateOf(5f) }
    var removedPages by remember { mutableStateOf(setOf<Int>()) }
    val marks = remember { mutableStateListOf<PdfMark>() }

    val openPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) {
            currentUri = picked
            try { activity.contentResolver.takePersistableUriPermission(picked, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            fileName = activity.contentResolver.query(picked, null, null, null, null)?.use { c ->
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (i >= 0 && c.moveToFirst()) c.getString(i) else "Belge"
            } ?: "Belge"
            ext = fileName.substringAfterLast('.', "").lowercase()
            editorText = ""; pdfPages = emptyList(); imageBitmap = null
            marks.clear(); removedPages = emptySet(); busy = true
            activity.lifecycleScope.launch {
                when (ext) {
                    "pdf" -> pdfPages = withContext(Dispatchers.IO) { renderPdf(activity, picked) }
                    "txt", "csv", "md", "json", "xml", "html", "log", "kt", "java", "js", "css" ->
                        editorText = withContext(Dispatchers.IO) { activity.contentResolver.openInputStream(picked)?.bufferedReader()?.use { it.readText() } ?: "" }
                    "png", "jpg", "jpeg", "webp", "bmp" ->
                        imageBitmap = withContext(Dispatchers.IO) { activity.contentResolver.openInputStream(picked)?.use { android.graphics.BitmapFactory.decodeStream(it) } }
                }
                busy = false
            }
        }
    }
    val saveText = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { target ->
        if (target != null) activity.contentResolver.openOutputStream(target)?.bufferedWriter()?.use { it.write(editorText) }
    }
    val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { target ->
        val source = currentUri
        if (target != null && source != null) {
            busy = true
            val marksCopy = marks.toList()
            val removedCopy = removedPages
            activity.lifecycleScope.launch {
                val saved = withContext(Dispatchers.IO) { exportPdf(activity, source, target, marksCopy, removedCopy) }
                busy = false
                android.widget.Toast.makeText(activity, if (saved) "Düzenlenmiş PDF kaydedildi" else "PDF kaydedilemedi", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    val bg = if (dark) Night else CanvasBg
    val fg = if (dark) Color.White else Ink
    val card = if (dark) CardNight else Color.White
    MaterialTheme(colorScheme = if (dark) darkColorScheme(primary = Violet, background = Night, surface = CardNight) else lightColorScheme(primary = Violet, background = CanvasBg, surface = Color.White)) {
        Scaffold(
            containerColor = bg,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("Dosya Gözdesi", fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                            Text("Belgelerin için akıllı çalışma alanı", fontSize = 11.sp, color = if (dark) Color.LightGray else Color.Gray)
                        }
                    },
                    actions = {
                        IconButton(onClick = { dark = !dark }) { Icon(if (dark) Icons.Default.LightMode else Icons.Default.DarkMode, "Tema") }
                        IconButton(onClick = { openPicker.launch(arrayOf("*/*")) }) { Icon(Icons.Default.Add, "Dosya aç") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = bg, titleContentColor = fg, actionIconContentColor = fg)
                )
            },
            floatingActionButton = {
                if (currentUri == null) ExtendedFloatingActionButton(
                    onClick = { openPicker.launch(arrayOf("*/*")) },
                    containerColor = Violet,
                    contentColor = Color.White,
                    icon = { Icon(Icons.Default.FolderOpen, null) },
                    text = { Text("Dosya aç") }
                )
            }
        ) { pad ->
            if (currentUri == null) {
                LazyColumn(Modifier.fillMaxSize().padding(pad).padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(top = 18.dp, bottom = 100.dp)) {
                    item {
                        Surface(shape = RoundedCornerShape(28.dp), color = Violet, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Her dosya,\\ntek bir yerde.", color = Color.White, fontSize = 29.sp, fontWeight = FontWeight.Black, lineHeight = 34.sp)
                                Text("Belgelerini aç, incele ve düzenle.", color = Color.White.copy(alpha = .85f), fontSize = 14.sp)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.FolderOpen, null, tint = Color.White)
                                    Text("  Cihazından dosya seç", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    item { Text("Çalışma alanları", color = fg, fontWeight = FontWeight.Bold, fontSize = 19.sp) }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf(
                                Triple(Icons.Default.PictureAsPdf, "PDF araçları", "Çok sayfalı görüntüleme, kalem ve vurgulama"),
                                Triple(Icons.Default.Description, "Metin belgeleri", "TXT, CSV, Markdown, JSON, XML ve HTML"),
                                Triple(Icons.Default.Image, "Görseller", "PNG, JPG, WEBP ve BMP görüntüleme"),
                                Triple(Icons.Default.TableChart, "Office belgeleri", "DOCX, XLSX ve PPTX için harici uyumlu uygulama açma")
                            ).forEach { item ->
                                Surface(color = card, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Surface(color = Violet.copy(alpha = .12f), shape = RoundedCornerShape(12.dp)) {
                                            Icon(item.first, null, tint = Violet, modifier = Modifier.padding(12.dp).size(24.dp))
                                        }
                                        Spacer(Modifier.width(13.dp))
                                        Column {
                                            Text(item.second, color = fg, fontWeight = FontWeight.Bold)
                                            Text(item.third, color = if (dark) Color.LightGray else Color.Gray, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item { Text("İpucu: Dosya açma penceresinden cihazındaki veya bulut depolamadaki dosyaları seçebilirsin.", color = if (dark) Color.LightGray else Color.Gray, fontSize = 12.sp) }
                }
            } else {
                Column(Modifier.fillMaxSize().padding(pad)) {
                    Surface(color = card, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { currentUri = null; pdfPages = emptyList(); imageBitmap = null }) { Icon(Icons.Default.ArrowBack, "Geri", tint = fg) }
                            Column(Modifier.weight(1f)) {
                                Text(fileName, color = fg, fontWeight = FontWeight.Bold, maxLines = 1)
                                Text(ext.uppercase() + " dosyası", color = if (dark) Color.LightGray else Color.Gray, fontSize = 11.sp)
                            }
                            if (ext in listOf("txt","csv","md","json","xml","html","log","kt","java","js","css")) IconButton(onClick = { saveText.launch(fileName) }) { Icon(Icons.Default.Save, "Kaydet", tint = Violet) }
                            if (ext == "pdf") IconButton(onClick = { savePdf.launch(fileName.substringBeforeLast('.') + "-duzenlendi.pdf") }) { Icon(Icons.Default.Save, "PDF kaydet", tint = Violet) }
                            IconButton(onClick = {
                                try { activity.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(currentUri, activity.contentResolver.getType(currentUri!!)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
                                catch (_: Exception) { android.widget.Toast.makeText(activity, "Bu dosyayı açacak bir uygulama bulunamadı", android.widget.Toast.LENGTH_LONG).show() }
                            }) { Icon(Icons.Default.OpenInNew, "Başka uygulamada aç", tint = fg) }
                        }
                    }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Violet)
                    when {
                        ext in listOf("txt","csv","md","json","xml","html","log","kt","java","js","css") ->
                            OutlinedTextField(value = editorText, onValueChange = { editorText = it }, modifier = Modifier.fillMaxSize().padding(12.dp), label = { Text("Belge içeriği") })
                        ext == "pdf" && pdfPages.isNotEmpty() -> {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                                FilterChip(selected = markColor == android.graphics.Color.RED, onClick = { markColor = android.graphics.Color.RED; markWidth = 5f }, label = { Text("Kalem") })
                                FilterChip(selected = markColor == android.graphics.Color.YELLOW, onClick = { markColor = android.graphics.Color.YELLOW; markWidth = 18f }, label = { Text("Vurgula") })
                                Text("${pdfPages.size - removedPages.size} sayfa", color = fg, fontSize = 12.sp)
                            }
                            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(pdfPages.size) { index ->
                                    if (index !in removedPages) PdfPageCard(pdfPages[index], index, marks.filter { it.page == index }, markColor, markWidth, fg, { marks.add(it) }, { removedPages = removedPages + index })
                                }
                            }
                        }
                        ext == "pdf" -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Violet) }
                        imageBitmap != null -> Image(imageBitmap!!.asImageBitmap(), null, Modifier.fillMaxSize().padding(12.dp))
                        else -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.OpenInNew, null, tint = Violet, modifier = Modifier.size(42.dp))
                                Text("Bu format için düzenleme motoru uygulamaya henüz eklenmedi.", color = fg, fontWeight = FontWeight.Bold)
                                Text("Üstteki dış uygulamada aç düğmesiyle uyumlu bir belge düzenleyicide açabilirsin.", color = if (dark) Color.LightGray else Color.Gray)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPageCard(bitmap: Bitmap, index: Int, marks: List<PdfMark>, color: Int, width: Float, fg: Color, onMark: (PdfMark) -> Unit, onDelete: () -> Unit) {
    var currentPoints by remember(index) { mutableStateOf(listOf<Pair<Float,Float>>()) }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Sayfa ${index + 1}", color = fg, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = onDelete) { Icon(Icons.Default.DeleteOutline, "Sayfayı kaldır", tint = Color(0xFFE65B70)) }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(10.dp))) {
            val imageHeight = maxWidth * bitmap.height / bitmap.width
            val drawingModifier = Modifier.fillMaxWidth().height(imageHeight)
            Image(bitmap.asImageBitmap(), null, drawingModifier)
            androidx.compose.foundation.Canvas(drawingModifier.pointerInput(index, color, width) {
                detectDragGestures(
                    onDragStart = { p -> currentPoints = listOf(p.x / size.width to p.y / size.height) },
                    onDrag = { change, _ -> currentPoints = currentPoints + (change.position.x / size.width to change.position.y / size.height) },
                    onDragEnd = { if (currentPoints.size > 1) onMark(PdfMark(index, currentPoints, color, width)); currentPoints = emptyList() }
                )
            }) {
                (marks + if (currentPoints.size > 1) listOf(PdfMark(index, currentPoints, color, width)) else emptyList()).forEach { mark ->
                    val path = Path()
                    mark.points.forEachIndexed { i, p ->
                        val x = p.first * size.width; val y = p.second * size.height
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, Color(mark.color), style = androidx.compose.ui.graphics.drawscope.Stroke(mark.width, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                }
            }
        }
    }
}

private fun renderPdf(activity: MainActivity, uri: Uri): List<Bitmap> {
    val pages = mutableListOf<Bitmap>()
    val fd = activity.contentResolver.openFileDescriptor(uri, "r") ?: return pages
    fd.use { pfd -> PdfRenderer(pfd).use { renderer ->
        for (i in 0 until renderer.pageCount) renderer.openPage(i).use { page ->
            val scale = minOf(1.7f, 1600f / maxOf(page.width, page.height))
            val bitmap = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1), (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            pages.add(bitmap)
        }
    } }
    return pages
}

private fun exportPdf(activity: MainActivity, source: Uri, target: Uri, marks: List<PdfMark>, removed: Set<Int>): Boolean {
    return try {
    val fd = activity.contentResolver.openFileDescriptor(source, "r") ?: return false
    val document = PdfDocument()
    fd.use { pfd -> PdfRenderer(pfd).use { renderer ->
        for (i in 0 until renderer.pageCount) {
            if (i in removed) continue
            renderer.openPage(i).use { page ->
                val scale = minOf(1.7f, 1600f / maxOf(page.width, page.height))
                val bitmap = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1), (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(android.graphics.Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                val canvas = android.graphics.Canvas(bitmap)
                marks.filter { it.page == i }.forEach { mark ->
                    val path = NativePath()
                    mark.points.forEachIndexed { j, p ->
                        val x = p.first * bitmap.width; val y = p.second * bitmap.height
                        if (j == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = mark.color; style = Paint.Style.STROKE; strokeWidth = mark.width * scale
                        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
                        if (mark.color == android.graphics.Color.YELLOW) alpha = 105
                    }
                    canvas.drawPath(path, paint)
                }
                val info = PdfDocument.PageInfo.Builder(bitmap.width, bitmap.height, i + 1).create()
                val outputPage = document.startPage(info)
                outputPage.canvas.drawBitmap(bitmap, 0f, 0f, null)
                document.finishPage(outputPage)
                bitmap.recycle()
            }
        }
    } }
    activity.contentResolver.openOutputStream(target)?.use { document.writeTo(it) } ?: return false
    document.close()
    true
} catch (_: Exception) { false }
}

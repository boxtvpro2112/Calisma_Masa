package com.dosyagozdesi

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Bg = Color(0xFF17132B)
private val Accent = Color(0xFF8B6BFF)
private val Muted = Color(0xFFB7B0CC)
private val Panel = Color(0xFF28223F)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { DosyaGozdesi(this) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DosyaGozdesi(activity: MainActivity) {
    var uri by remember { mutableStateOf<Uri?>(null) }
    var fileName by remember { mutableStateOf("") }
    var extension by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var pdfBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) {
            uri = picked
            try {
                activity.contentResolver.takePersistableUriPermission(
                    picked, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) { }
            fileName = activity.contentResolver.query(picked, null, null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else "Dosya"
            } ?: "Dosya"
            extension = fileName.substringAfterLast('.', "").lowercase()
            text = ""
            pdfBitmap = null
            if (extension in listOf("txt", "csv", "md", "json", "xml", "html", "log")) {
                activity.lifecycleScope.launch {
                    text = withContext(Dispatchers.IO) {
                        activity.contentResolver.openInputStream(picked)?.bufferedReader()?.use { it.readText() } ?: ""
                    }
                }
            } else if (extension == "pdf") {
                activity.lifecycleScope.launch {
                    pdfBitmap = withContext(Dispatchers.IO) { renderFirstPdfPage(activity, picked) }
                }
            }
        }
    }
    val saveText = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { target ->
        if (target != null) activity.contentResolver.openOutputStream(target)?.bufferedWriter()?.use { it.write(text) }
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = Panel)) {
        Scaffold(
            containerColor = Bg,
            topBar = {
                TopAppBar(
                    title = { Text("Dosya Gözdesi", fontWeight = FontWeight.Bold) },
                    actions = { IconButton(onClick = { picker.launch(arrayOf("*/*")) }) { Icon(Icons.Default.FolderOpen, "Dosya aç") } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg, titleContentColor = Color.White)
                )
            }
        ) { padding ->
            if (uri == null) {
                LazyColumn(
                    Modifier.fillMaxSize().padding(padding).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item {
                        Text("Belgelerin için tek merkez.", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text("Dosyalarını cihazından aç, görüntüle ve yönet.", color = Muted)
                    }
                    item {
                        Surface(color = Panel, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth().clickable { picker.launch(arrayOf("*/*")) }) {
                            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.AddCircle, null, tint = Accent, modifier = Modifier.size(48.dp))
                                Text("Dosya Aç", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                Text("Word, Excel, PowerPoint, PDF ve diğer dosyalar", color = Muted)
                                Spacer(Modifier.height(12.dp))
                                Button(onClick = { picker.launch(arrayOf("*/*")) }) {
                                    Icon(Icons.Default.FolderOpen, null)
                                    Text("  Dosya seç")
                                }
                            }
                        }
                    }
                    item { Text("Dosya türleri", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White) }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            listOf(
                                "PDF — Okuma ve anotasyon",
                                "Word — DOC / DOCX",
                                "Excel — XLS / XLSX",
                                "PowerPoint — PPT / PPTX",
                                "Diğer — TXT / CSV / görseller"
                            ).forEach { label ->
                                Surface(color = Panel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                                    Text(label, color = Color.White, modifier = Modifier.padding(16.dp))
                                }
                            }
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().padding(padding).padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { uri = null; pdfBitmap = null }) { Icon(Icons.Default.ArrowBack, null) }
                        Text(fileName, Modifier.weight(1f), color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        if (extension in listOf("txt", "csv", "md", "json", "xml", "html", "log")) {
                            IconButton(onClick = { saveText.launch("duzenlenmis.txt") }) { Icon(Icons.Default.Save, null) }
                        }
                    }
                    when {
                        extension in listOf("txt", "csv", "md", "json", "xml", "html", "log") ->
                            OutlinedTextField(value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxSize(), label = { Text("Belge içeriği") })
                        extension == "pdf" -> {
                            if (pdfBitmap != null) Image(pdfBitmap!!.asImageBitmap(), null, Modifier.fillMaxWidth().weight(1f))
                            else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                            Text("İlk sürümde PDF görüntüleme bulunur. Kalem, sayfa araçları ve kalıcı anotasyonlar sonraki aşamada eklenecek.", color = Muted, fontSize = 12.sp)
                        }
                        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Bu dosya türünün görüntüleme ve düzenleme motoru geliştirme aşamasında.", color = Muted)
                        }
                    }
                }
            }
        }
    }
}

private fun renderFirstPdfPage(activity: MainActivity, uri: Uri): Bitmap? = try {
    val descriptor: ParcelFileDescriptor = activity.contentResolver.openFileDescriptor(uri, "r") ?: return null
    descriptor.use { pfd ->
        PdfRenderer(pfd).use { renderer ->
            if (renderer.pageCount == 0) return null
            renderer.openPage(0).use { page ->
                val bitmap = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(android.graphics.Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        }
    }
} catch (_: Exception) { null }

package org.kagaz.scanner

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.kagaz.scanner.data.DocStore
import org.kagaz.scanner.data.MarkKind
import org.kagaz.scanner.data.MarkStore
import org.kagaz.scanner.data.Watermark
import org.kagaz.scanner.data.Ocr
import org.kagaz.scanner.data.QrEntry
import org.kagaz.scanner.data.QrHistory
import org.kagaz.scanner.data.ScanDoc
import java.io.File

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val store = DocStore(app)
    private val qr = QrHistory(app)
    private val prefs = app.getSharedPreferences("app", Context.MODE_PRIVATE)

    private val _docs = MutableStateFlow<List<ScanDoc>>(emptyList())
    val docs = _docs.asStateFlow()
    private val _qrItems = MutableStateFlow<List<QrEntry>>(emptyList())
    val qrItems = _qrItems.asStateFlow()

    /** Searchable text per doc id (title + any extracted text), lower-cased. */
    private val _index = MutableStateFlow<Map<String, String>>(emptyMap())
    val index = _index.asStateFlow()

    private val _ocrScript = MutableStateFlow(Ocr.startScript(prefs.getString("ocr_script", null), firstInstallMillis(app)))
    val ocrScript = _ocrScript.asStateFlow()

    /** Bumped on every refresh so screens re-read files that changed in place. */
    private val _version = MutableStateFlow(0)
    val version = _version.asStateFlow()

    init {
        refresh()
        // Only the Latin model comes with the install; fetch the one this phone will use before it is needed, on Wi-Fi only.
        if (Ocr.shouldPrefetch(_ocrScript.value, isMetered(app))) {
            viewModelScope.launch { runCatching { Ocr.prefetch(getApplication(), _ocrScript.value) } }
        }
    }

    private fun firstInstallMillis(app: Application): Long =
        runCatching { app.packageManager.getPackageInfo(app.packageName, 0).firstInstallTime }.getOrDefault(Long.MAX_VALUE)

    /** Metered unless we can tell otherwise, so an unknown network never triggers a big download. */
    private fun isMetered(app: Application): Boolean = runCatching {
        (app.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager).isActiveNetworkMetered
    }.getOrDefault(true)

    fun refresh() = viewModelScope.launch {
        val list = withContext(Dispatchers.IO) { store.list() }
        _docs.value = list
        _qrItems.value = withContext(Dispatchers.IO) { qr.list() }
        _index.value = withContext(Dispatchers.IO) {
            list.associate { it.id to (it.title + "\n" + (it.cachedText() ?: "")).lowercase() }
        }
        _version.value++
    }

    fun setOcrScript(script: String) {
        prefs.edit().putString("ocr_script", script).apply()
        _ocrScript.value = script
        Analytics.event("ocr_language_set", "script" to script)
        viewModelScope.launch { runCatching { Ocr.prefetch(getApplication(), script) } }
    }

    private val _analyticsOn = MutableStateFlow(prefs.getBoolean("analytics", true))
    val analyticsOn = _analyticsOn.asStateFlow()

    fun setAnalytics(on: Boolean) {
        prefs.edit().putBoolean("analytics", on).apply()
        _analyticsOn.value = on
        Analytics.setEnabled(on)
    }

    fun resetOnboarding() = prefs.edit().putBoolean("onboarded", false).apply()

    fun saveScan(pdf: Uri?, pages: List<Uri>, onSaved: (ScanDoc) -> Unit) = viewModelScope.launch {
        val doc = withContext(Dispatchers.IO) { store.save(pdf, pages) }
        Analytics.event("scan_document", "pages" to pages.size)
        refresh()
        onSaved(doc)
        indexInBackground(doc)
    }

    /** OCR new/changed docs quietly so search finds words inside them. */
    private fun indexInBackground(doc: ScanDoc) = viewModelScope.launch {
        runCatching { extractText(doc) }
        refresh()
    }

    fun appendPages(doc: ScanDoc, pages: List<Uri>) = viewModelScope.launch {
        withContext(Dispatchers.IO) { store.appendPages(doc, pages) }
        Analytics.event("add_pages", "pages" to pages.size)
        refresh(); indexInBackground(doc)
    }

    fun rotatePage(doc: ScanDoc, page: File) = viewModelScope.launch {
        withContext(Dispatchers.IO) { store.rotatePage(doc, page) }
        Analytics.event("rotate_page")
        refresh()
    }

    fun saveIdCard(pages: List<Uri>, onSaved: (ScanDoc) -> Unit) = viewModelScope.launch {
        val doc = withContext(Dispatchers.IO) { store.createIdCard(pages) }
        Analytics.event("scan_id_card", "sides" to pages.size)
        refresh(); onSaved(doc)
    }

    suspend fun smallPdf(doc: ScanDoc): File = withContext(Dispatchers.IO) { store.smallPdf(doc) }

    /** Copy the PDF to a place the user picked (e.g. Downloads) via the system picker. */
    suspend fun exportPdf(doc: ScanDoc, uri: Uri) = withContext(Dispatchers.IO) {
        getApplication<Application>().contentResolver.openOutputStream(uri)!!.use { out -> doc.pdf.inputStream().use { it.copyTo(out) } }
        Analytics.event("save_pdf_to_phone")
    }

    fun doc(id: String) = _docs.value.firstOrNull { it.id == id } ?: store.get(id)

    fun rename(doc: ScanDoc, title: String) = viewModelScope.launch {
        withContext(Dispatchers.IO) { store.rename(doc, title) }; refresh()
    }

    fun delete(doc: ScanDoc) = viewModelScope.launch {
        withContext(Dispatchers.IO) { store.delete(doc) }; refresh()
    }

    fun deleteMany(docs: List<ScanDoc>) = viewModelScope.launch {
        withContext(Dispatchers.IO) { docs.forEach(store::delete) }; refresh()
    }

    fun merge(docs: List<ScanDoc>, onDone: (ScanDoc) -> Unit) = viewModelScope.launch {
        val merged = withContext(Dispatchers.IO) { store.merge(docs) }
        Analytics.event("merge_documents", "count" to docs.size)
        refresh(); onDone(merged); indexInBackground(merged)
    }

    fun setPages(doc: ScanDoc, ordered: List<File>, onDone: () -> Unit) = viewModelScope.launch {
        withContext(Dispatchers.IO) { store.setPages(doc, ordered) }
        Analytics.event("edit_pages", "pages" to ordered.size)
        refresh(); onDone(); indexInBackground(doc)
    }

    fun extractPages(doc: ScanDoc, pages: List<File>, onDone: (ScanDoc) -> Unit) = viewModelScope.launch {
        val created = withContext(Dispatchers.IO) {
            store.createFromPages(getApplication<Application>().getString(R.string.extracted_title, doc.title), pages)
        }
        Analytics.event("extract_pages", "pages" to pages.size)
        refresh(); onDone(created); indexInBackground(created)
    }

    suspend fun extractText(doc: ScanDoc): String =
        withContext(Dispatchers.Default) { Ocr.extract(getApplication(), doc, _ocrScript.value) }

    // ---- premium tools, free ----
    suspend fun lockedPdf(doc: ScanDoc, password: String): File = withContext(Dispatchers.IO) {
        store.lockedPdf(doc, password).also { Analytics.event("protect_pdf", "pages" to doc.pages.size, "action" to "share") }
    }

    suspend fun saveLockedPdf(doc: ScanDoc, password: String, uri: Uri) = withContext(Dispatchers.IO) {
        getApplication<Application>().contentResolver.openOutputStream(uri)!!.use { store.writeLockedPdf(doc, password, it) }
        Analytics.event("protect_pdf", "pages" to doc.pages.size, "action" to "save")
    }

    suspend fun wordFile(doc: ScanDoc, text: String, source: String): File = withContext(Dispatchers.IO) {
        store.wordFile(doc, text).also { Analytics.event("export_word", "pages" to doc.pages.size, "source" to source) }
    }

    /** Puts [overlay] on [pages]. [kind] is "text" or a [MarkKind] key, for analytics only. */
    suspend fun stamp(doc: ScanDoc, pages: List<File>, overlay: android.graphics.Bitmap, fx: Float, fy: Float, fw: Float, kind: String) {
        withContext(Dispatchers.IO) { store.stampPages(doc, pages, overlay, fx, fy, fw) }
        when (kind) {
            "text" -> Analytics.event("add_text")
            MarkKind.SIGNATURE.key -> Analytics.event("sign_page", "pages" to pages.size)
            else -> Analytics.event("add_mark", "kind" to kind, "pages" to pages.size)
        }
        refresh()
    }

    suspend fun watermark(doc: ScanDoc, mark: Watermark): ScanDoc {
        val title = getApplication<Application>().getString(R.string.watermarked_title, doc.title)
        val created = withContext(Dispatchers.IO) { store.watermarkCopy(doc, mark, title) }
        Analytics.event("watermark", "pages" to doc.pages.size, "repeat" to mark.repeat, "slanted" to mark.slanted)
        refresh(); indexInBackground(created)
        return created
    }

    /** Opens a PDF from the file picker or another app as a new document. */
    suspend fun importPdf(uri: Uri, source: String): org.kagaz.scanner.data.PdfImport {
        val app = getApplication<Application>()
        val created = withContext(Dispatchers.IO) {
            val name = runCatching {
                app.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull()
            store.importPdf(uri, name)
        }
        Analytics.event("open_pdf", "pages" to created.doc.pages.size, "source" to source, "cut" to created.cut)
        refresh(); indexInBackground(created.doc)
        return created
    }

    /** Set when a document should open straight on its sign tools (after "Sign a PDF"). */
    var signOnOpen: String? = null

    // ---- saved signature, initials and stamp ----
    private val marks = MarkStore(app.filesDir)
    private val _savedMarks = MutableStateFlow(MarkKind.entries.filter { marks.has(it) }.toSet())
    val savedMarks = _savedMarks.asStateFlow()

    fun mark(kind: MarkKind): android.graphics.Bitmap? = marks.load(kind)
    fun markFile(kind: MarkKind): File = marks.file(kind)

    suspend fun saveMark(kind: MarkKind, bmp: android.graphics.Bitmap, source: String) {
        withContext(Dispatchers.IO) { marks.save(kind, bmp) }
        _savedMarks.value = _savedMarks.value + kind
        Analytics.event("save_mark", "kind" to kind.key, "source" to source)
        _version.value++
    }

    fun deleteMark(kind: MarkKind) {
        marks.delete(kind)
        _savedMarks.value = _savedMarks.value - kind
        Analytics.event("delete_mark", "kind" to kind.key)
    }

    suspend fun saveImagesToGallery(doc: ScanDoc): Int = withContext(Dispatchers.IO) {
        store.saveImagesToGallery(doc).also { Analytics.event("save_images", "pages" to it) }
    }

    // ---- backup ----
    suspend fun backup(uri: Uri) = withContext(Dispatchers.IO) {
        getApplication<Application>().contentResolver.openOutputStream(uri)!!.use { store.exportZip(it, qr.exportJson()) }
        Analytics.event("backup_created", "documents" to _docs.value.size)
    }

    suspend fun restore(uri: Uri): Int {
        val added = withContext(Dispatchers.IO) {
            val (n, qrJson) = getApplication<Application>().contentResolver.openInputStream(uri)!!.use { store.importZip(it) }
            qrJson?.let { qr.importJson(it) }
            n
        }
        Analytics.event("backup_restored", "documents" to added)
        refresh()
        return added
    }

    // ---- QR ----
    fun addQr(entry: QrEntry) = viewModelScope.launch {
        Analytics.event("scan_code", "kind" to entry.kind)
        withContext(Dispatchers.IO) { qr.add(entry) }; refresh()
    }

    fun removeQr(entry: QrEntry) = viewModelScope.launch {
        withContext(Dispatchers.IO) { qr.remove(entry) }; refresh()
    }

    fun clearQr() = viewModelScope.launch {
        withContext(Dispatchers.IO) { qr.clear() }; refresh()
    }
}

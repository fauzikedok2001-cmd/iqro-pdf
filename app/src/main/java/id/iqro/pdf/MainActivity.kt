package id.iqro.pdf

import android.app.Activity
import android.app.AlertDialog
import android.content.Configuration
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.text.InputType
import android.text.TextUtils
import android.util.LruCache
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private val exec = Executors.newSingleThreadExecutor()

    // Hanya disentuh dari thread exec.
    private var renderer: PdfRenderer? = null
    private var pfd: ParcelFileDescriptor? = null

    // Hanya disentuh dari thread UI.
    private var sizes: List<Pair<Int, Int>> = emptyList()
    private var gen = 0
    private var zoom = 1f
    private var night = false
    private var docKey = ""

    private lateinit var prefs: SharedPreferences
    private lateinit var cache: LruCache<String, Bitmap>

    private lateinit var nameView: TextView
    private lateinit var zoomView: ZoomScroll
    private lateinit var list: ListView
    private lateinit var stage: FrameLayout
    private lateinit var empty: LinearLayout
    private lateinit var indicator: TextView

    private val adapter = PageAdapter()

    private val invert = ColorMatrixColorFilter(
        ColorMatrix(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    )

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun screenW() = resources.displayMetrics.widthPixels
    private fun pageWidthPx() = (screenW() * zoom).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("iqro", MODE_PRIVATE)
        night = prefs.getBoolean("night", false)

        val maxKb = (Runtime.getRuntime().maxMemory() / 1024 / 6).toInt()
        cache = object : LruCache<String, Bitmap>(maxKb) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
        }

        window.statusBarColor = GREEN_DARK
        buildUi()
        applyNight()
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (sizes.isNotEmpty()) {
            applyWidth()
            adapter.notifyDataSetChanged()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        exec.execute { closeCurrent() }
        exec.shutdown()
    }

    // ---------------------------------------------------------------- UI

    private fun buildUi() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(GREEN)
            setPadding(dp(16), 0, dp(4), 0)
        }
        nameView = TextView(this).apply {
            text = getString(R.string.app_name)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        toolbar.addView(nameView, LinearLayout.LayoutParams(0, dp(56), 1f))
        toolbar.addView(action("\u2212", "Perkecil") { setZoom(zoom - 0.5f) })
        toolbar.addView(action("+", "Perbesar") { setZoom(zoom + 0.5f) })
        toolbar.addView(action("\u25D0", "Mode malam") {
            night = !night
            prefs.edit().putBoolean("night", night).apply()
            applyNight()
        })
        toolbar.addView(action("Buka", "Buka file PDF") { pickFile() })
        col.addView(toolbar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        stage = FrameLayout(this)

        list = ListView(this).apply {
            divider = ColorDrawable(Color.TRANSPARENT)
            dividerHeight = dp(8)
            selector = ColorDrawable(Color.TRANSPARENT)
            cacheColorHint = Color.TRANSPARENT
            clipToPadding = false
            setPadding(0, dp(8), 0, dp(72))
            adapter = this@MainActivity.adapter
            setOnScrollListener(object : AbsListView.OnScrollListener {
                override fun onScroll(v: AbsListView, first: Int, visible: Int, total: Int) {
                    if (sizes.isNotEmpty()) updateIndicator(currentPage())
                }

                override fun onScrollStateChanged(v: AbsListView, state: Int) {
                    if (state == AbsListView.OnScrollListener.SCROLL_STATE_IDLE && sizes.isNotEmpty()) {
                        prefs.edit().putInt("p:$docKey", currentPage()).apply()
                    }
                }
            })
        }
        zoomView = ZoomScroll(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            pinchEndListener = { f, x -> setZoom(zoom * f, x) }
            doubleTapListener = { x -> setZoom(if (zoom > 1.01f) 1f else 2.5f, x) }
        }
        zoomView.addView(list, FrameLayout.LayoutParams(screenW(), ViewGroup.LayoutParams.MATCH_PARENT))
        stage.addView(zoomView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        indicator = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(0xCC17201E.toInt())
            }
            visibility = View.GONE
            setOnClickListener { jumpDialog() }
        }
        stage.addView(
            indicator,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(20)
            }
        )

        empty = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(32), dp(32), dp(32), dp(32))
        }
        empty.addView(TextView(this).apply {
            text = getString(R.string.app_name)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(GREEN)
            gravity = Gravity.CENTER
        })
        empty.addView(TextView(this).apply {
            text = getString(R.string.empty_hint)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(0xFF55655F.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, dp(24))
        })
        empty.addView(Button(this).apply {
            text = getString(R.string.pick_pdf)
            setOnClickListener { pickFile() }
        })
        stage.addView(empty, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        col.addView(stage, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(col)
    }

    private fun action(label: String, desc: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            contentDescription = desc
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (label.length > 1) 15f else 22f)
            gravity = Gravity.CENTER
            minWidth = dp(48)
            setPadding(dp(8), 0, dp(8), 0)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(56))
            setOnClickListener { onClick() }
        }

    private fun applyNight() {
        stage.setBackgroundColor(if (night) 0xFF0C100F.toInt() else 0xFFDDE4E1.toInt())
        empty.setBackgroundColor(if (night) 0xFF0C100F.toInt() else 0xFFDDE4E1.toInt())
        adapter.notifyDataSetChanged()
    }

    private fun applyWidth() {
        list.layoutParams = FrameLayout.LayoutParams(pageWidthPx(), ViewGroup.LayoutParams.MATCH_PARENT)
    }

    private fun setZoom(z: Float, focusX: Float = screenW() / 2f) {
        if (sizes.isEmpty()) return
        val nz = z.coerceIn(1f, 4f)
        if (nz == zoom) return
        val ratio = nz / zoom
        val pos = list.firstVisiblePosition
        val top = list.getChildAt(0)?.top ?: 0
        val sx = zoomView.scrollX
        zoom = nz
        applyWidth()
        adapter.notifyDataSetChanged()
        list.setSelectionFromTop(pos, (top * ratio).toInt())
        zoomView.post { zoomView.scrollTo(((sx + focusX) * ratio - focusX).toInt().coerceAtLeast(0), 0) }
    }

    private fun currentPage(): Int {
        val first = list.firstVisiblePosition
        val c = list.getChildAt(0)
        val p = if (c != null && c.bottom < list.height * 0.35f && first + 1 < sizes.size) first + 1 else first
        return p.coerceIn(0, (sizes.size - 1).coerceAtLeast(0))
    }

    private fun updateIndicator(page: Int) {
        indicator.text = "${page + 1} / ${sizes.size}"
    }

    private fun jumpDialog() {
        if (sizes.isEmpty()) return
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "1 - ${sizes.size}"
            setPadding(dp(24), dp(16), dp(24), dp(16))
        }
        AlertDialog.Builder(this)
            .setTitle("Pergi ke halaman")
            .setView(input)
            .setPositiveButton("Pergi") { _, _ ->
                val n = input.text.toString().toIntOrNull()
                if (n != null) {
                    val p = (n - 1).coerceIn(0, sizes.size - 1)
                    list.setSelection(p)
                    updateIndicator(p)
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    // ---------------------------------------------------------- Membuka file

    private fun pickFile() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/pdf"
        }
        startActivityForResult(i, REQ_PICK)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PICK && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: Exception) {
                // Tidak semua penyedia file mendukung izin permanen; tidak apa-apa.
            }
            openUri(uri)
        }
    }

    private fun handleIntent(i: Intent?) {
        val uri = i?.data ?: return
        if (i.action == Intent.ACTION_VIEW) openUri(uri)
    }

    private fun displayName(uri: Uri): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getString(0)
                    if (!n.isNullOrBlank()) return n
                }
            }
        } catch (e: Exception) {
        }
        return uri.lastPathSegment ?: getString(R.string.app_name)
    }

    private fun openUri(uri: Uri) {
        val myGen = ++gen
        sizes = emptyList()
        cache.evictAll()
        adapter.notifyDataSetChanged()
        val name = displayName(uri)
        docKey = uri.toString()
        toast("Membuka $name")

        exec.execute {
            if (myGen != gen) return@execute
            closeCurrent()
            var fd: ParcelFileDescriptor? = null
            try {
                fd = contentResolver.openFileDescriptor(uri, "r") ?: throw IllegalStateException("fd null")
                val r = PdfRenderer(fd)
                val pages = ArrayList<Pair<Int, Int>>(r.pageCount)
                for (i in 0 until r.pageCount) {
                    val p = r.openPage(i)
                    try {
                        pages.add(p.width.coerceAtLeast(1) to p.height.coerceAtLeast(1))
                    } finally {
                        p.close()
                    }
                }
                pfd = fd
                renderer = r
                runOnUiThread {
                    if (myGen != gen) return@runOnUiThread
                    showDoc(name, pages)
                }
            } catch (e: SecurityException) {
                try { fd?.close() } catch (x: Exception) {}
                runOnUiThread { toast("PDF ini dikunci kata sandi. Belum didukung.") }
            } catch (e: Throwable) {
                try { fd?.close() } catch (x: Exception) {}
                runOnUiThread { toast("File tidak bisa dibuka. Pastikan file ini PDF yang valid.") }
            }
        }
    }

    private fun showDoc(name: String, pages: List<Pair<Int, Int>>) {
        if (pages.isEmpty()) {
            toast("PDF ini tidak punya halaman.")
            return
        }
        sizes = pages
        zoom = 1f
        applyWidth()
        zoomView.scrollTo(0, 0)
        empty.visibility = View.GONE
        indicator.visibility = View.VISIBLE
        nameView.text = name
        adapter.notifyDataSetChanged()
        val saved = prefs.getInt("p:$docKey", 0).coerceIn(0, pages.size - 1)
        list.setSelection(saved)
        updateIndicator(saved)
        if (saved > 0) toast("Lanjut dari halaman ${saved + 1}")
    }

    private fun closeCurrent() {
        try { renderer?.close() } catch (e: Exception) {}
        try { pfd?.close() } catch (e: Exception) {}
        renderer = null
        pfd = null
    }

    // ------------------------------------------------------------- Render

    private fun requestPage(pos: Int, w: Int, iv: ImageView) {
        val myGen = gen
        val rw = minOf(w, MAX_RENDER_W)
        val key = "$pos@$rw"
        exec.execute {
            if (myGen != gen || iv.tag != pos) return@execute
            val cached = cache.get(key)
            if (cached != null) {
                runOnUiThread { if (myGen == gen && iv.tag == pos) iv.setImageBitmap(cached) }
                return@execute
            }
            val r = renderer ?: return@execute
            try {
                val page = r.openPage(pos)
                try {
                    val rh = (rw.toLong() * page.height / page.width.coerceAtLeast(1)).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    cache.put(key, bmp)
                    runOnUiThread { if (myGen == gen && iv.tag == pos) iv.setImageBitmap(bmp) }
                } finally {
                    page.close()
                }
            } catch (e: OutOfMemoryError) {
                cache.evictAll()
            } catch (e: Throwable) {
                // Halaman gagal digambar; biarkan kosong.
            }
        }
    }

    private inner class PageAdapter : BaseAdapter() {
        override fun getCount(): Int = sizes.size
        override fun getItem(position: Int): Any = position
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val iv = (convertView as? ImageView) ?: ImageView(this@MainActivity).apply {
                scaleType = ImageView.ScaleType.FIT_XY
            }
            val w = pageWidthPx()
            val (pw, ph) = sizes[position]
            val h = (w.toLong() * ph / pw).toInt().coerceAtLeast(1)
            iv.layoutParams = AbsListView.LayoutParams(w, h)
            iv.tag = position
            iv.colorFilter = if (night) invert else null
            val rw = minOf(w, MAX_RENDER_W)
            val bmp = cache.get("$position@$rw")
            if (bmp != null) {
                iv.setImageBitmap(bmp)
            } else {
                iv.setImageDrawable(ColorDrawable(Color.WHITE))
                requestPage(position, w, iv)
            }
            return iv
        }
    }

    companion object {
        private const val REQ_PICK = 1
        private const val MAX_RENDER_W = 2600
        private const val GREEN = 0xFF0E6B5B.toInt()
        private const val GREEN_DARK = 0xFF084A3F.toInt()
    }
}

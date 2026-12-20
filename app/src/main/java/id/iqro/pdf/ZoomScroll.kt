package id.iqro.pdf

import android.content.Context
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.HorizontalScrollView

/**
 * Pembungkus gulir mendatar yang mengenali cubit (pinch) dan ketuk dua kali.
 * Gulir menurun ditangani ListView di dalamnya.
 */
class ZoomScroll(context: Context) : HorizontalScrollView(context) {

    /** Dipanggil saat cubit selesai: (faktor skala, titik fokus X). */
    var pinchEndListener: ((Float, Float) -> Unit)? = null

    /** Dipanggil saat ketuk dua kali: titik X. */
    var doubleTapListener: ((Float) -> Unit)? = null

    private var pinch = 1f
    private var pinching = false

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                pinch = 1f
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                pinch = (pinch * detector.scaleFactor).coerceIn(0.5f, 4f)
                val c = getChildAt(0) ?: return true
                c.pivotX = scrollX + detector.focusX
                c.pivotY = detector.focusY
                c.scaleX = pinch
                c.scaleY = pinch
                return true
            }

            override fun onScaleEnd(detector: ScaleGestureDetector) {
                val c = getChildAt(0)
                c?.scaleX = 1f
                c?.scaleY = 1f
                val f = pinch
                pinch = 1f
                pinchEndListener?.invoke(f, detector.focusX)
            }
        }
    )

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDoubleTap(e: MotionEvent): Boolean {
                doubleTapListener?.invoke(e.x)
                return true
            }
        }
    )

    init {
        scaleDetector.isQuickScaleEnabled = false
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(ev)
        gestureDetector.onTouchEvent(ev)

        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            pinching = false
        }
        if (!pinching && ev.pointerCount > 1) {
            // Dua jari: batalkan sentuhan anak (ListView) lalu ambil alih.
            pinching = true
            val cancel = MotionEvent.obtain(ev)
            cancel.action = MotionEvent.ACTION_CANCEL
            super.dispatchTouchEvent(cancel)
            cancel.recycle()
        }
        if (pinching) return true
        return super.dispatchTouchEvent(ev)
    }
}

package com.personal.myclicker

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.hypot
import kotlin.random.Random

class AutoClickService : AccessibilityService() {

    companion object {
        var instance: AutoClickService? = null
        private const val MAX_TARGETS = 10
        private const val MIN_SIZE_DP = 24
        private const val MAX_SIZE_DP = 72
        private const val DEFAULT_SIZE_DP = 44
    }

    private lateinit var windowManager: WindowManager
    private var controlBar: View? = null
    private var btnStart: Button? = null
    private val targets = mutableListOf<TargetPoint>()

    private val handler = Handler(Looper.getMainLooper())
    private var isRunning = false
    private var currentIndex = 0
    var useJitter = true
    private var targetSizeDp = DEFAULT_SIZE_DP

    data class TargetPoint(
        val view: TextView,
        val params: WindowManager.LayoutParams,
        var delayAfterMs: Long = 300L
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val prefs = getSharedPreferences("myclicker_prefs", MODE_PRIVATE)
        useJitter = prefs.getBoolean("use_jitter", true)
        targetSizeDp = prefs.getInt("target_size_dp", DEFAULT_SIZE_DP)
            .coerceIn(MIN_SIZE_DP, MAX_SIZE_DP)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() { stopClicking() }

    fun isOverlayVisible(): Boolean = controlBar != null

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).toInt().coerceAtLeast(36)
    }

    fun updateTargetSizeDp(newDp: Int) {
        val clampedDp = newDp.coerceIn(MIN_SIZE_DP, MAX_SIZE_DP)
        targetSizeDp = clampedDp
        getSharedPreferences("myclicker_prefs", MODE_PRIVATE)
            .edit()
            .putInt("target_size_dp", clampedDp)
            .apply()

        val newSizePx = dpToPx(clampedDp)
        val newTextSize = (clampedDp * 0.36f).coerceIn(10f, 24f)

        targets.forEach { t ->
            val oldSizePx = t.params.width
            val delta = (oldSizePx - newSizePx) / 2
            t.params.x += delta
            t.params.y += delta
            t.params.width = newSizePx
            t.params.height = newSizePx
            t.view.textSize = newTextSize
            windowManager.updateViewLayout(t.view, t.params)
        }
        saveTargets()
    }

    @SuppressLint("ClickableViewAccessibility")
    fun showOverlay() {
        if (controlBar != null) return

        val barLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 20, 16, 20)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E61E1E1E"))
                cornerRadius = 28f
                setStroke(2, Color.parseColor("#444444"))
            }
        }

        btnStart = Button(this).apply {
            text = "▶"
            textSize = 18f
            setTextColor(Color.parseColor("#66BB6A"))
            setBackgroundColor(Color.TRANSPARENT)
            minimumWidth = 0
            minWidth = 110
            setOnClickListener {
                if (isRunning) {
                    stopClicking()
                } else {
                    if (targets.isEmpty()) {
                        Toast.makeText(this@AutoClickService, "+ 버튼으로 포인트를 추가하세요.", Toast.LENGTH_SHORT).show()
                        return@setOnClickListener
                    }
                    startClicking()
                }
            }
        }

        val btnAdd = Button(this).apply {
            text = "+"
            textSize = 20f
            setTextColor(Color.parseColor("#26C6DA"))
            setBackgroundColor(Color.TRANSPARENT)
            minimumWidth = 0
            minWidth = 110
            setOnClickListener {
                if (targets.size >= MAX_TARGETS) {
                    Toast.makeText(this@AutoClickService, "최대 10개까지만 추가할 수 있습니다.", Toast.LENGTH_SHORT).show()
                } else {
                    addTargetPoint(300 + (targets.size * 45), 700 + (targets.size * 45), 300L)
                    saveTargets()
                }
            }
        }

        val btnRemove = Button(this).apply {
            text = "−"
            textSize = 20f
            setTextColor(Color.LTGRAY)
            setBackgroundColor(Color.TRANSPARENT)
            minimumWidth = 0
            minWidth = 110
            setOnClickListener {
                removeLastTarget()
                saveTargets()
            }
        }

        val btnSize = Button(this).apply {
            text = "⚙"
            textSize = 18f
            setTextColor(Color.parseColor("#FFD54F"))
            setBackgroundColor(Color.TRANSPARENT)
            minimumWidth = 0
            minWidth = 110
            setOnClickListener { showSizeDialog() }
        }

        val btnClose = Button(this).apply {
            text = "✕"
            textSize = 15f
            setTextColor(Color.parseColor("#EF5350"))
            setBackgroundColor(Color.TRANSPARENT)
            minimumWidth = 0
            minWidth = 110
            setOnClickListener { hideOverlay() }
        }

        barLayout.addView(btnStart)
        barLayout.addView(btnAdd)
        barLayout.addView(btnRemove)
        barLayout.addView(btnSize)
        barLayout.addView(btnClose)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 350
        }

        makeDraggable(barLayout, params, onTap = null, onDragEnd = null)
        windowManager.addView(barLayout, params)
        controlBar = barLayout

        loadTargets()
    }

    private fun showSizeDialog() {
        if (isRunning) {
            Toast.makeText(this, "정지(■) 후 크기를 조절해주세요.", Toast.LENGTH_SHORT).show()
            return
        }

        val label = TextView(this).apply {
            text = "현재 크기: ${targetSizeDp}dp (24 ~ 72dp)"
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(0, 0, 0, 24)
        }

        val seekBar = SeekBar(this).apply {
            max = MAX_SIZE_DP - MIN_SIZE_DP
            progress = targetSizeDp - MIN_SIZE_DP
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    val newDp = MIN_SIZE_DP + progress
                    label.text = "현재 크기: ${newDp}dp (24 ~ 72dp)"
                    updateTargetSizeDp(newDp)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(60, 36, 60, 24)
            addView(label)
            addView(seekBar)
        }

        val dialog = AlertDialog.Builder(ContextThemeWrapper(this, android.R.style.Theme_DeviceDefault_Dialog_Alert))
            .setTitle("동그라미 크기 조절")
            .setView(container)
            .setPositiveButton("완료", null)
            .create()

        dialog.window?.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        dialog.show()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addTargetPoint(startX: Int, startY: Int, delayMs: Long) {
        val number = targets.size + 1
        val sizePx = dpToPx(targetSizeDp)

        val circle = TextView(this).apply {
            text = number.toString()
            textSize = (targetSizeDp * 0.36f).coerceIn(10f, 24f)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#9900ACC1"))
                setStroke(4, Color.WHITE)
            }
        }

        val params = WindowManager.LayoutParams(
            sizePx, sizePx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = startX
            y = startY
        }

        val target = TargetPoint(circle, params, delayMs)

        makeDraggable(
            view = circle,
            params = params,
            onTap = { showDelayDialog(number, target) },
            onDragEnd = { saveTargets() }
        )

        windowManager.addView(circle, params)
        targets.add(target)
    }

    private fun showDelayDialog(number: Int, target: TargetPoint) {
        if (isRunning) return

        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(target.delayAfterMs.toString())
            setSelection(text.length)
            setTextColor(Color.WHITE)
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(60, 24, 60, 12)
            addView(input)
        }

        val dialog = AlertDialog.Builder(ContextThemeWrapper(this, android.R.style.Theme_DeviceDefault_Dialog_Alert))
            .setTitle("${number}번 클릭 후 대기시간 (ms)")
            .setMessage("1000ms = 1초입니다. 다음 번호로 넘어가기 전 대기시간을 입력하세요.")
            .setView(container)
            .setPositiveButton("저장") { _, _ ->
                val value = input.text.toString().toLongOrNull()
                if (value != null && value >= 50L) {
                    target.delayAfterMs = value
                    saveTargets()
                    Toast.makeText(this, "${number}번 딜레이: ${value}ms 저장됨", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "최소 50ms 이상으로 입력해주세요.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("취소", null)
            .create()

        dialog.window?.setType(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY)
        dialog.show()
    }

    private fun removeLastTarget() {
        if (isRunning) stopClicking()
        if (targets.isNotEmpty()) {
            val last = targets.removeAt(targets.lastIndex)
            windowManager.removeView(last.view)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun makeDraggable(
        view: View,
        params: WindowManager.LayoutParams,
        onTap: (() -> Unit)?,
        onDragEnd: (() -> Unit)?
    ) {
        var initX = 0; var initY = 0
        var touchX = 0f; var touchY = 0f
        var moved = false

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x; initY = params.y
                    touchX = event.rawX; touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - touchX
                    val dy = event.rawY - touchY
                    if (hypot(dx.toDouble(), dy.toDouble()) > 15) {
                        moved = true
                    }
                    params.x = initX + dx.toInt()
                    params.y = initY + dy.toInt()
                    windowManager.updateViewLayout(view, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        onTap?.invoke()
                    } else {
                        onDragEnd?.invoke()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun startClicking() {
        isRunning = true
        currentIndex = 0
        btnStart?.text = "■"
        btnStart?.setTextColor(Color.parseColor("#FF7043"))
        setTargetsTouchable(false)
        scheduleNextClick()
    }

    private fun stopClicking() {
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        btnStart?.text = "▶"
        btnStart?.setTextColor(Color.parseColor("#66BB6A"))
        setTargetsTouchable(true)
    }

    private fun setTargetsTouchable(touchable: Boolean) {
        targets.forEach { t ->
            t.params.flags = if (touchable) {
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            } else {
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            }
            windowManager.updateViewLayout(t.view, t.params)
        }
    }

    private fun scheduleNextClick() {
        if (!isRunning || targets.isEmpty()) return

        val target = targets[currentIndex]
        val centerX = target.params.x + (target.params.width / 2f)
        val centerY = target.params.y + (target.params.height / 2f)

        performClick(centerX, centerY)

        val jitter = if (useJitter) Random.nextLong(-25L, 26L) else 0L
        val nextDelay = (target.delayAfterMs + jitter).coerceAtLeast(50L)

        currentIndex = (currentIndex + 1) % targets.size
        handler.postDelayed({ scheduleNextClick() }, nextDelay)
    }

    private fun performClick(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 45))
            .build()
        dispatchGesture(gesture, null, null)
    }

    private fun saveTargets() {
        val arr = JSONArray()
        targets.forEach { t ->
            arr.put(JSONObject().apply {
                put("x", t.params.x)
                put("y", t.params.y)
                put("delay", t.delayAfterMs)
            })
        }
        getSharedPreferences("myclicker_prefs", MODE_PRIVATE)
            .edit()
            .putString("saved_targets", arr.toString())
            .apply()
    }

    private fun loadTargets() {
        val raw = getSharedPreferences("myclicker_prefs", MODE_PRIVATE)
            .getString("saved_targets", null) ?: return
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length().coerceAtMost(MAX_TARGETS)) {
                val obj = arr.getJSONObject(i)
                addTargetPoint(obj.getInt("x"), obj.getInt("y"), obj.getLong("delay"))
            }
        } catch (_: Exception) {}
    }

    fun hideOverlay() {
        stopClicking()
        controlBar?.let { windowManager.removeView(it) }
        controlBar = null
        targets.forEach { windowManager.removeView(it.view) }
        targets.clear()
    }

    override fun onDestroy() {
        hideOverlay()
        instance = null
        super.onDestroy()
    }
}

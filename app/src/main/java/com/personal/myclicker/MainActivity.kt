package com.personal.myclicker

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private lateinit var toggleBtn: Button
    private lateinit var jitterSwitch: Switch
    private lateinit var sizeLabel: TextView
    private lateinit var sizeSeekBar: SeekBar
    private lateinit var sizePreviewCircle: TextView

    companion object {
        const val MIN_SIZE_DP = 24
        const val MAX_SIZE_DP = 72
        const val DEFAULT_SIZE_DP = 44
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#121212"))
            isFillViewport = true
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(64, 100, 64, 80)
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val title = TextView(this).apply {
            text = "MyClicker"
            textSize = 28f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }

        val subtitle = TextView(this).apply {
            text = "광고 없는 개인용 오토 클리커 (최대 10포인트)"
            textSize = 14f
            setTextColor(Color.parseColor("#AAAAAA"))
            setPadding(0, 12, 0, 48)
            gravity = Gravity.CENTER
        }

        statusText = TextView(this).apply {
            textSize = 15f
            setPadding(0, 0, 0, 36)
            gravity = Gravity.CENTER
        }

        val permBtn = createStyledButton("1. 접근성 권한 설정 열기", "#2C2C2C").apply {
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        toggleBtn = createStyledButton("2. 클리커 컨트롤 바 켜기", "#00ACC1").apply {
            setOnClickListener {
                val service = AutoClickService.instance
                if (service == null) {
                    Toast.makeText(this@MainActivity, "먼저 '접근성 권한'에서 MyClicker를 켜주세요.", Toast.LENGTH_LONG).show()
                } else {
                    if (service.isOverlayVisible()) {
                        service.hideOverlay()
                    } else {
                        service.showOverlay()
                    }
                    updateUI()
                }
            }
        }

        val prefs = getSharedPreferences("myclicker_prefs", MODE_PRIVATE)
        val savedSizeDp = prefs.getInt("target_size_dp", DEFAULT_SIZE_DP)
            .coerceIn(MIN_SIZE_DP, MAX_SIZE_DP)

        // 동그라미 크기 조절 카드
        val sizeCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 32, 36, 32)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E1E1E"))
                cornerRadius = 24f
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 36
            }
        }

        sizeLabel = TextView(this).apply {
            text = "동그라미 크기: ${savedSizeDp}dp"
            textSize = 15f
            setTextColor(Color.WHITE)
        }

        val previewHolder = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(MAX_SIZE_DP + 16)
            ).apply {
                topMargin = 16
                bottomMargin = 16
            }
        }

        sizePreviewCircle = TextView(this).apply {
            text = "1"
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#9900ACC1"))
                setStroke(4, Color.WHITE)
            }
        }
        previewHolder.addView(sizePreviewCircle)
        updatePreviewCircle(savedSizeDp)

        sizeSeekBar = SeekBar(this).apply {
            max = MAX_SIZE_DP - MIN_SIZE_DP
            progress = savedSizeDp - MIN_SIZE_DP
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val newDp = MIN_SIZE_DP + progress
                    sizeLabel.text = "동그라미 크기: ${newDp}dp"
                    updatePreviewCircle(newDp)
                    prefs.edit().putInt("target_size_dp", newDp).apply()
                    AutoClickService.instance?.updateTargetSizeDp(newDp)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }

        sizeCard.addView(sizeLabel)
        sizeCard.addView(previewHolder)
        sizeCard.addView(sizeSeekBar)

        jitterSwitch = Switch(this).apply {
            text = "랜덤 딜레이 오차 (±25ms) 적용  "
            setTextColor(Color.WHITE)
            textSize = 15f
            isChecked = prefs.getBoolean("use_jitter", true)
            setPadding(0, 44, 0, 32)
            setOnCheckedChangeListener { _, isChecked ->
                prefs.edit().putBoolean("use_jitter", isChecked).apply()
                AutoClickService.instance?.useJitter = isChecked
            }
        }

        val guide = TextView(this).apply {
            text = """
                [사용 방법]
                • + 버튼: 클릭 포인트 추가 (최대 10개)
                • − 버튼: 마지막 포인트 삭제
                • ⚙ 버튼: 코레일 화면 위에서 바로 동그라미 크기 조절
                • 원(1~10) 드래그: 원하는 위치로 이동
                • 원(1~10) 짧게 탭: 다음 번호까지 대기시간(ms) 수정
                • ▶ / ■ 버튼: 반복 클릭 시작 / 정지
                • 위치, 딜레이, 크기는 모두 자동 저장됩니다.
            """.trimIndent()
            textSize = 13f
            setTextColor(Color.parseColor("#CCCCCC"))
            setLineSpacing(10f, 1f)
            setPadding(32, 32, 32, 32)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E1E1E"))
                cornerRadius = 24f
            }
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(statusText)
        root.addView(permBtn)
        root.addView(Space(this).apply { minimumHeight = 24 })
        root.addView(toggleBtn)
        root.addView(sizeCard)
        root.addView(jitterSwitch)
        root.addView(guide)

        scroll.addView(root)
        setContentView(scroll)
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).toInt().coerceAtLeast(36)
    }

    private fun updatePreviewCircle(dp: Int) {
        val px = dpToPx(dp)
        sizePreviewCircle.layoutParams = FrameLayout.LayoutParams(px, px, Gravity.CENTER)
        sizePreviewCircle.textSize = (dp * 0.36f).coerceIn(10f, 24f)
    }

    private fun createStyledButton(label: String, hexColor: String): Button {
        return Button(this).apply {
            text = label
            textSize = 16f
            setTextColor(Color.WHITE)
            setPadding(40, 36, 40, 36)
            background = GradientDrawable().apply {
                setColor(Color.parseColor(hexColor))
                cornerRadius = 24f
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
    }

    override fun onResume() {
        super.onResume()
        val prefs = getSharedPreferences("myclicker_prefs", MODE_PRIVATE)
        val savedSizeDp = prefs.getInt("target_size_dp", DEFAULT_SIZE_DP)
            .coerceIn(MIN_SIZE_DP, MAX_SIZE_DP)
        sizeSeekBar.progress = savedSizeDp - MIN_SIZE_DP
        sizeLabel.text = "동그라미 크기: ${savedSizeDp}dp"
        updatePreviewCircle(savedSizeDp)
        updateUI()
    }

    private fun updateUI() {
        val service = AutoClickService.instance
        if (service == null) {
            statusText.text = "상태: 접근성 권한 꺼짐 (권한을 켜주세요)"
            statusText.setTextColor(Color.parseColor("#FF7043"))
            toggleBtn.text = "2. 클리커 컨트롤 바 켜기"
        } else {
            statusText.text = "상태: 접근성 권한 켜짐 (사용 가능)"
            statusText.setTextColor(Color.parseColor("#66BB6A"))
            toggleBtn.text = if (service.isOverlayVisible()) "클리커 컨트롤 바 끄기" else "2. 클리커 컨트롤 바 켜기"
        }
    }
}

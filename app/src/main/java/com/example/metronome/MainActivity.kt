package com.example.metronome

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.metronome.ui.MetronomeScreen
import com.example.metronome.ui.theme.MetronomeTheme

class MainActivity : ComponentActivity() {
    private lateinit var controller: MetronomeController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Activity 构造阶段尚未 attach，无法获取 applicationContext，需在 onCreate 中创建控制器
        controller = MetronomeController(applicationContext)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            MetronomeTheme {
                MetronomeScreen(controller = controller)
            }
        }
    }

    override fun onStop() {
        // 退到后台时立即落盘，避免进程在 onDestroy 之前被回收导致 BPM 丢失
        controller.persistNow()
        super.onStop()
    }

    override fun onDestroy() {
        if (::controller.isInitialized) {
            controller.release()
        }
        super.onDestroy()
    }
}

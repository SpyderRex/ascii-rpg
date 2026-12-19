package com.spyderrex.vespertine

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import com.spyderrex.vespertine.ui.App
import com.spyderrex.vespertine.ui.GameVM
import com.spyderrex.vespertine.ui.Mode
import com.spyderrex.vespertine.ui.VespertineTheme

class MainActivity : ComponentActivity() {
    private val vm: GameVM by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        com.spyderrex.vespertine.ui.CrashLog.install(applicationContext)
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            VespertineTheme {
                BackHandler(enabled = vm.mode != Mode.TITLE) {
                    when (vm.mode) {
                        Mode.MENU -> { vm.mode = Mode.EXPLORE; vm.sync() }
                        Mode.SHOP -> vm.closeShop()
                        Mode.HELP -> vm.mode = if (vm.game != null) Mode.MENU else Mode.TITLE
                        Mode.EXPLORE -> if (vm.game?.battle == null && vm.battleResult == null && vm.game?.dialogue == null) vm.mode = Mode.MENU
                        else -> {}
                    }
                }
                App(vm)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        val g = vm.game
        if (g != null && g.battle == null && g.ending == null && vm.mode != Mode.TITLE) vm.save()
    }
}

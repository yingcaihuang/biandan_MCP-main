package ai.racore.biandan
import ai.racore.biandan.session.Mode
import ai.racore.biandan.shell.AppShell
import ai.racore.biandan.theme.BiandanTheme
import ai.racore.biandan.ui.LocalMotion
import ai.racore.biandan.ui.LoginScreen
import ai.racore.biandan.ui.SystemMotion
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as BiandanApp
        setContent {
            CompositionLocalProvider(LocalMotion provides app.state.motion) {
                BiandanTheme {
                    if (app.session.mode == Mode.SignedOut) LoginScreen(app.session) else AppShell(app.state, app.session)
                }
            }
        }
    }
    override fun onResume() {
        super.onResume()
        val app = application as BiandanApp
        app.session.onResume()
        app.state.resumeFocusService()
        // 在后台时改了系统动画或省电设置，回来时补一次。
        app.state.setSystemMotion(SystemMotion.reduceMotion(this), SystemMotion.lowPower(this))
    }
}

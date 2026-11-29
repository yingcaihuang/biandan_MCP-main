package ai.racore.biandan
import ai.racore.biandan.session.Mode
import ai.racore.biandan.shell.AppShell
import ai.racore.biandan.theme.BiandanTheme
import ai.racore.biandan.ui.LoginScreen
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as BiandanApp
        setContent {
            BiandanTheme {
                if (app.session.mode == Mode.SignedOut) LoginScreen(app.session) else AppShell(app.state, app.session)
            }
        }
    }
    override fun onResume() {
        super.onResume()
        (application as BiandanApp).session.onResume()
        (application as BiandanApp).state.resumeFocusService()
    }
}

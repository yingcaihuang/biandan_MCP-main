package ai.racore.biandan

import ai.racore.biandan.shell.AppShell
import ai.racore.biandan.theme.BiandanTheme
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { BiandanTheme { AppShell((application as BiandanApp).state) } }
    }
}

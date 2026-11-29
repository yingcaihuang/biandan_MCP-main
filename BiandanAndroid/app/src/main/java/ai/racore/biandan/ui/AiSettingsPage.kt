package ai.racore.biandan.ui
import ai.racore.biandan.core.AiExtractionMode
import ai.racore.biandan.core.AiExtractionSettings
import ai.racore.biandan.theme.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
/** AI 与决策: mode, model, Base URL, key (Keystore only), decision switch and test connection. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiSettingsPage(st: AppState) {
    val scope = rememberCoroutineScope()
    val s = st.settings
    var baseUrl by remember { mutableStateOf(s.aiBaseUrl) }
    var model by remember { mutableStateOf(s.aiModel) }
    var key by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    var testText by remember { mutableStateOf<String?>(null) }
    val mode = AiExtractionMode.fromWire(s.aiMode)
    fun commitFields() = st.updateSettings { it.copy(aiBaseUrl = baseUrl.trim(), aiModel = model.trim()) }
    PageFrame("AI 与决策", onBack = { commitFields(); st.page = Page.Settings }) {
        Card {
            Text("识别方式", fontSize = 17.sp, color = InkColor)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AiExtractionMode.entries.forEach { m -> Chip(m.title, selected = mode == m, onClick = { st.updateSettings { it.copy(aiMode = m.wire) } }) }
            }
            Text("默认只用本机规则识别，不联网。开启后，识别时才会把文字发送到下方的接口地址。", fontSize = 12.sp, color = InkSecondary)
        }
        Card {
            Text("模型与接口", fontSize = 17.sp, color = InkColor)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AiExtractionSettings.MODELS.forEach { (id, label) -> Chip(label, selected = (model.ifBlank { AiExtractionSettings.MODELS.first().first }) == id, onClick = { model = id; commitFields() }) }
            }
            OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("模型名称") }, placeholder = { Text(AiExtractionSettings.MODELS.first().first) })
            OutlinedTextField(baseUrl, { baseUrl = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Base URL") }, placeholder = { Text(AiExtractionSettings.DEFAULT_BASE_URL) })
        }
        Card {
            Text("API Key", fontSize = 17.sp, color = InkColor)
            Text(if (st.aiKeySet) "已保存在本机钥匙串（不显示）" else "未设置", fontSize = 13.sp, color = if (st.aiKeySet) InkSecondary else DangerRed)
            OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(if (st.aiKeySet) "替换 Key" else "粘贴 Key") }, visualTransformation = PasswordVisualTransformation())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button({ st.saveAiKey(key); key = "" }, enabled = key.isNotBlank(), colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent)) { Text("保存", color = Color.White) }
                if (st.aiKeySet) OutlinedButton({ st.clearAiKey(); testText = null }) { Text("删除 Key", color = DangerRed) }
            }
            Text("API Key 只存在本机钥匙串加密文件里，不写入设置、日志或备份；请求时只放在 Authorization 头里。", fontSize = 12.sp, color = InkSecondary)
        }
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("先用决策模型判断", fontSize = 17.sp, color = InkColor)
                    Text("可选。本版本只保存这个开关，尚未接入阿里云百炼决策模型，开启后不会额外发送任何文字。", fontSize = 12.sp, color = InkSecondary)
                }
                Switch(s.aiDecisionEnabled, { on -> st.updateSettings { it.copy(aiDecisionEnabled = on) } })
            }
        }
        Card {
            Button({ commitFields(); testing = true; testText = null; scope.launch { testText = st.testAi(); testing = false } }, enabled = !testing && st.aiKeySet, colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent)) {
                Text(if (testing) "测试中…" else "测试连接", color = Color.White)
            }
            testText?.let { Text(it, fontSize = 13.sp, color = if (it.startsWith("连接正常")) InkColor else DangerRed) }
            Text("测试会把一句固定的示例文字发送到上面的接口地址。", fontSize = 12.sp, color = InkSecondary)
        }
    }
}

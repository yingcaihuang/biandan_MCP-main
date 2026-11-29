package ai.racore.biandan.ui
import ai.racore.biandan.theme.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
/** Parsing of the manual place fields. Coordinates are optional but must come as a pair and be in range. */
object PlaceInput {
    /** Returns the place, or an error text. Blank everything means "no place". */
    fun parse(name: String, lat: String, lng: String): Pair<Place?, String?> {
        val la = lat.trim().toDoubleOrNull(); val lo = lng.trim().toDoubleOrNull()
        if (lat.isNotBlank() && la == null || lng.isNotBlank() && lo == null) return null to "经纬度请填数字。"
        if ((la == null) != (lo == null)) return null to "纬度和经度需要一起填写。"
        if (la != null && lo != null && (la !in -90.0..90.0 || lo !in -180.0..180.0)) return null to "坐标超出有效范围。"
        return Place(name.trim(), la, lo) to null
    }
}
/**
 * Where a place comes from. The app ships [ManualLocationPicker] (no SDK, no key). A map SDK picker implements this
 * interface and is added to [LocationPickers.all]; see docs/android/LOCATION.md.
 */
interface LocationPicker {
    val title: String
    @Composable fun Content(initial: Place, onPick: (Place) -> Unit)
}
object LocationPickers {
    val all: List<LocationPicker> = listOf(ManualLocationPicker)
    val default: LocationPicker get() = all.first()
}
/** Extension point for the Amap (高德) SDK. Intentionally unimplemented: it needs an API key and the SDK dependency, neither is committed. */
class AMapLocationPicker : LocationPicker {
    override val title = "高德地图选点"
    @Composable override fun Content(initial: Place, onPick: (Place) -> Unit) {
        TODO("Add the AMap SDK and a key supplied outside the repository (docs/android/LOCATION.md), then show the map here and call onPick")
    }
}
object ManualLocationPicker : LocationPicker {
    override val title = "手动填写"
    @Composable override fun Content(initial: Place, onPick: (Place) -> Unit) {
        var name by remember { mutableStateOf(initial.name) }
        var lat by remember { mutableStateOf(initial.latitude?.toString() ?: "") }
        var lng by remember { mutableStateOf(initial.longitude?.toString() ?: "") }
        var error by remember { mutableStateOf<String?>(null) }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("地点名称") }, singleLine = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(lat, { lat = it }, Modifier.weight(1f), label = { Text("纬度") }, singleLine = true)
                OutlinedTextField(lng, { lng = it }, Modifier.weight(1f), label = { Text("经度") }, singleLine = true)
            }
            error?.let { Text(it, color = DangerRed, fontSize = 13.sp) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({
                    val (place, err) = PlaceInput.parse(name, lat, lng)
                    error = err
                    if (place != null) onPick(place)
                }, colors = ButtonDefaults.buttonColors(containerColor = BiandanAccent)) { Text("确定") }
                TextButton({ onPick(Place()) }) { Text("清除地点") }
            }
        }
    }
}

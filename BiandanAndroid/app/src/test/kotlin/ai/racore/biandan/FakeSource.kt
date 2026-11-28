package ai.racore.biandan
import ai.racore.biandan.core.DataSnapshot
import ai.racore.biandan.data.DataSource
import kotlinx.coroutines.flow.flowOf
import java.lang.reflect.Proxy
/** A DataSource that records method names (and first-arg values) instead of touching a database. */
class FakeSource {
    val calls = mutableListOf<String>()
    val args = mutableListOf<List<Any?>>()
    val source: DataSource = Proxy.newProxyInstance(DataSource::class.java.classLoader, arrayOf(DataSource::class.java)) { _, m, a ->
        if (m.name == "getSnapshot") return@newProxyInstance flowOf(DataSnapshot())
        // Suspend functions get a trailing Continuation argument.
        calls += m.name; args += (a ?: emptyArray()).dropLast(1)
        when (m.name) { "createList" -> "id"; "addTask" -> "t1"; else -> Unit }
    } as DataSource
}

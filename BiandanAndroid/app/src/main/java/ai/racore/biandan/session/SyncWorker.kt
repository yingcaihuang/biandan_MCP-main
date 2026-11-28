package ai.racore.biandan.session
import ai.racore.biandan.BiandanApp
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
/** Periodic background pull (15 min, network required). Scheduled only while a real account is signed in. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val session = (applicationContext as BiandanApp).session
        if (session.mode != Mode.Real) return Result.success()
        session.syncNow()
        return Result.success()
    }
}
/** Periodic catch-up for calendar imports (WorkManager minimum is 15 minutes; each source still follows its own period). */
class ImportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        (applicationContext as BiandanApp).session.syncDueImports()
        return Result.success()
    }
}

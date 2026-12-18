package za.co.houtenhuiz.routemeshort.sys

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.work.*
import za.co.houtenhuiz.routemeshort.core.Repeats
import za.co.houtenhuiz.routemeshort.data.Store
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** Once a day: saves a backup to the folder the user chose and makes the next repeating routes. */
class DailyWork(context: Context, p: WorkerParameters) : CoroutineWorker(context, p) {
    override suspend fun doWork(): Result {
        val s = Store.get(applicationContext)
        Repeats.due(s.trips.value, LocalDate.now()).forEach { s.putTrip(it) }
        Notes.remind(applicationContext, s); Detect.sync(applicationContext)
        return if (s.settings.value.backupFolder == null || Backup.run(applicationContext)) Result.success() else if (runAttemptCount < 3) Result.retry() else Result.failure()
    }

    companion object {
        fun plan(c: Context) = WorkManager.getInstance(c).enqueueUniquePeriodicWork("daily", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<DailyWork>(24, TimeUnit.HOURS).setInitialDelay(1, TimeUnit.HOURS).build())
    }
}

object Backup {
    private const val KEEP = 7
    private val ours = Regex("""(?:RoutMeShort|Route Me Short) \d{4}-\d{2}-\d{2}( \(\d+\))?\.zip""")

    /** Writes today's file and keeps the last seven. Only files with our own name are ever removed. */
    fun run(c: Context): Boolean = runCatching {
        val store = Store.get(c); val r = c.contentResolver
        val tree = Uri.parse(store.settings.value.backupFolder ?: return false)
        val dir = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val name = "RoutMeShort ${LocalDate.now()}.zip"
        val before = list(c, tree)
        val file = DocumentsContract.createDocument(r, dir, "application/zip", "$name.part") ?: return false
        r.openOutputStream(file)!!.use { store.backupZip(it) }
        before.filter { it.second == name }.forEach { DocumentsContract.deleteDocument(r, it.first) }
        DocumentsContract.renameDocument(r, file, name)
        list(c, tree).filter { ours.matches(it.second) }.sortedByDescending { it.second }.drop(KEEP).forEach { DocumentsContract.deleteDocument(r, it.first) }
        store.editSettings { it.copy(lastBackup = System.currentTimeMillis()) }
        true
    }.onFailure { android.util.Log.w("Backup", "$it") }.getOrDefault(false)

    private fun list(c: Context, tree: Uri): List<Pair<Uri, String>> {
        val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        return c.contentResolver.query(kids, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { q ->
            buildList { while (q.moveToNext()) add(DocumentsContract.buildDocumentUriUsingTree(tree, q.getString(0)) to q.getString(1)) }
        } ?: emptyList()
    }
}

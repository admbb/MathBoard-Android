package com.mathboard.nativeapp.storage

import android.content.Context
import androidx.datastore.core.*
import androidx.datastore.migrations.SharedPreferencesMigration
import androidx.datastore.preferences.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import androidx.datastore.preferences.core.Preferences
import java.io.File

/** The UI sees edits immediately. The single writer persists the latest complete snapshot. */
internal class PreferenceBank(
    private val disk: DataStore<Preferences>?,
    initial: Preferences,
    scope: CoroutineScope,
    private val failure: () -> Unit
) {
    private val mutable = MutableStateFlow(initial)
    val state = mutable.asStateFlow()
    private val changes = Channel<Preferences>(Channel.CONFLATED)
    private val worker = scope.launch {
        if (disk == null) return@launch
        for (next in changes) {
            try { disk.updateData { next } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { failure() }
        }
    }

    @Synchronized fun update(delta: Map<String, Any?>) {
        val next = merged(mutable.value, "", delta)
        mutable.value = next
        if (disk != null) changes.trySend(next).getOrThrow() else failure()
    }
    suspend fun finish() { changes.close(); worker.join() }
    fun section(name: String) = Section(this, "$name/")

    class Section(private val bank: PreferenceBank, private val prefix: String) {
        private fun read(key: String): Any? = bank.state.value.asMap()[stringPreferencesKey(prefix + key)]
        fun getBoolean(key: String, default: Boolean) = read(key) as? Boolean ?: default
        fun getFloat(key: String, default: Float) = read(key) as? Float ?: default
        fun getInt(key: String, default: Int) = read(key) as? Int ?: default
        fun getString(key: String, default: String?) = read(key) as? String ?: default
        fun edit() = Edit(bank, prefix)
    }

    class Edit(private val bank: PreferenceBank, private val prefix: String) {
        private val delta = mutableMapOf<String, Any?>()
        fun putString(k: String, v: String?) = apply { delta[prefix+k] = v }
        fun putFloat(k: String, v: Float) = apply { delta[prefix+k] = v }
        fun putInt(k: String, v: Int) = apply { delta[prefix+k] = v }
        fun putBoolean(k: String, v: Boolean) = apply { delta[prefix+k] = v }
        fun apply() = bank.update(delta)
    }
}

internal fun merged(current: Preferences, prefix: String, delta: Map<String, Any?>, onlyMissing: Boolean = false): Preferences {
    val next = current.toMutablePreferences()
    for ((key,value) in delta) {
        val name = prefix + key
        if (onlyMissing && next.contains(stringPreferencesKey(name))) continue
        when (value) {
            is Boolean -> next[booleanPreferencesKey(name)] = value
            is Int -> next[intPreferencesKey(name)] = value
            is Float -> next[floatPreferencesKey(name)] = value
            is Long -> next[longPreferencesKey(name)] = value
            is String -> next[stringPreferencesKey(name)] = value
            is Set<*> -> next[stringSetPreferencesKey(name)] = value.map { it as String }.toSet()
            null -> next.remove(stringPreferencesKey(name))
            else -> error("不支持的设置类型")
        }
    }
    return next.toPreferences()
}

internal object PreferenceStores {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val banks = java.util.concurrent.ConcurrentHashMap<String, Lazy<Result<PreferenceBank>>>()
    private val names = listOf("mathboard_prefs", "canvas_tools", "references", "assistant_teaching",
        "mathboard_window_layouts_v1", "mathboard_lan_sync")

    fun ordinary(context: Context) = open(context.applicationContext, "settings", { PreferencesFileSerializer },
        names.map { name -> SharedPreferencesMigration(context.applicationContext, name) { prefs, current ->
            merged(current, "$name/", prefs.getAll(), true)
        } })

    fun open(app: Context, name: String, serializer: () -> Serializer<Preferences>,
                           migrations: List<DataMigration<Preferences>>): PreferenceBank {
        val file = File(app.noBackupFilesDir, "datastore/$name.preferences_pb")
        // Only callers of the same file wait for its first read. Keystore work must not block brush settings.
        return banks.computeIfAbsent(file.absolutePath) { lazy {
            val report = {
                android.os.Handler(app.mainLooper).post {
                    android.widget.Toast.makeText(app, "设置未写入，已保留原文件，请检查可用空间", android.widget.Toast.LENGTH_LONG).show()
                }
                Unit
            }
            runCatching {
                val disk = DataStoreFactory.create(serializer(), migrations = migrations, scope = scope, produceFile = { file })
                PreferenceBank(disk, runBlocking(Dispatchers.IO) { disk.data.first() }, scope, report)
            }.recoverCatching { e ->
                if (name != "settings") throw e
                report()
                PreferenceBank(null, emptyPreferences(), scope, report)
            }
        } }.value.getOrThrow()
    }
}

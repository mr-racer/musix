package ru.musixai.app.feature.upload

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import ru.musixai.app.core.common.ApiError
import ru.musixai.app.core.data.AccountRepository
import ru.musixai.app.core.data.UploadStatus
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.content.*
import ru.musixai.app.core.designsystem.text
import androidx.compose.runtime.saveable.rememberSaveable
import ru.musixai.app.core.designsystem.control.Pill
import ru.musixai.app.core.designsystem.gesture.HapticCue
import javax.inject.Inject

internal enum class Phase { Queue, Check, Send, Sound, Facts, Ready, Duplicate, Error }
internal data class Song(
    val name: String, val size: Long, val uri: Uri? = null, val phase: Phase = Phase.Queue,
    val reselect: Boolean = false, val percent: Int? = null, val upload: String? = null, val error: String? = null,
) {
    val ready get() = phase == Phase.Ready || phase == Phase.Duplicate || phase == Phase.Facts
    val needsPicker get() = upload != null || reselect
    val local get() = phase == Phase.Queue || phase == Phase.Check || phase == Phase.Send
    val label get() = when (phase) {
        Phase.Queue -> "В очереди"
        Phase.Check -> "Проверка файла" + (percent?.let { " · $it%" } ?: "")
        Phase.Send -> "Отправка · ${percent ?: 0}%"
        Phase.Sound -> "Анализ звука и индексация"
        Phase.Facts -> "Можно слушать · собираем факты"
        Phase.Ready -> "Можно слушать"
        Phase.Duplicate -> "Уже в библиотеке"
        Phase.Error -> error ?: "Не удалось отправить"
    }

    fun apply(status: UploadStatus?): Song = when (status?.stage) {
        "facts" -> copy(phase = Phase.Facts)
        "done" -> copy(phase = Phase.Ready)
        "error" -> copy(phase = Phase.Error, error = if (status.error == "mismatch")
            "Файл передан с ошибкой. Выбери его заново." else "Файл не читается. Выбери другую копию.")
        else -> this
    }
}

@HiltViewModel
class UploadViewModel @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val account: AccountRepository,
) : ViewModel() {
    private val rows = MutableStateFlow<List<Song>>(emptyList())
    internal val items = rows.asStateFlow()
    private var sending: Job? = null
    var warning by mutableStateOf<String?>(null)
        private set
    var preparing by mutableStateOf(false)
        private set
    var pollFailed by mutableStateOf(false)
        private set

    fun pickerFailed() { warning = "Не удалось открыть список файлов. Попробуй ещё раз." }

    fun add(uris: List<Uri>, replaceIndex: Int? = null) {
        if (uris.isEmpty() || sending?.isActive == true) return
        warning = null
        preparing = true
        sending = viewModelScope.launch {
            try {
                val songs = withContext(Dispatchers.IO) {
                    uris.distinct().mapNotNull { uri ->
                        ensureActive()
                        runCatching { meta(uri) }.getOrNull()
                    }
                }
                if (songs.size < uris.size) warning = "Пропустили пустые, недоступные или неподдерживаемые файлы. Выбери музыку, например MP3 или FLAC."
                if (songs.isEmpty()) return@launch
                val replace = replaceIndex?.takeIf { rows.value.getOrNull(it)?.phase == Phase.Error }
                val start = replace ?: rows.value.size
                rows.update { list -> if (replace == null) list + songs else
                    list.take(replace) + songs + list.drop(replace + 1) }
                preparing = false
                for (i in songs.indices) send(start + i)
            } finally { preparing = false }
        }
    }

    fun retry(i: Int) {
        if (sending?.isActive == true || rows.value.getOrNull(i)?.phase != Phase.Error) return
        sending = viewModelScope.launch { send(i) }
    }

    fun cancel() {
        sending?.cancel()
        rows.update { list -> list.map { if (it.local) it.copy(phase = Phase.Error, error = "Отправка остановлена") else it } }
    }

    private fun meta(uri: Uri): Song? {
        val fields = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return ctx.contentResolver.query(uri, fields, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val name = cursor.getString(cursor.getColumnIndexOrThrow(fields[0])) ?: return@use null
            val index = cursor.getColumnIndex(fields[1])
            val size = if (index < 0 || cursor.isNull(index)) -1 else cursor.getLong(index)
            if (size == 0L || !audio.matches(name)) null else Song(name, size, uri)
        }
    }

    private suspend fun send(i: Int) {
        val song = rows.value[i]
        val uri = song.uri ?: return
        fun set(change: Song.() -> Song) = rows.update { list -> list.toMutableList().apply { this[i] = this[i].change() } }
        set { copy(phase = Phase.Check, error = null, percent = null) }
        try {
            val id = account.upload(song.name, song.size, { requireNotNull(ctx.contentResolver.openInputStream(uri)) },
                checking = { n -> if (song.size > 0) set { copy(percent = (100 * n / song.size).toInt().coerceIn(0, 100)) } },
                progress = { n, total -> set { copy(phase = Phase.Send, percent = (100 * n / total).toInt()) } })
            set { if (id == "exists") copy(phase = Phase.Duplicate) else copy(phase = Phase.Sound, upload = id) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = when {
                e is SecurityException || e is java.io.FileNotFoundException -> "Нет доступа. Выбери файл заново."
                e is IllegalArgumentException -> "Файл пуст или изменился. Выбери его заново."
                e is ApiError && e.status in listOf(403, 413) -> "Проверь лимит библиотеки и размер файла."
                else -> "Не удалось отправить. Проверь интернет."
            }
            set { copy(phase = Phase.Error, error = message,
                reselect = e is SecurityException || e is java.io.FileNotFoundException || e is IllegalArgumentException) }
        }
    }

    // Only while the screen is visible. Facts arrive later and never hold up listening.
    suspend fun follow() {
        while (true) {
            val ids = rows.value.filter { it.phase == Phase.Sound }.mapNotNull { it.upload }
            if (ids.isEmpty()) return
            try {
                val statuses = account.uploadStatuses(ids).associateBy { it.id }
                rows.update { list -> list.map { if (it.phase == Phase.Sound) it.apply(statuses[it.upload]) else it } }
                pollFailed = ids.any { it !in statuses }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) { pollFailed = true }
            delay(if (pollFailed) 7000 else 3000)
        }
    }
}

private val audio = Regex(""".+\.(flac|mp3|m4a|aac|ogg|oga|opus|wav|aiff?|alac|wv|ape|mp4)""", RegexOption.IGNORE_CASE)

@Composable
fun UploadRoute(onBack: () -> Unit, onHome: (() -> Unit)? = null, vm: UploadViewModel = hiltViewModel()) {
    val songs by vm.items.collectAsStateWithLifecycle()
    val waiting = songs.count { it.phase == Phase.Sound }
    val sending = vm.preparing || songs.any { it.local }
    val ready = songs.count { it.ready }
    val errors = songs.count { it.phase == Phase.Error }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, waiting > 0) {
        if (waiting > 0) lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.follow() }
    }
    val c = MusixTheme.colors
    val text = MusixTheme.text
    var replacement by rememberSaveable { mutableStateOf<Int?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        vm.add(it, replacement)
        replacement = null
    }
    fun choose(index: Int? = null) {
        replacement = index
        try { pick.launch(arrayOf("audio/*", "application/ogg", "audio/x-flac")) }
        catch (_: android.content.ActivityNotFoundException) { replacement = null; vm.pickerFailed() }
    }
    val backState by rememberUpdatedState(onBack)
    var confirmStop by remember { mutableStateOf(false) }
    val back = { if (sending) confirmStop = true else backState() }
    BackHandler(enabled = sending, onBack = back)
    if (confirmStop && sending) AlertDialog(onDismissRequest = { confirmStop = false },
        title = { Text("Остановить отправку?") },
        text = { Text("Уже отправленные песни продолжат обрабатываться.") },
        confirmButton = { Pill("Остановить", { confirmStop = false; vm.cancel(); backState() }) },
        dismissButton = { Pill("Продолжить", { confirmStop = false }) })
    LaunchedEffect(sending) { if (!sending) confirmStop = false }
    var onlyErrors by rememberSaveable { mutableStateOf(false) }
    val filter = onlyErrors && errors > 0
    MusicPage {
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            MusicBar(back)
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(top = 22.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                item { Text("Свои файлы", style = text.title, color = c.text) }
                item {
                    if (songs.isEmpty()) Text(if (vm.preparing) "Проверяем выбранные файлы…" else
                        "Выбери один или несколько треков. Подойдут MP3, FLAC, WAV, M4A и другие форматы. Дубликаты пропустим.",
                        style = text.body, color = c.textMuted)
                    else MusicProgress("Можно слушать", when {
                        sending -> "Оставь приложение открытым до конца отправки."
                        waiting > 0 -> "Индексация продолжится на сервере. В обработке — $waiting."
                        errors > 0 -> "Проверь файлы с ошибками в списке."
                        else -> "Музыка готова. Все треки в библиотеке."
                    }, ready, songs.size)
                }
                vm.warning?.let { message -> item { MusicError(message) } }
                if (waiting > 0 && vm.pollFailed) item {
                    MusicError("Не удалось обновить статус индексации. Повторим автоматически.")
                }
                if (!sending) item {
                    if (songs.isEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        MusicAction("Выбрать файлы", { choose() })
                    } else Pill("Добавить файлы", { choose() }, Modifier.heightIn(min = 48.dp))
                }
                if (errors > 0) item {
                    Pill(if (filter) "Все файлы" else "Ошибки · $errors", { onlyErrors = !filter }, Modifier.heightIn(min = 48.dp))
                }
                itemsIndexed(songs) { index, song ->
                    if (!filter || song.phase == Phase.Error) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Icon(if (song.ready) MusixIcons.Check else MusixIcons.MusicNote, null,
                                Modifier.size(24.dp), tint = if (song.ready) c.text else c.textMuted)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(song.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = text.body, color = c.text)
                                Text(song.label, style = text.caption, color = if (song.phase == Phase.Error) c.red else c.textMuted)
                                if (song.phase == Phase.Error && !sending) {
                                    if (song.needsPicker) Pill("Выбрать заново", { choose(index) }, Modifier.heightIn(min = 48.dp))
                                    else Pill("Повторить отправку", { vm.retry(index) }, Modifier.heightIn(min = 48.dp))
                                }
                            }
                        }
                    }
                }
            }
            if (!sending && ready > 0 && onHome != null) {
                MusicAction("На главную", onHome, haptic = HapticCue.Confirm)
                Spacer(Modifier.height(18.dp))
            }
        }
    }
}

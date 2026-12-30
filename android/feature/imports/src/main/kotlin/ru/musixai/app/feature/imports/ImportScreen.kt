package ru.musixai.app.feature.imports

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import ru.musixai.app.core.common.ApiError
import ru.musixai.app.core.data.AccountRepository
import ru.musixai.app.core.data.Realtime
import ru.musixai.app.core.data.YandexAuth
import ru.musixai.app.core.data.YandexSource
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.content.*
import ru.musixai.app.core.designsystem.text
import ru.musixai.app.core.designsystem.control.Pill
import ru.musixai.app.core.designsystem.gesture.HapticCue
import ru.musixai.app.core.designsystem.gesture.LocalMusixHaptics
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.surface.LiquidGlass
import javax.inject.Inject

internal enum class Step { Loading, Retry, Connect, Code, Playlists, Importing, Verify, Complete }
internal data class ImportUi(
    val step: Step = Step.Loading,
    val auth: YandexAuth? = null,
    val login: String? = null,
    val sources: List<YandexSource> = emptyList(),
    val picked: Set<Int> = emptySet(),
    val job: String? = null,
    val done: Int = 0,
    val total: Int = 0,
    val available: Int = 0,
    val busy: Boolean = false,
    val quiet: Boolean = false,
    val error: String? = null,
)

internal fun ImportUi.event(e: JsonObject): ImportUi {
    val type = e["type"]?.jsonPrimitive?.content
    if (step != Step.Importing || job == null || e["job"]?.jsonPrimitive?.content != job ||
        type !in listOf("job.progress", "job.done")) return this
    if (e["state"]?.jsonPrimitive?.content == "error") return copy(step = Step.Playlists, job = null, busy = false, quiet = false,
        error = "Ошибка синхронизации с Яндекс Музыкой. Попробуй ещё раз.")
    return copy(done = e["done"]?.jsonPrimitive?.content?.toIntOrNull() ?: done,
        total = e["total"]?.jsonPrimitive?.content?.toIntOrNull() ?: total,
        busy = busy && type != "job.done", step = if (type == "job.done") Step.Verify else step, quiet = false, error = null)
}

@HiltViewModel
class ImportViewModel @Inject constructor(
    private val account: AccountRepository, realtime: Realtime,
) : ViewModel() {
    private val state = MutableStateFlow(ImportUi())
    internal val ui = state.asStateFlow()
    private var polling: Job? = null
    private var silence: Job? = null

    init {
        load()
        viewModelScope.launch {
            realtime.events.collect { event ->
                val before = state.value
                val after = before.event(event)
                if (before === after) return@collect
                silence?.cancel()
                state.value = after
                if (after.step == Step.Verify) verify()
                if (after.step == Step.Importing) watchSilence()
            }
        }
    }

    private fun watchSilence() {
        silence?.cancel()
        silence = viewModelScope.launch {
            delay(45_000)
            state.update { it.copy(quiet = true) }
        }
    }

    fun load() {
        polling?.cancel()
        state.value = ImportUi()
        viewModelScope.launch {
            try {
                val link = account.yandexLink()
                if (!link.linked) {
                    state.value = ImportUi(step = Step.Connect)
                    return@launch
                }
                val sources = account.yandexSources().filter { it.trackCount > 0 }
                val first = sources.indexOfFirst { it.raw == JsonPrimitive("likes") }.coerceAtLeast(0)
                state.value = if (sources.isEmpty()) ImportUi(step = Step.Retry,
                    error = "В Яндекс Музыке нет плейлистов с треками. Добавь песни в «Мне нравится» и обнови список.")
                else ImportUi(step = Step.Playlists, login = link.login, sources = sources, picked = setOf(first))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state.value = if ((e as? ApiError)?.status == 400) ImportUi(step = Step.Connect,
                    error = "Подключи Яндекс Музыку заново, чтобы увидеть плейлисты.")
                else ImportUi(step = Step.Retry, error = "Не удалось получить плейлисты Яндекс Музыки. Попробуй ещё раз.")
            }
        }
    }

    fun link() {
        if (state.value.busy) return
        polling?.cancel()
        state.value = ImportUi(step = Step.Connect, busy = true)
        polling = viewModelScope.launch {
            val a = runCatching { account.yandexStart() }.getOrNull()
            ensureActive()
            if (a == null) {
                state.value = ImportUi(step = Step.Connect, error = "Не удалось получить код Яндекса. Попробуй ещё раз.")
                return@launch
            }
            state.value = ImportUi(step = Step.Code, auth = a)
            while (System.currentTimeMillis() < a.expiresAt) {
                delay(3000)
                val p = runCatching { account.yandexPoll(a.sessionId) }.getOrNull()
                ensureActive()
                when {
                    p == null || p.status == "pending" -> state.update { it.copy(error =
                        if (p == null || p.reason == "network") "Не удалось проверить код Яндекса. Повторим автоматически." else null) }
                    p.status == "authorized" -> { load(); return@launch }
                    p.reason == "denied" -> {
                        state.value = ImportUi(step = Step.Connect, error = "Яндекс не получил разрешение. Запроси новый код и подтверди доступ.")
                        return@launch
                    }
                    p.status == "expired" -> break
                    else -> {
                        state.value = ImportUi(step = Step.Connect, error = "Не удалось подключить Яндекс Музыку. Попробуй ещё раз.")
                        return@launch
                    }
                }
            }
            state.value = ImportUi(step = Step.Connect, error = "Срок действия кода Яндекса истёк. Запроси новый код.")
        }
    }

    fun toggle(i: Int) = state.update {
        if (it.busy) it else it.copy(picked = if (i in it.picked) it.picked - i else it.picked + i, error = null)
    }

    fun start() {
        val s = state.value
        if (s.busy || s.picked.size !in 1..50 || s.step != Step.Playlists) return
        state.value = s.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                val songs = s.picked.map { s.sources[it] }
                val job = account.yandexImport(songs)
                state.value = s.copy(step = Step.Importing, job = job, done = 0, available = 0, total = songs.sumOf { it.trackCount },
                    error = null, quiet = false)
                watchSilence()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state.value = s.copy(error = if ((e as? ApiError)?.status == 409)
                    "Синхронизация с Яндекс Музыкой уже идёт. Проверь библиотеку чуть позже."
                    else "Не удалось начать синхронизацию с Яндекс Музыкой. Попробуй ещё раз.")
            }
        }
    }

    fun verify() {
        val before = state.value
        if (before.busy) return
        state.value = before.copy(busy = true, error = null)
        viewModelScope.launch {
            val count = runCatching { account.librarySize() }.getOrNull()
            if (state.value.job != before.job || state.value.step != before.step) return@launch
            state.update { s ->
                when {
                    count == null -> s.copy(busy = false, error = "Не удалось проверить результат синхронизации с Яндекс Музыкой.")
                    before.step == Step.Importing -> s.copy(busy = false, available = count,
                        error = if (count == 0) "Треки пока не появились. Проверь ещё раз чуть позже." else null)
                    count == 0 -> s.copy(step = Step.Playlists, job = null, busy = false,
                        error = "Из Яндекс Музыки не добавилось ни одного трека. Проверь доступность песен или попробуй ещё раз.")
                    else -> s.copy(step = Step.Complete, busy = false, available = count)
                }
            }
        }
    }
}

@Composable
fun ImportRoute(onBack: () -> Unit, onHome: (() -> Unit)? = null, onDemo: (() -> Unit)? = null,
                vm: ImportViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val c = MusixTheme.colors
    val text = MusixTheme.text
    val body = text.body.copy(color = c.textMuted)
    MusicPage {
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            MusicBar(onBack) {
                ui.login?.takeIf { it.isNotBlank() }?.let {
                    Text(it, Modifier.padding(start = 16.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = text.caption, color = c.textMuted)
                }
            }
            key(ui.step) {
                val list = rememberLazyListState()
                LaunchedEffect(ui.error) {
                    if (ui.error != null) list.scrollToItem(0)
                }
                LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(top = 22.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    item { Text("Яндекс Музыка", style = text.title, color = c.text) }
                    ui.error?.let { message -> item { MusicError(message) } }
                    when (ui.step) {
                        Step.Loading -> item { MusicProgress("Проверяем подключение", "Загружаем плейлисты") }
                        Step.Retry -> item { MusicAction("Обновить список", vm::load) }
                        Step.Connect -> item {
                            Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                                Text("Войди в Яндекс с помощью одноразового кода. Затем выбери плейлисты для переноса.", style = body)
                                MusicAction(if (ui.busy) "Получаем код…" else if (ui.error != null) "Запросить новый код" else "Получить код",
                                    vm::link, busy = ui.busy)
                            }
                        }
                        Step.Code -> item { YandexCode(requireNotNull(ui.auth), vm::link) }
                        Step.Playlists -> {
                            item { Text("Выбери плейлисты для переноса. Недоступные треки пропустим.", style = body) }
                            itemsIndexed(ui.sources) { i, s ->
                                val checked = i in ui.picked
                                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                                    .semantics { role = Role.Checkbox; toggleableState = ToggleableState(checked) }
                                    .pressable(!ui.busy) { vm.toggle(i) }.padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    Box(Modifier.size(24.dp).then(if (checked) Modifier.background(c.text, CircleShape)
                                        else Modifier.border(1.dp, c.textMuted, CircleShape)), contentAlignment = Alignment.Center) {
                                        if (checked) Icon(MusixIcons.Check, null, Modifier.size(16.dp), tint = c.bg)
                                    }
                                    Text(s.title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        style = text.body, color = c.text)
                                    Text(s.trackCount.toString(), style = text.number, color = c.textMuted)
                                }
                            }
                        }
                        Step.Importing -> item {
                            Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                MusicProgress("Обработано треков",
                                    if (ui.quiet) "Давно нет обновлений от Яндекс Музыки. Можно проверить библиотеку."
                                    else "Перенос продолжится в фоне. Недоступные песни пропустим.", ui.done, ui.total)
                                if (ui.quiet) MusicAction("Проверить библиотеку", vm::verify, busy = ui.busy)
                                if (ui.available > 0 && onHome != null) MusicAction("На главную", onHome)
                                if (onDemo != null) Pill("Пока слушать демо", onDemo, Modifier.heightIn(min = 48.dp))
                            }
                        }
                        Step.Verify -> item {
                            if (ui.busy) MusicProgress("Проверяем библиотеку", "Считаем доступные треки")
                            else MusicAction("Повторить проверку", vm::verify)
                        }
                        Step.Complete -> item {
                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                Text("Синхронизация завершена", style = text.lead, color = c.text)
                                Text("Треков в библиотеке — ${ui.available}. Некоторые песни могут быть недоступны в Яндекс Музыке.", style = body)
                                MusicAction(if (onHome == null) "Готово" else "На главную", onHome ?: onBack)
                            }
                        }
                    }
                }
            }
            if (ui.step == Step.Playlists) {
                if (ui.picked.size > 50) MusicError("За раз можно перенести до 50 плейлистов.")
                Spacer(Modifier.height(10.dp))
                MusicAction(if (ui.busy) "Начинаем перенос…" else "Перенести · ${ui.picked.size}", vm::start,
                    enabled = ui.picked.size in 1..50, busy = ui.busy, haptic = HapticCue.Confirm)
                Spacer(Modifier.height(18.dp))
            }
        }
    }
}

@Composable
private fun YandexCode(auth: YandexAuth, renew: () -> Unit) {
    val ctx = LocalContext.current
    val haptics = LocalMusixHaptics.current
    val c = MusixTheme.colors
    val text = MusixTheme.text
    val code = auth.userCode.filterNot(Char::isWhitespace)
    var copied by remember(auth.sessionId) { mutableStateOf(false) }
    var failed by remember(auth.sessionId) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text("Скопируй код, введи его на странице Яндекса и вернись сюда.", style = text.body, color = c.textMuted)
        LiquidGlass(Modifier.fillMaxWidth(), radius = 28.dp) {
            Column(Modifier.fillMaxWidth().pressable {
                ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Яндекс", code))
                copied = true
                haptics.perform(HapticCue.Confirm, true)
            }.padding(vertical = 18.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(code.chunked(4).joinToString(" "), style = text.number.copy(fontSize = 26.sp), color = c.text)
                Text(if (copied) "Код скопирован" else "Скопировать код", style = text.label, color = c.textMuted)
            }
        }
        MusicAction("Открыть Яндекс", {
            failed = runCatching {
                val url = Uri.parse(auth.verificationUrl)
                require(url.scheme == "https")
                ctx.startActivity(Intent(Intent.ACTION_VIEW, url))
            }.isFailure
        })
        Text(if (failed) "Открой в браузере ${auth.verificationUrl}" else "Ждём подтверждения. Плейлисты появятся автоматически.",
            style = text.body, color = c.textMuted)
        Text("Запросить новый код", Modifier.pressable(onClick = renew).padding(vertical = 15.dp), style = text.label, color = c.text)
    }
}

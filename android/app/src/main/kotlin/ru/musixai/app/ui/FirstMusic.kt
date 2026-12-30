package ru.musixai.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import ru.musixai.app.core.data.AccountRepository
import ru.musixai.app.core.data.AuthRepository
import ru.musixai.app.core.data.HomeRepository
import ru.musixai.app.core.data.LibraryRepository
import ru.musixai.app.core.data.SyncEngine
import ru.musixai.app.core.designsystem.MusixIcons
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.content.*
import ru.musixai.app.core.designsystem.text
import ru.musixai.app.core.designsystem.gesture.HapticCue
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.feature.imports.ImportRoute
import ru.musixai.app.feature.upload.UploadRoute
import javax.inject.Inject

internal enum class Stage { Check, Choose, Demo, Sync, Home }
private enum class Source { Menu, Files, Yandex }

@HiltViewModel
internal class FirstMusicViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val account: AccountRepository,
    private val sync: SyncEngine,
    private val home: HomeRepository,
    library: LibraryRepository,
) : ViewModel() {
    val count = library.trackCount
    var stage by mutableStateOf(Stage.Check)
        private set
    var failure by mutableStateOf<String?>(null)
        private set
    var remaining by mutableStateOf<Int?>(null)
        private set
    var demoCount by mutableStateOf<Int?>(null)
        private set
    var expected by mutableIntStateOf(0)
        private set
    private var working = false

    init {
        viewModelScope.launch { demoCount = runCatching { auth.instance().demoCount }.getOrNull() }
        viewModelScope.launch { remaining = runCatching { account.availableTracks() }.getOrNull() }
        run(Stage.Check)
    }

    fun choose() {
        if (!working) { stage = Stage.Choose; failure = null }
    }

    fun skip() {
        if (!working) viewModelScope.launch { auth.completeWelcome() }
    }

    // One session gate before the player shell. Do not repeat a successful demo POST on retry.
    fun run(next: Stage) {
        if (working) return
        working = true
        stage = next
        failure = null
        viewModelScope.launch {
            try {
                if (stage == Stage.Check) {
                    if (account.librarySize() > 0) auth.completeWelcome() else stage = Stage.Choose
                    return@launch
                }
                if (stage == Stage.Demo && expected == 0) {
                    expected = account.enableDemo()
                    if (expected <= 0) {
                        failure = "В демо пока нет треков. Выбери другой источник."
                        return@launch
                    }
                }
                stage = Stage.Sync
                sync.sync()
                val minimum = expected.coerceAtLeast(1)
                if (count.first() < minimum) {
                    failure = "Библиотека ещё обновляется. Повтори проверку через несколько секунд."
                    return@launch
                }
                stage = Stage.Home
                home.refresh()
                if (withTimeoutOrNull(12_000) { home.home.first { it.counts.tracks >= minimum } } == null) {
                    failure = "Главная ещё обновляется. Повтори проверку через несколько секунд."
                    return@launch
                }
                auth.completeWelcome()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failure = when (stage) {
                    Stage.Check -> "Не удалось проверить библиотеку. Проверь интернет и попробуй ещё раз."
                    Stage.Demo -> "Не удалось подключить демо-библиотеку. Попробуй ещё раз."
                    Stage.Home -> "Музыка сохранена. Не удалось открыть главную."
                    else -> if (expected > 0) "Не удалось синхронизировать демо-библиотеку." else "Не удалось обновить библиотеку."
                }
            } finally { working = false }
        }
    }
}

@Composable
internal fun FirstMusic() {
    // All three steps share a back-stack entry. Their ViewModels survive rotation and
    // switching sources, without carrying login details or file names into another session.
    NavHost(rememberNavController(), startDestination = "first-music") {
        composable("first-music") { StartContent() }
    }
}

@Composable
private fun StartContent(vm: FirstMusicViewModel = hiltViewModel()) {
    var source by rememberSaveable { mutableStateOf(Source.Menu) }
    val back = { source = Source.Menu }
    val enter = { vm.run(Stage.Sync) }
    val demo = { vm.run(Stage.Demo) }
    val c = MusixTheme.colors
    val text = MusixTheme.text
    val stage = vm.stage
    val failure = vm.failure
    BackHandler(enabled = source != Source.Menu && stage == Stage.Choose, onBack = back)
    BackHandler(enabled = failure != null && stage != Stage.Check, onBack = vm::choose)
    when {
        stage == Stage.Choose && source == Source.Files -> UploadRoute(onBack = back, onHome = enter)
        stage == Stage.Choose && source == Source.Yandex -> ImportRoute(onBack = back, onHome = enter,
            onDemo = if (vm.demoCount == 0) null else demo)
        else -> MusicPage {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                MusicBar(onBack = if (failure != null && stage != Stage.Check) vm::choose else null) {
                    if (stage == Stage.Choose || stage == Stage.Check && failure != null)
                        Text("Пропустить", Modifier.pressable(onClick = vm::skip).padding(vertical = 16.dp),
                            style = text.label, color = c.text)
                }
                Spacer(Modifier.height(48.dp))
                if (stage == Stage.Choose) {
                    Text("Твоя музыка", style = text.title, color = c.text)
                    Spacer(Modifier.height(10.dp))
                    Text("Откуда добавить первые треки?", style = text.body, color = c.textMuted)
                    Spacer(Modifier.height(28.dp))
                    MusicOption("Свои файлы", "Выбрать треки на телефоне", MusixIcons.ArrowUp) { source = Source.Files }
                    MusicOption("Яндекс Музыка", "Плейлисты и «Мне нравится»", MusixIcons.Star) { source = Source.Yandex }
                    if (vm.demoCount != 0) MusicOption("Демо-библиотека",
                        vm.demoCount?.let { "Слушать сразу · ${tracks(it)}" } ?: "Слушать сразу без загрузки",
                        MusixIcons.Library, HapticCue.Confirm, demo)
                    Spacer(Modifier.height(28.dp))
                    val quota = vm.remaining?.let { if (it == 0) "Лимит своих треков исчерпан." else "Можно добавить ещё ${tracks(it)}." }
                    val info = if (vm.demoCount != 0) "Демо не занимает лимит. Убрать его можно в настройках аккаунта на сайте." else null
                    Text(listOfNotNull(quota, info).joinToString(" "), style = text.caption, color = c.textMuted)
                } else if (failure != null) {
                    MusicError(failure)
                    Spacer(Modifier.height(24.dp))
                    MusicAction(if (vm.expected > 0) "Повторить проверку" else "Попробовать ещё раз", { vm.run(stage) })
                } else {
                    val count by vm.count.collectAsStateWithLifecycle(0)
                    when (stage) {
                        Stage.Check -> MusicProgress("Проверяем библиотеку", "Ищем твои треки")
                        Stage.Demo -> MusicProgress("Подключаем демо", "Добавляем подборку в аккаунт")
                        Stage.Home -> MusicProgress("Открываем главную", "Проверяем, что музыка доступна")
                        else -> MusicProgress("Обновляем библиотеку", "Главная откроется автоматически.", count, vm.expected)
                    }
                }
                Spacer(Modifier.height(28.dp))
            }
        }
    }
}

private fun tracks(n: Int): String {
    val unit = when {
        n % 100 in 11..14 -> "треков"
        n % 10 == 1 -> "трек"
        n % 10 in 2..4 -> "трека"
        else -> "треков"
    }
    return "$n $unit"
}

@Composable
private fun MusicOption(title: String, hint: String, icon: ImageVector, haptic: HapticCue? = null, onClick: () -> Unit) {
    val c = MusixTheme.colors
    Row(Modifier.fillMaxWidth().semantics { role = Role.Button }.pressable(haptic = haptic, onClick = onClick)
        .padding(vertical = 17.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(icon, null, Modifier.size(26.dp), tint = c.text)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MusixTheme.text.lead, color = c.text)
            Text(hint, style = MusixTheme.text.caption, color = c.textMuted)
        }
        Icon(MusixIcons.ChevronRight, null, Modifier.size(18.dp), tint = c.textMuted)
    }
}

package ru.musixai.app.feature.auth

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.drop
import ru.musixai.app.core.data.Registration
import ru.musixai.app.core.designsystem.MusixTheme
import ru.musixai.app.core.designsystem.content.*
import ru.musixai.app.core.designsystem.control.GlassField
import ru.musixai.app.core.designsystem.gesture.HapticCue
import ru.musixai.app.core.designsystem.gesture.LocalMusixHaptics
import ru.musixai.app.core.designsystem.gesture.pressable
import ru.musixai.app.core.designsystem.motion.rememberReducedMotion
import ru.musixai.app.core.designsystem.surface.LargeTitleHeader
import ru.musixai.app.core.designsystem.text

@Composable
fun LoginRoute(vm: AuthViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    LoginScreen(ui, vm::edit, vm::saveServer, vm::submit, vm::checkServer)
}

@Composable
fun LoginScreen(ui: AuthUi, edit: (AuthUi.() -> AuthUi) -> Unit, saveServer: (String) -> Unit,
                submit: () -> Unit, retry: () -> Unit) {
    val focus = LocalFocusManager.current
    val haptics = LocalMusixHaptics.current
    val c = MusixTheme.colors
    val text = MusixTheme.text
    // Passwords live only in memory. Keep edits through rotation, never in the saved state bundle.
    val email = remember { TextFieldState(ui.email) }
    val password = remember(ui.server, ui.editingServer) { TextFieldState(ui.password) }
    val invite = remember(ui.server, ui.editingServer) { TextFieldState(ui.invite) }
    fun capture() = edit {
        copy(email = email.text.toString(), password = password.text.toString(), invite = invite.text.toString().trim())
    }
    LaunchedEffect(email, password, invite) {
        snapshotFlow { Triple(email.text.toString(), password.text.toString(), invite.text.toString()) }
            .drop(1).collect { capture() }
    }
    val send = {
        focus.clearFocus()
        capture()
        if (!ui.busy && ui.copy(email = email.text.toString(), password = password.text.toString(),
                invite = invite.text.toString()).problem() != null) haptics.perform(HapticCue.Reject, fromUser = true)
        submit()
    }
    BackHandler(enabled = ui.editingServer) { edit { copy(editingServer = false) } }
    val index = if (ui.register) 1 else 0
    val progress by animateFloatAsState(index.toFloat(), tween(if (rememberReducedMotion()) 0 else 220), label = "auth tab")
    MusicPage {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val small = maxHeight < 520.dp
            val showBrand = maxHeight >= 390.dp
            val compact = maxWidth.value / LocalDensity.current.fontScale < 308f
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight)
                .padding(bottom = 12.dp)) {
                if (ui.editingServer) {
                    val draft = remember(ui.server) { TextFieldState(ui.server) }
                    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        MusicBar(onBack = { edit { copy(editingServer = false) } })
                        Text("Сервер MusiX", style = text.title, color = c.text)
                        GlassField(draft, "musixai.ru", keyboardType = KeyboardType.Uri, neutral = true,
                            onSubmit = { saveServer(draft.text.toString()) })
                        ui.error?.let { MusicError(it) }
                        MusicAction("Сохранить", { saveServer(draft.text.toString()) })
                    }
                } else {
                    if (showBrand) {
                        Box(Modifier.padding(horizontal = 20.dp)) { MusicBar() }
                        Spacer(Modifier.height(if (small) 4.dp else 48.dp))
                    }
                    LargeTitleHeader(listOf("Вход", "Регистрация"), index, { progress }, { if (compact) .85f else 0f },
                        onSelect = { i ->
                            focus.clearFocus()
                            if (index != i) edit { copy(register = i == 1) }
                        }, toolsWidth = 0.dp, veilColor = Color.Transparent)
                    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        when {
                            ui.register && ui.checking -> Text("Проверяем доступность регистрации…", style = text.body, color = c.textMuted)
                            ui.register && ui.registration == null -> {
                                MusicError("Не удалось проверить доступность регистрации. Проверь интернет.")
                                MusicAction("Попробовать ещё раз", retry)
                            }
                            ui.register && ui.registration == Registration.Closed ->
                                Text("Регистрация на этом сервере закрыта. Если у тебя есть аккаунт, выбери «Вход».",
                                    style = text.body, color = c.textMuted)
                            else -> {
                                GlassField(email, "Электронная почта", Modifier.semantics { contentDescription = "Электронная почта" },
                                    imeAction = ImeAction.Next, keyboardType = KeyboardType.Email, neutral = true, enabled = !ui.busy)
                                key(index) {
                                    GlassField(password, "Пароль", Modifier.semantics { contentDescription = "Пароль" },
                                        imeAction = if (ui.needsInvite) ImeAction.Next else ImeAction.Go,
                                        onSubmit = if (ui.needsInvite) null else send,
                                        keyboardType = KeyboardType.Password, neutral = true, enabled = !ui.busy)
                                }
                                if (ui.register) Text("Пароль от 8 символов", Modifier.padding(start = 16.dp),
                                    style = text.caption, color = c.textMuted)
                                if (ui.needsInvite) {
                                    GlassField(invite, "Код приглашения", keyboardType = KeyboardType.Ascii, neutral = true,
                                        imeAction = ImeAction.Go, onSubmit = send, enabled = !ui.busy)
                                    Text("Код можно получить у владельца сервера.", style = text.caption, color = c.textMuted)
                                }
                                ui.error?.let { MusicError(it) }
                                Spacer(Modifier.height(2.dp))
                                MusicAction(when {
                                    ui.busy && ui.register -> "Создаём аккаунт…"
                                    ui.busy -> "Входим…"
                                    ui.register -> "Создать аккаунт"
                                    else -> "Войти"
                                }, send, busy = ui.busy)
                            }
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                    Spacer(Modifier.weight(1f))
                    Row(Modifier.fillMaxWidth().pressable(!ui.busy) { focus.clearFocus(); edit { copy(editingServer = true) } }
                        .heightIn(min = 48.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(ui.server.substringAfter("://"), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = text.caption, color = c.textMuted)
                        Text("Сменить сервер", style = text.label, color = c.textMuted)
                    }
                }
            }
        }
    }
}

package ru.musixai.app.feature.auth

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.musixai.app.core.common.ApiError
import ru.musixai.app.core.data.AuthRepository
import ru.musixai.app.core.data.Registration
import java.net.URI
import javax.inject.Inject

@Immutable
data class AuthUi(
    val server: String = "",
    val editingServer: Boolean = false,
    val registration: Registration? = null,
    val checking: Boolean = true,
    val register: Boolean = false,
    val email: String = "",
    val password: String = "",
    val invite: String = "",
    val busy: Boolean = false,
    val error: String? = null,
) {
    val needsInvite get() = register && registration == Registration.Invite
    fun problem(): String? = when {
        email.trim().length !in 3..254 || !Regex("""[^@\s]+@[^@\s]+""").matches(email.trim()) -> "Проверь адрес электронной почты."
        password.isEmpty() -> "Введи пароль."
        register && password.length < 8 -> "Придумай пароль от 8 символов."
        password.length > 256 -> "В пароле должно быть не больше 256 символов."
        needsInvite && invite.isBlank() -> "Введи код приглашения."
        else -> null
    }
}

@HiltViewModel
class AuthViewModel @Inject constructor(private val auth: AuthRepository) : ViewModel() {
    private val _ui = MutableStateFlow(AuthUi())
    val ui: StateFlow<AuthUi> = _ui
    private var request: Job? = null

    init {
        viewModelScope.launch {
            auth.server.collect { server ->
                _ui.update { it.copy(server = server, registration = null, invite = "", editingServer = false) }
                checkServer()
            }
        }
    }

    fun edit(f: AuthUi.() -> AuthUi) = _ui.update { if (it.busy) it else it.f().copy(error = null) }

    fun checkServer() {
        request?.cancel()
        request = viewModelScope.launch {
            _ui.update { it.copy(checking = true) }
            val mode = runCatching { auth.instance().registration }.getOrNull()
            ensureActive()
            _ui.update { it.copy(checking = false, registration = mode) }
        }
    }

    fun saveServer(url: String) {
        val target = AuthRepository.normalizeServer(url)
        val valid = runCatching { URI(target).let { !it.host.isNullOrBlank() && it.userInfo == null &&
            it.rawQuery == null && it.rawFragment == null && it.path.isNullOrEmpty() &&
            it.scheme in listOf("https", "http") && it.port in -1..65535 } }.getOrDefault(false)
        if (!valid) { _ui.update { it.copy(error = "Проверь адрес сервера.") }; return }
        viewModelScope.launch {
            auth.setServer(target)
            _ui.update { it.copy(editingServer = false, error = null, password = "", invite = "") }
        }
    }

    fun submit() {
        val s = _ui.value
        if (s.busy || s.editingServer || s.register && (s.registration == null || s.registration == Registration.Closed)) return
        s.problem()?.let { message -> _ui.update { it.copy(error = message) }; return }
        _ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                if (s.register) auth.register(s.email, s.password, s.invite.takeIf { s.needsInvite })
                else auth.login(s.email, s.password)
                _ui.update { it.copy(busy = false, register = false, password = "", invite = "") }
            } catch (e: Exception) {
                val status = (e as? ApiError)?.status
                val message = when {
                    status == 401 -> "Неверная почта или пароль. Попробуй ещё раз."
                    status == 409 -> "Эта почта уже зарегистрирована. Выбери «Вход»."
                    status == 429 -> "Слишком много попыток. Попробуй чуть позже."
                    status == 403 && s.register -> "Регистрация на сервере закрыта."
                    s.needsInvite && status in listOf(400, 404, 422) -> "Приглашение недействительно или уже использовано. Проверь код."
                    s.register && (status == 400 || e is TimeoutCancellationException) -> "Проверка регистрации не прошла. Попробуй ещё раз."
                    status == 422 -> "Проверь почту и пароль."
                    status != null -> "Сервер временно недоступен. Попробуй ещё раз."
                    else -> "Нет связи с сервером. Проверь интернет и попробуй ещё раз."
                }
                _ui.update { it.copy(busy = false, error = message) }
                if (s.register && status in listOf(400, 403)) checkServer()
            }
        }
    }
}

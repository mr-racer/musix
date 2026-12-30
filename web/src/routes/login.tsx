import { useQuery } from "@tanstack/react-query";
import { createFileRoute, Link, redirect, useNavigate } from "@tanstack/react-router";
import { useEffect, useRef, useState, type FormEvent } from "react";
import { AuthError, authReady, login, register } from "../api/auth";
import { solveChallenge } from "../api/pow";
import { instanceQuery } from "../api/queries";
import { coverUrl } from "../landing/data";
import { SilkCanvas } from "../landing/SilkCanvas";
import { BrandMark } from "../ui/Brand";
import css from "./login.module.css";

type Search = {
  invite?: string;
  next?: string;
  tab?: "login" | "register";
  intent?: "yandex" | "demo" | "files";
};

export const Route = createFileRoute("/login")({
  validateSearch: (s: Record<string, unknown>): Search => ({
    invite: typeof s.invite === "string" ? s.invite : undefined,
    next: typeof s.next === "string" && s.next.startsWith("/") ? s.next : undefined,
    tab: s.tab === "login" || s.tab === "register" ? s.tab : undefined,
    intent: s.intent === "yandex" || s.intent === "demo" || s.intent === "files" ? s.intent : undefined,
  }),
  beforeLoad: async ({ context, search }) => {
    if ((await authReady()) === "in") throw redirect({ to: search.next ?? "/" });
    const inst = await context.queryClient.ensureQueryData(instanceQuery);
    if (inst.setupRequired) throw redirect({ to: "/setup" });
  },
  component: Login,
});

function Login() {
  const { invite, next, tab: initialTab, intent } = Route.useSearch();
  const nav = useNavigate();
  const inst = useQuery(instanceQuery).data;
  const regMode = inst?.registration ?? "invite";
  const allowReg = regMode !== "closed";
  const needInvite = regMode === "invite" || !!invite;

  const [tab, setTab] = useState<"login" | "register">(
    allowReg ? initialTab ?? (invite || intent ? "register" : "login") : "login",
  );
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [showPw, setShowPw] = useState(false);
  const [code, setCode] = useState(invite ?? "");
  const challenge = useRef<ReturnType<typeof solveChallenge> | null>(null);
  const [powState, setPowState] = useState<"idle" | "solving" | "ready" | "error">("idle");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  // Submitting during the automatic check must await the same request.
  function checkBrowser() {
    if (challenge.current) return challenge.current;
    setPowState("solving");
    const request = solveChallenge();
    challenge.current = request;
    void request.then(
      () => { if (challenge.current === request) setPowState("ready"); },
      () => {
        if (challenge.current !== request) return;
        challenge.current = null;
        setPowState("error");
      },
    );
    return request;
  }

  useEffect(() => {
    if (tab === "register" && regMode === "open" && !invite) void checkBrowser();
  }, [tab, regMode, invite]);

  async function submit(e: FormEvent) {
    e.preventDefault();
    if (busy) return;
    setBusy(true);
    setError("");
    try {
      if (tab === "login") {
        await login(email.trim(), password);
        await nav({ to: next ?? "/", replace: true });
      } else {
        let solved = !code.trim() && regMode === "open" ? await checkBrowser() : null;
        if (solved && solved.expiresAt <= Date.now() + 2000) {
          challenge.current = null;
          solved = await checkBrowser();
        }
        await register({
          email: email.trim(),
          password,
          ...(code.trim() ? { inviteCode: code.trim() } : {}),
          ...(solved?.solution ?? {}),
        });
        await nav({ to: "/welcome", search: intent ? { intent } : {}, replace: true });
      }
    } catch (err) {
      // The server consumes a successful browser check even if the email is taken.
      if (tab === "register" && challenge.current) {
        challenge.current = null;
        setPowState("idle");
      }
      const status = err instanceof AuthError ? err.status : 0;
      setError(
        status === 401 ? "Неверный email или пароль"
        : status === 409 ? "Эта почта уже зарегистрирована. Войди или укажи другую почту."
        : status === 403 ? "Регистрация сейчас закрыта"
        : status === 429 ? "Слишком много попыток. Подожди минуту и попробуй снова."
        : status === 422 ? "Проверь почту и пароль. В пароле должно быть от 8 до 256 символов."
        : err instanceof AuthError && status === 400
          ? (needInvite ? "Инвайт недействителен, использован или истёк" : "Не удалось пройти проверку браузера — нажми ещё раз")
        : "Не удалось связаться с MusiX. Проверь подключение и попробуй ещё раз.",
      );
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className={css.screen}>
      <div className={css.bg}>
        <SilkCanvas palette="weeknd" className={css.canvas} />
      </div>

      <header className={css.top}>
        <Link to="/" className={css.brand}>
          <BrandMark size={32} />
          <span className={css.word}>Musi<em>X</em></span>
        </Link>
        <span className={css.pillTag}>
          {regMode === "open" ? "Без приглашения" : regMode === "invite" ? "Вход по приглашению" : "Вход в аккаунт"}
        </span>
      </header>

      <div className={css.wrap}>
        <div className={css.hero}>
          <div className={css.eyebrow}>Твой личный стриминг</div>
          <h1 className={css.title}>Музыка, которая знает о&nbsp;песнях больше</h1>
          <p className={css.lede}>
            Перенеси плейлисты из Яндекс Музыки или загрузи свои файлы. Слушай любимое и&nbsp;открывай новое в&nbsp;«Волне».
          </p>
          <div className={css.miniFan}>
            <div className={css.miniCovers} aria-hidden="true">
              <div className={css.mc}><img src={coverUrl("queen")} alt="" /></div>
              <div className={css.mc}><img src={coverUrl("daft")} alt="" /></div>
              <div className={css.mc}><img src={coverUrl("weeknd")} alt="" /></div>
            </div>
            <div className={css.miniNote}>
              <b>5 500+ треков в lossless</b> в демо-библиотеке. Её можно подключить сразу после регистрации.
            </div>
          </div>
        </div>

        <div className={css.bezel}>
          <form className={css.card} onSubmit={submit}>
            {allowReg && (
              <div className={css.tabs} role="tablist" aria-label="Аккаунт MusiX">
                <button
                  type="button"
                  role="tab"
                  disabled={busy}
                  aria-selected={tab === "register"}
                  className={tab === "register" ? css.tabOn : css.tab}
                  onClick={() => { setTab("register"); setError(""); }}
                >
                  Регистрация
                </button>
                <button
                  type="button"
                  role="tab"
                  disabled={busy}
                  aria-selected={tab === "login"}
                  className={tab === "login" ? css.tabOn : css.tab}
                  onClick={() => { setTab("login"); setError(""); }}
                >
                  Войти
                </button>
              </div>
            )}

            {tab === "register" && intent && (
              <div className={css.intentHint}>
                {intent === "yandex"
                  ? "Создай аккаунт MusiX. На следующем шаге подключишь Яндекс Музыку по коду."
                  : intent === "files"
                    ? "Создай аккаунт MusiX, чтобы выбрать файлы на устройстве."
                    : "После регистрации сможешь включить демо-библиотеку."}
              </div>
            )}

            <div className={css.fieldWrap}>
              <label htmlFor="mx-email">Почта</label>
              <input
                id="mx-email"
                className={css.input}
                type="email"
                required
                maxLength={254}
                autoFocus={matchMedia("(pointer:fine)").matches}
                placeholder="you@example.com"
                autoComplete="email"
                inputMode="email"
                autoCapitalize="none"
                spellCheck={false}
                value={email}
                onChange={(e) => setEmail(e.target.value)}
              />
            </div>

            <div className={css.fieldWrap}>
              <label htmlFor="mx-pw">{tab === "register" ? "Пароль (от 8 символов)" : "Пароль"}</label>
              <div className={css.inpBox}>
                <input
                  id="mx-pw"
                  className={css.input}
                  type={showPw ? "text" : "password"}
                  required
                  placeholder="••••••••"
                  autoComplete={tab === "register" ? "new-password" : "current-password"}
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  maxLength={256}
                  minLength={tab === "register" ? 8 : undefined}
                />
                <button type="button" className={css.eye} aria-label={showPw ? "Скрыть пароль" : "Показать пароль"} onClick={() => setShowPw((v) => !v)}>
                  {showPw ? "скрыть" : "показать"}
                </button>
              </div>
            </div>

            {tab === "register" && needInvite && (
              <div className={css.fieldWrap}>
                <label htmlFor="mx-invite">Инвайт-код</label>
                <input
                  id="mx-invite"
                  className={`${css.input} ${css.code}`}
                  required
                  maxLength={64}
                  placeholder="код приглашения"
                  autoComplete="one-time-code"
                  autoCapitalize="characters"
                  spellCheck={false}
                  value={code}
                  onChange={(e) => setCode(e.target.value)}
                />
              </div>
            )}

            {tab === "register" && regMode === "open" && !needInvite && powState !== "idle" && (
              <div className={css.powRow} role="status">
                <span className={powState === "solving" ? css.powSpin : powState === "error" ? css.powWarning : css.powDot} aria-hidden="true">
                  {powState === "ready" ? "✓" : powState === "error" ? "!" : ""}
                </span>
                <span>
                  {powState === "ready"
                    ? "Проверка браузера пройдена"
                    : powState === "error"
                      ? "Повторим проверку при отправке"
                      : "Проверяем браузер…"}
                </span>
              </div>
            )}

            {error && <div className={css.error} role="alert">{error}</div>}

            <button type="submit" disabled={busy} data-busy={busy || undefined} className={css.submit}>
              <span>{busy ? (tab === "register" ? "Создаём аккаунт…" : "Входим…") : tab === "login" ? "Войти" : "Создать аккаунт"}</span>
              <span className={css.submitRing} aria-hidden="true">
                {busy ? (
                  <svg width="14" height="14" viewBox="0 0 16 16" fill="none" className={css.btnSpin}>
                    <circle cx="8" cy="8" r="5.5" stroke="currentColor" strokeOpacity="0.22" strokeWidth="1.8" />
                    <path d="M8 2.5A5.5 5.5 0 0 1 13.5 8" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" />
                  </svg>
                ) : (
                  <svg width="14" height="14" viewBox="0 0 16 16" fill="none">
                    <path d="M3 8h10M9 4l4 4-4 4" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" />
                  </svg>
                )}
              </span>
            </button>

            {tab === "register" && (
              <p className={css.note}>
                Сохрани пароль. Восстановить его по почте пока нельзя.
              </p>
            )}
            {!allowReg && (
              <p className={css.note}>Регистрация новых аккаунтов сейчас закрыта владельцем сервера.</p>
            )}
          </form>
        </div>
      </div>
    </div>
  );
}

import { useQuery } from "@tanstack/react-query";
import { createFileRoute, Link, redirect, useNavigate } from "@tanstack/react-router";
import { useEffect, useRef, useState, type FormEvent } from "react";
import { AuthError, authReady, login, register } from "../api/auth";
import { solveChallenge } from "../api/pow";
import { instanceQuery } from "../api/queries";
import { coverUrl } from "../landing/data";
import { SilkCanvas } from "../landing/SilkCanvas";
import { BrandMark } from "../ui/Brand";
import { controls } from "../ui/controls";
import css from "./login.module.css";

type Search = {
  invite?: string;
  next?: string;
  tab?: "login" | "register";
  intent?: "yandex" | "demo";
};

export const Route = createFileRoute("/login")({
  validateSearch: (s: Record<string, unknown>): Search => ({
    invite: typeof s.invite === "string" ? s.invite : undefined,
    next: typeof s.next === "string" && s.next.startsWith("/") ? s.next : undefined,
    tab: s.tab === "login" || s.tab === "register" ? s.tab : undefined,
    intent: s.intent === "yandex" || s.intent === "demo" ? s.intent : undefined,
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
  const regMode = (inst as { registration?: string } | undefined)?.registration ?? "invite";
  const allowReg = regMode !== "closed";
  const needInvite = regMode === "invite" || !!invite;

  const [tab, setTab] = useState<"login" | "register">(
    initialTab ?? (invite || intent ? "register" : "login"),
  );
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [showPw, setShowPw] = useState(false);
  const [code, setCode] = useState(invite ?? "");
  const [pow, setPow] = useState<{ powToken: string; powNonce: string } | null>(null);
  const [powState, setPowState] = useState<"idle" | "solving" | "ready" | "error">("idle");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  const powRunRef = useRef(0);

  // Pre-solve browser PoW quietly while listener fills out registration
  useEffect(() => {
    if (tab !== "register" || regMode !== "open" || invite || pow) return;
    const run = ++powRunRef.current;
    setPowState("solving");
    void solveChallenge().then(
      (res) => { if (powRunRef.current === run) { setPow(res); setPowState("ready"); } },
      () => { if (powRunRef.current === run) setPowState("error"); },
    );
    return () => { powRunRef.current++; };
  }, [tab, regMode, invite, pow]);

  async function submit(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError("");
    try {
      if (tab === "login") {
        await login(email.trim(), password);
        await nav({ to: next ?? "/", replace: true });
      } else {
        let solved = pow;
        if (!code.trim() && regMode === "open" && !solved) {
          solved = await solveChallenge();
          setPow(solved);
          setPowState("ready");
        }
        await register({
          email: email.trim(),
          password,
          ...(code.trim() ? { inviteCode: code.trim() } : {}),
          ...(solved ?? {}),
        });
        await nav({ to: "/welcome", search: intent ? { intent } : {}, replace: true });
      }
    } catch (err) {
      if (tab === "register") {
        // Challenge tokens are single-use: reset so retry gets a fresh one cleanly
        setPow(null);
        setPowState("idle");
      }
      const status = err instanceof AuthError ? err.status : 0;
      setError(
        status === 401 ? "Неверный email или пароль"
        : status === 409 ? "Этот email уже зарегистрирован"
        : status === 403 ? "Регистрация сейчас закрыта"
        : status === 429 ? "Слишком много попыток — подожди минуту"
        : err instanceof AuthError && status === 400
          ? (needInvite ? "Инвайт недействителен, использован или истёк" : "Не удалось пройти проверку браузера — нажми ещё раз")
        : "Сервер не отвечает",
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
          {regMode === "open" ? "Открытая регистрация · без инвайта" : regMode === "invite" ? "Вход по приглашению" : "Вход в аккаунт"}
        </span>
      </header>

      <div className={css.wrap}>
        <div className={css.hero}>
          <div className={css.eyebrow}>Твой личный стриминг</div>
          <h1 className={css.title}>Музыка, которая знает о&nbsp;песнях больше</h1>
          <p className={css.lede}>
            Перенеси плейлисты из Яндекса без пароля, настраивай волну между любимым и&nbsp;новым и&nbsp;сразу слушай подборку на&nbsp;5&nbsp;500+ треков в&nbsp;lossless, пока твоя медиатека доезжает.
          </p>
          <div className={css.miniFan}>
            <div className={css.miniCovers} aria-hidden="true">
              <div className={css.mc}><img src={coverUrl("queen")} alt="" /></div>
              <div className={css.mc}><img src={coverUrl("daft")} alt="" /></div>
              <div className={css.mc}><img src={coverUrl("weeknd")} alt="" /></div>
            </div>
            <div className={css.miniNote}>
              <b>5 500+ треков в lossless</b> доступны сразу после входа — не нужно ждать окончания импорта
            </div>
          </div>
        </div>

        <div className={css.bezel}>
          <form className={css.card} onSubmit={submit}>
            {allowReg && (
              <div className={css.tabs} role="tablist">
                <button
                  type="button"
                  role="tab"
                  aria-selected={tab === "register"}
                  className={tab === "register" ? css.tabOn : css.tab}
                  onClick={() => { setTab("register"); setError(""); }}
                >
                  Регистрация
                </button>
                <button
                  type="button"
                  role="tab"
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
                  ? "Создай аккаунт — на следующем экране откроем подключение Яндекс Музыки по коду."
                  : "Создай аккаунт — сразу откроем подключение демо-библиотеки на 5 500+ треков в lossless."}
              </div>
            )}

            <div className={css.fieldWrap}>
              <label htmlFor="mx-email">Почта</label>
              <input
                id="mx-email"
                className={css.input}
                type="email"
                required
                autoFocus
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
                  minLength={tab === "register" ? 8 : undefined}
                />
                <button type="button" className={css.eye} onClick={() => setShowPw((v) => !v)}>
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
                  placeholder="код приглашения"
                  autoComplete="one-time-code"
                  autoCapitalize="characters"
                  spellCheck={false}
                  value={code}
                  onChange={(e) => setCode(e.target.value)}
                />
              </div>
            )}

            {tab === "register" && regMode === "open" && !needInvite && (
              <div className={css.powRow}>
                <span className={powState === "ready" ? css.powDot : css.powSpin} aria-hidden="true">
                  {powState === "ready" ? "✓" : ""}
                </span>
                <span>
                  {powState === "ready"
                    ? "Проверка браузера пройдена автоматически"
                    : powState === "error"
                      ? "Проверка выполнится при отправке формы"
                      : "Проверяем браузер…"}
                </span>
              </div>
            )}

            {error && <div className={controls.error} role="alert">{error}</div>}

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
                Запиши пароль — сброса по почте сейчас нет. Сразу после создания аккаунта перейдём к музыке.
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

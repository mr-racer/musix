import { useQuery, useQueryClient } from "@tanstack/react-query";
import { createFileRoute, Link, useNavigate } from "@tanstack/react-router";
import { useEffect, useMemo, useRef, useState } from "react";
import { api, ApiError, ok } from "../../api/client";
import { sync } from "../../api/sync";
import { coverUrl, HERO_CARDS } from "../../landing/data";
import { SilkCanvas } from "../../landing/SilkCanvas";
import { linkQuery, sourcesQuery } from "../../library/AddMusic";
import { addFiles, trackSync, useInbox } from "../../library/inbox";
import { keyOf, type Source } from "../../library/YandexPicker";
import { BrandMark } from "../../ui/Brand";
import { toast } from "../../ui/toast";
import { YandexBadge } from "../../ui/YandexBadge";
import css from "./welcome.module.css";

type Search = { intent?: "yandex" | "demo" };

export const Route = createFileRoute("/_app/welcome")({
  validateSearch: (s: Record<string, unknown>): Search => ({
    intent: s.intent === "yandex" || s.intent === "demo" ? s.intent : undefined,
  }),
  component: Welcome,
});

function Arrow() {
  return (
    <span className={css.ring} aria-hidden="true">
      <svg width="14" height="14" viewBox="0 0 16 16" fill="none">
        <path d="M3 8h10M9 4l4 4-4 4" stroke="currentColor" strokeWidth="1.85" strokeLinecap="round" strokeLinejoin="round" />
      </svg>
    </span>
  );
}

function Welcome() {
  const { intent } = Route.useSearch();
  const nav = useNavigate();
  const qc = useQueryClient();

  const link = useQuery(linkQuery).data;
  const linked = !!link?.linked;
  const sourcesQ = useQuery({ ...sourcesQuery, enabled: linked });
  const sources = useMemo(() => (sourcesQ.data ?? []) as Source[], [sourcesQ.data]);

  const [session, setSession] = useState<{ id: string; code: string; url: string } | null>(null);
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [step, setStep] = useState<"choose" | "importing">("choose");
  const [busyYandex, setBusyYandex] = useState(false);
  const [busyDemo, setBusyDemo] = useState(false);
  const [demoReady, setDemoReady] = useState(false);
  const [err, setErr] = useState("");
  const [dropOver, setDropOver] = useState(false);
  const fileRef = useRef<HTMLInputElement>(null);

  const inbox = useInbox();
  const uploadRows = inbox.rows.filter((r) => !r.gone);
  const [factIdx, setFactIdx] = useState(0);

  // Pre-select "Мне нравится" when Yandex sources load
  useEffect(() => {
    if (!sources.length || selected.size > 0) return;
    const liked = sources.find((s) => keyOf(s.source) === "likes") ?? sources[0];
    if (liked) setSelected(new Set([keyOf(liked.source)]));
  }, [sources, selected.size]);

  // Poll Yandex OAuth device code session every 3s
  useEffect(() => {
    if (!session) return;
    const t = setInterval(async () => {
      const s = await ok(
        api.GET("/api/v2/imports/yandex/auth/{session_id}", { params: { path: { session_id: session.id } } }),
      ).catch(() => null);
      if (!s || s.status === "pending") return;
      clearInterval(t);
      setSession(null);
      void qc.invalidateQueries({ queryKey: ["ym-link"] });
      void qc.invalidateQueries({ queryKey: ["ym-sources"] });
    }, 3000);
    return () => clearInterval(t);
  }, [session, qc]);

  // Rotate verified facts during import
  useEffect(() => {
    if (step !== "importing") return;
    const t = setInterval(() => setFactIdx((i) => (i + 1) % HERO_CARDS.length), 5500);
    return () => clearInterval(t);
  }, [step]);

  async function startYandexAuth() {
    setErr("");
    setBusyYandex(true);
    try {
      const a = await ok(api.POST("/api/v2/imports/yandex/auth"));
      setSession({ id: a.sessionId, code: a.userCode, url: a.verificationUrl });
    } catch {
      setErr("Яндекс сейчас не отвечает — попробуй через минуту");
    } finally {
      setBusyYandex(false);
    }
  }

  async function startYandexImport() {
    const chosen = sources.filter((s) => selected.has(keyOf(s.source)));
    if (!chosen.length) return;
    setErr("");
    setBusyYandex(true);
    try {
      const payload = chosen.map((s) => s.source);
      const total = chosen.reduce((acc, s) => acc + s.trackCount, 0);
      const res = await ok(api.POST("/api/v2/imports/yandex/import", { body: { sources: payload } }));
      trackSync(res.jobId, Math.min(total, 1000));
      setStep("importing");
    } catch (e) {
      setErr(e instanceof ApiError && e.status === 409 ? "Переезд уже запущен" : "Не удалось запустить импорт — попробуй ещё раз");
    } finally {
      setBusyYandex(false);
    }
  }

  async function enableDemo(goHomeAfter: boolean) {
    setErr("");
    setBusyDemo(true);
    try {
      await ok(api.POST("/api/v2/library/demo"));
      await sync().catch(() => undefined);
      await qc.invalidateQueries({ queryKey: ["home"] });
      await qc.invalidateQueries({ queryKey: ["library-summary"] });
      await qc.invalidateQueries({ queryKey: ["stats"] });
      setDemoReady(true);
      toast("Подключена демо-библиотека на 5 500+ треков");
      if (goHomeAfter) await nav({ to: "/", replace: true });
    } catch {
      setErr("Не удалось подключить подборку — попробуй ещё раз");
    } finally {
      setBusyDemo(false);
    }
  }

  const syncProgress = inbox.sync;
  const pct = syncProgress && syncProgress.total > 0 ? Math.min(1, syncProgress.done / syncProgress.total) : 0.12;
  const fact = HERO_CARDS[factIdx]!;

  return (
    <div className={css.screen}>
      <div className={css.bg}>
        <SilkCanvas palette="daft" className={css.canvas} />
      </div>

      <header className={css.top}>
        <Link to="/" className={css.brand}>
          <BrandMark size={32} />
          <span className={css.word}>Musi<em>X</em></span>
        </Link>
        <Link to="/" className={css.skip} style={{ whiteSpace: "nowrap" }}>
          Пропустить ›
        </Link>
      </header>

      {step === "choose" ? (
        <main className={css.wrap}>
          <div className={css.eyebrow}>Шаг 1 из 2 · Откуда музыка</div>
          <h1 className={css.h1}>Как наполним библиотеку?</h1>
          <p className={css.lede}>
            Забери свои плейлисты из Яндекс Музыки, начни с&nbsp;готовой демо-библиотеки на&nbsp;5&nbsp;500+ треков в&nbsp;lossless или скинь файлы с&nbsp;компьютера.
          </p>

          {err && <div className={css.err} style={{ marginBottom: 18 }}>{err}</div>}

          <div className={css.paths}>
            {/* Primary Yandex Card */}
            <div className={css.bezel}>
              <div className={css.cardMain}>
                <div className={css.pathHead}>
                  <YandexBadge size={42} />
                  <div>
                    <h2>Перенести из Яндекс Музыки</h2>
                    <small>Плейлисты и «Мне нравится» по одноразовому коду — без пароля</small>
                  </div>
                </div>

                {!linked ? (
                  <>
                    <p className={css.copy}>
                      Подключи Яндекс за один шаг: нажми кнопку ниже и&nbsp;подтверди короткий код на&nbsp;странице Яндекса. Пока треки скачиваются и&nbsp;обрабатываются, можно сразу слушать демо-каталог в&nbsp;lossless.
                    </p>
                    <div className={css.rowAct}>
                      <button
                        type="button"
                        className={css.cta}
                        disabled={busyYandex}
                        onClick={() => void startYandexAuth()}
                      >
                        <span>{session ? "Создать новый код" : busyYandex ? "Запрашиваем код…" : "Подключить Яндекс"}</span>
                        <Arrow />
                      </button>
                      <span className={css.limitTag}>лимит на личные загрузки · до 1 000 треков</span>
                    </div>
                    {session && (
                      <div className={css.codeBox}>
                        <p>
                          Открой{" "}
                          <a href={session.url} target="_blank" rel="noreferrer">
                            {session.url.replace(/^https?:\/\//, "")}
                          </a>{" "}
                          и введи этот код:
                        </p>
                        <div className={css.digits}>
                          {session.code.split("").map((c, i) => (
                            <span key={i} style={{ ["--i" as string]: i }}>{c}</span>
                          ))}
                        </div>
                        <small style={{ color: "var(--subtle)", fontSize: 12.5 }}>
                          Окно обновится само сразу после подтверждения
                        </small>
                      </div>
                    )}
                  </>
                ) : (
                  <>
                    <p className={css.copy}>
                      Яндекс подключён. Выбери, что забрать в библиотеку:
                    </p>
                    {sourcesQ.isPending ? (
                      <p className={css.copy}>Загружаем список плейлистов…</p>
                    ) : (
                      <div className={css.sourcesList}>
                        {sources.map((s) => {
                          const k = keyOf(s.source);
                          const on = selected.has(k);
                          return (
                            <button
                              key={k}
                              type="button"
                              className={`${css.srcItem} ${on ? css.srcItemOn : ""}`}
                              onClick={() => {
                                setSelected((prev) => {
                                  const next = new Set(prev);
                                  if (next.has(k)) next.delete(k);
                                  else next.add(k);
                                  return next;
                                });
                              }}
                            >
                              <span>{on ? "✓ " : ""}{s.title}</span>
                              <small>{s.trackCount}</small>
                            </button>
                          );
                        })}
                      </div>
                    )}
                    <button
                      type="button"
                      className={css.cta}
                      disabled={busyYandex || selected.size === 0}
                      onClick={() => void startYandexImport()}
                    >
                      <span>{busyYandex ? "Запускаем переезд…" : "Перенести выбранное"}</span>
                      <Arrow />
                    </button>
                  </>
                )}
              </div>
            </div>

            {/* Right column: Demo Catalog + Desktop Upload */}
            <div className={css.sideCol}>
              <div className={css.bezel}>
                <div className={css.cardSide} style={intent === "demo" ? { borderColor: "rgba(155,135,255,.45)" } : undefined}>
                  <div className={css.demoFan} aria-hidden="true">
                    {["queen", "mj", "daft", "weeknd", "billie"].map((k) => (
                      <img key={k} src={coverUrl(k)} alt="" />
                    ))}
                  </div>
                  <h3 className={css.sideTitle}>Начать с демо-библиотеки</h3>
                  <p className={css.copy}>
                    5&nbsp;500+ западных треков в&nbsp;lossless (от&nbsp;Queen и&nbsp;Daft Punk до&nbsp;Billie Eilish). Играет мгновенно и&nbsp;не&nbsp;расходует лимит в&nbsp;1&nbsp;000 загрузок.
                  </p>
                  <button
                    type="button"
                    className={`${css.cta} ${intent === "demo" ? "" : css.ctaSec}`}
                    disabled={busyDemo}
                    onClick={() => void enableDemo(true)}
                  >
                    <span>{demoReady ? "Открыть и слушать" : busyDemo ? "Подключаем 5 500+ треков…" : "Выбрать подборку в lossless"}</span>
                    <Arrow />
                  </button>
                </div>
              </div>

              <div
                className={`${css.uploadDrop} ${css.uploadOnlyDesk} ${dropOver ? css.uploadOver : ""}`}
                onDragOver={(e) => { e.preventDefault(); setDropOver(true); }}
                onDragLeave={() => setDropOver(false)}
                onDrop={(e) => {
                  e.preventDefault();
                  setDropOver(false);
                  const list = [...e.dataTransfer.files];
                  const added = addFiles(list);
                  if (!added) toast("Поддерживаются FLAC, ALAC, WAV, MP3, AAC, Opus");
                  else toast(`Добавлено файлов в очередь: ${added}`);
                }}
              >
                <h3>Загрузить свои файлы с компьютера</h3>
                <p>
                  Перетащи FLAC, ALAC или MP3 сюда — они зазвучат как есть, без пережатия. Догрузить новые песни всегда можно потом: <b>Библиотека →</b> <span className={css.plusChip}>+</span>
                </p>
                <div className={css.rowAct}>
                  <button type="button" className={`${css.cta} ${css.ctaSec}`} onClick={() => fileRef.current?.click()}>
                    <span>Выбрать файлы с компа</span>
                    <Arrow />
                  </button>
                  {uploadRows.length > 0 && (
                    <span className={css.limitTag}>в очереди: {uploadRows.length}</span>
                  )}
                </div>
                <input
                  ref={fileRef}
                  type="file"
                  multiple
                  hidden
                  accept="audio/*,.flac,.m4a,.alac,.ape,.wv,.opus"
                  onChange={(e) => {
                    const fs = [...(e.target.files ?? [])];
                    e.target.value = "";
                    const n = addFiles(fs);
                    if (n) toast(`Отправляется файлов: ${n}`);
                  }}
                />
              </div>
            </div>
          </div>
        </main>
      ) : (
        <main className={css.wrap}>
          <div className={css.showGrid}>
            <div>
              <div className={css.eyebrow}>Шаг 2 из 2 · Импорт запущен</div>
              <div className={css.ringRow}>
                <div className={css.ringBox}>
                  <svg viewBox="0 0 60 60">
                    <circle className={css.bgc} cx="30" cy="30" r="26" />
                    <circle
                      className={css.fg}
                      cx="30"
                      cy="30"
                      r="26"
                      style={{ strokeDashoffset: 163.4 * (1 - pct) }}
                    />
                  </svg>
                </div>
                <div>
                  <div className={css.countNum}>
                    {syncProgress ? `${syncProgress.done} из ${syncProgress.total}` : "Готовим треки…"}
                  </div>
                  <div className={css.countSub}>импорт и анализ звука продолжаются в фоне</div>
                </div>
              </div>

              <h1 className={css.h1}>Музыка уже едет в твой MusiX</h1>
              <p className={css.copy} style={{ marginBottom: 16 }}>
                Перенос и обработка занимают время — не жди в тишине. Пока собираются твои плейлисты, можно включить демо-библиотеку на 5 500+ песен в lossless. «Волна» учится на реальных прослушиваниях: самые точные рекомендации раскроются после первых нескольких часов.
              </p>

              <div className={css.factCard}>
                <span className={css.factQ}>Пока скачивается · а вы знали?</span>
                <p className={css.factBody}>{fact.f}</p>
                <span className={css.factWho}><b>{fact.t}</b> · {fact.a}</span>
              </div>

              <div className={css.rowAct}>
                {!demoReady && (
                  <button
                    type="button"
                    className={css.cta}
                    disabled={busyDemo}
                    onClick={() => void enableDemo(true)}
                  >
                    <span>{busyDemo ? "Подключаем…" : "Включить демо 5 500+ в lossless и слушать"}</span>
                    <Arrow />
                  </button>
                )}
                <Link to="/" className={`${css.cta} ${demoReady ? "" : css.ctaSec}`}>
                  <span>Открыть приложение</span>
                  <Arrow />
                </Link>
              </div>
            </div>

            <div className={css.flyStack} aria-hidden="true">
              {HERO_CARDS.slice(0, 4).map((c, idx) => (
                <div
                  key={c.k}
                  className={css.sc}
                  style={{
                    zIndex: 10 - idx,
                    transform: `translate(${(idx - 1.5) * 26}px, ${Math.abs(idx - 1.5) * 14}px) rotate(${(idx - 1.5) * 7}deg) scale(${1 - idx * 0.05})`,
                  }}
                >
                  <img src={coverUrl(c.k)} alt="" />
                </div>
              ))}
            </div>
          </div>
        </main>
      )}
    </div>
  );
}

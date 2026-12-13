import { useQuery, useQueryClient } from "@tanstack/react-query";
import { createFileRoute, Link, useNavigate } from "@tanstack/react-router";
import { useEffect, useMemo, useRef, useState } from "react";
import { api, ApiError, ok } from "../../api/client";
import { sync } from "../../api/sync";
import { coverUrl, HERO_CARDS } from "../../landing/data";
import { SilkCanvas } from "../../landing/SilkCanvas";
import { linkQuery, sourcesQuery } from "../../library/AddMusic";
import { addFiles, trackSync, useInbox } from "../../library/inbox";
import { useMirror } from "../../library/mirror";
import { keyOf, type Source } from "../../library/YandexPicker";
import { BrandMark } from "../../ui/Brand";
import { Cover } from "../../ui/Cover";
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

function Arrow({ busy = false }: { busy?: boolean }) {
  return (
    <span className={css.ring} aria-hidden="true">
      {busy ? (
        <svg width="14" height="14" viewBox="0 0 16 16" fill="none" className={css.btnSpin}>
          <circle cx="8" cy="8" r="5.5" stroke="currentColor" strokeOpacity="0.22" strokeWidth="1.85" />
          <path d="M8 2.5A5.5 5.5 0 0 1 13.5 8" stroke="currentColor" strokeWidth="1.85" strokeLinecap="round" />
        </svg>
      ) : (
        <svg width="14" height="14" viewBox="0 0 16 16" fill="none">
          <path d="M3 8h10M9 4l4 4-4 4" stroke="currentColor" strokeWidth="1.85" strokeLinecap="round" strokeLinejoin="round" />
        </svg>
      )}
    </span>
  );
}

function formatEta(seconds: number): string {
  if (seconds < 60) return `~${Math.max(10, Math.round(seconds / 5) * 5)} сек`;
  const mins = Math.round(seconds / 60);
  if (mins < 60) return `~${mins} мин`;
  const hrs = Math.floor(mins / 60);
  const rem = mins % 60;
  return rem > 0 ? `~${hrs} ч ${rem} мин` : `~${hrs} ч`;
}

function copyPlainText(text: string): Promise<boolean> {
  if (navigator.clipboard?.writeText) {
    return navigator.clipboard.writeText(text).then(() => true, () => fallbackCopy(text));
  }
  return Promise.resolve(fallbackCopy(text));
}

function fallbackCopy(text: string): boolean {
  try {
    const ta = document.createElement("textarea");
    ta.value = text;
    ta.setAttribute("readonly", "");
    ta.style.position = "fixed";
    ta.style.opacity = "0";
    document.body.appendChild(ta);
    ta.select();
    const okCopy = document.execCommand("copy");
    document.body.removeChild(ta);
    return okCopy;
  } catch {
    return false;
  }
}

function Welcome() {
  const { intent } = Route.useSearch();
  const nav = useNavigate();
  const qc = useQueryClient();
  const mirror = useMirror();

  const link = useQuery(linkQuery).data;
  const linked = !!link?.linked;
  const sourcesQ = useQuery({ ...sourcesQuery, enabled: linked });
  const sources = useMemo(() => (sourcesQ.data ?? []) as Source[], [sourcesQ.data]);

  const [session, setSession] = useState<{ id: string; code: string; url: string } | null>(null);
  const [copiedCode, setCopiedCode] = useState(false);
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [step, setStep] = useState<"choose" | "importing">("choose");
  const [busyYandex, setBusyYandex] = useState(false);
  const [busyDemo, setBusyDemo] = useState(false);
  const [demoReady, setDemoReady] = useState(false);
  const [err, setErr] = useState("");
  const [dropOver, setDropOver] = useState(false);
  const fileRef = useRef<HTMLInputElement>(null);

  const initialTrackIdsRef = useRef<Set<string>>(new Set());
  const demoTrackIdsRef = useRef<Set<string>>(new Set());
  const importStartedAtRef = useRef<number>(0);
  const [nowMs, setNowMs] = useState(() => Date.now());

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
      setCopiedCode(false);
      void qc.invalidateQueries({ queryKey: ["ym-link"] });
      void qc.invalidateQueries({ queryKey: ["ym-sources"] });
    }, 3000);
    return () => clearInterval(t);
  }, [session, qc]);

  // Rotate verified facts and tick ETA clock during import
  useEffect(() => {
    if (step !== "importing") return;
    const tFact = setInterval(() => setFactIdx((i) => (i + 1) % HERO_CARDS.length), 5500);
    const tClock = setInterval(() => setNowMs(Date.now()), 1000);
    return () => {
      clearInterval(tFact);
      clearInterval(tClock);
    };
  }, [step]);

  async function copyCode() {
    if (!session) return;
    const clean = session.code.replace(/\s+/g, "");
    const okCopy = await copyPlainText(clean);
    if (okCopy) {
      setCopiedCode(true);
      toast("Код скопирован — вставь его на странице Яндекса");
      setTimeout(() => setCopiedCode(false), 2200);
    } else {
      toast("Не удалось скопировать — выдели символы вручную");
    }
  }

  async function startYandexAuth() {
    setErr("");
    setBusyYandex(true);
    try {
      const a = await ok(api.POST("/api/v2/imports/yandex/auth"));
      setCopiedCode(false);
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
      initialTrackIdsRef.current = new Set((mirror?.tracks ?? []).map((t) => t.id));
      importStartedAtRef.current = Date.now();
      setNowMs(importStartedAtRef.current);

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
    const beforeIds = new Set((mirror?.tracks ?? []).map((t) => t.id));
    try {
      await ok(api.POST("/api/v2/library/demo"));
      await sync().catch(() => undefined);
      await qc.invalidateQueries({ queryKey: ["me"] });
      await qc.invalidateQueries({ queryKey: ["home"] });
      await qc.invalidateQueries({ queryKey: ["library-summary"] });
      await qc.invalidateQueries({ queryKey: ["stats"] });
      // Track IDs added by Demo Catalog so they are never misattributed on Step 2
      for (const t of mirror?.tracks ?? []) {
        if (!beforeIds.has(t.id)) demoTrackIdsRef.current.add(t.id);
      }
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
  const doneCount = syncProgress?.done ?? 0;
  const totalCount = syncProgress?.total ?? 0;
  const finished = !!syncProgress?.finished;
  const pctNum = totalCount > 0 ? Math.min(100, Math.round((doneCount / totalCount) * 100)) : 0;
  const ringPct = totalCount > 0 ? (finished ? 1 : Math.max(0.06, Math.min(1, doneCount / totalCount))) : 0.08;
  const elapsedSec = importStartedAtRef.current > 0 ? Math.max(1, (nowMs - importStartedAtRef.current) / 1000) : 0;
  const etaLabel = useMemo(() => {
    if (finished) return "готово — все треки добавлены в библиотеку";
    if (!syncProgress || totalCount === 0) return "подключаемся к Яндекс Музыке…";
    if (doneCount === 0) return "ожидаем первые треки · обычно 5–15 сек на песню";
    const avgSec = Math.min(45, Math.max(2, elapsedSec / doneCount));
    const remSec = Math.max(0, (totalCount - doneCount) * avgSec);
    return remSec > 5 ? `перенесено ${pctNum}% · осталось ${formatEta(remSec)}` : "завершаем обработку последних треков…";
  }, [finished, syncProgress, totalCount, doneCount, elapsedSec, pctNum]);

  const arrivedCovers = useMemo(() => {
    if (!mirror || step !== "importing") return { covers: [] as string[], latest: null as { title: string; artist: string } | null };
    const fresh = mirror.tracks
      .filter((t) => !initialTrackIdsRef.current.has(t.id) && !demoTrackIdsRef.current.has(t.id) && t.addedAt >= importStartedAtRef.current - 5000)
      .sort((a, b) => b.addedAt - a.addedAt);
    const seen = new Set<string>();
    const covers: string[] = [];
    for (const t of fresh) {
      if (t.coverImageId && !seen.has(t.coverImageId)) {
        seen.add(t.coverImageId);
        covers.push(t.coverImageId);
        if (covers.length >= 6) break;
      }
    }
    const top = fresh[0];
    return { covers, latest: top ? { title: top.title, artist: top.artist } : null };
  }, [mirror, step]);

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
                        data-busy={busyYandex || undefined}
                        onClick={() => void startYandexAuth()}
                      >
                        <span>{busyYandex ? "Запрашиваем код…" : session ? "Создать новый код" : "Подключить Яндекс"}</span>
                        <Arrow busy={busyYandex} />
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
                        <div className={css.digits} title="Нажми, чтобы скопировать без пробелов" onClick={() => void copyCode()}>
                          {session.code.split("").map((c, i) => (
                            <span key={i} style={{ ["--i" as string]: i }}>{c}</span>
                          ))}
                        </div>
                        <div className={css.codeActions}>
                          <button
                            type="button"
                            className={css.copyBtn}
                            data-copied={copiedCode || undefined}
                            onClick={() => void copyCode()}
                          >
                            {copiedCode ? "✓ Скопировано" : "Скопировать код"}
                          </button>
                          <a href={session.url} target="_blank" rel="noreferrer" className={css.openExt}>
                            Открыть Яндекс ↗
                          </a>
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
                      data-busy={busyYandex || undefined}
                      onClick={() => void startYandexImport()}
                    >
                      <span>{busyYandex ? "Запускаем переезд…" : "Перенести выбранное"}</span>
                      <Arrow busy={busyYandex} />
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
                    5&nbsp;500+ треков в&nbsp;lossless (от&nbsp;Queen и&nbsp;Daft Punk до&nbsp;Billie Eilish). Играет сразу и&nbsp;не&nbsp;тратит лимит в&nbsp;1&nbsp;000 своих треков — когда доедет твоя музыка, демо можно убрать в&nbsp;один клик в&nbsp;Настройках → Аккаунт.
                  </p>
                  <button
                    type="button"
                    className={`${css.cta} ${intent === "demo" ? "" : css.ctaSec}`}
                    disabled={busyDemo}
                    data-busy={busyDemo || undefined}
                    onClick={() => void enableDemo(true)}
                  >
                    <span>{demoReady ? "Открыть и слушать" : busyDemo ? "Подключаем 5 500+ треков…" : "Выбрать подборку в lossless"}</span>
                    <Arrow busy={busyDemo} />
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
              <div className={css.eyebrow}>
                {finished ? "Шаг 2 из 2 · Импорт завершён" : "Шаг 2 из 2 · Импорт запущен"}
              </div>
              <div className={css.ringRow}>
                <div className={css.ringBox}>
                  <svg viewBox="0 0 60 60">
                    <circle className={css.bgc} cx="30" cy="30" r="26" />
                    <circle
                      className={`${css.fg} ${!finished && doneCount === 0 ? css.fgIndet : ""}`}
                      cx="30"
                      cy="30"
                      r="26"
                      style={{ strokeDashoffset: 163.4 * (1 - ringPct) }}
                    />
                  </svg>
                </div>
                <div>
                  <div className={css.countNum}>
                    {syncProgress ? `${doneCount} из ${totalCount}` : "Готовим треки…"}
                  </div>
                  <div className={css.countSub}>{etaLabel}</div>
                </div>
              </div>

              <h1 className={css.h1}>
                {finished ? "Твои треки уже в MusiX" : "Музыка уже едет в твой MusiX"}
              </h1>
              <p className={css.copy} style={{ marginBottom: 16 }}>
                Перенос и обработка занимают время — не жди в тишине. Пока собираются твои плейлисты, можно включить демо-библиотеку на 5 500+ треков в lossless (её можно убрать в любой момент в Настройках → Аккаунт). «Волна» учится на реальных прослушиваниях: самые точные рекомендации раскроются после первых нескольких часов.
              </p>

              <div className={css.factCard}>
                <span className={css.factQ}>Пока скачивается · а вы знали?</span>
                <p className={css.factBody}>{fact.f}</p>
                <span className={css.factWho}><b>{fact.t}</b> · {fact.a}</span>
              </div>

              {err && <div className={css.err} style={{ marginBottom: 14 }}>{err}</div>}

              <div className={css.rowAct}>
                {!demoReady && !finished && (
                  <button
                    type="button"
                    className={css.cta}
                    disabled={busyDemo}
                    data-busy={busyDemo || undefined}
                    onClick={() => void enableDemo(true)}
                  >
                    <span>{busyDemo ? "Подключаем 5 500+ треков…" : "Включить демо 5 500+ в lossless и слушать"}</span>
                    <Arrow busy={busyDemo} />
                  </button>
                )}
                <Link to="/" className={`${css.cta} ${demoReady || finished ? "" : css.ctaSec}`}>
                  <span>Открыть приложение</span>
                  <Arrow />
                </Link>
              </div>
            </div>

            <div className={css.arrivedPanel}>
              {arrivedCovers.covers.length > 0 ? (
                <>
                  <div className={css.realGrid}>
                    {arrivedCovers.covers.map((cid) => (
                      <div key={cid} className={css.realTile}>
                        <Cover id={cid} size={180} radius={14} />
                      </div>
                    ))}
                  </div>
                  {arrivedCovers.latest && (
                    <div className={css.latestNote}>
                      <span>Уже в фонотеке: <b>{arrivedCovers.latest.title}</b> · {arrivedCovers.latest.artist}</span>
                      <span className={css.statusPct}>{doneCount}/{totalCount}</span>
                    </div>
                  )}
                </>
              ) : (
                <div className={css.bezel}>
                  <div className={css.statusCard}>
                    <div className={css.statusHead}>
                      <span className={css.statusBadge}>
                        <span className={finished ? css.doneDot : css.liveDot} aria-hidden="true" />
                        {finished ? "Импорт завершён" : doneCount > 0 ? "Скачиваем и индексируем треки" : "Собирается очередь треков"}
                      </span>
                      <span className={css.statusPct}>{doneCount > 0 || finished ? `${pctNum}%` : "в фоне"}</span>
                    </div>

                    <div className={css.barTrack}>
                      {doneCount === 0 && !finished ? (
                        <div className={css.barIndet} />
                      ) : (
                        <div className={css.barFill} style={{ width: `${finished ? 100 : Math.max(4, pctNum)}%` }} />
                      )}
                    </div>

                    <div className={css.stepList}>
                      <div className={`${css.stepRow} ${css.stepDone}`}>
                        <span className={css.stepMark}>✓</span>
                        <span>Яндекс Музыка подключена, список треков получен</span>
                      </div>
                      <div className={`${css.stepRow} ${finished ? css.stepDone : css.stepRun}`}>
                        <span className={css.stepMark}>{finished ? "✓" : ""}</span>
                        <span>{doneCount > 0 ? `Скачано ${doneCount} из ${totalCount} песен и обложек` : "Загружаются аудиофайлы и реальные обложки твоих альбомов"}</span>
                      </div>
                      <div className={`${css.stepRow} ${finished ? css.stepDone : doneCount > 0 ? css.stepRun : ""}`}>
                        <span className={css.stepMark}>{finished ? "✓" : ""}</span>
                        <span>Анализ звука для «Волны» и сбор историй о треках</span>
                      </div>
                    </div>
                  </div>
                </div>
              )}
            </div>
          </div>
        </main>
      )}
    </div>
  );
}

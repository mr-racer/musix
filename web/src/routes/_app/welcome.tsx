import { useQuery, useQueryClient } from "@tanstack/react-query";
import { createFileRoute, Link, useNavigate } from "@tanstack/react-router";
import { useEffect, useMemo, useRef, useState } from "react";
import { api, ApiError, ok, type Schemas } from "../../api/client";
import { summaryQuery } from "../../api/queries";
import { sync } from "../../api/sync";
import { coverUrl, HERO_CARDS } from "../../landing/data";
import { SilkCanvas } from "../../landing/SilkCanvas";
import { linkQuery, sourcesQuery } from "../../library/AddMusic";
import { addFiles, AUDIO, retry, trackSync, useInbox } from "../../library/inbox";
import { useMirror } from "../../library/mirror";
import { keyOf, type Source } from "../../library/YandexPicker";
import { BrandMark } from "../../ui/Brand";
import { Cover } from "../../ui/Cover";
import { toast } from "../../ui/toast";
import { YandexBadge } from "../../ui/YandexBadge";
import css from "./welcome.module.css";

type Search = { intent?: "yandex" | "demo" | "files" };

export const Route = createFileRoute("/_app/welcome")({
  validateSearch: (s: Record<string, unknown>): Search => ({
    intent: s.intent === "yandex" || s.intent === "demo" || s.intent === "files" ? s.intent : undefined,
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

function FileStart({ primary }: { primary: boolean }) {
  const fileRef = useRef<HTMLInputElement>(null);
  const [dropOver, setDropOver] = useState(false);
  const [warning, setWarning] = useState("");
  const rows = useInbox((s) => s.rows).filter((r) => !r.gone);
  const failed = rows.filter((r) => r.phase === "error");
  const ready = rows.filter((r) => r.phase === "done" || r.phase === "dupe").length;
  const sending = rows.some((r) => ["queue", "hash", "send"].includes(r.phase));

  function choose(list: File[]) {
    if (!list.length) return;
    const valid = list.filter((f) => AUDIO.test(f.name) && f.size > 0);
    setWarning(valid.length === list.length ? "" : "Пустые файлы и неподдерживаемые форматы пропущены. Выбери аудиофайлы, например MP3 или FLAC.");
    if (valid.length) addFiles(valid);
  }

  return (
    <div
      className={`${css.uploadDrop} ${dropOver ? css.uploadOver : ""}`}
      onDragOver={(e) => { e.preventDefault(); setDropOver(true); }}
      onDragLeave={() => setDropOver(false)}
      onDrop={(e) => { e.preventDefault(); setDropOver(false); choose([...e.dataTransfer.files]); }}
    >
      <h2 className={css.sideTitle}>Свои файлы</h2>
      <p>Выбери музыку на устройстве<span className={css.dragHint}> или перетащи файлы сюда</span>. Подойдут MP3, FLAC, WAV, M4A и другие аудиоформаты.</p>
      <button type="button" className={`${css.cta} ${primary ? "" : css.ctaSec}`} onClick={() => fileRef.current?.click()}>
        <span>Выбрать файлы</span><Arrow />
      </button>
      <input ref={fileRef} type="file" multiple hidden accept="audio/*,.flac,.mp3,.m4a,.aac,.ogg,.oga,.opus,.wav,.aif,.aiff,.alac,.wv,.ape,.mp4"
        onChange={(e) => { choose([...(e.target.files ?? [])]); e.target.value = ""; }} />
      {warning && <div role="alert" className={css.err}>{warning}</div>}
      {rows.length > 0 && (
        <>
          <p role="status">
            В библиотеке {ready} из {rows.length}.{" "}
            {sending ? "Идёт отправка. Оставь вкладку открытой." : ready + failed.length < rows.length ? "Обрабатываем звук и собираем факты." : ""}
          </p>
          {failed.length > 0 && (
            <div className={css.err} role="alert">
              Файлов с ошибкой — {failed.length}.{" "}
              {failed.some((r) => r.uploadId) && "Выбери заново файлы, которые не прошли обработку. "}
              {failed.some((r) => !r.uploadId) && (
                <button type="button" className={css.retry} onClick={() => failed.filter((r) => !r.uploadId).forEach((r) => retry(r.key))}>
                  Повторить отправку
                </button>
              )}
            </div>
          )}
          <Link className={css.skip} to="/library">Открыть библиотеку ›</Link>
        </>
      )}
    </div>
  );
}

function Welcome() {
  const { intent } = Route.useSearch();
  const nav = useNavigate();
  const qc = useQueryClient();
  const mirror = useMirror();

  const link = useQuery(linkQuery);
  const linked = !!link.data?.linked;
  const sourcesQ = useQuery({ ...sourcesQuery, enabled: linked });
  const sources = useMemo(() => (sourcesQ.data ?? []) as Source[], [sourcesQ.data]);
  const relink = sourcesQ.error instanceof ApiError && sourcesQ.error.status === 400;
  const [session, setSession] = useState<Schemas["AuthOut"] | null>(null);
  const [copiedCode, setCopiedCode] = useState(false);
  const [selected, setSelected] = useState<Set<string> | null>(null);
  const available = sources.filter((s) => s.trackCount > 0);
  const first = available.find((s) => keyOf(s.source) === "likes") ?? available[0];
  const checked = selected ?? new Set(first ? [keyOf(first.source)] : []);
  const chosen = available.filter((s) => checked.has(keyOf(s.source)));
  const [yandexError, setYandexError] = useState("");
  const [step, setStep] = useState<"choose" | "importing">("choose");
  const [busyYandex, setBusyYandex] = useState(false);
  const [busyDemo, setBusyDemo] = useState(false);
  const [demoReady, setDemoReady] = useState(false);
  const [err, setErr] = useState("");
  const initialTrackIdsRef = useRef<Set<string>>(new Set());
  const importStartedAtRef = useRef<number>(0);
  const [nowMs, setNowMs] = useState(() => Date.now());

  const syncProgress = useInbox((s) => s.sync);
  // job.done counts processed entries, including unavailable tracks. Check the actual
  // personal library before claiming a first import succeeded.
  const completedJob = step === "importing" && syncProgress?.finished && !syncProgress.failed ? syncProgress.job : null;
  const quota = useQuery({ queryKey: ["me"], queryFn: () => ok(api.GET("/api/v2/me")) }).data?.trackQuota;
  const result = useQuery({
    ...summaryQuery,
    queryKey: [...summaryQuery.queryKey, "after-import", completedJob ?? ""],
    enabled: !!completedJob,
  });
  const emptyImport = !!completedJob && result.data?.counts.tracks === 0;
  const finished = !!completedJob && !result.isPending && !emptyImport;
  const [factIdx, setFactIdx] = useState(0);
  const codeBox = useRef<HTMLDivElement>(null);
  const yandexCard = useRef<HTMLDivElement>(null);

  // Only one poll at a time. A late reply for an old code must not replace the new one.
  useEffect(() => {
    if (!session) return;
    codeBox.current?.scrollIntoView({ block: "nearest" });
    let stopped = false;
    let timer: ReturnType<typeof setTimeout>;
    const ctl = new AbortController();
    const expire = () => {
      stopped = true;
      ctl.abort();
      clearTimeout(timer);
      setSession(null);
      setYandexError("Срок действия кода истёк. Запроси новый код Яндекса.");
    };
    const deadline = setTimeout(expire, Math.max(0, Date.parse(session.expiresAt) - Date.now()));
    async function poll() {
      if (!session || stopped) return;
      const result = await ok(api.GET("/api/v2/imports/yandex/auth/{session_id}", {
        params: { path: { session_id: session.sessionId } }, signal: ctl.signal,
      })).catch(() => null);
      if (stopped) return;
      if (!result || result.status === "pending") {
        setYandexError(!result || result.reason === "network"
          ? "Не удалось проверить код Яндекса. Повторим автоматически." : "");
        timer = setTimeout(poll, 3000);
        return;
      }
      clearTimeout(deadline);
      setSession(null);
      setCopiedCode(false);
      if (result.status === "authorized") {
        setYandexError("");
        setSelected(null);
        void qc.invalidateQueries({ queryKey: ["ym-link"] });
        void qc.invalidateQueries({ queryKey: ["ym-sources"] });
      } else if (result.reason === "denied") {
        setYandexError("Доступ к Яндекс Музыке не разрешён. Запроси новый код и подтверди доступ.");
      } else if (result.status === "expired") {
        expire();
      } else {
        setYandexError("Не удалось подключить Яндекс Музыку. Попробуй ещё раз.");
      }
    }
    timer = setTimeout(poll, 3000);
    return () => { stopped = true; ctl.abort(); clearTimeout(timer); clearTimeout(deadline); };
  }, [session, qc]);

  useEffect(() => {
    if (step === "importing" && (syncProgress?.failed || emptyImport)) {
      setStep("choose");
      setYandexError(emptyImport
        ? "Из Яндекс Музыки не добавилось ни одного трека. Проверь доступность песен или попробуй ещё раз."
        : "Ошибка синхронизации с Яндекс Музыкой. Попробуй ещё раз.");
    }
  }, [step, syncProgress?.failed, emptyImport]);

  useEffect(() => {
    if (step === "importing") window.scrollTo(0, 0);
    else if (yandexError) yandexCard.current?.scrollIntoView({ block: "nearest" });
  }, [step, yandexError]);

  // Rotate verified facts and tick ETA clock during import
  useEffect(() => {
    if (step !== "importing" || finished) return;
    const tFact = setInterval(() => setFactIdx((i) => (i + 1) % HERO_CARDS.length), 5500);
    const tClock = setInterval(() => setNowMs(Date.now()), 1000);
    return () => {
      clearInterval(tFact);
      clearInterval(tClock);
    };
  }, [step, finished]);

  async function copyCode() {
    if (!session) return;
    const clean = session.userCode.replace(/\s+/g, "");
    const okCopy = await copyPlainText(clean);
    if (okCopy) {
      setCopiedCode(true);
      setTimeout(() => setCopiedCode(false), 2200);
    } else {
      toast("Выдели и скопируй код вручную");
    }
  }

  async function startYandexAuth() {
    setYandexError("");
    setSession(null);
    setBusyYandex(true);
    try {
      const a = await ok(api.POST("/api/v2/imports/yandex/auth"));
      setCopiedCode(false);
      setSession(a);
    } catch {
      setYandexError("Не удалось получить код Яндекса. Попробуй ещё раз.");
    } finally {
      setBusyYandex(false);
    }
  }

  async function startYandexImport() {
    if (!chosen.length || chosen.length > 50) return;
    setYandexError("");
    setBusyYandex(true);
    try {
      initialTrackIdsRef.current = new Set((mirror?.tracks ?? []).map((t) => t.id));
      importStartedAtRef.current = Date.now();
      setNowMs(importStartedAtRef.current);

      const payload = chosen.map((s) => s.source);
      const total = chosen.reduce((acc, s) => acc + s.trackCount, 0);
      const res = await ok(api.POST("/api/v2/imports/yandex/import", { body: { sources: payload } }));
      trackSync(res.jobId, total);
      setStep("importing");
    } catch (e) {
      setYandexError(e instanceof ApiError && e.status === 409
        ? "Синхронизация с Яндекс Музыкой уже идёт. Проверь библиотеку позже."
        : "Не удалось начать синхронизацию с Яндекс Музыкой. Попробуй ещё раз.");
    } finally {
      setBusyYandex(false);
    }
  }

  async function enableDemo() {
    setErr("");
    setBusyDemo(true);
    try {
      await ok(api.POST("/api/v2/library/demo"));
      await sync().catch(() => undefined);
      await qc.invalidateQueries({ queryKey: ["me"] });
      await qc.invalidateQueries({ queryKey: ["home"] });
      await qc.invalidateQueries({ queryKey: ["library-summary"] });
      await qc.invalidateQueries({ queryKey: ["stats"] });
      setDemoReady(true);
      toast("Демо-библиотека подключена");
      await nav({ to: "/", replace: true });
    } catch {
      setErr("Не удалось подключить подборку — попробуй ещё раз");
    } finally {
      setBusyDemo(false);
    }
  }

  const doneCount = syncProgress?.done ?? 0;
  const totalCount = syncProgress?.total ?? 0;
  const pctNum = totalCount > 0 ? Math.min(100, Math.round((doneCount / totalCount) * 100)) : 0;
  const ringPct = finished ? 1 : totalCount > 0 ? Math.max(0.06, Math.min(1, doneCount / totalCount)) : 0.08;
  const elapsedSec = importStartedAtRef.current > 0 ? Math.max(1, (nowMs - importStartedAtRef.current) / 1000) : 0;
  const etaLabel = useMemo(() => {
    if (completedJob && !finished) return "проверяем библиотеку…";
    if (finished) return totalCount ? "треков проверено" : "новых треков для переноса нет";
    if (!syncProgress || totalCount === 0) return "подключаемся к Яндекс Музыке…";
    if (doneCount === 0) return elapsedSec > 90 ? "пока нет обновлений — проверь библиотеку позже" : "ожидаем первые треки";
    const avgSec = Math.min(45, Math.max(2, elapsedSec / doneCount));
    const remSec = Math.max(0, (totalCount - doneCount) * avgSec);
    return remSec > 5 ? `обработано ${pctNum}% · осталось ${formatEta(remSec)}` : "завершаем обработку последних треков…";
  }, [completedJob, finished, syncProgress, totalCount, doneCount, elapsedSec, pctNum]);

  const arrivedCovers = useMemo(() => {
    if (!mirror || step !== "importing") return { covers: [] as string[], latest: null as { title: string; artist: string } | null };
    const fresh = mirror.tracks
      .filter((t) => !initialTrackIdsRef.current.has(t.id) && t.addedAt >= importStartedAtRef.current - 5000)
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
  const files = <FileStart primary={intent === "files"} />;
  const demo = (
    <div className={css.bezel}>
      <div className={css.cardSide}>
        <div className={css.demoFan} aria-hidden="true">
          {["queen", "mj", "daft", "weeknd", "billie"].map((k) => <img key={k} src={coverUrl(k)} alt="" />)}
        </div>
        <h2 className={css.sideTitle}>Демо-библиотека</h2>
        <p className={css.copy}>5&nbsp;500+ треков в lossless. Они не занимают твой лимит. Отключить подборку можно в настройках аккаунта.</p>
        {err && <div className={css.err} role="alert">{err}</div>}
        <button type="button" className={`${css.cta} ${intent === "demo" ? "" : css.ctaSec}`}
          disabled={busyDemo || busyYandex} data-busy={busyDemo || undefined} onClick={() => void enableDemo()}>
          <span>{busyDemo ? "Подключаем…" : "Слушать демо"}</span><Arrow busy={busyDemo} />
        </button>
      </div>
    </div>
  );
  const yandex = (
    <div ref={yandexCard} className={css.bezel}>
      <div className={css.cardMain}>
        <div className={css.pathHead}>
          <YandexBadge size={42} />
          <h2>Яндекс Музыка</h2>
        </div>
        {link.isPending ? (
          <p className={css.copy} role="status">Проверяем подключение Яндекс Музыки…</p>
        ) : link.isError && !session ? (
          <div className={css.err} role="alert">
            Не удалось проверить подключение Яндекс Музыки.{" "}
            <button type="button" className={css.retry} onClick={() => void link.refetch()}>Попробовать ещё раз</button>
          </div>
        ) : !linked || relink || session ? (
          <>
            {session ? (
              <div className={css.codeBox} ref={codeBox}>
                <p>Скопируй код, введи его на странице Яндекса и вернись сюда.</p>
                <div className={css.digits} dir="ltr">{session.userCode.replace(/\s+/g, "")}</div>
                <div className={css.codeActions}>
                  <button type="button" className={css.copyBtn} data-copied={copiedCode || undefined} onClick={() => void copyCode()}>
                    {copiedCode ? "✓ Скопировано" : "Скопировать код"}
                  </button>
                  <a href={session.verificationUrl} target="_blank" rel="noreferrer" className={css.openExt}>Открыть Яндекс ↗</a>
                </div>
                <p role="status">Ждём подтверждения. Список плейлистов появится автоматически.</p>
              </div>
            ) : (
              <p className={css.copy}>
                {relink ? "Подключи Яндекс Музыку заново, чтобы увидеть плейлисты." : "Подтверди одноразовый код на странице Яндекса. Затем выбери плейлисты или «Мне нравится»."}
              </p>
            )}
            {yandexError && <div className={css.err} role="alert">{yandexError}</div>}
            <button type="button" className={session ? css.retry : css.cta}
              disabled={busyYandex || busyDemo} data-busy={busyYandex || undefined} onClick={() => void startYandexAuth()}>
              <span>{busyYandex ? "Запрашиваем код…" : session || yandexError ? "Запросить новый код" : "Подключить Яндекс"}</span>
              {!session && <Arrow busy={busyYandex} />}
            </button>
          </>
        ) : sourcesQ.isPending ? (
          <p className={css.copy} role="status">Загружаем плейлисты Яндекс Музыки…</p>
        ) : sourcesQ.isError || !available.length ? (
          <>
            <p className={sourcesQ.isError ? css.err : css.copy} role="alert">
              {sourcesQ.isError ? "Не удалось получить плейлисты из Яндекс Музыки. Попробуй ещё раз." : "В Яндекс Музыке нет плейлистов с треками. Добавь песни в «Мне нравится» и обнови список."}
            </p>
            <button type="button" className={css.retry} disabled={sourcesQ.isFetching} onClick={() => void sourcesQ.refetch()}>
              {sourcesQ.isFetching ? "Обновляем…" : "Обновить список"}
            </button>
          </>
        ) : (
          <>
            <p className={css.copy}>Яндекс подключён. Выбери плейлисты для переноса.</p>
            <div className={css.sourcesList}>
              {available.map((s) => {
                const k = keyOf(s.source);
                const on = checked.has(k);
                return (
                  <button key={k} type="button" aria-pressed={on} disabled={busyYandex}
                    className={`${css.srcItem} ${on ? css.srcItemOn : ""}`}
                    onClick={() => {
                      const next = new Set(checked);
                      if (on) next.delete(k);
                      else next.add(k);
                      setSelected(next);
                      setYandexError("");
                    }}>
                    <span>{on ? "✓ " : ""}{s.title}</span><small>{s.trackCount}</small>
                  </button>
                );
              })}
            </div>
            {chosen.length > 50 && <div className={css.err} role="alert">За раз можно перенести до 50 плейлистов.</div>}
            {yandexError && <div className={css.err} role="alert">{yandexError}</div>}
            <button type="button" className={css.cta} disabled={busyYandex || busyDemo || !chosen.length || chosen.length > 50}
              data-busy={busyYandex || undefined} onClick={() => void startYandexImport()}>
              <span>{busyYandex ? "Запускаем перенос…" : "Перенести выбранное"}</span><Arrow busy={busyYandex} />
            </button>
          </>
        )}
      </div>
    </div>
  );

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
          {step === "choose" ? "Пропустить" : "На главную"} ›
        </Link>
      </header>

      {step === "choose" ? (
        <main className={css.wrap}>
          <h1 className={css.h1}>Откуда добавить музыку?</h1>
          <p className={css.lede}>
            {quota && !quota.exempt && quota.limit > 0 && <>Можно добавить до {quota.limit.toLocaleString("ru-RU")} своих треков. </>}
            Источник можно выбрать и позже в библиотеке.
          </p>
          <div className={css.paths}>
            {intent === "files" ? files : intent === "demo" ? demo : yandex}
            <div className={css.sideCol}>
              {intent === "files" || intent === "demo" ? yandex : files}
              {intent === "demo" ? files : demo}
            </div>
          </div>
        </main>
      ) : (
        <main className={css.wrap}>
          <div className={css.showGrid}>
            <div>
              <div className={css.eyebrow}>
                Яндекс Музыка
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
                  <div className={css.countNum} role="status">
                    {totalCount ? `${doneCount} из ${totalCount}` : finished ? "Готово" : "Готовим треки…"}
                  </div>
                  <div className={css.countSub}>{etaLabel}</div>
                </div>
              </div>

              <h1 className={css.h1}>
                {finished ? "Синхронизация завершена" : "Переносим музыку из Яндекса"}
              </h1>
              <p className={css.copy} style={{ marginBottom: 16 }}>
                {finished
                  ? result.isError
                    ? "Не удалось проверить результат синхронизации с Яндекс Музыкой. Открой библиотеку и проверь треки."
                    : "Проверь результат в библиотеке. Некоторые треки могут быть недоступны в Яндекс Музыке."
                  : "Перенос продолжится в фоне. Пока мы собираем плейлисты, можно слушать демо-библиотеку."}
              </p>
              {!finished && (
                <div className={css.factCard}>
                  <span className={css.factQ}>История трека</span>
                  <p className={css.factBody}>{fact.f}</p>
                  <span className={css.factWho}><b>{fact.t}</b> · {fact.a}</span>
                </div>
              )}

              {err && <div role="alert" className={css.err} style={{ marginBottom: 14 }}>{err}</div>}

              <div className={css.rowAct}>
                {!demoReady && !finished && (
                  <button
                    type="button"
                    className={css.cta}
                    disabled={busyDemo}
                    data-busy={busyDemo || undefined}
                    onClick={() => void enableDemo()}
                  >
                    <span>{busyDemo ? "Подключаем 5 500+ треков…" : "Слушать демо"}</span>
                    <Arrow busy={busyDemo} />
                  </button>
                )}
                <Link to="/library" className={`${css.cta} ${demoReady || finished ? "" : css.ctaSec}`}>
                  <span>Открыть библиотеку</span>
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
                        {finished ? "Импорт завершён" : doneCount > 0 ? "Проверяем и переносим треки" : "Собирается очередь треков"}
                      </span>
                      <span className={css.statusPct}>{finished ? "100%" : doneCount > 0 ? `${pctNum}%` : "в фоне"}</span>
                    </div>

                    <div className={css.barTrack}>
                      {doneCount === 0 && !finished ? (
                        <div className={css.barIndet} />
                      ) : (
                        <div className={css.barFill} style={{ width: `${finished ? 100 : Math.max(4, pctNum)}%` }} />
                      )}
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

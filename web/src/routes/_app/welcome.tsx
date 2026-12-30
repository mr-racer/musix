import { useQuery, useQueryClient } from "@tanstack/react-query";
import { createFileRoute, Link, useNavigate } from "@tanstack/react-router";
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { api, ApiError, ok, type Schemas } from "../../api/client";
import { db } from "../../api/db";
import { homeQuery, instanceQuery, summaryQuery } from "../../api/queries";
import { sync } from "../../api/sync";
import { coverUrl, HERO_CARDS } from "../../landing/data";
import { SilkCanvas } from "../../landing/SilkCanvas";
import { linkQuery, sourcesQuery } from "../../library/AddMusic";
import { addFiles, AUDIO, cancel, trackSync, useInbox } from "../../library/inbox";
import { useMirror } from "../../library/mirror";
import { keyOf, type Source } from "../../library/YandexPicker";
import { plural } from "../../lib/format";
import { count, DemoProgress, FileProgress, Progress } from "../../welcome/Progress";
import { BrandMark } from "../../ui/Brand";
import { Cover } from "../../ui/Cover";
import { Icon } from "../../ui/icons";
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

function DemoFan() {
  return (
    <div className={css.demoFan} aria-hidden="true">
      {["queen", "mj", "daft", "weeknd", "billie"].map((k) => <img key={k} src={coverUrl(k)} alt="" />)}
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
  const [demoView, setDemoView] = useState(false);
  const [demoTotal, setDemoTotal] = useState<number>();
  const [phase, setPhase] = useState<"connecting" | "sync" | "opening" | null>(null);
  const busy = phase !== null;
  const [err, setErr] = useState("");
  const initialTrackIdsRef = useRef<Set<string>>(new Set());
  const importStartedAtRef = useRef<number>(0);
  const [quiet, setQuiet] = useState(false);
  const [warning, setWarning] = useState("");
  const [dropOver, setDropOver] = useState(false);
  const fileRef = useRef<HTMLInputElement>(null);
  const replaceKey = useRef<number | undefined>(undefined);
  // Only show this visit's files, never names left by another signed-in user.
  const [startKey] = useState(() => useInbox.getState().rows.at(-1)?.key ?? 0);
  const hasFiles = useInbox((s) => s.rows.some((r) => !r.gone && r.key > startKey));
  const [showSources, setShowSources] = useState(false);
  const fileView = !demoView && step === "choose" && hasFiles && !showSources;
  const active = useRef(true);
  useEffect(() => {
    active.current = true;
    return () => { active.current = false; };
  }, []);

  const pick = useCallback((key?: number) => {
    replaceKey.current = key;
    fileRef.current?.click();
  }, []);

  function choose(list: File[], replace?: number) {
    if (!list.length || busy || busyYandex) return;
    const valid = list.filter((f) => AUDIO.test(f.name) && f.size > 0);
    setWarning(valid.length === list.length ? "" : "Пустые файлы и неподдерживаемые форматы пропущены. Выбери аудиофайлы, например MP3 или FLAC.");
    if (!valid.length) return;
    setShowSources(false);
    setErr("");
    addFiles(valid);
    if (replace !== undefined) cancel(replace);
  }

  const syncProgress = useInbox((s) => s.sync);
  // job.done counts processed entries, including unavailable tracks. Check the actual
  // personal library before claiming a first import succeeded.
  const completedJob = step === "importing" && syncProgress?.finished && !syncProgress.failed ? syncProgress.job : null;
  const account = useQuery({ queryKey: ["me"], queryFn: () => ok(api.GET("/api/v2/me")) }).data;
  const quota = account?.trackQuota;
  const demoCount = useQuery(instanceQuery).data?.demoCatalogCount;
  const demoAvailable = demoCount !== 0 || !!account?.demoTracks || !!demoTotal;
  const result = useQuery({
    ...summaryQuery,
    queryKey: [...summaryQuery.queryKey, "after-import", completedJob ?? ""],
    enabled: !!completedJob,
    retry: false,
  });
  const emptyImport = !!completedJob && result.data?.counts.tracks === 0;
  const finished = !!completedJob && result.isSuccess && result.data.counts.tracks > 0;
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
    if (yandexError && step === "choose" && !demoView && !fileView) yandexCard.current?.scrollIntoView({ block: "nearest" });
    else window.scrollTo(0, 0);
  }, [step, yandexError, fileView, demoView]);

  // A missed job.done (e.g. the phone was asleep) must not leave the user waiting forever.
  useEffect(() => {
    setQuiet(false);
    if (step !== "importing" || completedJob) return;
    const delay = setTimeout(() => setQuiet(true), 45_000);
    return () => clearTimeout(delay);
  }, [step, completedJob, syncProgress?.done]);

  useEffect(() => {
    if (step !== "importing" || completedJob || demoView) return;
    const timer = setInterval(() => setFactIdx((i) => (i + 1) % HERO_CARDS.length), 9000);
    return () => clearInterval(timer);
  }, [step, completedJob, demoView]);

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
      setErr("");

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

  // A failed sync or home read can be retried without starting the import again.
  async function openHome(demo = false) {
    if (busy) return;
    setErr("");
    let total = demo ? demoTotal : undefined;
    let message = "Не удалось подключить демо-библиотеку. Попробуй ещё раз.";
    try {
      if (demo) {
        setDemoView(true);
        if (!total) {
          setPhase("connecting");
          const res = await ok(api.POST("/api/v2/library/demo"));
          if (!res.total) {
            setErr("В демо-библиотеке пока нет треков. Выбери другой источник музыки.");
            return;
          }
          total = res.total;
          setDemoTotal(total);
        }
      }
      message = demo ? "Не удалось синхронизировать демо-библиотеку. Попробуй ещё раз."
        : "Не удалось обновить библиотеку. Попробуй ещё раз.";
      setPhase("sync");
      await sync();
      if (!active.current) return;
      const minimum = total ?? 1;
      if (await db.tracks.count() < minimum) {
        setErr("Библиотека ещё обновляется. Повтори проверку через несколько секунд.");
        return;
      }
      setPhase("opening");
      message = "Не удалось открыть главную. Музыка сохранена. Попробуй ещё раз.";
      for (const key of ["me", "library-summary", "stats"]) {
        void qc.invalidateQueries({ queryKey: [key], refetchType: "none" });
      }
      const home = await qc.fetchQuery({ ...homeQuery, staleTime: 0, retry: false, networkMode: "always" });
      if (home.counts.tracks < minimum) {
        setErr("Главная ещё обновляется. Повтори проверку через несколько секунд.");
        return;
      }
      if (active.current) await nav({ to: "/", replace: true });
    } catch {
      setErr(message);
    } finally {
      setPhase(null);
    }
  }

  const doneCount = syncProgress?.done ?? 0;
  const totalCount = syncProgress?.total ?? 0;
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
  const home = (
    <>
      {err && <div role="alert" className={css.err}>{err}</div>}
      <button type="button" className={css.cta} disabled={busy} data-busy={busy || undefined} onClick={() => void openHome()}>
        <span>{busy ? phase === "opening" ? "Открываем главную…" : "Обновляем библиотеку…" : err ? "Повторить проверку" : "На главную"}</span>
        <Arrow busy={busy} />
      </button>
    </>
  );

  const drop = {
    onDragOver: (e: React.DragEvent) => { e.preventDefault(); setDropOver(true); },
    onDragLeave: () => setDropOver(false),
    onDrop: (e: React.DragEvent) => { e.preventDefault(); setDropOver(false); choose([...e.dataTransfer.files]); },
  };
  const files = (
    <div {...drop} className={[css.uploadDrop, dropOver && css.uploadOver].filter(Boolean).join(" ")}>
      <span className={css.fileIcon} aria-hidden="true"><Icon name="Upload" size={24} /></span>
      <h2 className={css.sideTitle}>Свои файлы</h2>
      <p>Выбери музыку на устройстве<span className={css.dragHint}> или перетащи файлы сюда</span>. Подойдут MP3, FLAC, WAV, M4A и другие аудиоформаты.</p>
      <button type="button" className={[css.cta, intent === "files" ? "" : css.ctaSec].join(" ")}
        disabled={busyYandex} onClick={() => hasFiles ? setShowSources(false) : pick()}>
        <span>{hasFiles ? "Вернуться к загрузке" : "Выбрать файлы"}</span><Arrow />
      </button>
      {warning && <div role="alert" className={css.err}>{warning}</div>}
    </div>
  );
  const demoButton = (
    <button type="button" className={[css.cta, intent === "demo" || step === "importing" ? "" : css.ctaSec].join(" ")}
      disabled={busy || busyYandex || !demoAvailable} onClick={() => void openHome(true)}>
      <span>{!demoAvailable ? "Демо пока недоступно" : demoTotal || account?.demoTracks ? "Открыть демо" : "Слушать демо"}</span>
      {demoAvailable && <Arrow />}
    </button>
  );
  const demo = (
    <div className={css.bezel}>
      <div className={css.cardSide}>
        <DemoFan />
        <h2 className={css.sideTitle}>Демо-библиотека</h2>
        <p className={css.copy}>{demoCount ? count(demoCount) + " " + plural(demoCount, "трек", "трека", "треков") + " в lossless. " : ""}
          Демо не занимает твой лимит. Отключить подборку можно в настройках аккаунта.</p>
        {demoButton}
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
            <button type="button" className={session ? css.retry : [css.cta, intent === "files" || intent === "demo" ? css.ctaSec : ""].join(" ")}
              disabled={busyYandex || busy} data-busy={busyYandex || undefined} onClick={() => void startYandexAuth()}>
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
            <button type="button" className={css.cta} disabled={busyYandex || busy || !chosen.length || chosen.length > 50}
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
        <div className={css.brand}>
          <BrandMark size={32} />
          <span className={css.word}>Musi<em>X</em></span>
        </div>
        {fileView || demoView ? (
          <button type="button" className={css.skip} disabled={busy} onClick={() => {
            setErr("");
            if (fileView) setShowSources(true);
            setDemoView(false);
          }}>{demoView && step === "importing" ? "К переносу" : "Другой источник"} ›</button>
        ) : !finished && !busy && (
          <Link to="/" preload={false} className={css.skip}>{step === "choose" ? "Пропустить" : "Продолжить в фоне"} ›</Link>
        )}
      </header>

      <input ref={fileRef} type="file" multiple hidden accept="audio/*,.flac,.mp3,.m4a,.aac,.ogg,.oga,.opus,.wav,.aif,.aiff,.alac,.wv,.ape,.mp4"
        onChange={(e) => { choose([...(e.target.files ?? [])], replaceKey.current); e.target.value = ""; }} />

      {demoView ? (
        <main className={css.wrap}>
          <div className={css.demoFocus}>
            <DemoFan />
            <h1 className={css.h1}>{err ? "Демо-библиотека" : phase === "opening" ? "Открываем главную"
              : demoTotal ? "Обновляем библиотеку" : "Подключаем демо"}</h1>
            {err ? (
              <>
                <div role="alert" className={css.err}>{err}</div>
                <button type="button" className={css.cta} onClick={() => void openHome(true)}>
                  <span>{demoTotal ? "Повторить проверку" : "Попробовать ещё раз"}</span><Arrow />
                </button>
              </>
            ) : (
              <>
                {demoTotal ? <DemoProgress total={demoTotal} /> : <Progress label="Добавляем подборку в аккаунт" />}
                <p className={css.copy}>Загружать файлы не нужно. Главная откроется автоматически, когда библиотека обновится.</p>
              </>
            )}
          </div>
        </main>
      ) : fileView ? (
        <main {...drop} className={[css.wrap, dropOver && css.uploadOver].filter(Boolean).join(" ")}>
          <FileProgress startKey={startKey} pick={pick} warning={warning} home={home} busy={busy} />
        </main>
      ) : step === "choose" ? (
        <main className={css.wrap}>
          <h1 className={css.h1}>Откуда добавить музыку?</h1>
          <p className={css.lede}>
            {quota && !quota.exempt && quota.limit > 0 && <>Можно добавить до {quota.limit.toLocaleString("ru-RU")} своих треков. </>}
            Источник можно выбрать и позже в библиотеке.
          </p>
          <div className={css.paths} data-picker={!!session || linked || !!yandexError || undefined}>
            {intent === "files" ? files : intent === "demo" ? demo : yandex}
            <div className={css.sideCol}>
              {intent === "files" || intent === "demo" ? yandex : files}
              {intent === "demo" ? files : demo}
            </div>
          </div>
        </main>
      ) : (
        <main className={css.wrap}>
          <div className={css.showGrid} data-single={!!completedJob && !arrivedCovers.covers.length || undefined}>
            <section>
              <span className={css.eyebrow}>Яндекс Музыка</span>
              <h1 className={css.h1}>
                {finished ? "Синхронизация завершена" : completedJob ? "Проверяем библиотеку" : "Переносим музыку из Яндекса"}
              </h1>
              {!completedJob ? (
                <>
                  <Progress label={doneCount ? "Обработано" : "Готовим треки"} current={doneCount} total={totalCount} />
                  <p className={css.copy}>
                    {quiet ? "Давно нет обновлений от Яндекс Музыки. Можно проверить, появились ли треки в библиотеке."
                      : "Перенос продолжится в фоне. Недоступные треки пропустим."}
                    {demoAvailable && !quiet && " Пока ждёшь, можно послушать демо."}
                  </p>
                  <div className={css.rowAct}>
                    {quiet && home}
                    {demoAvailable && demoButton}
                  </div>
                </>
              ) : finished ? (
                <>
                  <p className={css.copy} role="status">
                    В библиотеке {count(result.data.counts.tracks)} {plural(result.data.counts.tracks, "трек", "трека", "треков")}.
                    Некоторые песни могут быть недоступны в Яндекс Музыке.
                  </p>
                  <div className={css.rowAct}>{home}</div>
                </>
              ) : result.isError && !result.isFetching ? (
                <div className={css.err} role="alert">
                  Не удалось проверить результат синхронизации с Яндекс Музыкой.
                  <button type="button" className={css.retry} onClick={() => void result.refetch()}>Повторить проверку</button>
                </div>
              ) : <Progress label="Проверяем добавленные треки" />}
            </section>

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
                      <span>Уже в фонотеке · <b>{arrivedCovers.latest.title}</b> · {arrivedCovers.latest.artist}</span>
                    </div>
                  )}
                </>
              ) : !completedJob && (
                <div className={css.factCard}>
                  <span className={css.factQ}>История трека</span>
                  <p className={css.factBody}>{fact.f}</p>
                  <span className={css.factWho}><b>{fact.t}</b> · {fact.a}</span>
                </div>
              )}
            </div>
          </div>
        </main>
      )}
    </div>
  );
}

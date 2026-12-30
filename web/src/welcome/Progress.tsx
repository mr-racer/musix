import { memo, useEffect, useState, type ReactNode } from "react";
import { db } from "../api/db";
import { useLive } from "../lib/live";
import { cancel, monitorUploads, retry, useInbox, type Row } from "../library/inbox";
import css from "../routes/_app/welcome.module.css";
import { Icon } from "../ui/icons";

export const count = (n: number) => n.toLocaleString("ru-RU");

export function Progress({ label, current, total }: { label: string; current?: number; total?: number }) {
  const value = current !== undefined && total ? Math.min(current, total) : undefined;
  const reading = value !== undefined && total ? count(value) + " из " + count(total) : undefined;
  return (
    <div className={css.meter}>
      <div className={css.statusHead} role="status" aria-atomic="true">
        <span>{label}</span>
        {reading && <strong>{reading}</strong>}
      </div>
      <div className={css.barTrack} role="progressbar" aria-label={label}
        aria-valuenow={value} aria-valuetext={reading} aria-valuemin={0} aria-valuemax={total || undefined}>
        {value !== undefined && total
          ? <div className={css.barFill} style={{ width: (100 * value / total) + "%" }} />
          : <div className={css.barIndet} />}
      </div>
    </div>
  );
}

// The catalog response gives the total library size. Count committed sync pages, not elapsed time.
export function DemoProgress({ total }: { total: number }) {
  const current = useLive(() => db.tracks.count(), [], 0);
  return <Progress label="Треков в библиотеке" current={current} total={total} />;
}

// The server collects facts after sound processing. Playback is already available then.
const playable = (r: Row) => r.phase === "facts" || r.phase === "done" || r.phase === "dupe";
const local = (r: Row) => r.phase === "hash" || r.phase === "queue" || r.phase === "send";

function stage(r: Row) {
  switch (r.phase) {
    case "queue": return "В очереди";
    case "hash": return "Проверка файла · " + Math.floor(100 * r.p) + "%";
    case "send": return "Отправка · " + Math.floor(100 * r.p) + "%";
    case "sound": return "Анализ звука и индексация";
    case "facts": return "Можно слушать · собираем факты";
    case "done": return "Можно слушать";
    case "dupe": return "Уже в библиотеке";
    case "error":
      if (r.uploadId) return r.err?.includes("повреждён") ? "Не удалось прочитать файл" : "Файл передан с ошибкой";
      if (r.err?.includes("Достигнут лимит")) return "Достигнут лимит треков";
      return "Не удалось отправить";
  }
}

const Song = memo(function Song({ row, replace }: { row: Row; replace: (key: number) => void }) {
  const failed = row.phase === "error";
  const ready = playable(row);
  const resend = failed && !row.uploadId && !row.err?.includes("Достигнут лимит");
  return (
    <li className={css.song} data-state={failed ? "error" : ready ? "done" : row.phase}>
      <span className={css.songIcon} aria-hidden="true">
        {failed ? "!" : <Icon size={18} name={ready ? "Check" : row.phase === "sound" ? "Bars" : row.phase === "queue" ? "Clock" : "Upload"} />}
      </span>
      <div className={css.songInfo}>
        <b title={row.name} dir="auto">{row.name}</b>
        <span>{stage(row)}</span>
        {resend && <button className={css.retry} type="button" onClick={() => retry(row.key)}>Повторить отправку</button>}
        {failed && row.uploadId && <button className={css.retry} type="button" onClick={() => replace(row.key)}>Выбрать заново</button>}
      </div>
      {(local(row) || failed) && (
        <button type="button" className={css.remove} aria-label={(failed ? "Убрать " : "Отменить отправку ") + row.name}
          title={failed ? "Убрать из списка" : "Отменить отправку"} onClick={() => cancel(row.key)}>
          <Icon name="Close" size={18} />
        </button>
      )}
    </li>
  );
});

type FileProgressProps = {
  startKey: number;
  warning: string;
  pick: (key?: number) => void;
  home: ReactNode;
  busy: boolean;
};

export function FileProgress({ startKey, warning, pick, home, busy }: FileProgressProps) {
  const rows = useInbox((s) => s.rows).filter((r) => !r.gone && r.key > startKey);
  const [pollFailed, setPollFailed] = useState(false);
  // /uploads returns up to 200 statuses. Leave headroom for URL-encoded UUIDs.
  useEffect(() => monitorUploads({ batchSize: 150, onError: setPollFailed }), []);
  const [errorsOnly, setErrorsOnly] = useState(false);
  const [limit, setLimit] = useState(30);
  const ready = rows.filter(playable).length;
  const sending = rows.filter(local).length;
  const sound = rows.filter((r) => r.phase === "sound").length;
  const errors = rows.filter((r) => r.phase === "error");
  const filtered = errorsOnly && errors.length > 0;
  const shown = filtered ? errors : rows;
  const title = sending ? "Загружаем музыку" : sound ? "Индексируем треки"
    : errors.length ? ready ? "Часть музыки готова" : "Не удалось добавить музыку" : "Музыка готова";
  return (
    <div className={css.showGrid}>
      <section>
        <span className={css.eyebrow}>Свои файлы</span>
        <h1 className={css.h1}>{title}</h1>
        <Progress label="Можно слушать" current={ready} total={rows.length} />
        <p className={css.copy}>
          {sending ? "Оставь вкладку открытой до конца отправки. Дальше мы проанализируем звук."
            : sound ? "Анализируем звук на сервере. Индексация продолжится в фоне."
            : errors.length ? "Проверь файлы с ошибками в списке." : "Все треки в библиотеке. Можно переходить на главную."}
          {ready > 0 && (sending > 0 || sound > 0) && " Слушать готовые треки можно уже сейчас."}
        </p>
        {pollFailed && sound > 0 && (
          <div className={css.err} role="alert">Не удалось обновить статус индексации. Повторим автоматически.</div>
        )}
        {warning && <div role="alert" className={css.err}>{warning}</div>}
        <div className={css.rowAct}>
          {ready > 0 && home}
          <button type="button" className={css.retry} disabled={busy} onClick={() => pick()}>Добавить файлы</button>
        </div>
      </section>
      <section className={css.bezel} aria-label="Очередь загрузки">
        <div className={css.statusCard}>
          <div className={css.listHead}>
            <h2 className={css.sideTitle}>Файлы · {count(rows.length)}</h2>
            {errors.length > 0 && (
              <button type="button" className={css.errorFilter} aria-pressed={filtered} onClick={() => setErrorsOnly(!filtered)}>
                {filtered ? "Все файлы" : "Ошибки · " + errors.length}
              </button>
            )}
          </div>
          {(sending > 0 || sound > 0) && (
            <p className={css.breakdown}>
              {sending > 0 && <span>Загрузка · {sending}</span>}
              {sound > 0 && <span>Индексация · {sound}</span>}
            </p>
          )}
          <ul key={String(filtered)} className={css.songs} tabIndex={0} aria-label={filtered ? "Ошибки загрузки" : "Статус файлов"}>
            {shown.slice(0, limit).map((r) => <Song key={r.key} row={r} replace={pick} />)}
            {shown.length > limit && <li><button type="button" className={css.retry} onClick={() => setLimit(limit + 30)}>Показать ещё</button></li>}
          </ul>
        </div>
      </section>
    </div>
  );
}

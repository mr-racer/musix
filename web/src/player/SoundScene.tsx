import { useQuery } from "@tanstack/react-query";
import { useEffect, useRef } from "react";
import { useTheme } from "../lib/theme";
import { usePlayer } from "./engine";
import { FieldView } from "./field";
import { fieldQuery, type TrackSound } from "./sound";
import { StageScene } from "./StageScene";
import css from "./SoundWindow.module.css";

/** The song's sound, live. A track measured before the field existed keeps the old stage. */
export function SoundScene({ trackId, s, active }: { trackId: string; s: TrackSound; active: boolean }) {
  const { data: field, isError } = useQuery({ ...fieldQuery(trackId), enabled: active && s.hasField });
  const theme = useTheme();
  const cv = useRef<HTMLCanvasElement>(null);

  useEffect(() => {
    const canvas = cv.current;
    if (!canvas || !field || !active) return;
    const still = window.matchMedia?.("(prefers-reduced-motion: reduce)").matches ?? false;
    const view = new FieldView(canvas, field, theme === "light", getComputedStyle(canvas).fontFamily || "system-ui, sans-serif");
    let base = usePlayer.getState().positionMs, at = performance.now(), raf = 0, last = 0, second = -1;
    const songAt = (now: number) => (base + (usePlayer.getState().playing ? now - at : 0)) / 1000;
    const frame = (now: number) => {
      raf = 0;
      if (document.hidden) return;
      const moving = view.move(songAt(now), last ? Math.min(64, now - last) : 16);
      last = now;
      view.draw();
      if (moving || usePlayer.getState().playing) raf = requestAnimationFrame(frame); else last = 0;
    };
    const kick = () => { if (!raf && !still && !document.hidden) raf = requestAnimationFrame(frame); };
    // reduced motion: a still picture of the second under the playhead
    const picture = (now: number, anew = false) => {
      const t = songAt(now);
      if (!anew && Math.floor(t) === second) return;
      second = Math.floor(t);
      view.move(t, 16, true);
      view.draw();
    };
    const point = (e: PointerEvent) => { view.over = view.hit(e.clientY - canvas.getBoundingClientRect().top); kick(); };
    const leave = () => { view.over = -1; kick(); };

    view.size();
    if (still) picture(performance.now(), true);
    else {
      canvas.addEventListener("pointermove", point);
      canvas.addEventListener("pointerdown", point);
      canvas.addEventListener("pointerleave", leave);
      kick();
    }
    const off = usePlayer.subscribe((x, p) => {
      if (x.positionMs === p.positionMs && x.playing === p.playing) return;
      if (x.positionMs !== p.positionMs) base = x.positionMs;
      else if (!x.playing) base += performance.now() - at; // paused between two ticks of the clock
      at = performance.now();
      if (still) picture(at); else kick();
    });
    const ro = new ResizeObserver(() => {
      view.size();
      if (still) picture(performance.now(), true);
      else { view.move(songAt(performance.now()), 0); view.draw(); }
    });
    ro.observe(canvas);
    document.addEventListener("visibilitychange", kick);
    return () => {
      off(); ro.disconnect(); cancelAnimationFrame(raf);
      document.removeEventListener("visibilitychange", kick);
      canvas.removeEventListener("pointermove", point);
      canvas.removeEventListener("pointerdown", point);
      canvas.removeEventListener("pointerleave", leave);
    };
  }, [field, active, theme]);

  if (!s.hasField || isError || field === null) return <StageScene trackId={trackId} s={s} active={active} />;
  const names = field?.parts.map((p) => p.label).join(", ");
  return (
    <div className={css.field}>
      <canvas ref={cv} className={css.fieldCanvas} role="img" aria-label={`Где звучит каждая партия${names ? `: ${names}` : ""}`} />
      <span className={css.earL} aria-hidden>слева</span>
      <span className={css.earR} aria-hidden>справа</span>
    </div>
  );
}

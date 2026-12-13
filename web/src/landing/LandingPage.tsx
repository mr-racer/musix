import { Link } from "@tanstack/react-router";
import { useEffect, useMemo, useRef, useState } from "react";
import { toast } from "../ui/toast";
import { YandexBadge } from "../ui/YandexBadge";
import { SilkCanvas } from "./SilkCanvas";
import {
  AI_ASKS,
  bgUrl,
  coverUrl,
  DIAL_ORDER,
  FACT_SETS,
  type FactCard,
  HERO_CARDS,
  KNOWN_DECK,
  NEW_DECK,
  WALL_KEYS,
} from "./data";
import css from "./LandingPage.module.css";

const EASE_OUT = "cubic-bezier(.23,1,.32,1)";
const EASE_SPRING = "cubic-bezier(.34,1.38,.64,1)";
const clamp = (v: number, a = 0, b = 1) => Math.min(b, Math.max(a, v));
const easeOut3 = (t: number) => 1 - Math.pow(1 - t, 3);

function ArrowRing({ size = 15, className }: { size?: number; className?: string }) {
  return (
    <span className={className ? `${css.arrowRing} ${className}` : css.arrowRing} aria-hidden="true">
      <svg width={size} height={size} viewBox="0 0 16 16" fill="none">
        <path d="M3 8h10M9 4l4 4-4 4" stroke="currentColor" strokeWidth="1.85" strokeLinecap="round" strokeLinejoin="round" />
      </svg>
    </span>
  );
}

function QuestionIcon() {
  return (
    <svg width="15" height="15" viewBox="0 0 16 16" fill="none" aria-hidden="true">
      <path d="M5.8 6a2.3 2.3 0 1 1 3.2 2.1c-.6.3-1 .8-1 1.4v.5M8 12.4v.1" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" />
    </svg>
  );
}

function FlipCardView({
  card,
  flipped,
  onClick,
  className,
  style,
}: {
  card: FactCard;
  flipped: boolean;
  onClick: () => void;
  className?: string;
  style?: React.CSSProperties;
}) {
  const spinRef = useRef<HTMLDivElement>(null);
  const fcRef = useRef<HTMLDivElement>(null);
  const prevFlipped = useRef(flipped);
  const sideRef = useRef<"f" | "b">(flipped ? "b" : "f");
  const busyRef = useRef(false);

  useEffect(() => {
    const sp = spinRef.current;
    if (!sp || prevFlipped.current === flipped) return;
    prevFlipped.current = flipped;
    const reduce = matchMedia("(prefers-reduced-motion: reduce)").matches;
    if (reduce) {
      sideRef.current = flipped ? "b" : "f";
      sp.dataset.side = sideRef.current;
      return;
    }
    busyRef.current = true;
    const dir = flipped ? 1 : -1;
    const a = sp.animate([{ transform: "rotateY(0deg)" }, { transform: `rotateY(${90 * dir}deg)` }], {
      duration: 220,
      easing: "cubic-bezier(.4,0,1,1)",
    });
    a.onfinish = () => {
      sideRef.current = flipped ? "b" : "f";
      sp.dataset.side = sideRef.current;
      const b = sp.animate([{ transform: `rotateY(${-90 * dir}deg)` }, { transform: "rotateY(0deg)" }], {
        duration: 520,
        easing: "cubic-bezier(.34,1.3,.5,1)",
      });
      b.onfinish = () => { busyRef.current = false; };
    };
  }, [flipped]);

  const onMove = (e: React.PointerEvent<HTMLDivElement>) => {
    if (matchMedia("(prefers-reduced-motion: reduce)").matches || !matchMedia("(hover: hover) and (pointer: fine)").matches) return;
    const el = fcRef.current;
    const sp = spinRef.current;
    if (!el || !sp || busyRef.current) return;
    const r = el.getBoundingClientRect();
    const x = (e.clientX - r.left) / r.width;
    const y = (e.clientY - r.top) / r.height;
    el.style.setProperty("--gx", `${x * 100}%`);
    el.style.setProperty("--gy", `${y * 100}%`);
    sp.style.transform = `rotateX(${(0.5 - y) * 10}deg) rotateY(${(x - 0.5) * 10}deg) translateY(-4px)`;
  };
  const onLeave = () => { if (spinRef.current) spinRef.current.style.transform = ""; };

  return (
    <div
      ref={fcRef}
      role="button"
      tabIndex={0}
      aria-label={`${card.t} — ${card.a}: перевернуть`}
      className={className ? `${css.fc} ${className}` : css.fc}
      style={style}
      onClick={onClick}
      onKeyDown={(e) => { if (e.key === "Enter" || e.key === " ") { e.preventDefault(); onClick(); } }}
      onPointerMove={onMove}
      onPointerLeave={onLeave}
    >
      <div ref={spinRef} className={css.spin} data-side={flipped ? "b" : "f"}>
        <div className={css.fcFront}><img src={coverUrl(card.k)} alt={`${card.t} — ${card.a}`} /></div>
        <div className={css.fcBack} style={{ backgroundImage: `url(${bgUrl(card.k)})` }}>
          <span className={css.q}><QuestionIcon />А вы знали?</span>
          <p className={css.fact}>{card.f}</p>
          <span className={css.who}><b>{card.t}</b> · {card.a}</span>
        </div>
      </div>
      <span className={css.glare} />
    </div>
  );
}

export function LandingPage() {
  const rootRef = useRef<HTMLDivElement>(null);
  const heroRef = useRef<HTMLElement>(null);
  const factsRef = useRef<HTMLElement>(null);
  const dialRef = useRef<HTMLElement>(null);
  const aiRef = useRef<HTMLElement>(null);
  const soundRef = useRef<HTMLElement>(null);
  const androidRef = useRef<HTMLElement>(null);
  const finalRef = useRef<HTMLElement>(null);

  const [navOn, setNavOn] = useState(false);
  const [vis, setVis] = useState<Record<string, boolean>>({});
  const [isMobile, setIsMobile] = useState(() => (typeof window !== "undefined" ? window.innerWidth <= 780 : false));

  const [heroFocus, setHeroFocus] = useState(2);
  const [heroFlipped, setHeroFlipped] = useState<boolean[]>([false, false, false, false, false]);
  const [heroHinted, setHeroHinted] = useState(false);
  const [heroHop, setHeroHop] = useState(false);
  const [fanSpreadReady, setFanSpreadReady] = useState(false);

  const [factSetIdx, setFactSetIdx] = useState(() => Math.floor(Math.random() * FACT_SETS.length));
  const [gridFlipped, setGridFlipped] = useState<boolean[]>([false, false, false, false]);
  const switchingFacts = useRef(false);

  const [mix, setMix] = useState(0.2);
  const dialTouched = useRef(false);
  const dialAnimRef = useRef(0);
  const trackRef = useRef<HTMLDivElement>(null);

  const [askIdx, setAskIdx] = useState(0);
  const [typedText, setTypedText] = useState("");
  const [typingCaret, setTypingCaret] = useState(false);
  const [aiPress, setAiPress] = useState(false);
  const [wordCount, setWordCount] = useState(0);
  const [pickCount, setPickCount] = useState(0);
  const [ansVisible, setAnsVisible] = useState(false);
  const aiAutoRef = useRef(true);
  const aiRunRef = useRef(0);

  const fileRefs = useRef<(HTMLDivElement | null)[]>([]);
  const targetRef = useRef<HTMLDivElement>(null);

  const [apkVer, setApkVer] = useState("2.7.4");
  const [qrSvg, setQrSvg] = useState<{ count: number; rects: string[] } | null>(null);

  useEffect(() => {
    const onResize = () => setIsMobile(window.innerWidth <= 780);
    window.addEventListener("resize", onResize, { passive: true });
    return () => window.removeEventListener("resize", onResize);
  }, []);

  useEffect(() => {
    fetch("/download/manifest.json")
      .then((r) => (r.ok ? r.json() : null))
      .then((m: { android?: { versionName?: string } } | null) => {
        if (m?.android?.versionName) setApkVer(m.android.versionName);
      })
      .catch(() => undefined);

    const url = `${window.location.origin}/download/musix.apk`;
    void import("qrcode-generator").then(({ default: qrcode }) => {
      const q = qrcode(0, "M");
      q.addData(url);
      q.make();
      const n = q.getModuleCount();
      const rects: string[] = [];
      for (let y = 0; y < n; y++) {
        for (let x = 0; x < n; x++) {
          if (q.isDark(y, x)) rects.push(`M${x} ${y}h1v1h-1z`);
        }
      }
      setQrSvg({ count: n, rects });
    });
  }, []);

  useEffect(() => {
    const sections: [string, HTMLElement | null][] = [
      ["hero", heroRef.current],
      ["facts", factsRef.current],
      ["dial", dialRef.current],
      ["ai", aiRef.current],
      ["sound", soundRef.current],
      ["android", androidRef.current],
      ["final", finalRef.current],
    ];
    const io = new IntersectionObserver(
      (entries) => {
        for (const e of entries) {
          if (!e.isIntersecting) continue;
          const id = (e.target as HTMLElement).dataset.sec;
          if (!id) continue;
          io.unobserve(e.target);
          setVis((prev) => (prev[id] ? prev : { ...prev, [id]: true }));
        }
      },
      { threshold: 0.2 },
    );
    for (const [, el] of sections) if (el) io.observe(el);

    const navIo = new IntersectionObserver(([e]) => setNavOn(!e?.isIntersecting), { threshold: 0.14 });
    if (heroRef.current) navIo.observe(heroRef.current);

    return () => {
      io.disconnect();
      navIo.disconnect();
    };
  }, []);

  useEffect(() => {
    const reduce = matchMedia("(prefers-reduced-motion: reduce)").matches;
    const t1 = setTimeout(() => setFanSpreadReady(true), reduce ? 0 : 120);
    const t2 = setTimeout(() => {
      setHeroFlipped([false, false, true, false, false]);
      setHeroHop(true);
    }, reduce ? 0 : 1150);
    return () => { clearTimeout(t1); clearTimeout(t2); };
  }, []);

  useEffect(() => {
    if (!vis.facts) return;
    const reduce = matchMedia("(prefers-reduced-motion: reduce)").matches;
    if (reduce) { setGridFlipped([true, true, true, true]); return; }
    const timers: ReturnType<typeof setTimeout>[] = [];
    [0, 1, 2, 3].forEach((i) => {
      timers.push(setTimeout(() => {
        setGridFlipped((prev) => prev.map((v, idx) => (idx === i ? true : v)));
      }, 480 + i * 220));
    });
    return () => timers.forEach(clearTimeout);
  }, [vis.facts]);

  useEffect(() => {
    if (!vis.dial || dialTouched.current) return;
    const reduce = matchMedia("(prefers-reduced-motion: reduce)").matches;
    if (reduce) { setMix(0.5); return; }
    let raf = 0;
    const t0 = performance.now() + 350;
    const path: [number, number][] = [[0, 0.2], [950, 0.84], [1850, 0.5]];
    const step = (now: number) => {
      if (dialTouched.current) return;
      const t = now - t0;
      if (t < 0) { raf = requestAnimationFrame(step); return; }
      let v = 0.5;
      for (let i = 1; i < path.length; i++) {
        if (t <= path[i]![0]) {
          const [ta, va] = path[i - 1]!;
          const [tb, vb] = path[i]!;
          v = va + (vb - va) * easeOut3((t - ta) / (tb - ta));
          break;
        }
      }
      setMix(v);
      if (t < 1850) raf = requestAnimationFrame(step);
    };
    raf = requestAnimationFrame(step);
    return () => cancelAnimationFrame(raf);
  }, [vis.dial]);

  const runAsk = useMemo(() => {
    return async (i: number) => {
      const run = ++aiRunRef.current;
      const item = AI_ASKS[i]!;
      const reduce = matchMedia("(prefers-reduced-motion: reduce)").matches;
      const delay = (ms: number) => new Promise<void>((r) => setTimeout(r, reduce ? 0 : ms));
      setAskIdx(i);
      setAnsVisible(false);
      setWordCount(0);
      setPickCount(0);
      setTypingCaret(true);
      for (let n = 0; n <= item.q.length; n++) {
        if (aiRunRef.current !== run) return;
        setTypedText(item.q.slice(0, n));
        await delay(n ? 28 : 140);
      }
      await delay(220);
      if (aiRunRef.current !== run) return;
      setTypingCaret(false);
      setAiPress(true);
      setTimeout(() => setAiPress(false), 450);
      setAnsVisible(true);
      await delay(240);
      const words = item.a.split(" ");
      for (let w = 1; w <= words.length; w++) {
        if (aiRunRef.current !== run) return;
        setWordCount(w);
        await delay(34);
      }
      for (let p = 1; p <= item.p.length; p++) {
        if (aiRunRef.current !== run) return;
        setPickCount(p);
        await delay(100);
      }
      await delay(4200);
      if (aiAutoRef.current && aiRunRef.current === run && i < AI_ASKS.length - 1) {
        void runAsk(i + 1);
      }
    };
  }, []);

  useEffect(() => {
    if (vis.ai) void runAsk(0);
    return () => { aiRunRef.current++; };
  }, [vis.ai, runAsk]);

  useEffect(() => {
    if (!vis.sound) return;
    const reduce = matchMedia("(prefers-reduced-motion: reduce)").matches;
    fileRefs.current.forEach((f, i) => {
      if (!f) return;
      const x = Number(f.dataset.x || 0);
      const y = Number(f.dataset.y || 0);
      f.animate(
        [
          { opacity: 0, transform: `translate(${x * 1.3}px, ${y * 1.3}px) rotate(${x > 0 ? 8 : -8}deg)` },
          { opacity: 1, transform: `translate(${x}px, ${y}px) rotate(${x > 0 ? 4 : -4}deg)`, offset: 0.35 },
          { opacity: 1, transform: `translate(${x}px, ${y}px) rotate(${x > 0 ? 4 : -4}deg)`, offset: 0.6 },
          { opacity: 0, transform: "translate(0,0) scale(.35)" },
        ],
        { duration: reduce ? 1 : 1700, delay: reduce ? 0 : 200 + i * 160, easing: EASE_OUT, fill: "forwards" },
      );
    });
    const tm = setTimeout(() => {
      targetRef.current?.animate(
        [{ transform: "scale(1)" }, { transform: "scale(1.06)" }, { transform: "scale(1)" }],
        { duration: 520, easing: EASE_SPRING },
      );
    }, reduce ? 0 : 1950);
    return () => clearTimeout(tm);
  }, [vis.sound]);

  const smoothScrollTo = (id: string) => {
    const el = document.getElementById(id);
    if (!el) return;
    const top = el.getBoundingClientRect().top + scrollY;
    if (matchMedia("(prefers-reduced-motion: reduce)").matches) { scrollTo(0, top); return; }
    const start = scrollY;
    const dist = top - start;
    const t0 = performance.now();
    const dur = 850;
    const step = (now: number) => {
      const k = clamp((now - t0) / dur);
      scrollTo(0, start + dist * easeOut3(k));
      if (k < 1) requestAnimationFrame(step);
    };
    requestAnimationFrame(step);
  };

  const shuffleFacts = () => {
    if (switchingFacts.current) return;
    switchingFacts.current = true;
    setGridFlipped([false, false, false, false]);
    setTimeout(() => {
      setFactSetIdx((idx) => (idx + 1) % FACT_SETS.length);
      setTimeout(() => {
        [0, 1, 2, 3].forEach((i) => {
          setTimeout(() => setGridFlipped((prev) => prev.map((v, idx) => (idx === i ? true : v))), i * 95);
        });
        switchingFacts.current = false;
      }, 220);
    }, 520);
  };

  const animateMixTo = (target: number) => {
    dialTouched.current = true;
    cancelAnimationFrame(dialAnimRef.current);
    if (matchMedia("(prefers-reduced-motion: reduce)").matches) { setMix(target); return; }
    const from = mix;
    const t0 = performance.now();
    const step = (now: number) => {
      const k = clamp((now - t0) / 540);
      setMix(from + (target - from) * easeOut3(k));
      if (k < 1) dialAnimRef.current = requestAnimationFrame(step);
    };
    dialAnimRef.current = requestAnimationFrame(step);
  };

  const fanSpread = typeof window !== "undefined" && window.innerWidth <= 400 ? 34 : isMobile ? 42 : Math.min((typeof window !== "undefined" ? window.innerWidth : 1440) * 0.058, 104);
  const modeIdx = mix < 0.34 ? 0 : mix < 0.67 ? 1 : 2;
  const upNext = useMemo(() => {
    const nNew = Math.round(mix * 4);
    const out: [string, string, string][] = [];
    for (let i = 0; i < 4; i++) out.push(i < 4 - nNew ? KNOWN_DECK[i]! : NEW_DECK[i]!);
    return mix > 0.5 ? out.reverse() : out;
  }, [mix]);
  const curAsk = AI_ASKS[askIdx]!;
  const wallKeys = useMemo(() => Array.from({ length: 60 }, (_, i) => WALL_KEYS[(i * 7 + Math.floor(i / 30)) % WALL_KEYS.length]!), []);

  return (
    <div ref={rootRef} className={css.landing}>
      <nav className={`${css.nav} ${css.lg} ${navOn ? css.navOn : ""}`} aria-label="Быстрая навигация">
        <span className={css.word}>Musi<em>X</em></span>
        <Link to="/login" search={{ tab: "login" }} className={css.navIn}>Войти</Link>
        <Link to="/login" search={{ tab: "register" }} className={css.cta}>
          <span>Начать</span>
          <ArrowRing size={13} />
        </Link>
      </nav>

      {/* HERO */}
      <section ref={heroRef} data-sec="hero" className={`${css.sec} ${css.heroSec} ${vis.hero ? css.secOn : ""}`}>
        <div className={css.heroBg}>
          <SilkCanvas palette={HERO_CARDS[heroFocus]!.k} className={css.heroCanvas} />
        </div>
        <header className={css.topbar}>
          <span className={css.word}>Musi<em>X</em></span>
          <Link to="/login" search={{ tab: "login" }} className={css.signin}>
            <span>Войти</span>
            <span className={css.inRing} aria-hidden="true">
              <svg width="12" height="12" viewBox="0 0 16 16" fill="none">
                <path d="M5.5 3.5L10.5 8l-5 4.5" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" />
              </svg>
            </span>
          </Link>
        </header>
        <div className={`${css.wrap} ${css.split} ${css.hero}`}>
          <div>
            <div className={`${css.eyebrow} ${css.rv}`}>Личный стриминг</div>
            <h1 className={css.rv}>Музыка — не&nbsp;фон. Узнавай то, что слушаешь</h1>
            <p className={`${css.lede} ${css.rv} ${css.d1}`}>
              Твой собственный стриминг на&nbsp;твоих треках: управляемая волна, ИИ-собеседник и&nbsp;живые истории за&nbsp;каждой обложкой.
            </p>
            <div className={`${css.heroRow} ${css.rv} ${css.d2}`}>
              <a
                className={css.cta}
                href="#final"
                onClick={(e) => { e.preventDefault(); smoothScrollTo("final"); }}
              >
                <YandexBadge size={30} className={css.yaBadge} />
                <span>Перенести из Яндекса</span>
                <ArrowRing size={15} />
              </a>
              <Link to="/login" search={{ tab: "register", intent: "demo" }} className={css.link}>
                или начать с демо-библиотеки 5&nbsp;500+ треков <span className={css.chev}>›</span>
              </Link>
            </div>
          </div>
          <div className={css.fan}>
            {HERO_CARDS.map((card, i) => {
              const d = i - heroFocus;
              const ad = Math.abs(d);
              const x = d * fanSpread * (ad > 1 ? 0.9 : 1);
              const y = ad * (isMobile ? 8 : 14);
              const r = d * (isMobile ? 5 : 6);
              const s = i === heroFocus ? 1.12 : 1 - ad * 0.05;
              return (
                <FlipCardView
                  key={card.k}
                  card={card}
                  flipped={heroFlipped[i]!}
                  className={i === heroFocus ? css.fcOn : undefined}
                  style={{
                    zIndex: 20 - ad,
                    opacity: fanSpreadReady ? 1 : 0,
                    transform: fanSpreadReady ? `translate(${x}px, ${y}px) rotate(${r}deg) scale(${s})` : "translate(0,40px) scale(.84)",
                    transitionDelay: fanSpreadReady ? `${[2, 1, 3, 0, 4].indexOf(i) * 45}ms` : "0ms",
                  }}
                  onClick={() => {
                    setHeroHinted(true);
                    if (i !== heroFocus) {
                      setHeroFlipped((prev) => prev.map((v, idx) => (idx === heroFocus ? false : v)));
                      setHeroFocus(i);
                      setTimeout(() => setHeroFlipped((prev) => prev.map((v, idx) => (idx === i ? true : v))), 240);
                    } else {
                      setHeroFlipped((prev) => prev.map((v, idx) => (idx === i ? !v : v)));
                    }
                  }}
                />
              );
            })}
            <div className={`${css.fanhint} ${css.hopper}`} style={{ opacity: heroHinted ? 0.58 : 1 }}>
              <span className={`${css.q} ${heroHop ? css.hop : ""}`}>
                <QuestionIcon />
                Нажми на обложку — у каждой песни есть история
              </span>
            </div>
          </div>
        </div>
      </section>

      {/* FACTS */}
      <section ref={factsRef} data-sec="facts" id="facts" className={`${css.sec} ${css.factsSec} ${vis.facts ? css.secOn : ""}`}>
        <div className={`${css.ambient} ${css.factsGlow}`} />
        <div className={css.wrap}>
          <div className={css.factsHead}>
            <div>
              <div className={`${css.eyebrow} ${css.rv}`}>Истории треков</div>
              <h2 className={css.rv}>Ты слушал её сто раз. Но&nbsp;вот этого не&nbsp;знал</h2>
            </div>
            <p className={`${css.lede} ${css.rv} ${css.d1}`}>
              ИИ перерыл интервью, книги и&nbsp;архивы и&nbsp;оставил только то, от&nbsp;чего хочется сказать «да&nbsp;ладно?». Такие истории есть у&nbsp;песен в&nbsp;твоей библиотеке — прямо в&nbsp;плеере.
            </p>
          </div>
          <div className={`${css.grid4} ${vis.facts ? css.grid4On : ""}`}>
            {FACT_SETS[factSetIdx]!.map((card, i) => (
              <FlipCardView
                key={`${factSetIdx}-${card.k}-${i}`}
                card={card}
                flipped={gridFlipped[i]!}
                onClick={() => setGridFlipped((prev) => prev.map((v, idx) => (idx === i ? !v : v)))}
              />
            ))}
          </div>
          <div className={`${css.under4} ${css.rv}`}>
            <span>Подборка {factSetIdx + 1} из {FACT_SETS.length} · факты проверены по&nbsp;открытым источникам</span>
            <button type="button" className={css.link} onClick={shuffleFacts}>
              Другие 4 песни <span className={css.chev}>›</span>
            </button>
          </div>
        </div>
      </section>

      {/* DIAL */}
      <section ref={dialRef} data-sec="dial" id="dial" className={`${css.sec} ${css.dialSec} ${vis.dial ? css.secOn : ""}`}>
        <div className={`${css.ambient} ${css.dialGlow}`} />
        <div className={`${css.wrap} ${css.split}`}>
          <div>
            <div className={`${css.eyebrow} ${css.rv}`}>Управляемая волна</div>
            <h2 className={css.rv} style={{ marginBottom: 22 }}>Волна, которую крутишь ты</h2>
            <p className={`${css.lede} ${css.rv} ${css.d1}`}>
              Хочется любимого — будет любимое. Хочется открытий — будут открытия. Ручку можно двигать прямо во&nbsp;время волны: следующая песня уже учтёт.
            </p>
            <div className={`${css.presets} ${css.rv} ${css.d2}`}>
              {[
                { m: 0, t: 0.12, b: "Проверенное", s: "Только любимое, без сюрпризов" },
                { m: 1, t: 0.50, b: "Золотая середина", s: "Любимое вперемешку с похожим по звуку" },
                { m: 2, t: 0.88, b: "Найти новое", s: "Редкие треки, скрытые альбомы и продюсеры" },
              ].map((p) => (
                <div key={p.b} className={css.presetWrap}>
                  <button
                    type="button"
                    className={`${css.preset} ${modeIdx === p.m ? css.presetOn : ""}`}
                    onClick={() => animateMixTo(p.t)}
                  >
                    <b>{p.b}</b>
                    <span>{p.s}</span>
                  </button>
                </div>
              ))}
            </div>
          </div>
          <div className={`${css.deckwrap} ${css.rv} ${css.d1}`}>
            <div className={css.deck}>
              {KNOWN_DECK.map((item, i) => {
                const isNew = mix > (DIAL_ORDER.indexOf(i) + 0.5) / KNOWN_DECK.length;
                const ang = (i - 3) * (isMobile ? 7 : 9);
                const lift = Math.abs(i - 3) * (isMobile ? 8 : 10);
                const cov = isNew ? NEW_DECK[i]![0] : item[0];
                return (
                  <div
                    key={item[0]}
                    className={`${css.deckK} ${isNew ? css.deckNew : ""}`}
                    style={{ zIndex: 10 - Math.abs(i - 3), transform: `rotate(${ang}deg) translateY(${lift}px)` }}
                  >
                    <img src={coverUrl(cov)} alt="" />
                    <span className={`${css.deckTag} ${css.lg}`}>новое</span>
                  </div>
                );
              })}
            </div>
            <div className={css.slider}>
              <div className={css.sliderEnds}><b>Любимое</b><b>Новое</b></div>
              <div
                ref={trackRef}
                className={css.track}
                role="slider"
                aria-label="Любимое или новое"
                aria-valuemin={0}
                aria-valuemax={100}
                aria-valuenow={Math.round(mix * 100)}
                tabIndex={0}
                onPointerDown={(e) => {
                  dialTouched.current = true;
                  cancelAnimationFrame(dialAnimRef.current);
                  e.currentTarget.setPointerCapture(e.pointerId);
                  const r = e.currentTarget.getBoundingClientRect();
                  setMix(clamp((e.clientX - r.left) / r.width));
                }}
                onPointerMove={(e) => {
                  if (!e.currentTarget.hasPointerCapture(e.pointerId)) return;
                  const r = e.currentTarget.getBoundingClientRect();
                  setMix(clamp((e.clientX - r.left) / r.width));
                }}
                onKeyDown={(e) => {
                  if (e.key === "ArrowRight") { dialTouched.current = true; setMix((m) => clamp(m + 0.1)); }
                  if (e.key === "ArrowLeft") { dialTouched.current = true; setMix((m) => clamp(m - 0.1)); }
                }}
              >
                <div className={css.rail} />
                <div className={css.ticks}><i /><i /><i /><i /><i /></div>
                <div className={`${css.thumb} ${css.lg}`} style={{ left: `${mix * 100}%` }}><i /></div>
              </div>
              <div className={css.mode}>
                {["Только то, что ты любишь", "Любимое вперемешку с новым", "Больше открытий"].map((lbl, idx) => (
                  <span key={lbl} className={modeIdx === idx ? css.modeOn : ""}>{lbl}</span>
                ))}
              </div>
            </div>
            <div className={css.upnext}>
              <div className={css.upnextH}>Дальше в волне</div>
              {upNext.map((d) => (
                <div key={d[0]} className={css.qrow}>
                  <img src={coverUrl(d[0])} alt="" />
                  <div>
                    <div className={css.qt}>{d[1]}</div>
                    <div className={css.qa}>{d[2]}</div>
                  </div>
                </div>
              ))}
            </div>
          </div>
        </div>
      </section>

      {/* AI */}
      <section ref={aiRef} data-sec="ai" id="ai" className={`${css.sec} ${css.aiSec} ${vis.ai ? css.secOn : ""}`}>
        <div className={`${css.ambient} ${css.aiGlow}`} />
        <div className={`${css.wrap} ${css.split}`}>
          <div>
            <div className={`${css.eyebrow} ${css.rv}`}>ИИ-агент</div>
            <h2 className={css.rv} style={{ marginBottom: 22 }}>Спроси — и&nbsp;он поставит</h2>
            <p className={`${css.lede} ${css.rv} ${css.d1}`}>Опиши настроение, вспомни строчку или спроси, о&nbsp;чём песня. ИИ-агент найдёт в&nbsp;библиотеке и&nbsp;объяснит.</p>
            <div className={`${css.aside} ${css.rv} ${css.d2}`}>
              <div><b>01</b>Подборка под настроение, погоду или дорогу</div>
              <div><b>02</b>Поиск по&nbsp;обрывку текста, даже с&nbsp;ошибками</div>
              <div><b>03</b>Истории о&nbsp;песнях, артистах и&nbsp;продюсерах</div>
            </div>
          </div>
          <div className={`${css.ask} ${css.rv} ${css.d1}`}>
            <div className={`${css.field} ${css.lgSoft}`}>
              <span className={css.fieldTxt}>
                {typedText ? typedText : <span className={css.fieldPh}>Что хочешь послушать?</span>}
                {typingCaret && <span className={css.caret} />}
              </span>
              <span className={`${css.goBtn} ${aiPress ? css.goPress : ""}`}>
                <svg width="16" height="16" viewBox="0 0 16 16" fill="none" aria-hidden="true">
                  <path d="M8 13V3M4 7l4-4 4 4" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" />
                </svg>
              </span>
            </div>
            <div className={css.chips}>
              {AI_ASKS.map((x, i) => (
                <button
                  key={x.q}
                  type="button"
                  className={`${css.chip} ${askIdx === i ? css.chipOn : ""}`}
                  onClick={() => { aiAutoRef.current = false; void runAsk(i); }}
                >
                  {x.q.length > 34 ? `${x.q.slice(0, 33)}…` : x.q}
                </button>
              ))}
            </div>
            <div className={css.ans} style={{ opacity: ansVisible ? 1 : 0, filter: ansVisible ? "none" : "blur(6px)" }}>
              <p>
                {curAsk.a.split(" ").map((w, wi) => (
                  <span key={`${askIdx}-${wi}`}>
                    <span className={`${css.wordFade} ${wi < wordCount ? css.wordOn : ""}`}>{w}</span>{" "}
                  </span>
                ))}
              </p>
              <div className={`${css.picks} ${curAsk.p.length === 1 ? css.picksOne : ""}`}>
                {curAsk.p.map((p, pi) => (
                  <div key={p[0]} className={`${css.pick} ${pi < pickCount ? css.pickOn : ""}`}>
                    <img src={coverUrl(p[0]!)} alt="" />
                    <div>
                      <div className={css.pt}>{p[1]}</div>
                      <div className={css.pa}>{p[2]}</div>
                    </div>
                    {curAsk.p.length === 1 && (
                      <span className={css.playIc} aria-hidden="true">
                        <svg width="12" height="12" viewBox="0 0 12 12"><path d="M3 1.5v9l7.5-4.5z" fill="currentColor" /></svg>
                      </span>
                    )}
                  </div>
                ))}
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* SOUND (desktop) */}
      <section ref={soundRef} data-sec="sound" id="sound" className={`${css.sec} ${css.soundSec} ${vis.sound ? css.secOn : ""}`}>
        <div className={`${css.ambient} ${css.soundGlow}`} />
        <div className={`${css.wrap} ${css.split}`}>
          <div>
            <div className={`${css.eyebrow} ${css.rv}`}>Оригинальный звук</div>
            <h2 className={css.rv} style={{ marginBottom: 22 }}>Загрузил качественное — так и&nbsp;играет</h2>
            <p className={`${css.lede} ${css.rv} ${css.d1}`}>Есть своя коллекция в&nbsp;FLAC? Перетащи файлы в&nbsp;MusiX — они зазвучат ровно так, как записаны. Без пережатия и&nbsp;без «оптимизации» под&nbsp;трафик.</p>
            <div className={`${css.fmt} ${css.rv} ${css.d2}`}>
              {["FLAC", "ALAC", "WAV", "AIFF", "MP3", "AAC"].map((f) => <span key={f}>{f}</span>)}
            </div>
          </div>
          <div className={`${css.dropShell} ${css.rv} ${css.d1}`}>
            <div className={`${css.drop} ${vis.sound ? css.dropOn : ""}`}>
              <div ref={targetRef} className={css.target}><img src={coverUrl("fleetwood")} alt="" /></div>
              {[
                { ext: "FLAC", name: "Dreams.flac", x: -180, y: -120 },
                { ext: "FLAC", name: "Go Your Own Way.flac", x: 170, y: -90 },
                { ext: "ALAC", name: "The Chain.m4a", x: -150, y: 110 },
              ].map((f, i) => (
                <div key={f.name} ref={(el) => { fileRefs.current[i] = el; }} className={css.dropFile} data-x={f.x} data-y={f.y}>
                  <i>{f.ext}</i>{f.name}
                </div>
              ))}
              <div className={`${css.dropBadge} ${css.lg}`}>Lossless · как загрузил</div>
            </div>
          </div>
        </div>
      </section>

      {/* ANDROID */}
      <section ref={androidRef} data-sec="android" id="android" className={`${css.sec} ${css.androidSec} ${vis.android ? css.secOn : ""}`}>
        <div className={`${css.ambient} ${css.androidGlow}`} />
        <div className={`${css.wrap} ${css.split}`}>
          <div style={{ alignSelf: "center", paddingBottom: "7vh" }}>
            <div className={`${css.eyebrow} ${css.rv}`}>Мобильное приложение</div>
            <h2 className={css.rv} style={{ marginBottom: 22 }}>А ещё можно кайфовать от&nbsp;музыки и&nbsp;на&nbsp;телефоне</h2>
            <p className={`${css.lede} ${css.rv} ${css.d1}`}>
              Нативное приложение с&nbsp;авторскими анимациями и&nbsp;дизайном уровня выше передовых стримингов — с&nbsp;поддержкой lossless, CarPlay и&nbsp;управления со&nbsp;смарт-часов.
            </p>
            <div className={`${css.perks} ${css.rv} ${css.d2}`}>
              {[
                ["Авторские анимации и дизайн", "Живые обложки, плавная физика жестов и интерфейс, который ощущается выше передовых стримингов"],
                ["Честный lossless", "FLAC и оригиналы звучат без пережатия прямо с телефона — дома и в хороших наушниках"],
                ["CarPlay и смарт-часы", "Управляй музыкой и «Волной» за рулём и с запястья, не доставая телефон из кармана"],
                ["Единая очередь с компом", "Начал слушать за рабочим столом — продолжил в дороге с той же секунды"],
              ].map(([b, s]) => (
                <div key={b} className={`${css.bezel} ${css.perkCard}`}>
                  <div className={css.bezelIn}><b>{b}</b><span>{s}</span></div>
                </div>
              ))}
            </div>
            <div className={`${css.apk} ${css.rv} ${css.d3}`}>
              <a className={`${css.cta} ${css.noYa}`} href="/download/musix.apk">
                <svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
                  <path d="M17.6 9.48l1.84-3.18a.4.4 0 0 0-.69-.4l-1.86 3.22a11.4 11.4 0 0 0-9.78 0L5.25 5.9a.4.4 0 1 0-.69.4L6.4 9.48A10.8 10.8 0 0 0 1 18h22a10.8 10.8 0 0 0-5.4-8.52zM7 15.25a1.25 1.25 0 1 1 0-2.5 1.25 1.25 0 0 1 0 2.5zm10 0a1.25 1.25 0 1 1 0-2.5 1.25 1.25 0 0 1 0 2.5z" />
                </svg>
                <span>Скачать для Android</span>
                <ArrowRing size={15} />
              </a>
              <span className={css.meta}>APK · версия {apkVer}</span>
            </div>
          </div>
          <div className={css.phonewrap}>
            <div className={css.phone}>
              <div className={css.screen}>
                <div className={css.bgc} style={{ backgroundImage: `url(${bgUrl("daft")})` }} />
                <div className={css.screenUi}>
                  <div className={css.screenHead}><span>Волна</span><span>• • •</span></div>
                  <div className={css.screenCv}><img src={coverUrl("daft")} alt="" /></div>
                  <div className={css.screenTt}>Get Lucky</div>
                  <div className={css.screenAr}>Daft Punk</div>
                  <div className={css.seek}><i /></div>
                  <div className={css.tm}><span>2:13</span><span>6:09</span></div>
                  <div className={css.ctl}>
                    <svg width="22" height="22" viewBox="0 0 16 16" aria-hidden="true"><path d="M13 3L7 8l6 5V3zM4 3v10" fill="none" stroke="#fff" strokeWidth="1.5" strokeLinejoin="round" /></svg>
                    <span className={css.pp}><svg width="18" height="18" viewBox="0 0 12 12" aria-hidden="true"><path d="M3 1.5h2v9H3zM7 1.5h2v9H7z" fill="currentColor" /></svg></span>
                    <svg width="22" height="22" viewBox="0 0 16 16" aria-hidden="true"><path d="M3 3l6 5-6 5V3zM12 3v10" fill="none" stroke="#fff" strokeWidth="1.5" strokeLinejoin="round" /></svg>
                  </div>
                </div>
              </div>
            </div>
            {qrSvg && (
              <button
                type="button"
                className={css.qr}
                title="Нажми, чтобы скопировать ссылку на APK"
                onClick={() => {
                  const link = `${window.location.origin}/download/musix.apk`;
                  void navigator.clipboard?.writeText(link).then(() => toast("Ссылка на APK скопирована"));
                }}
              >
                <svg viewBox={`0 0 ${qrSvg.count} ${qrSvg.count}`} shapeRendering="crispEdges" aria-hidden="true">
                  {qrSvg.rects.map((d, i) => <path key={i} d={d} fill="#111" />)}
                </svg>
                <small>Наведи камеру</small>
              </button>
            )}
          </div>
        </div>
      </section>

      {/* FINAL */}
      <section ref={finalRef} data-sec="final" id="final" className={`${css.sec} ${css.finalSec} ${vis.final ? css.secOn : ""}`}>
        <div className={`${css.ambient} ${css.finalGlow}`} />
        <div className={`${css.wall} ${vis.final ? css.wallOn : ""}`} aria-hidden="true">
          {wallKeys.map((k, i) => (
            <img key={i} src={coverUrl(k)} style={{ ["--i" as string]: i }} alt="" loading="lazy" />
          ))}
        </div>
        <div className={css.final}>
          <div className={`${css.eyebrow} ${css.rv}`}>Быстрый старт</div>
          <h2 className={css.rv}>Слушай сразу, пока переезжает твоя медиатека</h2>
          <p className={`${css.lede} ${css.finalSub} ${css.rv} ${css.d1}`}>
            Регистрация занимает пару секунд. Пока твои треки переносятся из Яндекса или загружаются с компьютера, уже открыта демо-библиотека на&nbsp;5&nbsp;500+ песен в&nbsp;lossless.
          </p>
          <div className={css.steps}>
            <div className={`${css.bezel} ${css.stepCard} ${css.rv} ${css.d1}`}>
              <div className={css.bezelIn}>
                <b>01 · РЕГИСТРАЦИЯ</b>
                <strong>Перенеси из Яндекса по одноразовому коду</strong>
                Пароль от Яндекса не нужен — нажми кнопку ниже или начни сразу с готового демо-каталога.
              </div>
            </div>
            <div className={`${css.bezel} ${css.stepCard} ${css.rv} ${css.d2}`}>
              <div className={css.bezelIn}>
                <b>02 · 5 500+ ТРЕКОВ В LOSSLESS</b>
                <strong>Не жди окончания импорта в тишине</strong>
                Загрузка и обработка треков занимают время — пока собирается твоя библиотека, включай нашу подборку в lossless.
              </div>
            </div>
            <div className={`${css.bezel} ${css.stepCard} ${css.rv} ${css.d3}`}>
              <div className={css.bezelIn}>
                <b>03 · «ВОЛНА» УЧИТСЯ У ТЕБЯ</b>
                <strong>Точность приходит за первые часы</strong>
                «Волна» не угадывает вслепую — лучшие рекомендации под твой вкус раскрываются после первых нескольких часов прослушиваний.
              </div>
            </div>
          </div>
          <Link to="/login" search={{ tab: "register", intent: "yandex" }} className={`${css.cta} ${css.rv}`}>
            <YandexBadge size={30} className={css.yaBadge} />
            <span>Перенести из Яндекса</span>
            <ArrowRing size={15} />
          </Link>
          <p className={`${css.finalAlt} ${css.rv}`}>
            Нет Яндекса?{" "}
            <Link to="/login" search={{ tab: "register", intent: "demo" }} className={css.link}>
              Начни с демо-библиотеки на 5&nbsp;500+ треков <span className={css.chev}>›</span>
            </Link>{" "}
            — lossless доступен сразу после регистрации.
          </p>
        </div>
      </section>

      <footer className={css.footer}>
        <span>© 2026 MusiX</span>
        <span>
          <Link to="/login" search={{ tab: "login" }} className={css.link}>Войти</Link>
          {" · "}
          <a href="/download/musix.apk" className={css.link}>Android</a>
          {" · "}
          <a href="#final" onClick={(e) => { e.preventDefault(); smoothScrollTo("final"); }} className={css.link}>Старт</a>
        </span>
      </footer>
    </div>
  );
}

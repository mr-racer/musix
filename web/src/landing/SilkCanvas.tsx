import { useEffect, useRef } from "react";
import { PALETTES } from "./data";

const VS = "attribute vec2 a;varying vec2 v;void main(){v=a*.5+.5;gl_Position=vec4(a,0.,1.);}";
const FS = `precision highp float;
varying vec2 v;
uniform float uT;
uniform vec2 uRes, uPtr;
uniform vec3 uC1, uC2, uC3;

float hash(vec2 p){return fract(sin(dot(p,vec2(127.1,311.7)))*43758.5453123);}
float noise(vec2 p){
  vec2 i=floor(p), f=fract(p), u=f*f*(3.-2.*f);
  return mix(mix(hash(i),hash(i+vec2(1,0)),u.x),mix(hash(i+vec2(0,1)),hash(i+vec2(1,1)),u.x),u.y);
}
float fbm(vec2 p){
  float s=0., a=.5; mat2 m=mat2(.8,-.6,.6,.8);
  for(int i=0;i<4;i++){s+=a*noise(p);p=m*p*2.02;a*=.5;}
  return s;
}

void main(){
  vec2 uv=v, p=(gl_FragCoord.xy-.5*uRes)/min(uRes.x,uRes.y);
  p+=(uPtr-.5)*.018;
  float t=uT*.11;
  vec3 base=vec3(.043,.043,.063);
  vec2 q=vec2(fbm(p*1.25+vec2(t*.5,-t*.35)),fbm(p*1.25+vec2(4.2,1.8)-t*.28));
  float f=fbm(p*1.65+2.1*q+vec2(-t*.25,t*.4));
  float fold=smoothstep(.16,.88,sin(f*6.2+p.x*2.1-p.y*1.4)*.5+.5);
  vec3 col=mix(base,uC3,.7);
  col=mix(col,uC2,smoothstep(.18,.82,f)*.75);
  col+=uC1*pow(fold,1.7)*(0.25+0.16*uv.x);
  col+=(hash(gl_FragCoord.xy+fract(uT)*37.)-.5)*.016;
  gl_FragColor=vec4(clamp(col,0.,1.),1.);
}`;

const FALLBACK_PALETTE: [[number, number, number], [number, number, number], [number, number, number]] = [
  [0.45, 0.25, 0.72],
  [0.22, 0.14, 0.42],
  [0.06, 0.05, 0.12],
];

export function SilkCanvas({ palette = "weeknd", className }: { palette?: string; className?: string }) {
  const cvRef = useRef<HTMLCanvasElement>(null);
  const resolvePalette = (k: string) => PALETTES[k] ?? PALETTES.weeknd ?? FALLBACK_PALETTE;
  const tgtRef = useRef(resolvePalette(palette));

  useEffect(() => {
    tgtRef.current = resolvePalette(palette);
  }, [palette]);

  useEffect(() => {
    const cv = cvRef.current;
    if (!cv) return;
    const gl = cv.getContext("webgl", { alpha: false, antialias: false, powerPreference: "low-power" });
    if (!gl) return;

    const sh = (type: number, src: string) => {
      const s = gl.createShader(type);
      if (!s) return null;
      gl.shaderSource(s, src);
      gl.compileShader(s);
      if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) return null;
      return s;
    };
    const vs = sh(gl.VERTEX_SHADER, VS);
    const fs = sh(gl.FRAGMENT_SHADER, FS);
    if (!vs || !fs) return;
    const pr = gl.createProgram();
    if (!pr) return;
    gl.attachShader(pr, vs);
    gl.attachShader(pr, fs);
    gl.linkProgram(pr);
    gl.useProgram(pr);

    const buf = gl.createBuffer();
    gl.bindBuffer(gl.ARRAY_BUFFER, buf);
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 1, -1, -1, 1, 1, 1]), gl.STATIC_DRAW);
    const loc = gl.getAttribLocation(pr, "a");
    gl.enableVertexAttribArray(loc);
    gl.vertexAttribPointer(loc, 2, gl.FLOAT, false, 0, 0);

    const uT = gl.getUniformLocation(pr, "uT");
    const uRes = gl.getUniformLocation(pr, "uRes");
    const uPtr = gl.getUniformLocation(pr, "uPtr");
    const uC1 = gl.getUniformLocation(pr, "uC1");
    const uC2 = gl.getUniformLocation(pr, "uC2");
    const uC3 = gl.getUniformLocation(pr, "uC3");

    const reduce = matchMedia("(prefers-reduced-motion: reduce)").matches;
    const finePointer = matchMedia("(hover: hover) and (pointer: fine)").matches;
    const cur = resolvePalette(palette).map((c) => [...c]) as [[number, number, number], [number, number, number], [number, number, number]];
    const ptr = [0.5, 0.5];
    const tPtr = [0.5, 0.5];
    let visible = true;
    let raf = 0;
    const t0 = performance.now();

    const size = () => {
      const dpr = Math.min(devicePixelRatio || 1, 1.5);
      const w = Math.max(1, Math.round(cv.clientWidth * dpr));
      const h = Math.max(1, Math.round(cv.clientHeight * dpr));
      if (cv.width !== w || cv.height !== h) {
        cv.width = w;
        cv.height = h;
        gl.viewport(0, 0, w, h);
      }
    };

    const draw = (now: number) => {
      raf = 0;
      const tgt = tgtRef.current!;
      for (let i = 0; i < 3; i++) for (let j = 0; j < 3; j++) cur[i]![j]! += (tgt[i]![j]! - cur[i]![j]!) * 0.045;
      ptr[0]! += (tPtr[0]! - ptr[0]!) * 0.022;
      ptr[1]! += (tPtr[1]! - ptr[1]!) * 0.022;
      size();
      gl.uniform1f(uT, reduce ? 1.4 : (now - t0) / 1000);
      gl.uniform2f(uRes, cv.width, cv.height);
      gl.uniform2f(uPtr, ptr[0]!, ptr[1]!);
      gl.uniform3fv(uC1, cur[0]!);
      gl.uniform3fv(uC2, cur[1]!);
      gl.uniform3fv(uC3, cur[2]!);
      gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
      if (!reduce && visible && !document.hidden) raf = requestAnimationFrame(draw);
    };

    const start = () => { if (!raf && visible && !document.hidden) raf = requestAnimationFrame(draw); };
    const onResize = () => { size(); if (reduce) draw(t0); };
    const onVis = () => { if (!document.hidden) start(); else if (raf) { cancelAnimationFrame(raf); raf = 0; } };
    const onMove = (e: PointerEvent) => { tPtr[0] = e.clientX / innerWidth; tPtr[1] = 1 - e.clientY / innerHeight; };

    const host = cv.parentElement ?? cv;
    const io = new IntersectionObserver(([e]) => {
      visible = !!e?.isIntersecting;
      if (visible) start();
      else if (raf) { cancelAnimationFrame(raf); raf = 0; }
    }, { threshold: 0.02 });
    io.observe(host);

    addEventListener("resize", onResize);
    document.addEventListener("visibilitychange", onVis);
    if (finePointer) window.addEventListener("pointermove", onMove, { passive: true });
    draw(t0);

    return () => {
      if (raf) cancelAnimationFrame(raf);
      io.disconnect();
      removeEventListener("resize", onResize);
      document.removeEventListener("visibilitychange", onVis);
      if (finePointer) window.removeEventListener("pointermove", onMove);
      gl.deleteBuffer(buf);
      gl.deleteProgram(pr);
      gl.deleteShader(vs);
      gl.deleteShader(fs);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  return <canvas ref={cvRef} className={className} aria-hidden="true" />;
}

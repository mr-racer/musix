/** The scene as it is in production (git show 6462db6:web/src/player/StageScene.tsx), its own code, for «Как сейчас». */
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { createRoot, type Root } from "react-dom/client";
import { StageScene } from "@prod/StageScene";
import { glyph } from "@prod/glyphs";
import { character, score, shown } from "@prod/sound";
import { usePlayer } from "@stub/engine";
let root: Root | null = null;
const qc = new QueryClient();
(window as any).MXP = {
  character, score, shown, glyph,
  player: (positionMs: number, playing: boolean) => usePlayer.setState({ positionMs, playing }),
  mount(el: HTMLElement, id: string, s: any, frames: ArrayBuffer) {
    const data = new Int8Array(frames), stems = "vocals,kick,snare,hats,toms,bass,guitar,piano,other".split(",");
    qc.setQueryData(["sound-stage", id], { fps: 10, stems, frames: Math.floor(data.length / 18), data });
    root ??= createRoot(el);
    root.render(<QueryClientProvider client={qc}><StageScene key={id} trackId={id} s={s} active /></QueryClientProvider>);
  },
};

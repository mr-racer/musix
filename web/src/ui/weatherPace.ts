/** How much the weather may cost on this computer: 0 everything, 1 fewer pixels, 2 also half the
 *  flakes. Long frames alone prove nothing (a 30 Hz screen, a busy page), so each step down is a
 *  trial after two slow stretches in a row (a page still loading is not a slow computer): if the
 *  frames did not get shorter, it is taken back and never tried again. */
export class Pace {
  level = 0;
  private n = 0; private sum = 0; private before = 0; private trial = false; private settled = false; private strikes = 0; private skip: number;
  constructor(private frames = 40) { this.skip = frames * 2; }

  /** One frame's length, ms; true when the level has changed. */
  frame(gap: number): boolean {
    if (this.settled || gap > 200) return false; // a hidden tab or a stall is not the weather's
    if (this.skip > 0) { this.skip--; return false; }
    this.sum += gap;
    if (++this.n < this.frames) return false;
    const mean = this.sum / this.n;
    this.n = this.sum = 0;
    if (this.trial) {
      this.trial = false;
      if (mean > this.before * 0.88) { this.level--; this.settled = true; return true; }
    }
    if (mean <= 21) { this.strikes = 0; return false; }
    if (this.level === 2 || ++this.strikes < 2) return false;
    this.strikes = 0;
    this.before = mean; this.trial = true; this.level++;
    return true;
  }
}

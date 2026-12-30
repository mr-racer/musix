import { expect, test, type Page, type WebSocketRoute } from "@playwright/test";

// Fresh account. All API traffic is intercepted before navigation, including the websocket.
// No audio files, upload calls or external accounts. Run the queue test with the Vite dev server.
const base = process.env.MUSIX_WEB_URL ?? "http://127.0.0.1:5173";
test.use({ serviceWorkers: "block" });

async function firstVisit(page: Page, intent: string) {
  const state = {
    tracks: 0, demos: 0, imports: 0, uploads: 0, catalog: 3, demoStatus: 200,
    syncFail: false, summaryFail: false, emptyHome: false, homeReads: 0, pageSize: 10,
  };
  let socket: WebSocketRoute;
  let resume: (() => void) | undefined;
  await page.routeWebSocket("**/api/v2/ws", (ws) => {
    socket = ws;
    ws.onMessage(() => ws.send(JSON.stringify({ type: "ready", seq: 0 })));
  });
  await page.route("**/api/v2/**", async (r) => {
    const url = new URL(r.request().url());
    const path = url.pathname.replace("/api/v2/", "");
    const reply = (json: unknown, status = 200) => r.fulfill({ json, status });
    switch (path) {
      case "instance": return reply({ setupRequired: false, registration: "open", mode: "shared", demoCatalogCount: state.catalog });
      case "auth/refresh": return reply({ accountId: "first", accessToken: "test", role: "member", deviceId: "web", expiresIn: 600 });
      case "me": return reply({ trackQuota: { limit: 1000, used: 0, exempt: false } });
      case "library/demo":
        state.demos++;
        if (state.demoStatus !== 200) return reply({}, state.demoStatus);
        state.tracks = state.catalog;
        return reply({ added: state.catalog, total: state.catalog, qdrantQueued: true });
      case "library/summary":
        if (state.summaryFail) return reply({}, 503);
        return reply({ counts: { tracks: state.tracks } });
      case "sync": {
        if (state.syncFail) return reply({}, 503);
        const start = Number(url.searchParams.get("cursor") ?? 0);
        const last = Math.min(start + state.pageSize, state.tracks);
        if (start && start < state.tracks) await new Promise<void>((resolve) => { resume = resolve; });
        const changes = Array.from({ length: last - start }, (_, i) => {
          const id = "t" + (i + start);
          return { entity: "track", id, op: "upsert",
            data: { id, title: "Музыка", artistDisplay: "Автор", artists: [], addedAt: new Date().toISOString() } };
        });
        return reply({ changes, cursor: String(last), hasMore: last < state.tracks });
      }
      case "home":
        state.homeReads++;
        return reply({
          counts: { tracks: state.emptyHome ? 0 : state.tracks, albums: 1, artists: 1 }, images: {},
          recent: [], recentlyAdded: [], vibes: [], playlists: [], pulse: { dailyMs: Array(7).fill(0), discoveries: 0 },
        });
      case "imports/yandex": return reply({ linked: intent === "yandex" });
      case "imports/yandex/sources": return reply([{ source: "likes", title: "Мне нравится", trackCount: 6 }]);
      case "imports/yandex/import": return reply({ jobId: "first-" + ++state.imports }, 202);
      default:
        if (path.startsWith("uploads")) state.uploads++;
        return reply({}, 404);
    }
  });
  await page.goto(base + "/welcome?intent=" + intent);
  await expect(page.getByRole("heading", { level: 1 })).toBeVisible();
  return {
    state, notify: () => socket.send(JSON.stringify({ type: "sync.changed", seq: 1, cursor: "1" })),
    resume: () => resume?.(),
    event: (done: number) => socket.send(JSON.stringify({
      type: done === 6 ? "job.done" : "job.progress", state: done === 6 ? "done" : undefined,
      job: "first-" + state.imports, done, total: 6,
    })),
  };
}

async function arrived(page: Page) {
  await expect(page).toHaveURL(base + "/");
  await expect(page.getByText("За 7 дней", { exact: true })).toBeVisible();
  await expect(page.getByText("Библиотека пока пуста")).toHaveCount(0);
}

for (const [width, height] of [[320, 568], [1366, 768]] as const) {
  test.describe("first music " + width, () => {
    test.use({ viewport: { width, height }, isMobile: width < 780, hasTouch: width < 780 });
    test("demo progress reflects committed pages and waits for a populated home", async ({ page }) => {
      const { state, resume } = await firstVisit(page, "demo");
      state.pageSize = 2;
      state.emptyHome = true;
      await page.getByText("Слушать демо").click();
      const progress = page.getByRole("progressbar");
      await expect(progress).toHaveAttribute("aria-valuetext", "2 из 3");
      await expect(progress).toBeInViewport();
      await expect.poll(() => state.homeReads).toBe(0);
      resume();
      await expect(page.getByRole("alert")).toContainText("Главная ещё обновляется");
      await expect(page).toHaveURL(/welcome/);
      state.emptyHome = false;
      await page.getByText("Повторить проверку").click();
      await arrived(page);
      expect([state.demos, state.homeReads, state.uploads]).toEqual([1, 2, 0]);
    });
    test("connection and sync errors have separate retries", async ({ page }) => {
      const { state } = await firstVisit(page, "demo");
      state.demoStatus = 503;
      await page.getByText("Слушать демо").click();
      await expect(page.getByRole("alert")).toContainText("подключить демо");
      state.demoStatus = 200;
      state.syncFail = true;
      await page.getByText("Попробовать ещё раз").click();
      await expect(page.getByRole("alert")).toContainText("синхронизировать демо");
      expect(state.homeReads).toBe(0);
      state.syncFail = false;
      await page.getByText("Повторить проверку").click();
      await arrived(page);
      expect([state.demos, state.uploads]).toEqual([2, 0]);
    });
    test("Yandex processing count is distinct from the final library size", async ({ page }) => {
      const { state, event } = await firstVisit(page, "yandex");
      await page.getByText("Перенести выбранное").click();
      await expect(page.getByText("Переносим музыку из Яндекса")).toBeVisible();
      event(4);
      await expect(page.getByRole("progressbar")).toHaveAttribute("aria-valuetext", "4 из 6");
      state.summaryFail = true;
      event(6);
      await expect(page.getByRole("alert")).toContainText("синхронизации с Яндекс Музыкой");
      await expect(page.getByText("Синхронизация завершена")).toHaveCount(0);
      state.summaryFail = false;
      state.tracks = 5;
      await page.getByText("Повторить проверку").click();
      await expect(page.getByRole("status")).toContainText("В библиотеке 5 треков");
      await page.getByText("На главную", { exact: true }).click();
      await arrived(page);
      expect([state.imports, state.uploads]).toEqual([1, 0]);
    });
    test("a large selection recovers from a lost status request and reaches the last song", async ({ page }) => {
      const { state, notify } = await firstVisit(page, "files");
      test.skip(!(await page.locator('script[src*="@vite/client"]').count()), "Injects local state in Vite only");
      const batches: string[][] = [];
      let unavailable = true;
      // Only status reads, intercepted locally. No upload initiation or audio.
      await page.route("**/api/v2/uploads?*", (r) => {
        if (r.request().method() !== "GET") throw Error("Unexpected upload");
        if (unavailable) return r.fulfill({ json: {}, status: 503 });
        const ids = new URL(r.request().url()).searchParams.get("ids")!.split(",");
        batches.push(ids);
        return r.fulfill({ json: ids.slice(0, 200).map((id) => ({ id, stage: "facts", trackId: id })) });
      });
      await page.evaluate(async () => {
        const path = performance.getEntriesByType("resource").find((e) => e.name.includes("/src/library/inbox.ts"))!.name;
        const { useInbox } = await import(path);
        useInbox.setState({ rows: Array.from({ length: 321 }, (_, i) => ({
          phase: "sound", key: i + 1, name: "Песня " + i + ".mp3", uploadId: crypto.randomUUID(), p: 1, speed: 0, hue: 0,
        })) });
      });
      await expect(page.getByText("Индексируем треки")).toBeVisible();
      notify();
      await expect(page.getByRole("alert")).toContainText("статус индексации");
      unavailable = false;
      await expect(page.getByRole("progressbar")).toHaveAttribute("aria-valuetext", "321 из 321", { timeout: 8500 });
      await expect(page.getByRole("alert")).toHaveCount(0);
      expect(batches.every((b) => b.length <= 200)).toBe(true);
      expect(new Set(batches.flat()).size).toBe(321);
      expect(state.uploads).toBe(0);
    });
    test("queue stages, duplicates, partial failures and facts before the first listen", async ({ page }) => {
      const { state } = await firstVisit(page, "files");
      test.skip(!(await page.locator('script[src*="@vite/client"]').count()), "Injects local state in Vite only");
      await expect(page.getByText("Выбрать файлы")).toBeVisible();
      const inject = (phases: string[]) => page.evaluate(async (phases) => {
        const path = performance.getEntriesByType("resource").find((e) => e.name.includes("/src/library/inbox.ts"))!.name;
        const { useInbox } = await import(path);
        useInbox.setState({ rows: phases.map((phase, i) => ({
          phase, key: i + 1, name: (i ? "Трек " + i : "Очень длинное название".repeat(12)) + ".flac", p: 0.63,
          speed: 0, hue: 0, ...(phase === "error" && i === 6 ? { uploadId: "bad" } : {}),
        })) });
      }, phases);
      await inject(["sound"]);
      await expect(page.getByText("Индексируем треки")).toBeInViewport();
      await expect(page.getByText("На главную", { exact: true })).toHaveCount(0);
      await inject(["hash", "send", "queue", "facts", "dupe", "error", "error", "sound"]);
      await expect(page.getByRole("progressbar")).toHaveAttribute("aria-valuetext", "2 из 8");
      await expect(page.getByText("Отправка · 63%")).toBeVisible();
      await expect(page.getByText("Проверка файла · 63%")).toBeVisible();
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(width);
      await page.getByText("Ошибки · 2").click();
      await expect(page.getByRole("listitem")).toHaveCount(2);
      await expect(page.getByText("Повторить отправку")).toBeEnabled();
      const [chooser] = await Promise.all([page.waitForEvent("filechooser"), page.getByText("Выбрать заново").click()]);
      await chooser.setFiles([]);
      await expect(page.getByRole("listitem")).toHaveCount(2);
      await page.getByText("Все файлы").click();
      await page.getByText("Другой источник", { exact: false }).click();
      await page.getByText("Вернуться к загрузке").click();
      await inject(["facts", "done"]);
      await expect(page.getByText("Музыка готова", { exact: true })).toBeVisible();
      state.tracks = 2;
      await page.getByText("На главную", { exact: true }).click();
      await arrived(page);
      expect(state.uploads).toBe(0);
    });
  });
}

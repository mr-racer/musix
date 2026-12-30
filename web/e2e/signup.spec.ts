import { expect, test, type Page, type WebSocketRoute } from "@playwright/test";

// Run against Vite or the built site. Never create an account or start an import on the host.
const base = process.env.MUSIX_WEB_URL ?? "http://127.0.0.1:5173";
test.use({ serviceWorkers: "block" });

async function guest(page: Page) {
  const mock = {
    linked: false, auth: "pending", playlists: "ok", imports: 0, uploads: 0,
    signupStatus: 201, challenges: 0, codeStatus: 201, used: 0, expiresIn: 300,
  };
  await page.addInitScript(() => {
    Object.defineProperty(navigator, "clipboard", {
      value: { writeText: async (value: string) => { document.body.dataset.copied = value; } },
    });
  });
  let socket: WebSocketRoute;
  const tokens = { accountId: "new", accessToken: "test", role: "member", deviceId: "web", expiresIn: 600 };
  await page.routeWebSocket("**/api/v2/ws", (ws) => {
    socket = ws;
    ws.onMessage(() => ws.send(JSON.stringify({ type: "ready", seq: 0 })));
  });
  await page.route("**/api/**", (r) => {
    const path = new URL(r.request().url()).pathname.replace("/api/v2/", "");
    const reply = (json: unknown, status = 200) => r.fulfill({ json, status });
    switch (path) {
      case "instance": return reply({ setupRequired: false, registration: "open", mode: "shared" });
      case "auth/refresh": return reply({}, 401);
      case "auth/challenge": return reply({ token: "check-" + ++mock.challenges, difficulty: 8, expiresIn: mock.expiresIn });
      case "auth/register":
        return reply(mock.signupStatus === 201 ? tokens : {}, mock.signupStatus);
      case "me": return reply({ trackQuota: { limit: 1000, used: 0, exempt: false } });
      case "library/summary": return reply({ counts: { tracks: mock.used } });
      case "sync": return reply({ changes: [], nextCursor: "a", hasMore: false });
      case "imports/yandex": return reply({ linked: mock.linked });
      case "imports/yandex/auth":
        return reply({ status: "pending", sessionId: "session", userCode: "1A23 BC45",
          verificationUrl: "https://ya.ru/device", expiresAt: new Date(Date.now() + 300000).toISOString() }, mock.codeStatus);
      case "imports/yandex/auth/session":
        mock.linked = mock.auth === "authorized";
        if (mock.auth === "network") return reply({ status: "pending", reason: "network" });
        if (mock.auth === "denied") return reply({ status: "expired", reason: "denied" });
        return reply({ status: mock.auth });
      case "imports/yandex/sources":
        if (mock.playlists === "fail") return reply({}, 502);
        return reply(mock.playlists === "empty" ? [] : [
          { source: "likes", title: "Мне нравится", trackCount: 2 },
          { source: { kind: 7 }, title: "Плейлист".repeat(12), trackCount: 3 },
        ]);
      case "imports/yandex/import": return reply({ jobId: "job-" + ++mock.imports }, 202);
      default:
        if (path.startsWith("uploads")) mock.uploads++;
        return reply({}, 404);
    }
  });
  return { mock, finish: (state: "error" | "done") => socket.send(JSON.stringify({
    type: "job.done", state, job: "job-" + mock.imports, done: 2, total: 2,
  })) };
}

async function start(page: Page, intent: string) {
  await page.goto(base);
  const cta = page.locator(`[data-sec=hero] a[href*="intent=${intent}"]`);
  await expect(cta).toBeInViewport();
  await cta.click();
  await expect(page.getByRole("tab", { name: "Регистрация" })).toHaveAttribute("aria-selected", "true");
  await expect(page.getByText("Создать аккаунт")).toBeInViewport();
  await page.fill("#mx-email", "new@example.com");
  await page.fill("#mx-pw", "test-password");
  await page.locator("button[type=submit]").click();
}

for (const [width, height] of [[320, 568], [1366, 768]] as const) {
  test.describe(`signup ${width}`, () => {
    test.use({ viewport: { width, height }, isMobile: width < 780, hasTouch: width < 780 });
    test("duplicate email can be corrected; the file chooser works and rejects non-audio", async ({ page }) => {
      const { mock } = await guest(page);
      mock.signupStatus = 409;
      await start(page, "files");
      await expect(page.getByRole("alert")).toContainText("уже зарегистрирована");
      mock.signupStatus = 201;
      await page.fill("#mx-email", "other@example.com");
      await page.locator("button[type=submit]").click();
      await expect(page).toHaveURL(/welcome\?intent=files/);
      expect(mock.challenges).toBe(2);
      const pick = page.getByRole("button", { name: "Выбрать файлы" });
      await expect(pick).toBeInViewport();
      const [chooser] = await Promise.all([page.waitForEvent("filechooser"), pick.click()]);
      expect(chooser.isMultiple()).toBe(true);
      await chooser.setFiles({ name: "readme.txt", mimeType: "text/plain", buffer: Buffer.from("test") });
      await expect(page.getByRole("alert")).toContainText("Выбери аудиофайлы");
      expect(mock.uploads).toBe(0);
    });

    test("Yandex code, empty list, playlist retry and failed job are distinct from success", async ({ page }) => {
      const { mock, finish } = await guest(page);
      await start(page, "yandex");
      await expect(page).toHaveURL(/welcome\?intent=yandex/);
      mock.codeStatus = 503;
      await page.getByText("Подключить Яндекс", { exact: true }).click();
      await expect(page.getByRole("alert")).toContainText("получить код Яндекса");
      mock.codeStatus = 201;
      mock.auth = "expired";
      await page.getByText("Запросить новый код").click();
      await expect(page.getByText("1A23BC45")).toBeInViewport();
      await page.getByText("Скопировать код").click();
      await expect(page.getByText("✓ Скопировано")).toBeVisible();
      await expect(page.locator("body")).toHaveAttribute("data-copied", "1A23BC45");
      await expect(page.getByRole("link", { name: /Открыть Яндекс/ })).toHaveAttribute("href", "https://ya.ru/device");
      await expect(page.getByRole("alert")).toContainText("истёк", { timeout: 8000 });
      mock.auth = "authorized";
      mock.playlists = "fail";
      await page.getByText("Запросить новый код").click();
      await expect(page.getByRole("alert")).toContainText("плейлисты из Яндекс Музыки", { timeout: 10000 });
      mock.playlists = "empty";
      await page.getByText("Обновить список").click();
      await expect(page.getByText(/нет плейлистов/)).toBeVisible();
      mock.playlists = "ok";
      await page.getByText("Обновить список").click();
      const likes = page.getByRole("button", { name: /Мне нравится/ });
      await expect(likes).toHaveAttribute("aria-pressed", "true");
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBe(width);
      await likes.click();
      const submit = page.getByRole("button", { name: "Перенести выбранное" });
      await expect(submit).toBeDisabled();
      await likes.click();
      await submit.click();
      await expect(page.getByText("Переносим музыку из Яндекса")).toBeVisible();
      finish("error");
      await expect(page.getByRole("alert")).toContainText("Ошибка синхронизации с Яндекс Музыкой");
      await expect(page.getByText("Синхронизация завершена")).toHaveCount(0);
      await submit.click();
      await expect(page.getByText("Переносим музыку из Яндекса")).toBeVisible();
      finish("done");
      await expect(page.getByRole("alert")).toContainText("не добавилось ни одного трека");
      mock.used = 2;
      await submit.click();
      await expect(page.getByText("Переносим музыку из Яндекса")).toBeVisible();
      finish("done");
      await expect(page.getByText("Синхронизация завершена")).toBeVisible();
      expect(mock.imports).toBe(3);
      expect(mock.uploads).toBe(0);
    });
  });
}

test("expired check is renewed and the requested demo is first", async ({ page }) => {
  const { mock } = await guest(page);
  mock.expiresIn = 1;
  await start(page, "demo");
  await expect(page).toHaveURL(/welcome\?intent=demo/);
  await expect(page.getByRole("heading", { level: 2 }).first()).toHaveText("Демо-библиотека");
  expect(mock.challenges).toBe(2);
  expect(mock.imports).toBe(0);
});

test("a transient Yandex error keeps the code and a refusal explains how to retry", async ({ page }) => {
  const { mock } = await guest(page);
  await start(page, "yandex");
  mock.auth = "network";
  await page.getByText("Подключить Яндекс", { exact: true }).click();
  await expect(page.getByRole("alert")).toContainText("Повторим автоматически", { timeout: 8000 });
  await expect(page.getByText("1A23BC45")).toBeVisible();
  mock.auth = "denied";
  await expect(page.getByRole("alert")).toContainText("не разрешён", { timeout: 8000 });
  await expect(page.getByText("1A23BC45")).toHaveCount(0);
  await expect(page.getByRole("button", { name: "Запросить новый код" })).toBeEnabled();
  expect(mock.imports).toBe(0);
});

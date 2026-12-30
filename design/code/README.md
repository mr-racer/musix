# MusiX v2 — the design code

Read this before any UI work on any client. These files state the rules the owner set on
2026-10-04, when the player «Кино» was designed
(`docs/superpowers/specs/2026-10-04-design-refresh-player-design.md`), and everything he has
ruled since. Since 2026-10-05 the whole desktop web is being redone in this language:
`roadmap.md` is the plan, `preferences.md` the record of what he likes and refuses.
The Windows app is parked; the Android app follows the web later.

## What wins on a conflict

1. The owner's words in the conversation.
2. The approved mock of the screen (`design/reference/<screen>/`).
3. These files.
4. The older surface docs in `design/components/surfaces/`: a v1 inventory, valid only for
   screens that have no approved mock yet.

## The mock-first rule

No global screen is implemented or restyled before the owner has seen a preliminary mock of
it in this style and said yes. The approved mock is saved under `design/reference/<screen>/`
with its sources, and the screen is ported from it as it is: ready CSS, markup and behaviour
are taken from the mock where they fit the client's stack.

## Files

| File | It answers |
|---|---|
| `roadmap.md` | The web redesign: every screen, window and transition that exists, the order of work, the routine for one screen, the three screen sizes. |
| `preferences.md` | The owner's reactions, dated, in his words. Read before proposing; add to it after every round. |
| `principles.md` | What the design is after and what it refuses. |
| `typography.md` | Which family where, the type scale, labels, links. |
| `color-and-backdrop.md` | Tokens, cover-lit backgrounds, the contrast floor. |
| `surfaces.md` | Where glass is allowed, what windows, sheets and plates look like. |
| `motion-and-performance.md` | The signature animations, what may move, the budgets. |
| `layout.md` | The desktop grid, the phone rule, windows. |
| `components.md` | The shared pieces and their measurements. |
| `screens/player.md` | The player surface. |
| `screens/home.md` | The home: v1's composition refined, the sky, the orb, the search, the album picks, the week, the mini player. |
| `screens/gatefold.md` | The album gatefold «Разворот»: the opening, the two pages, the queue, readability. |
| `screens/library.md` | Принятые библиотека «Стена» и статистика. |
| `screens/settings.md` | Принятые настройки и «Добавить» в библиотеке. |
| `screens/artist.md` | Принятая страница артиста «Кадр». |
| `android.md` | Android: как предложить и собрать экран телефона — что читать, что должно быть в эскизе, библиотека компонентов и «Витрина». |

Tokens live in `design/tokens/*.json`; `make design` regenerates `design/gen/` for the web
(`--mx-*` custom properties), Android (`MusixTheme.kt`) and Windows (parked: its output is generated but nothing depends on it).

## Approved screens

| Screen | Reference | Approved |
|---|---|---|
| Player «Кино» | `design/reference/player-kino/` | 2026-10-04 |
| Album gatefold «Разворот» | `design/reference/gatefold/` | 2026-10-10 |
| Библиотека «Стена» и статистика | `design/reference/library/` | 2026-10-11 |
| Настройки | `design/reference/settings/` | 2026-10-14 |
| Артист «Кадр» | `design/reference/artist/` | 2026-10-17 |
| Ассистент на телефоне и «Игра дня» | `design/reference/android-assistant/` | 2026-12-30 |

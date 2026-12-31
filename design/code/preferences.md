# What the owner likes — a running record

Read before proposing anything. Every reaction of the owner to a mock or to a built screen
is added here the same day, in his words where they are short. Newest block at the bottom.
A later entry overrides an earlier one. Rules that follow from several entries move into
the other files; this one keeps the evidence.

## 2026-10-04 — the player probes

**Wants**
- v1's signature moves kept: click the cover to pause, the flip to lyrics, the vinyl track
  change, the blurred cover as the background.
- An open, spatial layout. «Не хочется блоковость вообще в целом развивать». A «high-end
  удобный дизайн».
- The fuller colour of the cover-lit background («Эфир»); the cinematic title-card layout
  («Кино 3 / Афиша» — «самое крутое»).
- Credits as quiet labelled groups («плашки с информацией о жанре, продюсере — прикольно»).
- Artist, album and producers visibly as links.
- Samples both ways, playable at once when in the library. Producers over song authors
  («общий продюсер — это часто схожий звук»).
- The assistant on demand, in its own window with question templates. One surface for all
  AI answers.
- On the phone: one screen, no scrolling, new things in sheets; previous / next on the cover.

**Does not want**
- Glass panels around columns; liquid glass everywhere («много liquid glass — это не очень
  хорошо»): glass only in key places.
- Background flashing with the beat, a strong cursor glare: «слишком отвлекающим».
- An overloaded screen: an assistant input and chips always visible; a tall facts block
  («дизбалансит экран по перегрузу текста»).
- Serif for facts and the vibe line («без лютого пафоса»): Noto Sans.
- The title sticking out above the cover's top edge.
- A wave on the phone («отжирает место»).

## 2026-10-05 — the built player, four rounds

**Wants**
- The mock's motion kept one to one: «нельзя терять анимации и баунсы иконок».
- The spectrum lively, at 60 frames a second at least, two to three times taller, but «не
  на всё свободное место — просто побольше»; shrinking only when there is no room.
- On a 32″ screen (2560 × 1440) the cover and the text in the middle, not at the left.
- More than two samples folded away, the library's first; the fold opening with an effect.
- The volume as an icon, the slider on hover.
- A click on a lyric line asks the assistant about it.
- By the title, a control that explains the song's name: **a question mark without a
  circle, hopping on hover** (he turned down a round plate with a spark). In the assistant
  the question reads as a nice request, not as a prompt.
- A cover added to a playlist shrinks, flies into the playlist and is taken in.
- **Physicality everywhere** («надо везде такую физичность добавлять»). Named as right: the
  hopping question mark, the chevron sliding on hover over the artist or album, the cover
  blurring and growing a little on pause («прям мне понравилось»).

**Does not want**
- Anything jumping: the block moving when facts are paged; the cover standing at a different
  height from song to song; the cover vanishing for a moment on previous / next.
- A plain element with no entry and exit: the first «В плейлист» menu was «простенькая, не
  физическая».
- The queue's thumbnail turning into a one-colour square while its copy flies («это баг»).
- A list that scrolls sideways.
- Sound, picture and text out of step when a track is chosen.

## 2026-10-05 — the brief for the whole web

- The whole web app is redone in this language; the Windows app is parked («очень сырое, на
  нём вряд ли получится сделать крутые эффекты»); the Android app suits him for now.
- «Не жертвуем плавностью и красотой ради экономии процентов процессора — лучше чуть больше
  кушать ресурсов, но выглядеть красиво»; «все анимации в 60 фпс всегда».
- The layout must be adaptive and look organic at 14, 16 and 32 inches.
- Design «качественный и проработанный до мелочей»; «привносим какие-то прикольные мелочи
  и идеи».
- The home starts from v1's home, with the design code laid over it.
- Per screen: two or three variants (the old one refined, the new language, an alternative),
  his feedback, then the build.

## 2026-10-05 — answers on the plan

- Into the web, from v1 and the Android app: **the assistant's page, the quiz, the
  statistics**.
- **One surface for the AI: the assistant** (and what the player has stays there). «Удаляем
  старые чатовые поверхности»: today's search screen with its modes goes. The server must
  be checked first: the assistant has to do what the old chat did, as well or better (find
  by lyrics, find by sound, build a playlist). The year and sound filters: «забиваем, в
  ассистент можно не тащить».
- **The search on the home searches the library**, fast, without AI («не по тексту, а по
  библиотеке»). An AI entry may be added to the home as well.
- **Dark theme first**; the light one in a single pass at the end.
- **Service screens** (settings, upload, import, sign-in, first run, admin): one variant in
  the new language, no alternatives.

## 2026-10-06 — the home, first three variants

**Verdicts**
- «А · Как в v1»: «точно мимо».
- «Б · Афиша»: likes the minimalism, that it is not overloaded. Does not accept that it
  repeats the player: «ты делаешь копию плеера дословно — это плохо. Экраны должны быть
  уникальными, и не быть под копирку».
- «В · Полки»: good as new design and does not cross the player, but «жутко перегружен»,
  and «порядок элементов на экране совершенно хаотичный». He likes an airy screen.

**What the home is for, in his words**
- Starting his wave. The button must be more physical, «с эффектом стекла может быть, а то
  сейчас простая». With it, the wave's style settings, redrawn «более приятными дизайну».
- Starting the picked sets (вайбики): the piles of «Полки» can be taken as they are.
- Search of the library, perhaps with an explicit switch between plain search and the AI
  assistant; plain search by default.
- Albums offered here, as v1's library showed them, «если грамотно подать».
- Playlists he would keep, but without pictures they look poor: find a way to present
  them that does not fall out of the design, or leave them out.
- The week's statistics stay, adapted to the new design, perhaps with one more small metric.

**Not for the home**
- History and «Продолжить»: «никто не будет слушать что он только что слушал».
- «Недавно добавлено»: fine, but it belongs to the library.

**Rules that follow** (moved to principles.md when the home is approved)
- Every screen has its own composition. The shared language is type, colour, surfaces and
  motion, never a layout copied from another screen.
- Airy first: what is not needed on a screen leaves it, and what stays has an order the
  eye can follow.

**Round 2, shown the same day** (`design/reference/home/`, awaiting his reaction)
- «Афиша» redrawn as a poster: a headline, one object, the small print. «Полки» cut to four
  rows in an even rhythm. Both are built from the same pieces: the glass ball of the wave,
  the tuner on the screen, search with the «Библиотека / ИИ» switch, albums as sleeves with
  records, playlists as names or as mosaics of their own tracks, the week with days in a row.
- Open, for him to decide: which composition; whether the glass ball is the physical button
  he meant (it would be the third place with glass); playlists as names, as mosaics, or not
  at all; whether the mini player stays a full-width line.

**The glossy ball, same day**: «не нравится как искусственно она выглядит». A rendered
gloss (a specular highlight, a plastic sheen, a fake 3D ball) reads as artificial to him,
however physical its motion. Physical means real materials and real light: frosted glass
with light behind it, a record, rings on water. Three such materials are in the mock
(`data-wave`), his choice pending. Rule for the code: **no rendered gloss or plastic 3D**.

**His decision, later the same day: v1's composition.** «Давай возьмём вариант v1 (старый
ещё), всё-таки он мне нравится больше». The base is «Как в v1» (round 1, variant А), refined.
Into it: the week block and the вайбики piles from round 2; «аккуратно плашку с
рекомендуемыми альбомами и почему»; the wave's button **as v1 had it** (drops of colour
under a glass cap, the ring, the halo), «только чуть улучши эффекты и плавность при нажатии
кнопки»; the mini player and the search with the switch from round 2 in place of v1's.
Lessons: his first verdict on a variant is not final, keep the rejected sources in git;
the v1 orb is a reference he wants kept, not replaced; a new composition is shown as one
mock before it is built (round 3, `design/reference/home/`).

**Later, on the one composition (2026-10-06, evening):** «это уже лучше». Fixes: the mini
player's spectrum must not run over the plates (raise them); the settings button «выглядит
уже неактуальной и не к месту», fit it in softly; «якоря вкуса убираем нафиг с фронта», but
their stack animation and design he liked, «запомним её применить в других местах»
(components.md, «Cover stack»); the background should be as it was in v1, «верхняя половина
мягко амбиент делала», with «мягкость и ламповость», perhaps weather and the time of day;
the record rising from a sleeve must not collide with other objects.

**On the sky (2026-10-06, late):** the first aurora did not separate clear from cloudy or
the hours enough. He wants real weather colours: a clear morning «яркое немного,
воодушевляющее», the day «просто как день» and depending on the weather, the evening «как
закат», the night dark but without acid colours («зелёный-розовый-красный — яркие и
кислотные»). Weather with physics: snow should lie on the blocks (the albums' plate, the
search field), rain should bounce off the headline. The settings button goes to the top
right corner.
Then: the island on the left is a surface too, and snow must grow where it falls («как
только 1 снежинка падает на поверхность, вся поверхность сразу в слое снега —
нереалистично»): physics on the screen is taken literally, a surface accumulates locally.
Then: the snow's edges were too hard («снег резко обрывается»). On the server: «найди уже
существующую логику рекомендации альбомов в библиотеке (была в v1 точно, не выдумывай
её)» and the days-in-a-row count, also v1's. Rule: when v1 had a feature, port its logic;
do not design a replacement.

**2026-10-07, on the implementation's video:** the segmented thumb «вылетает за края и
обрезается» on a far switch; the snow «резко появляется по всей поверхности, а не только
там куда упал». On the weather: ask the city in the settings and at the first run, «без
определения по ip»; если юзер не указывает город — дефолтный город инстанса.


## 2026-10-10 — the album gatefold, the brief

- The work moves to branch `v2`: a new design is made there, he checks it, then it goes to
  prod.
- The gatefold (the album opened from the home's picks or the library) is next. «Эффект
  открытия мне нравится, его надо оставить, но вот дизайн этой карточки можно обновить»: the
  fly-out of the grid and the flip stay as they are.
- Must keep: the way to the artist, starting the whole album, choosing a particular track
  into the queue.
- Not needed: «Весь альбом в плейлист»; «Вперемешку» (the player has it).
- Apple-style design is welcome.
- Round 1 (`design/reference/gatefold/`): «Конверт», «Разворот», «Пластинка», awaiting his
  choice.

## 2026-10-10 — the gatefold, round 1: «Разворот»

**He chose «Б · Разворот»**, «в остальном кайф», and asked to build it straight into
`design-refresh` (no second mock). His fixes:
- The left page shows **the sharp cover in the middle**, blurred only under the text at the
  top and the bottom. The right page stays blurred.
- «Текст серым плохо читается на ярких обложках»: check readability and contrast on covers
  of every kind. (Measured on 12 of his covers, white ones included: main text 8.4–13.5 : 1,
  secondary 5.5–8.5 : 1.)
- The spread must open and close faster, «чтобы юзер не ждал долго»; the fly-in is fine.
- The mini player in the mock was not the app's: **the mini player is the same everywhere.**
- Turning to another album: «странно выглядит, что обложка закрывается, потом резко меняется
  её цвет, и опять раскрывается». Now the spread stays open and the cover travels in.
- «любимая» becomes the огонёк icon.
- «Немного странно выглядит, что она становится размытой до того как открылась»: the change
  from sharp to blurred must be smooth. Now the sleeve's back is the same sharp cover; the
  blur comes up with the text.

## 2026-10-11 — the library and the statistics, the brief

- The library is redone in stages. **A defect to design around:** the mini player covers the
  bottom of today's library list.
- **Albums stay**, «плиткой или строками, как было в V1 примерно», and **artists** stay.
  **No tracks view:** search on the same page covers the tracks.
- **Search of the library** on the page, no AI: albums, songs and artists, **the kind of
  each result told apart clearly** (colour or otherwise). Not a field like today's: «заметной,
  но не очень большой иконкой поиска».
- **Playlists stay** on the page; the playlist's own screen is not redone yet.
- Sorts: «слушаю чаще», «новые», «по алфавиту», «по году». A sort by genre is wanted, «но хз
  как оформить».
- **Statistics come back** (v1's), with the extra cut. Keep: listening time, listening
  days, the favourite artist and song. Under the time, varying phrases that compare it
  with something («столько же, сколько лететь до Луны»). Perhaps a listener's profile: a
  short AI-written portrait («ты обожаешь слушать Канье и любишь экспериментальный
  хип-хоп»), written properly, «без тезисных и водяных предложений». The LLM is not
  available now, so it cannot be checked on Qwen. **No charts of library quality**; the
  spread by years and genres as a short, good-looking summary is fine.
- Before the design: a product manager's list of surfaces and engagement for the library,
  for him to take or turn down.

**His picks from the list (same day).** Taken: **«Пластинка дня»** and **«Не распечатаны»**
(albums never played), «только надо не загромоздить и не сделать ощущение, что это одно и
то же»; **genre as record-store dividers** and **shelves by sound** (the taste map's
clusters), «мб вместе»; **a listener's portrait built from data, no LLM** (the LLM text
later on top); **the streak of days and the best streak**. Not taken now: «Давно не ставил»,
«Достать наугад», «Год назад», «Играть то, что на экране», the album's progress arc,
«любимые и брошенные», the month's recap, «Общее с…», the release radar.

**Achievements** (his turn of the «milestones» idea): «прослушал 200 треков в день, скипнул
30 треков подряд, послушал одну песню 5 раз». **Ten to start**, each named by a short funny
line; more later. They live in the statistics. When one is earned, **a pop-up comes in at
the top right** with a small picture and the text, and **a quiet «бульк»** or a similar
sound.

## 2026-10-11 — the library, round 1 (`design/reference/library/`)

**He chose «В · Стена»** («прикольно выглядит»). His fixes:
- A click on the whole card must **open the gatefold**; only ▶ plays at once. (The mock played
  a sealed album on any click: my error.)
- The sealed look and the unwrapping were «довольно простые… выглядит дешево и плохо», the
  film hardly noticeable: either the effects of really taking the film off a new product, or
  drop it. **The gamification of unheard albums he likes.**
- The sort switch, the tiles/rows switch and the search button are out of style: **softer**.
- Groups for every sort: «Слушаю чаще» split by baseline bands (very often … never), by
  quintiles for instance; А–Я too. **A way to jump between groups** (year and genre mean a lot
  of scrolling).
- Titles in the wall get cut: bigger tiles so the text fits. The page lags and the covers are
  soft: he asked whether prod will be like that.
- Rows: drop the number of songs; **bigger type everywhere**, the column headers above all
  («плохо видно»).
- Between the top bar and a sticky section header a strip of background leaks through: the
  section header could be a floating block, «мб даже liquid glass блок», not a full band.
- In the wall, Artists must match the albums' wall. Playlists: improve; the bar overlaps them,
  and the page is filled a third, at the top: **«слишком много пустого места нельзя делать»**.
- (later the same day) **Pictures must arrive organically**: «картинки одновременно быстро могут
  не прогрузиться… прогрузка картинок не должна выглядеть плохо, а органично».

Round 2 (same URL, version 2): «Стена» only. Groups for every sort (listening bands by
quintiles: 14+, 7–13, 3–6, 1–2, never; letters; months; decades; genre by tags or sound), the
in-flow heading in big type, the floating glass plate of the current group (opens the list
of groups), the index rail at the right edge; the film redone (haze, light under the pointer,
corners, seam, a shop sticker «не слушал»; the corner is pulled, the film peels back over
itself, crumples and drops, a quiet synthesized crinkle; opening a sealed album unwraps it);
soft pill controls; bigger tiles, two-line titles; rows without the song count and with
bigger type; artists as the same wall (names always on); playlists sized to fill the screen;
covers load as colour → 20 px sketch → develop, in a wave from the top left.

## 2026-10-11 — the library, round 2

«В остальном супер, молодец, так держать!» His fixes:
- Scrolling the wall feels 30–40 fps on his 165 Hz screen (prod scrolls smoother). Maybe the
  artifact; no big optimization now, but **if the built screen scrolls like that, optimize**.
- The rail's groups are hardly visible until you look there: **bolder, the active one in the
  playing song's accent**.
- The list that opens from the glass plate must be **glass like the plate**.
- The unwrapping is fine, but it stuttered badly the first times: optimize. **No falling ball**:
  after the film comes off, its remains just **evaporate**, softly.
- Artists: we know their **country** — a grouping by country as an option; the statistics can
  play on it too («любимые артисты — американские»).
- Playlists: the right half of the page was empty.
- **An album unwrapped but not listened to is wrapped again** and put back.
- «Пластинка дня» inside a group read as if it belonged there: **it must stand apart**; being
  bigger is right. Its label a little bigger.

Round 3 (same URL, version 3): the day's record in its own cover-lit band above the groups;
the rail bolder with the open group in the playing song's accent; the jump list in glass; the
peel on one canvas with the sound prepared at the first touch, remains evaporate; unheard
albums re-wrapped; artists by country; playlists sized to fill the page; sketches dropped
under developed covers, smaller atlases loaded near the screen.

## 2026-10-11 — the library, round 3 → round 4

- Flags for the countries («эмодзи или как-то еще… чтобы визуал был соответствующий»): real
  SVG flags (emoji flags are two letters on Windows).
- A soft move from group to group on a rail click.
- Playlists in round 3 had no visible edges («тупо куча картинок»): each needs to read as one
  thing.
- **Liquid glass on floating blocks: «Запомни этот liquid glass эффект на блоках — мне он
  очень зашел. Если его аккуратно добавлять к месту (не часто) — будет офигенно.»**
- The search field must cover every block behind it.
- The tab underline went to the left edge before travelling to the chosen tab: a bug.
- «Поправь и погнали дальше»: the wall is approved with these fixes (round 4, version 5).
- Asked what next (build the wall or design the statistics), he chose **the statistics mock
  first**; the library and the statistics are then built together.

## 2026-10-11 — the statistics, round 1 (same artifact, version 6)

Shown: variant А «Разворот» (open: the time huge with a rotating comparison, the days as a
calendar by weeks and the streak, the favourite artist and song big, the portrait as a
paragraph built from data, a short summary of years, genres and the artists' countries, ten
die-cut stickers for the achievements) and variant Б «Плитки» (the same as tiles of the wall).
The achievements are counted on his real history (5 of 10 earned); the pop-up is a small
glass card at the top right, the sticker slapped onto it with a quiet synthesized «бульк».
Awaiting his reaction.

## 2026-10-11 — the statistics, round 1 → round 2

**He chose «А · Разворот»** (Б «Плитки» dropped). His fixes:
- Labels and figures too small («Ты слушал музыку», «24,5 ч музыки»…); the favourite's name
  needs an accent (bigger). The composition read «хаосно»; the days block too tall. **Colour
  the days in shades of the favourite song's cover** («как акцент, хорошая штука»).
- **More comparisons for the time**, «разнообразное и прикольное и неожиданное, мб пару штук с
  приколом» (space was only his example).
- The portrait took the left half, the right empty: optimize the composition. **Portrait under
  the time, the favourites below it.**
- Charts too small (text, bars); the years chart's columns thin: «более прогрессивный и стильный,
  но чтобы был понятный».
- Achievement icons too big; their text bigger.
- More data: a careful **carousel for the top 2–3 artists and songs**.
- **The achievement pop-up in liquid glass**, «как мы делали».

Round 2 (version 7): time → portrait; days (smaller, in the cover's colour) and three facts
(per day, the hour with a small 24-bar chart, finished share) on the right; favourites as a
stack of the top three that turns; the years as a smooth landscape with the peak marked and a
crosshair; genres and countries larger; smaller stickers; 14 comparisons (dumplings, Bohemian
Rhapsody, a rickroll, Cage's 4′33″, Randy Gardner's sleepless record, a sloth, lectures,
«Сапсан», Game of Thrones, Spanish vs his top artist, heartbeats, the Moon, the ISS, walking);
the pop-up in the plate's glass with a sheen. Awaiting his reaction.

## 2026-10-11 — the statistics, round 2 → round 3

- «О, крутая анимация и стопка картинок альбомов, мне понравилась!» Bugs: the carousel's
  text block changed height, so the arrows jumped and «следующий» was hard to hit; the text
  moved vertically and was clipped at the top during the change, as if inside an invisible
  box (the rank chip got eaten). The rank («место») bigger.
- The years chart is fine, its type bigger.
- **No pop-up tooltip repeating information on charts: the bars move as on the home's week**
  (the bar under the pointer stretches and brightens, the number says its value in place).
  The hours chart bigger, with the same move.
- «Is this the real life» — «крутая, хорош, мне понравилась)) Надо еще таких.»
- Small elements («в среднем за день», «дослушиваешь до конца», small captions) look small
  against the rest: **balance the type**; the upper right has room.

Round 3 (version 8): the three texts stacked in one cell (stable height, no clipping, the one
leaving fades fast, the next arrives after it); rank chip 19 px; every chart grows in when
first seen and answers the pointer in place (calendar → the day, hours → the hour, genres and
countries → the caption, years → a dot along the curve and the caption); hours chart 88 px
across the right column; facts 46 px; 21 comparisons (7 new music ones). Awaiting his reaction.

## 2026-10-11 — the statistics, round 3 → **approved**

Fixes asked and made (version 9): the comparison's change was jerky (the icon twitched, the
text lagged and was clipped at the top) → two lines kept, the old one dissolves, the new one
develops in place, the icon turns once on click; the hour bars answered the pointer a second
late (the grow-in stagger delayed every transition) → the stagger only for the first growth;
the year under the pointer **is said above its point**, not under the chart.
**Liquid glass: «давай ВЕЗДЕ сделаем поисковую строку в стиле liquid glass» — in the library
and later on the home; the left island in the same glass.**
«В остальном — утверждаю»: the library «Стена» and the statistics «А» are approved.

«Норм, погнали» → built on `v2` (2026-10-11) and checked on the owner's own data, read-only:
covers, groups, flags, the film, search, the statistics and the achievements as in the mock;
scrolling keeps the frame. The home's search field is in the same glass now (its results
too); glass reads the theme: light under the light theme, dark again inside the dark home and
player. Awaiting his check before prod.

## 2026-10-11 — after the library went live

- «Давай улучшим плавность и качество переходов между вкладками главная, библиотека и вкладками
  в библиотеке … плавно в духе нашего v2 дизайна» and «открытие плеера из миниплеера и всех
  других возможных экранов надо сделать анимированным» → page changes designed and built
  (`motion-and-performance.md` «Page changes»).
- «Может сразу запрашивать стату при заходе на вкладку библиотеки? Она же мало весит» → the
  statistics are asked for when the library opens.
- «Шрифт портрета слушателя крупноват — давай немного снизим шрифт больших элементов (20–30 %)»
  → the hours, the comparison, the portrait, the days, the facts and the favourite names are
  about a quarter smaller; captions keep the size he asked for in round 2.
- **Liquid glass v2**: «под liquid glass (теперь я его называю liquid glass v2) я имею в виду
  прозрачную кнопку, которая вылезает как мини шапка „заслушаны до дыр“ … а не старый liquid
  glass без прозрачного фона. Замени везде на liquid glass v2» (`surfaces.md`). He asked why the
  list from the glass plate was not in the same glass.
- Bugs he found on prod, fixed: a jump from the rail threw the rail onto the albums and painted
  it full (a transformed parent held the fixed rail); the covers shifted when an album opened
  and back when it closed (the scrollbar's room was lost under the gatefold); the rail's label
  trailed the pointer (now 1:1, every frame); the wall once slid over «Пластинка дня» (the band
  was measured once; now watched while it stands).

## 2026-10-11 — page changes, round 2

- The island: «при выборе библиотеки иконка на время пропадает» (the lens was drawn over the
  items during a change); «не как liquid glass v2 сделан, ровно как и поиск по песням»; a colour
  rectangle around it while the player opened or closed (the edge of the round-1 sheet); «эффект
  переливания блока при наведении — убрать, а только добавить реакцию иконок на наведение» → the
  island is the one glass recipe, no sheen; the open section sits under a clear glass lens; icons
  rise and grow a little on hover, press in on press; the sheen stays only on small glass
  controls (the plate, the search button).
- «Переходы в плеер из мини плеера в целом норм с точки зрения эффекта обложки, но прямоугольник
  фона, наезжающий на экран — плохо … ровно как и переходы между вкладками в библиотеке. Надо
  переделать качественно … в стиле Apple» → round 2 of page changes (`motion-and-performance.md`).
- «Смена группировок в библиотеке … без эффекта, рвано выглядит … и выбор „не распечатаны“» → a
  new grouping, a view and the filter settle in place under the bar.
- «Альбомы без обложек выглядят чёрными, а при раскрытии — с рандомным цветом» → one soft
  gradient per album (its hue fixed by the album), the same on the wall, in the gatefold and in
  the players (`web/src/lib/coverFill.ts`).
- «Убери полоску скролла на библиотеке — там уже есть полоска с группировкой» → no browser
  scrollbar on the library.


## 2026-10-12 — the settings, the brief

- The settings page is redone now (stage 7, brought forward): «выглядит перегруженной и не
  соответствующей текущим гайдлайнам и дизайну остальных обновленных страниц». Apple style
  welcome.
- **Adding music moves to the library**, where it is organic: from the computer or from Yandex
  — «в основном, люди всегда будут хотеть из яндекса добавлять/актуализировать свои плейлисты».
- **The quality sliders go** (no backend behind them; the web lost them in 33d1a09, the Android
  app still shows them).
- Stay in the settings: **volume levelling, the city, the devices, sign out**.
- **The theme leaves the settings**: its own button beside the settings one, in the app's
  style, with animations on hover and press.
- **The Android app as a QR code** instead of a download button, fitted organically into an
  inviting banner, «А ещё можно кайфовать от музыки и на телефоне».
- He asked what settings he may have forgotten.

Round 1 (`design/reference/settings/`, https://claude.ai/artifact/9BbWFUbTxUt2QNmrADaki9):
the open page with a cover-lit phone card and a QR sticker; the sun/moon button beside the
gear (click toggles with a circular reveal, hold for «как в системе»); in the library a glass
«+» beside search (menu: Яндекс / обновить из Яндекса / с компьютера; its ring is the progress
of everything coming in; files can be dropped on the page); the Yandex window over the library.
Proposed, each marked «идея»: continue with similar when the queue ends (server ready),
crossfade with gapless albums, the achievement sound, snow and rain on the home, listening
incognito, password change, data export, a keys list. Awaiting his reaction.

## 2026-10-13 — the settings, round 1 → round 2

«Кайф». His fixes:
- The mini player looked like it rode over the page: **more room above it, nothing goes under it.**
- The phone banner hung at the side and distracted: **horizontal, at the top**. The phone and
  the QR are fine. On the phone's screen no words under the transport («текст» and the rest
  out); **its album, artist and colour are the listener's own favourite song.**
- The banner's copy: no paragraph under the title, instead «Та же библиотека, «Поток» и
  статистика доступна на Android с бесшовным прослушиванием любимых песен»; under it only the
  Android version, the app's size and its version («обновляется из приложения» out).
- Settings: crossfade **yes, with its own setting, if it is not costly — confirm with him first**;
  the achievement sound stays; «когда очередь кончилась» is called **«Автоплейлист»**: it
  continues a finished playlist or album with similar songs automatically; snow and rain stay as
  an option; incognito stays.
- Too much scrolling — «может вкладки сделаем?»; **the account (name, Yandex Music, password,
  data export) goes to the top**, under the banner; the rest ranked as I see fit; the keys stay.
- The library's adding logic «зашла»: **the ring around the button showing progress and the
  one-button refresh are needed.** Every song must show the right status as the backend gives
  it (sending, sound processing, facts), **never several statuses at once.**
- The list of uploads in the menu: better, at least **the app's own scrollbar** instead of the
  browser's.

Round 2 (same artifact, version 2; `design/reference/settings/README.md`): all of the above;
columns by default with tabs as a switch for him to compare. Awaiting his reaction and his yes
on the crossfade.

**Crossfade: no** (2026-10-13). Told it is cheap on the web but needs a second player in the
Android app: «Не, тогда плавный переход не надо, если на андроиде два плеера». Taken out of the
mock (version 3); Приватность moved under Звук to balance the columns.

## 2026-10-14 — the settings, decided → build

He chose **tabs** over columns («давай вкладки сделаем») and **the phone banner starts folded
when the account already has an Android device**. Build the mock as is (round 2 minus the
crossfade); loading may be optimised as long as nothing in the design is lost.

## 2026-10-14 — the artist page, the brief

- **The composition he likes stays:** the name big at the top, the picture, the basic facts —
  **the flag and the country of origin are required**.
- **The cut-out** (the photo without background) must not feel «будто картинку просто прикрепили
  рандомно на экран». **The rays behind the artist go** («слишком цыганский»).
- **The short history and the Grammys stay**: «прикольно, полезная фича, которой у других нет» —
  an accent on it, «немного завлекающе оформить».
- **Albums in chronological order stay**; how they look is my call, organic with the rest of v2.
- Wanted: other ideas for the screen, gamification, a local LLM generating something interesting.
- Look for other image sources (fresher, better), but design on the data we have.
  **«У audiodb старые картинки»** (his words, same day).

Found while preparing: Apple Music's artist page carries current editorial photos (square up to
4906 px, a wide 4320×2160 frame for big artists, a transparent logo for some, a bg colour); Deezer's
1000 px picture is current too (official API, free). Kanye's profile on both is a black square:
any source needs an «empty picture» check with a fallback. Data defects for this page: reissue
years break the chronology (College Dropout 2007, Thriller 2008, Eminem Show 2022), Kanye's bio has
no facets (no Grammy) and starts with the agent's English note in v1's copy, bios mix Latin place
names, songfacts facts are English.

Round 1 (`design/reference/artist/`, https://claude.ai/artifact/QnFQWiKA3J18pmMbHF7VTe): А «Сцена»,
Б «Обложка», В «Кадр» (Apple photos); the Grammy case; the discography as a timeline or a grid;
ideas marked. Awaiting his reaction.

## 2026-10-15 — the artist page, round 1 → round 2

**He chose «В · Кадр»** («самый оптимальный»); «Б · Обложка» also fine for the giant name and the
play with the photo, «но там сами фотки хуже вписываются». The album timeline («Лента») he liked.
His fixes:
- The background photo ran too far down onto the page: shorten the bleed.
- The Grammy plate felt «недоделанная, синтетическая»: **no hover glow; liquid glass v2**. The rank
  among his own artists stays.
- No label; the city only in the hero (not repeated below); the genre only in the hero.
- Asked how «Поток артиста» works and where the missing albums and «Слим Шейди» come from (answered:
  the missing albums and eras were typed by me as examples; real sources = MusicBrainz release
  groups and an LLM over the discography).
- The AI line under the name: fine. The assistant questions: fine, but at the bottom they looked
  bad — **more accent, a fitting design; the quiz separate from them**.
- Too much scrolling; facts and the achievements («ты и артист») were far down and hidden.
- **The name sometimes read badly over the photo and the wide frame covered it.**
- «Глобально дорефайни и улучши дизайн варианта В … с использованием высокооцененных и дорогих
  эффектов и компоновки страницы».

Round 2 (version 2 of the same artifact; round-1 sources in `design/reference/artist/round1/`):
only «Кадр»; the photo's bleed cut to a 28 px fade; a 2:1 frame shifted so the subject sits at ~62 %
and the left is the name's; a five-step progressive blur + scrim under the name's corner; light
photos tamed; the Grammy case in liquid glass v2 floating over the photo (gold count, statuettes on
black plinths placed one by one, the rank); a glass head (photo, name, play) floats in once the frame
scrolls away; under the frame one row of three: «Коротко» + «А ты знал», «Спроси про …» (an aurora
card, three questions, a glass field), «Ты и …» (level sticker, progress) + the quiz card (a stack of
blurred covers that fans out); then the timeline (drawn when seen), then the songs in two columns +
«Рядом в библиотеке». Dossier removed. Awaiting his reaction.

## 2026-10-15 — the artist page, round 2 → round 3

His fixes to «Кадр»:
- The Grammy plate covered the artist's picture: move or shrink it; no «у лидера», rather **«место N
  из M лауреатов твоей библиотеки»**.
- Below the frame it became too dense (bio, facts, the assistant, the achievement): **keep the albums
  high on the page**; the biography behind a window or a spoiler; **the assistant block goes** («много
  ллм жрать и не такой полезный»).
- The achievement must look **more elite, in our style**: minimal text, show graphically how much of
  the artist I have explored and heard. **The quiz widget: liked.**
- The timeline that starts long before the first album wastes width: a break, without breaking the
  sense of the line (Michael Jackson).
- Kanye's square photo took exactly half the frame: continue it softly to the left edge or fill the
  surface with colour; think how to lay out a page with such a photo.
- No source caption on the page; the way back more visible, bigger type.
- (mid-round) **No photo shift on scroll.**

Round 3 (version 3 of the same artifact): the frame is still; the Grammy is a compact glass case at the
lower right (gold count, «№6 из 101 лауреата твоей библиотеки», statuettes); a square photo lights the
whole frame with a deep blur of itself and melts into it; «Артисты» is a glass pill, 15 px; the source
caption is gone; «Биография и N факта» under the facts line opens a window grown from the link (bio,
the name's origin, the facts), the page out of focus behind; the discography right under the frame;
«Ты и …» = a record whose grooves are the albums (oldest at the rim, each filled as far as heard, in its
cover's colour; hover says the album in the label), the label in the level's metal (slate, bronze,
silver, gold, platinum), five pips for the ladder, three numbers and one bar to the next level; the quiz
beside it with «Рядом в библиотеке»; the timeline folds gaps over 6 years into a break «18 лет». The
assistant block is removed.

## 2026-10-16 — the artist page, round 3 → round 4

His fixes to round 3:
- Kanye on a big screen: **a hard colour break in the middle of the screen where the photo's left edge
  is** — «это плохо».
- «Ты и …» (the record): «немного тяжеловато понять, но в целом прикольная идея геймификации» → asked
  for **a couple of alternative designs** of the block that describes his discovery of the artist.
- **«Рядом в библиотеке» is not needed.** Put the facts there instead («убирать их под спойлер жалко,
  там есть прикольные данные»), beside the quiz, compact, fitting the page; the quiz loses «10 песен из
  твоей библиотеки».
- Michael Jackson on a big screen: **the Grammy plate runs over the photo.** Show it on the left, or as
  **a mini icon that tells at a glance how big the artist is at the Grammys, the details on hover**, fitted
  softly into the interface, «не тупо поверх фотки».

Round 4 (version 4 of the same artifact):
- A square photo continues to the frame's left edge: its own left edge, row by row (canvas), stretched,
  softened and darkened towards the name; the photo melts into it along an eased (smootherstep) ramp.
  Lesson: a linear mask ramp shows its first stop as a seam on a big screen (the Mach band), and an
  ambient blur of the whole picture does not match the colour at the edge.
- The Grammys are **a gold laurel in the facts line** (flag · genre · years · laurel): the count inside,
  the branches grow with the wins (a full wreath from 12), a hollow laurel with the nominations for zero
  wins. The case (count, «№N из M лауреатов твоей библиотеки», the statuettes placed one by one) grows out
  of it on hover, focus or click, in liquid glass v2, over the name's zone, never over the photo.
- «Ты и …» in four designs behind a mock switch in the heading: **Коллекция** (the covers coloured in as
  far as heard, a water line where the colour stops, a metal check on a finished album; my pick),
  **Шкала** (one share in the level's metal, one bar of all the albums by songs, the path of five
  levels with what is left), **История** (the first song and its day, days together, plays by week with
  coins on the weeks a level was reached), **Пластинка** (round 3, for comparison). What is under the
  pointer is said in the caption line, no pop-ups.
- «А ты знал» beside the quiz: one fact at a time in a box of stable height, the next develops in place
  (click or →), the counter turns; the facts left the biography window; the link reads «Биография».
- Fixed on the way: the name's word-in animation kept a compositing layer that showed through the glass
  as a lighter rectangle → entry animations fill `backwards` only.
Awaiting his reaction.

## 2026-10-16 — the artist page, round 4 → round 5

- «Да, норм». **«Ты и …» = «Коллекция»** (Шкала, История, Пластинка dropped; sources in
  `design/reference/artist/round4/`). Without the caption «в цвете …»; the line about the next level at
  the bottom bigger.
- **Not the place in the top («№4 из 311»), but how often he plays the artist against the others**,
  «не сухо … прикольно и с вайбом, но не перегибая».
- **The level names more vibey, «Легенда» the top one** (mid-round).
- The quiz's cover stack with one album went askew to the left: **one cover stands straight and only
  hops up** on hover.
- Maroon 5: **the edge treatment washed out the left of a photo whose subject runs to its edge** (the
  wide ramp and the progressive blur reached the people).

Round 5 (version 5): the levels are a fan's way to the stage — **На разогреве → Танцпол → Первый ряд →
Бэкстейдж → Легенда** (same thresholds and metals; at the top «Легенда — выше только сцена»); how often =
radio words with a five-bar on-air meter — **Не сходит с эфира** (the most played), **Тяжёлая ротация**
(top 2 %), **В ротации** (top 10 %), **Частый гость эфира** (30 %), **Иногда в эфире** (60 %), **Редко в
эфире**, with «чаще, чем 99 % твоих артистов» under it. The square photo: an 8 % ramp, no progressive
blur, a scrim that stops near its edge, narrower on small screens so the text keeps ≈620 px; the edge
continuation is sharp at the photo and blurs 0.6 px per px of distance (a contour crossing the edge turns
to soft light, not streaks). Awaiting his reaction.

## 2026-10-17 — the artist page, approved → build

«Так, вроде норм, давай внедрять соответствуя артифакту + возможные оптимизации без вреда визуалу для
быстродействия, и деплоим в design-refresh». Built on `v2` (rules: `screens/artist.md`): the server
fetches Apple Music's editorial photos and MusicBrainz's first release years (migration 0026, a
backfill task), the page gets «Ты и …», the Grammy rank and the facts, «Поток артиста» and the
artist quiz are new endpoints. Speed: the progressive blur is masked copies with `filter` instead of
five `backdrop-filter` layers, the head arrives by an observer, the photo is decoded before it fades
in, pictures load at their drawn size, the songs are laid out only when near. The quiz window
(the card only said «Играть» in the mock) is my design: ten rounds, a ring that fills for three
seconds, four covers, the score with a line.

## 2026-10-23 — the assistant page (stage 5), the brief

His brief, in short:
- **One space for all AI**: search by lyrics, by sound, building playlists, answering facts,
  «и все прочее».
- **v1's page with the orb is close to what he wants**: «какой-то реалистичный шар в виде
  ассистента и эффектно находящиеся примеры запросов вокруг шара, на которые можно нажать».
- **The example questions are built per listener by heuristics** from his library and the
  facts: the hits of «лучшего артиста», «почему {артист} так зовут» when a fact about it
  exists and the artist is a favourite.
- **v1's bottom section: samples go.** Producers stay as an idea: useful cards such as a
  producer who made songs for several artists of the library, whose request lists his songs
  («хотя тут ЛЛМ не нужна, но почему нет»). Such cards go into **a random carousel** of many
  kinds, not producers only: anything an LLM could answer.
- **The orb shows the progress**, and its **colour can say which kind of request it
  understood**. Everything with smooth, striking, «дорогие» transitions.
- **A card design per answer type**: a playlist = the playlist card + a few words from the
  LLM; a question = text alone; lyrics search = song cards with the matching snippets;
  sound search = just the songs. «Органично и к месту».
- Asked for ideas to engage the listener on this screen, perhaps gamification.
- Apple-style design welcome. Build on `v2`, he checks, then prod.

Known before designing (earlier entries): no rendered gloss or plastic 3D (2026-10-06, the
glossy ball); LLM cost matters («много ллм жрать», 2026-10-15) — suggestions and cards are
built without the LLM, the LLM runs on a tap; search fields are liquid glass v2; every screen
has its own composition (the home already has v1's wave orb, so this orb must not repeat it).

**His answers (same day):** «Всё ок, собирай макет, ml можно поднять». **«Угадай по строчке» — нет**
(«это не оч, тяжело довольно будет»). He did not find v1's orb page on today's front: the assistant tab
there is the older lyrics/sound chat (v1's orb page was `AssistantSection` in v1's `main.jsx`).

**Server check (2026-10-23, six real turns for his listening account, `ml` on the GPU):**
- lyrics «песня, где поётся, что гравитация всегда выигрывает» → «Fake Plastic Trees», 6 s, with the
  matched line: good;
- sound «что-нибудь спокойное на вечер» → 15 calm songs (Sade, Men I Trust, The 1975), 32 s (CLAP 25 s,
  probably cold): good list, slow;
- «Почему Two Door Cinema Club так называются?» → right answer, 9 s; its follow-ups are made up
  («канадские инди-рокеры»);
- «Что значит название «Every Angel Is Terrifying»?» → rich answer, 15 s;
- «Хиты Kanye West» → 10 songs in 72 s (rerank + embed on the GPU 41 s, likely cold), opens with the
  skit «Graduation Day»; **the playlist has no words from the LLM at all** (only a title);
- **«Что ещё спродюсировал Max Martin в моей музыке?» fails**: routed to `general`, web search, 57 s,
  «Точного ответа в найденном нет». Producer questions must be answered from the library's credits;
- found on the way: Genius credits show up in the answer's evidence as «X сэмплирует Y».

Round 1 (`design/reference/assistant/`, https://claude.ai/artifact/MgnE4xLcdBZtur4M7uZPku): one
composition, three orbs (А v1's sphere, Б «Хрусталь» a WebGL glass ball that refracts the room and the
questions upside down with ink-like smoke inside, В «Лампа» frosted glass with a light inside); eight
questions on a tilted orbit (behind the ball they are seen through it), built by heuristics with the
reason under each; the field in liquid glass v2 with the orb's light on its edge; the carousel
(question of the day, producers, guests, song stories, name origins, anniversaries) without the LLM;
the sky of questions (a star per question asked); five answers (playlist, by sound, by lyrics, answer,
clarify — the orb splits); the «Детектив» and «Куратор» stickers. Awaiting his reaction.

## 2026-10-23 — the assistant page, round 1 → fixes (version 2)

**He likes «Хрусталь» most.** His fixes:
- While a request runs, **a lighter square «hitbox» around the orb** (the canvas's halo did not reach
  zero at the canvas edge) → the halo fades out before the edge.
- **Clarify without orbs** (they also covered the field) → three liquid-glass options where the field
  stood.
- **The field was sometimes too big and out of place in the middle of the page** → narrower, sized by
  the orb; it leaves while the orb works (the question is shown over the orb); after the answer it
  stands at the answer's end, in the flow — never over the text.
- **The stage caption was centred neither on the page nor on the orb** → on the orb's axis, the kind's
  dot hangs outside the text.
- **The smoke must not «тормошиться»**: it moved too fast, especially on hovering a question or typing →
  one slow, steady speed; hover and typing change colour and light only.
- **The covers inside the orb looked synthetic** → blurred, they surface through the smoke.
- **The ripple on the surface at a stage change is out of place** → removed (soft light pulses only).
- **The question in the answer's head was not centred on the small orb vertically** → centred.
- **No «с этой строки» in the lyrics answer**; «Вся песня» → «Слушать».
- **In «Ответ» the subject's cover appeared elsewhere first** (flew from the orb to a place that was
  still rising) → it develops in place.

## 2026-10-23 — the assistant page, version 2 → version 3

His fixes:
- **No extra information on hovering a question** (the reason line under it) — removed.
- **The songs should come out of the orb into the answer**: the covers turning inside it «появляются,
  но потом исчезают тупо»; the playlist's mosaic already flew out → every answer now: a cover that was
  inside flies from where it was, the others from the orb's heart, unused ones sink back into the smoke.
- **«Ощущение недоделанности»: much emptiness, the page unevenly filled, many extra elements; the cards
  ran off the right edge with no way to scroll, the left was empty; the page must scroll only when it
  really has to.** → One group (orb, field, the row of cards) centred on the screen and on the orb's
  axis; exactly as many cards as the width holds, «Другие» deals the next ones (no sideways scroll);
  at rest the page fits the screen (checked 1280×720, 1512×982, 1728×1117, 2560×1440), it scrolls only
  when an answer is taller. Removed: the sky's counter, the arrows, the streak, the cards' extra lines,
  the mock's notes by default. A plain answer got its subject at the side (cover or photo, play).
  Where two questions on the orbit cross, the one behind goes into the shade.

## 2026-10-25 — sound of a song in the player, the album and the artist, the brief

His words: the new sound profile (the sound engine, backfill running) should (1) replace the six
CLAP axes in «Поток» and (2) give each song in the player a little sound info besides the LLM
phrase, «только что-то, что реально интересно»: which instruments play, and a sound rating made
of several parameters (experimental, technical…) «в виде такого кружка и числа внутри», without
technical clutter, in the app's style; (3) find a careful place for the album's sound summary and
the artist's album-by-album sound chronology. Apple-design skill + his preferences + design-refresh.

Round 1 mock: https://claude.ai/artifact/W6ib8HbKuLNBBg6b7f46pn (sources and data export in
`/mnt/data/.cache/musix-sound-mock/`; data baked read-only from prod Postgres + media). Player
variants A «Титры» (ring + instruments as a credits group), B «Плашка» (a «Звук» face of the facts
plate), C «Название» (the ring as a review score by the title; my pick). Common: sections as
segments of the seek line, moments as marks (hidden: «бит/бас возвращается», unnamed «новая
партия»), instruments with a moment are dotted and light their mark, a stereo pip when |pan| ≥ .25,
the ring grows the «Звук» window. Phone: «О песне» peek with a mini ring and a countdown to the next
moment. Album: one glass line in the liner notes, extremes marked in the list, an insert pulled out
of the sleeve. Artist: A three lines under the discography + caption line, B a «Звук по годам»
window.

## 2026-10-25 — sound in the player, round 1 → build (desktop only)

His rulings on the mock, in his words where they matter:
- Focus: **the main player only, PC only** («ПК онли»); the album, the artist and the phone wait.
  Work on branch `v2`: I build, he checks, then prod.
- Of the placements **C (the ring by the title) is his**, B was acceptable. The mock's ring
  «лагает»: the text inside ran over the circle, the number was off centre, the hover move was
  unfinished. Wants **three hues** for the three scales: with one colour they are hard to tell.
- **Instrument names in text are clutter** («перегруженно»): glyphs (emoji were his first idea)
  or something set apart from plain text.
- The «Подробнее» window was overloaded: **remove the useless explanations, move as much as
  possible into graphics**; its background **liquid glass v2** «из библиотеки компонент».
- Hover explanations of техничность / простор / необычность are fine, but **in plain words for
  someone who knows nothing about music**. (The mock's bars were all full whatever the score:
  a bug.)
- Wants **a 3D scene that shows the sound of the song**, not instrument bars and left/right
  lists («плохо читается»).
- Remove «Что послушать» (the seek line has it) and «Так же звучат в твоей…» («нафиг»).
- Tempo and space go **right after the score** in the window, **not in pills, «воздушно»**:
  a good characterisation of the song's sound.
- The section blocks must **stay visible after the playhead has passed them**.
- The section name over the clock looked «пришитой»: rework it.
- «Модный и выверенный дизайн с качественными анимациями из дорогих дизайнерских ателье»,
  Apple design.

Built (branch `player-sound` → `v2`), checked on the stand with real prod data
(`/mnt/data/.cache/musix-sound-mock/stand/`: serve.py + export.py, AAC copies of the audio):
everything in `screens/player.md`, «Sound». Choices I made that he has not seen yet: glyph
chips whose name grows out on glass (no reflow); the section name under the line with a tick at
its block; the stage as rows of light strips (pan and stereo width measured, rows a stage plot,
the room depth from the echo, rings on hits); the plain meaning of a scale replaces the two
sentences in place, so the window never changes height. Awaiting his check.

2026-10-25, his check of the build: «Все остальное ок». Two fixes: a smooth close for the sound
window, and its place: it came out «криво», neither in the middle nor from the edge like the
assistant → now the right-edge panel sliding in and out like the assistant's.

## 2026-10-29 — продолжение на правильной основе и единый альбом

- Рабочая основа: ветка `v2`, `/mnt/data/v2-branch`, клиент `web/`. На момент передачи
  `v2` и `design-refresh` в `/home/ivan/musix-design` указывают на `dfe9074`.
  Изменения прежнего агента в `feature/musix-v2`, `/mnt/data/lyrics-search/v2/web/`,
  не являются утверждённым дизайном и автоматически не переносятся.
- «Не менять концепции и существующие анимации уже переработанных экранов»;
  обновлённые настройки и основные страницы заново не переделывать. При неясном статусе
  экрана сначала спросить. Apple-style приветствуется, но идентичность MusiX и принятые
  решения важнее рекомендаций скиллов.
- Все способы открытия альбома должны вести к существующей книжке «Разворот».
  Дублирующий старый интерфейс удалить, существующие адреса и навигацию сохранить.
- На вопрос о странице отдельного плейлиста, входе/первом запуске и админке:
  **«Ни один»** из этих экранов ещё не переработан и не принят. Следующий шаг для них —
  предварительные макеты по существующему процессу, затем согласование.
- Проверять запросы, ресурсы, длинные списки, повторные рендеры, ожидание и ошибки;
  интерфейс должен оставаться плавным на медленном интернете. Об ускорении говорить
  только по измерениям.
- Сначала реализация в `v2` и проверка в dev, затем проверка владельца. Production —
  только после неё и отдельного явного разрешения. Решения фиксировать в существующей
  документации; фактические проверки и непроверенное указывать отдельно.

### Разрешение на production

После отчёта о dev-проверках альбомного этапа владелец: **«Давай в прод выкатим»**.
Разрешена выкладка единого альбома «Разворот» и связанных исправлений навигации и состояний.

## 2026-10-31 — аудит и поэтапные исправления web

- Владелец подтвердил рабочую ветку `design-refresh`, `/home/ivan/musix-design`.
- После аудита: «Да, давай пойдем поэтапно». Начат этап стабильности и плеера;
  общий проход светлой темы остаётся следующим этапом.
- В плеере не устраивают обрезанные большие факты: нужен доступ ко всему тексту.
- На небольшом экране при большом количестве информации справа обложка должна оставаться
  по центру по вертикали; спектр над таймлайном не должен исчезать.
- Текущая реализация в dev: полный текст фактов, прокрутка переполненной правой колонки,
  обложка в центре общей области, отдельное место под спектр. Это заменяет прежнее правило
  выравнивания верхних краёв. Существующие анимации обложки сохранены.
- Владелец ещё не проверял этот этап; разрешения на production для него не было.

### Продолжение: светлая тема

- После первого этапа владелец: «Давай дальше». Реализован ранее согласованный проход
  светлой темы, без смены композиций, физики обложек, стекла и анимаций.
- Светлая тема распространяется на основные экраны, формы и окна. Фотографии с белыми
  титрами сохраняют затемнённую подложку; остальные тексты и контролы адаптируются.
- Режим «как в системе» доступен удержанием кнопки темы и с клавиатуры через Shift+Enter.
- Реализация находится в dev `:5181`; визуальная приёмка владельцем и выкладка не выполнялись.

- Уточнение по артисту: тёмная верхняя фотография не должна резко обрываться снизу.
  В dev фон под ней перенесён в общий затухающий слой; переход проверяется и в светлой теме.

### Продолжение: адаптивность и состояния ошибок

- Владелец: «Ок, давай дальше по плану». Продолжен этап фокуса и resize альбома,
  мобильной библиотеки, ошибок воспроизведения и отсутствующих изображений.
- Сохраняются принятые композиции, перелёты и физика обложек; исправляются сценарии
  клавиатуры, изменения размеров, медленного ответа и повторной попытки.
- Изменения остаются в dev ветки `design-refresh`, `:5181`; новая выкладка не запрашивалась.

### Продолжение: производительность

- После третьего этапа владелец: «Давай дальше». Продолжен ранее обозначенный проход
  производительности: замеры до/после, затем исправление подтверждённых затрат.
- Принятые анимации и живое небо главной сохраняются. Оптимизация убирает невидимую
  работу, повторные вычисления и запросы; большие списки остаются полностью доступными.
- Результаты относятся к указанному стенду Chrome. Проверка физического телефона,
  долгой сессии и выкладка в production не выполнялись.

### Приоритет desktop web

- Владелец: «Давай дальше. Веб версию на телефоне можешь особо сильно не тестить — там
  андроид приложение будет». Дальнейшие замеры и основной прогон сосредоточены на desktop;
  для мобильного web достаточно базовой проверки адаптивности затронутых компонентов.
- Следующий проход разбирает оставшуюся паузу первого открытия библиотеки и холодный
  переход из альбома на медленной сети, с сохранением принятых анимаций.


### Выкладка накопленных улучшений web

- Владелец: «Давай выкатим в прод все эти улучшения». Это явное разрешение на публикацию
  накопленных этапов 1–5 из `design-refresh`.
- Релиз `ca84d08` опубликован 2026-11-01 в 00:02 МСК. Проверки, квитанция и путь отката
  записаны в `roadmap.md`; дальнейшие выкладки требуют отдельного решения владельца.

## 2026-11-13 — полировка первого Android HTML

- «В целом мне нравится, глобально вариант хороший, надо дополишнуть» — сохранить
  общую компоновку каркаса и плеера.
- Волна seek, разбитая между разделами, «не выглядит целостной»: сыгранная волна
  непрерывна, а обозначения разделов остаются под ней. Это заменяет раннее решение
  того же дня о волне только внутри блоков.
- Next/previous должны завершаться плавно, без подмены приехавшей обложки в конце.
- «Кнопку паузы альбома не дублируем» — play/pause только на обложке полного плеера,
  с подсказкой для первого использования; кнопка мини-плеера сохраняется.
- «Мягкая пружина обложки нравится», добавить ей телесности; мягкая — основной вариант.
- Компонент стекла подтверждён отдельным ответом: «Да, Haze / haze-glass».
  В Android используется библиотечный компонент, в HTML — визуальный аналог.

## 2026-11-13 — Dream как черновик, типографика и Steps

- Владелец заметил пропущенные компоненты: «этапы ответа ассистента … были в витрине,
  а на макете их нет». Вернуть принятые Steps, включая исходный Richbox Миши Наера
  внутри них. Отложенный сценарий скачивания Richbox не исключает его из Steps.
- «Шрифты и их положение + дизайн этого компонента попробуем тоже улучшить»;
  небольшие подписи вроде «припев» и процесс ответа выглядят неаутентично.
  Нужен общий проход макета по дизайн-коду, не только локальная замена одной подписи.
- Затем «по каждому экрану подробнее разбирать, как в спеке написано».
- Первоначальный Dream зафиксировать как «более сырую, но +- норм версию».
  Прежнее одобрение общего направления не означает окончательной приёмки всех экранов.
- Исходный Dream после первой полировки сохранён отдельно без изменений (`877c233`,
  `design/proposals/android-2026-11-13/baseline/`); новый проход и отдельный HTML главной
  являются предложениями для просмотра, а не уже принятыми экранами.

## 2026-11-13 — отдельное предложение главной Android

- Владелец: «теперь предложи главный экран, следуй спеке и общему обновленному дизайн коду».
- После общего Dream начат отдельный раунд главной по этапу 3: WEB-композиция,
  небо и сфера, вайбы, поиск «Библиотека / ИИ», фонотека, альбомы и неделя.
- Подготовлен один телефонный вариант в двух темах и на трёх размерах. Настройка
  волны в шите и компактное представление недели — предложения для просмотра,
  не новые принятые решения владельца. Подробности — в `home-review/README.md`
  внутри `design/proposals/android-2026-11-13/`.

## 2026-11-13 — главная телефона, второй раунд

- О первом раунде владелец сказал: «перегружен», «текст-описание от LLM не влезает»,
  «фонотека недоступна для нажатий», «статистика много места занимает», «дизайн не
  адаптирован к мобильному». Опорой назвал концепцию главной из текущего APK, дизайн-код
  web v2, компоненты настройки волны и погоду на главной.
- Главная «все-таки без пролистывания». Статистику с главной телефона убрать целиком,
  «Поставить альбом» убрать. Фонотека — «небольшая кнопка со стопкой альбомов». Вайбики
  «подужать». Приоритет: Поток и его настройки, затем Альбом дня.
- «Альбом дня» с геймификацией вместо причин от LLM. Три типа: не слушал (любимый артист),
  одна песня на репите, давно не слушал. Альбом держится **один день**. Он закрыт, когда
  услышано **75 % песен длиннее 60 с**. Прогресс показан на **налитой кнопке**
  (вариант 1, выбор владельца).
- Фразы — «игривые и ламповые», как в статистике web, не «ИИшные». Владелец заменил
  несколько вариантов. Особенно понравились «31 час с Madonna — и ни минуты отсюда.
  Непорядок» и «Одна песня на репите — это любовь. Целый альбом — уже отношения».
- «Моя волна» раскрывается **аккордеоном (вариант А)**: альбом сжимается в полоску
  «без багов и плавно, в хороший и понятный дизайн в сжатом виде тоже».
- Новая анимация для всего Android-приложения: кнопка, «изменяя форму», становится
  списком и «мягко возвращается в круглую кнопку», как в Telegram. Первое применение —
  поиск на главной (`MorphMenu`).
- Посмотрев сборку, владелец сказал: карточка альбома дня «слишком большая и
  вызывающая». Её уменьшили: обложка 96 dp (80 и 104 dp на крайних размерах),
  подсветку обложкой приглушили.
- Это предложение для просмотра, а не принятый экран. Подробности — в
  `design/proposals/android-2026-11-13/home-review-r2/README.md`.

## 2026-11-14 — Android: библиотека компонентов и смена страниц

- Компоненты проверяются **сразу в APK**, «без двойной работы»: HTML-витрины для Android нет, есть
  «Витрина» внутри приложения.
- В библиотеку — только самое широкое: «кнопки открытия модалок», «логика впрыгивания альбомов»,
  скрытие, дебаунс, вибрация. Кнопку «Моя волна» «больше никуда не применить» — она остаётся в главной.
- Все экраны, кроме главной, переписываются «под логику web и специфично под мобильный экран».
  Экран с web-эталоном: эскиз в чате → Compose → APK; без эталона — эскиз и «да» до сборки.
- «Много тестов не делай — только ключевые».
- Смена страниц на Android — **как в вебе, с размытием** (фокус): заменяет прежний сдвиг вправо с
  параллаксом. Вкладки — столбцом, открытие экрана — вперёд, «назад» и жест «назад» — назад.

## 2026-11-14 — ассистент Android, HTML для просмотра

- Владелец явно попросил: «Представь макет страницы ассистента в новом дизайне, в HTML для отсмотра».
  Для этого раунда подготовлен отдельный HTML; общее правило работы с web-эталонами не менялось.
- Предложение находится в `design/proposals/android-2026-11-14/assistant-review/`: «Хрусталь»,
  вопросы вокруг сферы, карточка-идея, исходный Richbox в Steps, разные виды ответа, две темы
  и размеры 360/412/448. Данные и действия демонстрационные, без API.
- Три вопроса вместо desktop-орбиты из восьми, список песен в шите и вопросы текущей сессии —
  **предложения для просмотра, не принятые решения владельца**. Перенос в Compose не выполнялся.

## 2026-11-14 — ассистент телефона: дыхание, ввод и персональные идеи

- После просмотра HTML владелец: «Боксы тестовых запросов я бы убрал на мобилке в принципе,
  только шар с дышашей анимацией + поисковая строка с кайфовой анимацией ввода и отправки
  запроса в шар». Вопросы вокруг сферы убрать; дыхание «Хрусталя» разрешено явно и является
  исключением из общего ограничения на движение в покое. При скрытии и reduced motion — остановка.
- «Нет анимаций при вводе доп запроса после ответа и отправки» — анимация нужна и для
  дополнительного запроса; сфера и поле должны оставаться видимы вместе после прокрутки ответа.
- «Что послушать после — идея норм»; добавить разные персональные подсказки на основе
  пользовательских данных: недавно прослушанная и понравившаяся песня, любимый артист.
  Источник персонального повода должен быть понятен из карточки.
- В HTML предложены ещё песня на повторе и возвращение к давно не слушанному артисту;
  примеры используют явно демонстрационный профиль, не данные настоящего аккаунта.
  Эти конкретные тексты и тайминги ещё не приняты; перенос в Compose не выполнялся.

## 2026-11-14 — библиотека Android: HTML всех разделов

- Владелец попросил следующим экраном библиотеку: «все разделы библиотеки сделай в HTML,
  с эффектами и крутым дизайном». Точка входа — `design/code/android.md` в `android-rebuild`.
  Это отдельное явное поручение на HTML-раунд, не отмена общего процесса для остальных экранов.
- Подготовлено предложение `design/proposals/android-2026-11-14/library-review/`: альбомы,
  артисты, плейлисты, статистика, поиск, группировки, добавление и телефонный «Разворот».
  Состав и действия демонстрационные; обложки — из существующего локального снимка.
- Владелец отдельно потребовал запустить Chrome и тщательно проверить анимации и дизайн.
  После предоставления разрешения макет проверен в Chrome 149: обе темы, четыре раздела,
  размеры и состояния, действия, промежуточные кадры и остановка анимаций. Исправлены
  перекрытия мозаики и уведомлений, выходы за край, центр перелёта и галочки сортировки.
  Итог — 84 успешных сценария с учётом прицельных повторов; отчёты и PNG — вне git,
  подробности в README предложения. Это проверка HTML, не производительности телефона.
- Раскладка, конкретные размеры, движение и страница состава плейлиста ещё не приняты.
  Перенос в Compose и сборка APK в этом раунде не выполнялись.


## 2026-11-14 — библиотека: замечания после просмотра HTML

- Владелец: «Флип обложки багованный — она зеркалится, и плохо выглядит»; при возврате
  экран кратко дёргается. Требуется исправить само движение, проверяя промежуточные кадры.
- «Раскладка с точками справа и шапкой-группировкой для мобильного экрана не подходит».
  В HTML удалены рельс, плавающая плашка и крупные заголовки групп; порядок сортировки
  сохранён в компактном меню, коллекция показана непрерывной сеткой.
- «Ширина строк в альбоме слишком большая — надо чтобы больше умещалось строк»;
  вспомогательный шрифт в развороте мелкий. В этом раунде уменьшена высота строк и
  пустое место постера, увеличен вторичный текст. Это интерпретация просьбы о плотности,
  а не просьба уменьшить зону нажатия: у строки остаётся 48 px.
- Вариант для просмотра: наклон лицевой стороны до 18° вместо полного оборота,
  удержание прозрачности при возврате, сохранение DOM коллекции, отмена при быстром
  «Назад». Строка с разделителем — 49 px, вторичный текст от 13 px. Проверено в Chrome,
  в том числе возврат после прокрутки; параметры нового варианта ещё не одобрены владельцем.

## 2026-11-14 — плеер телефона: HTML для просмотра

- Владелец попросил HTML-макет редизайна плеера: «адаптируй [web] со здравым смыслом, и можешь применять
  совершенно новые подходы… которые будут ощущаться к месту и сделанными от души»; «проработали каждую
  мелочь… каждую кнопку»; «красивым, но и удобным… не перегруженным», при этом «ключевые фичи надо как-то
  уместить, чтобы они не потерялись». Это отдельное поручение на HTML-раунд, общее правило не менялось.
- О сыром макете плеера (Dream): «в целом был не супер ужасным, но и не супер идеальным». На вопрос, что
  мешало, выбрал: **мелкая обложка**, **низ как настройки** (строки «О песне» и «Далее»), **не хватает души**.
  Ряд из пяти значков не отметил.
- Звук на телефоне: «Можно не кольцо, но **режим звука** я бы добавил, **без сцены**, а скорее как-то
  упростил звуковое разбиение до красивой визуализации, **не зависящей от конкретного момента в песне**».
- Варианты: один, со спорными местами на переключателях.
- **Стекло:** «Стекло возьми из WEB или найди другой компонент стекла, больше похожий на тот, что у Apple —
  текущий с главной страницы мне не зашёл». Это заменяет запись 2026-11-13 о подтверждённом Haze / haze-glass
  в части вида: аналог `GlassStyle.clear` с главной телефона не нравится; ориентир — web liquid glass v2.
- Предложение: `design/proposals/android-2026-11-14/player-review/` (README там же). Три стороны сцены
  «Обложка · Текст · Звук», слепок звука из панорамы и долей партий, вход в «О песне» через фразу, «Далее» —
  стопка, которую тянут вверх, стрелки на краях обложки, «Слушать на…» вместо «⋯». Всё это **мои решения,
  ещё не принятые владельцем**; перенос в Compose не выполнялся.

## 2026-11-14 — плеер телефона: раунд 2, девять замечаний

Слова владельца после первого HTML:
- «„Слушать на“ убираем».
- Добавление в плейлист: обложка «резко из фона появляется на первом ряду»; кнопку плейлиста — «в нижний ряд,
  рядом с перемешиванием», верх освобождается.
- «Сейчас не в 120 фпс идёт макет — как будто 40–60, но статтеров нет, просто как будто не супер плавно».
  **120 кадров — ожидание и для макета.**
- Ассистент: «весь блок ассистента надо в liquid_glass, а не строку запроса в нём». Когда прогресс закончился,
  «убираем эти чек бары, они не нужны»; сами чек-бары — «из компонентов rich… от Миши Наера» (Richbox).
  Закрытие окна «неплавное — чуть вниз съезжает, а потом сразу исчезает».
- Режим «Звук»: на паузе «тонкая рамка размытой обложки… выглядит плохо», «кнопка плей-пауза мешает».
- «Альбом мало места занимает — по бокам ещё много места, хочу чтобы обложка была крупнее».
- Возврат обложки в мини-плеер «не в то место прилетает (ниже уходит)».
- «Эффектам огня и воды не хватает массы и объёма, покрупнее надо, но не слишком».
- «Стрелки для перелистывания трека может быть вообще убрать — а только при первичном обучении обучить
  как и плей паузу».

Сделано в том же предложении (`player-review/README.md`, «Раунд 2»). Сам режим «Звук», три стороны сцены, фраза
как вход в «О песне» и стопка «Далее» возражений не вызвали — **но и словом «принято» не названы**.
Мои решения в этом раунде: пауза на стороне «Звук» — касание пустой сцены, свет слепка гаснет; смах меняет песню
и на сторонах «Текст» и «Звук»; состояние «играет на другом устройстве» оставлено без кнопки выбора устройства.

## 2026-11-14 — плеер телефона: раунд 3, идеи

Слова владельца:
- «Давай мыслить нестандартно и придумывать новые прикольные идеи»: три идеи для экрана. Смена песни —
  «запоминающейся, эффектной и приятной глазу». Ассистент — убрать песню в шапке («я же и так из песни зашёл,
  зачем мне её второй раз видеть»), четыре предложения вопросов «выглядят как-то не очень», полоску запроса
  убирать «красивым эффектом сворачивания (физическим)» на время генерации и так же разворачивать. «О песне» —
  вкладка с фактами «слишком неказистая, и не адаптирована под дизайн», «Звучат» дублирует вкладку звука.
- «Ты забыл о том, что у меня есть возможность спросить про конкретную строчку… удобно нажимать, как когда
  текст в основном статический, так и когда он подвязан к караоке. В основном у меня песни именно со
  статическим текстом».
- Очередь «находится слишком низко и рядом с жестами свайпа… можно случайно выйти из приложения»; «сама
  концепция мне нравится». Экран очереди — **«очень прозрачным liquid glass… как на компьютере, когда в
  библиотеке»**.
- «На pixel всё равно 40–60 фпс, и обложка не на всю ширину — возможно это баги просмотра именно через HTML,
  так что наверное не заморачивайся пока». Не чинилось; при переносе в Compose проверить на телефоне первым.

Предложено в том же макете (`player-review/README.md`, «Раунд 3»): «Перелист» (конверт на петле идёт за
пальцем), «Вопрос становится репликой» (поле сворачивается в круглую кнопку с Richbox), «Лента фактов и титры»;
выбор строчки с капсулой «Спросить о строчке»; «Далее» над нижним рядом кнопок. **Всё это предложения, не
принятые решения.**

## 2026-11-15 — плеер телефона: перенос макета в Android

Слова владельца:
- «А теперь возьми эту HTML, и давай перенесем ее в точности (по дизайну и анимациям) в андроид билд, создав
  общие компоненты для того, что можно переиспользовать (не специфично только плееру)».
- «Берем анимацию перелиста + сцена А»: смена песни — «Перелист», сторона «Звук» — «А · Сцена»; карусель и
  «Б · Слои» не берём.
- Перелист в HTML на телефоне «немного пролагивает — фон страницы на черный на секунду превращается… проверь
  в итоговом андроид билде, что такого нет… Должно быть 120 фпс, без статтеров и лагов».
- Richbox в свёрнутом поле ассистента «вылезает» из кружка — поправить.
- В чате «нехватает разделения между вопросом и ответом… я бы цветовое акцентное разбиение сделал (акцентный
  цвет обложки)»; «используй скилл эппл дизайна и разрабатывай как дорогое дизайнерское ателье».
- «liquid glass надо заменить в android на тот, что в макете — мне он больше нравится, он больше похож на
  apple ios 27», затем: «https://github.com/Kyant0/AndroidLiquidGlass … можно его взять, если мне не понравится —
  внедрим из WEB (пойдем сначала простым путем)».

Что сделано: стекло Android — Kyant0 `backdrop` 2.0.1 (Haze снят); макет — раунд 4 в `player-review/README.md`
(чёрная вспышка: новый свет ложится поверх старого, соседние фоны декодируются заранее; Richbox по центру
кружка; свой вопрос — справа, в акценте обложки, ходы разделены акцентной линией). Плеер в Android — версия
2.4.0 (13). **Решения мои, не владельца:** вариант web `.lg` остаётся запасным; на эмуляторе 120 fps не
измерить (программный GL) — плавность проверять на телефоне.

## 2026-11-15 — плеер телефона, второй круг правок (2.4.0 на телефоне)

Слова владельца (кратко):
- У play/pause на обложке после нажатия «нет эффекта стекла» и «нету вибрации, которая была раньше» —
  вернуть стекло и «небольшую вибрацию».
- «В режиме звука звук на паузе слишком тёмный фон… плей-пауза не должна влиять на фон звука»; закруглить
  края квадрата звука; «сделаем динамику для звука, как на компьютере… подсвечивать элемент звука, который
  сейчас активен, и двигать его по поверхности… используя уже готовый дизайн на Android»; фраза про звук —
  «обычным, без жирнения».
- Оранжевая фраза «похоже на…» сдвигает полосу и кнопки вниз: «она не нужна здесь, она не вписывается».
- Когда песня грузится, вместо паузы — загрузка.
- Прослушанные блоки полосы прогресса окрашивать: «за полоской видно, что блоки всё равно серые».
- Стекло «зашло», но «слегка уменьшил бы его прозрачность… совсем слегка» и перенёс бы на другие
  поверхности, в том числе «спросить» и «о песне» («ему не хватает стеклянности»); читаемость проверять
  на снимках.
- При сворачивании в мини-плеер в конце «обложка резко из мутной в чёткую» — ощущается подлог.
- Обложка тянется в плохом качестве, раньше была высокого: «поэтапно — сначала полегче, потом качественная».

Что сделано: стеклянная кнопка паузы над обложкой (свой источник стекла) и `HapticCue.Press`; спиннер при
загрузке; сторона «Звук» — без затемнения на паузе, скруглена, живая (`LiveStage` — порт web `StageScene`:
появление, свечение по уровню, сдвиг по панораме, кольца на вступлениях); фраза «похоже на» убрана;
прослушанные блоки — в акценте; тоны стекла: Chip и Clear плотнее, Deep менее размыт и светлее,
«Спросить» на стекле; обложка 256 → 1024 с проявлением; мягкая обложка тает в начале сворачивания.
**Решения мои:** «похоже на» убрано совсем (нигде больше не показывается); кольца и сдвиг выключены при
«уменьшении движения».

Позже в тот же день:
- «Можно сделать два состояния стекла»: для интерфейсов с текстом, где нужна читаемость, — то, что
  только что сделано, «чуть более матовое»; для кнопок и одиночных элементов, где читать нечего, —
  «обычное стекло», как было в очереди. «Сделать два стекла и выбирать в зависимости от предназначения».
- «Запиши в общие переиспользуемые компоненты обязательно два вида стекла» и то, что используется не
  только в плеере, — «как полоска или волна».

Что сделано: `GlassTone` — прозрачные `Chip`/`Clear` и матовые `Label`/`Deep`; очередь «Далее» —
матовое `Deep` с лёгким скримом. В библиотеку вынесены `SongLine` (+ `PlayClock`, `LitMoment`), волна
(`rememberWave`/`drawWave`), `ProgressiveImage`; у каждого карточка в «Витрине», у стекла — два образца рядом.
**Решение моё:** «Далее» — матовое (там читают названия), хотя раньше было прозрачным.

## 2026-11-15, третий круг 2.4

- «Значок плей в шаре liquid glass на обложке в плеере не по центру».
- В тексте песни межстрочный «немного уменьшим… не сильно», между абзацами оставить большим.
- «Посмотри, нельзя ли что-то оптимизировать, чтобы не жрало телефон? Без ущерба дизайну и эффектам».
- Факт о песне под альбомом «тупо обрезается… как его умещать, но так, чтобы элементы снизу не
  сжимались»; выбран вариант «шрифт ужимается». На Pixel 9 Pro «снизу плотновато». Длину фраз владелец
  ограничит при генерации на бэкенде; клиенту — «адаптивную длину под разные длины строк, но под супер
  длинные не заморачивайся».
- Главная: кнопка запуска «Моей волны» — из прозрачного liquid glass, «Микс» и её фон — тоже, «Альбом
  дня» — на матовое стекло, кнопки вайбов — попробовать на прозрачное.

Что сделано: ▶ без лишнего сдвига вправо; строки текста 9 → 7 dp, абзац по-прежнему ≈ 32 dp; позиция
проигрывания вынесена из UI-состояния (нет перекомпоновки плеера 4 раза в секунду), часы и полоска мини-плеера
рисуются без перекомпоновки; фраза ужимается 15 → 12 sp и занимает свободную высоту, геометрия измерена и
учитывает нелинейный крупный шрифт (обложка может сузиться до 95 % ради третьей строки); на главной крышка шара
— прозрачное стекло, чипы вайбов и «Микс» — прозрачное, панель «Моей волны» — матовое `Deep`, «Альбом дня» —
матовое `Deep`.
**Решения мои:** крышке шара оставлен перелив r1 вполовину (без него — плоский диск над однотонной палитрой);
у «Альбома дня» нет тени стекла (шов над мини-плеером); панель «Моей волны» матовая, раз в ней читают;
поиск остался непрозрачным (о нём речи не было).

## 2026-11-15, перелёт обложки

- «Нельзя ли всё-таки сделать, чтобы обложка напрямую перетекала из мини-плеера в большой плеер и наоборот?
  Сейчас она накладывается на старое, и старая размывается, а не целиком перетекает».

Что сделано: на стороне «Обложка» одна картинка проходит весь путь — обложка мини-плеера скрыта, пока плеер
на экране, обложка сцены не гаснет в конце и садится ровно на её место (цель мерится в покое, углы 10 → 8 dp
как видно на экране). **Решение моё:** на сторонах «Текст» и «Звук» оставлено растворение — там летит не
обложка, а слова или сцена звука, и мини-плеер должен показать обложку.

## 2026-11-15, тряска при сворачивании

- Видео: «баг нашел при сворачивании обложки альбома — ее трясет, и мутной становится».

Что сделано: смещение пальца при сворачивании считается по экрану, а не в координатах сцены, которая сама
едет (обратная связь давала прыжки через кадр); сцена рисуется поверх строк плеера — их гаснущий текст больше
не ложится пеленой на обложку.

## 2026-11-15, выбор строки и посадка обложки

- «Добавь эффект плавного убирания выбора строки в тексте песни (сейчас резко убирается)».
- «Для кнопки "спросить у ассистента" при выделенной текстовой строке добавь размытое стекло (не матовое) из компонента».
- «Когда обложка улетает из плеера в мини плеер, в самом конце она немного съезжает на миллиметр левее».

Что сделано: капсула и место под строкой складываются (капсула гаснет за 180 мс, место — за 300 мс), при
переходе на другую строку старое место складывается, пока раскрывается новое; капсула — прозрачное стекло
`Clear` над самими словами; мини-плеер больше не запоминает точку посадки, пока сжат нажатием, обложка в
нём режется так же, как на сцене (`Crop`).

## 2026-11-15 — артист и альбом телефона: HTML «Конверт»

Запрос владельца: HTML-макет редизайна страниц артиста и альбома для Android — «адаптируй [web] со здравым
смыслом… можно совершенно новые подходы», «проработали каждую мелочь… каждую кнопку», «красивым, но и
удобным… не перегруженным», «ключевые фичи надо как-то уместить, чтобы они не потерялись»; опора — главная и
плеер телефона, skill Apple Design, спека библиотеки компонентов.

Слова владельца по ходу:
- Сразу после фото и кнопок «Слушать» — **дискография по годам** и **«Ты и …»**; игра с фактами и «Чаще всего
  слушаю» могут стоять ниже.
- В сырых вариантах мешало: «как обычный список», мелкие обложка и фото, открытие альбома.
- Из трёх подходов выбран **«А · Конверт»**.
- «Давай собирай… Не все фичи определенно нужно тащить в мобильную версию, так что оцени, что действительно
  нужно (я думаю верхняя шапка + статистика и страна артиста + поток по артисту нужны, потом альбомы и
  таймлайн, и также какая-то геймификация нужна. По поводу квиза — вероятно, это перенесем на отдельную
  страницу на мобилке, в панели снизу как раз есть 4 вкладка с квизом, но это не сейчас делаем…)».
  **Квиз артиста на телефоне — вкладка «Игра», позже; на странице артиста геймификация — как часто слушал
  артиста и альбомы.**
- «Нужно на андроиде везде будет подвязать переходы со всех страниц на новую страницу альбома и артиста,
  причем страница альбома может открываться как из обложки, так и из названия альбома — и анимации
  соответственно бывают разные».
- «Если сделаешь анимации/дизайн элементы, которые можно переиспользовать в других экранах — сохраняй в
  общие компоненты (в витрину в APK можно не класть, если это не единственный источник компонентов)».
  **Правило «Витрины»:** общий компонент можно не класть в «Витрину», если у него есть другой источник
  (живой экран-потребитель); единственный источник — класть.
- «Не пиши план, начни выполнять HTML прям так» — для этого раунда HTML-макет вместо эскиза.

Что сделано: **предложение, не принятый экран.** Артист: кадр с фото (низ гаснет, не обрывается — и в светлой
теме), факты со страной и лавром, «Слушать» / «Поток артиста», «Ты и …» с уровнем и «Путём фаната», ось лет —
она же коллекция (обложки залиты по доле услышанного). Альбом: обложка садится в слот, лист раскрывается на
петле, тяга вниз ведёт закрытие. Входы «что коснулся, то и летит» (картинка → картинка, слово → слово; имя в
логотип — растворяется в нём). Новые общие компоненты-кандидаты: `Hinge`, `SourceFlight`, `PullToDismiss`,
`Credits`, `TrackRow` + EQ, `CoverStack`, `FlyInto`, `MorphButton`, `revealOnScroll`. Исходники и README —
`design/proposals/android-2026-11-15/artist-album-review/` (не закоммичены), открыть —
`http://100.65.53.57:8765/android-artist-album-review.html`.

## 2026-11-15 — артист и альбом телефона: Compose, APK 2.5.0

Слова владельца после HTML «Конверта» (семь пунктов): плавнее раскрытие кадра с фото; закрытие альбома —
синхронно; высота шапки — как у кнопки «Назад»; плавнее поворот «Пути фаната»; матовое стекло — там, где
читают, прозрачное «жидкое» — на ключевых кнопках; переход альбом → артист; дискография — выше блока
игры. «Я думаю, можешь сразу собирать АПК, а не править HTML» — **для этого экрана правки идут прямо в
Compose, без HTML.**

По ходу:
- «Меняйте кнопку старта исполнителя в шапке, а также в верхней части страницы исполнителя на какую-то
  более подходящую этому дизайну, потому что текущая синяя кнопка вообще не вписывается». **Сделано:** на
  фото — круглая кнопка из прозрачного стекла (`GlassPlayButton`) справа от фактов, в шапке —
  нейтральный диск (`HeadPlay`); под фото — одна кнопка «Поток артиста».
- «Убери в странице альбома упоминание числа песен и длительность альбома… Оставь только год, даже жанр не
  надо». **Правило: в шапке альбома на телефоне — только год.**
- «Нужно, чтобы прямо старый блок маленький переезжал в большой со всеми его границами» — про раскрытие
  блока в панель («Путь фаната», настройка «Моей волны»). **Правило: раскрытие из блока — сам блок
  растёт (container transform), а не новый поверх старого;** компонент — `MorphMenu(from = MorphFrom(…))`.
- На вопрос, перекрасить ли синюю «Слушать» на листе альбома: «Да, перекрась в стекло». **Сделано в 2.5.1:**
  капсула из прозрачного стекла с ▶ и словом (`GlassPlayButton` с подписью); синих кнопок на страницах
  артиста и альбома больше нет.


## 2026-11-26 — библиотека Android: брейншторм и HTML «с нуля»

Слова владельца:
- Черновик 14 ноября «вообще не зашёл»: перегружен (много кнопок и пилюль сверху), «анимации и переходы не те»,
  «криво адаптированный перенос web». Новый макет — **с нуля**; в рамках только страниц библиотеки (артист и
  альбом уже есть, плейлист — позже).
- Стили обложек: **выбор режима показа + щипок для масштаба плиток** «с анимацией и вибро». Колонок — 2 или 3:
  «4 колонки точно не мелко?» → отброшены (≈90 dp, подпись ниже 11 sp). «Щипок в строках нафиг, щипок только
  масштаб картинок альбомов меняет, а текст вместе с ними сам меняется в размере».
- «Для заслушанного до дыр не надо пластинку», «остальное как будто не надо выдумывать, вот как в web уже норм»:
  из состояний обложки — **только плёнка на непрослушанных**; её дизайн и распаковку на Android проверить
  отдельно, чтобы «не выглядело ущербно».
- Статистика входит в раунд. «Пластинку дня» на Android **не показывать** (дубль «Альбома дня» с главной).
- «Ачивки на телефоне наверное не надо. Отдельный раздел „не распечатаны“ тоже не нужен» — геймификация
  библиотеки на телефоне = плёнка.
- Шапка — вариант **А**: крупный заголовок, который сворачивается; «продумай чтобы было удобно для мобильного
  устройства (можно реально подсмотреть из apple приложений)».
- «Haptic не надо, гемморой» — долгое нажатие с меню (Haptic Touch) не делаем. «Вибрацию можно придумать свой
  паттерн… и положить в коллекцию паттернов вибраций приложения. А то штатные скучноватые и не сильно
  различаются».
- Процесс по-прежнему: сначала HTML-макет, проверка владельцем, потом Compose (для этого экрана — явная просьба).

Сделано: `design/proposals/android-2026-11-26/library-review/` (README там же), результат — вне git
(`/mnt/data/musix-snapshots/2026-11-26-android-library-review/`). **Предложение, не принятый экран.** Мои решения,
не владельца: вкладки поднимаются в строку заголовка, справа стеклянные «поиск» и «сортировка/вид»; «потянуть
вниз — поиск» с полем над клавиатурой; ползунок прокрутки с названием группы (в покое скрыт); двенадцать своих
паттернов вибрации (`HapticPattern`, примитивы `VibrationEffect.Composition`); упрощённые заглушки страниц альбома,
артиста и плейлиста только для входа и возврата.


## 2026-11-28 — библиотека Android, раунд 2 HTML

Слова владельца:
- «В сортировке по году, звучанию и букве не хватает небольшого отделения групп друг от друга и указания, какая
  это группа».
- «Анимация пинча и зума обложек немного некрасивая — когда отдаляешь или приближаешь, пальцами можно увести экран
  от обложек влево и вправо, а в Apple Фото не так».

Сделано в том же предложении: перед группой — тонкая линия, имя и число, в плитках и строках; щипок переделан:
плитки едут каждая по своей прямой между раскладками 2 и 3 колонок, вбок сетка не сдвигается, края заполнены.
**Решение моё:** в «Слушаю чаще» заголовков групп нет (это рейтинг, сетка сплошная); во время щипка заголовки
прячутся и проявляются на новой раскладке.


## 2026-11-28 — библиотека Android, раунд 3 HTML

Слова владельца:
- «При группировке (по году или по жанру) давать возможность сверху сразу быстро перейти к нужному жанру… когда у
  тебя 500 альбомов, хочется сразу быстро перейти к нужной группе… лаконично вписал некую возможность лёгкого и
  понятного перехода».
- «В стандартной группировке по частоте прослушивания… логику быстрого перехода к редкопрослушиваемым альбомам, и
  разграничение».
- «Добавить возможность изменения вкладок свайпом вправо-влево… с эффектным переходом в 3D, чтобы шапка… плавно
  передвигалась с „альбомы“ на „артисты“ при свайпе… не вызывающая прям, но и выглядело дорого-богато». Это
  заменяет моё решение раунда 1 «вкладки без свайпа».
- «Добавь вариант пинча всё-таки, когда 4 альбома в ряд… без названий и плотно (как в „Фото“ у Apple)». Это
  отменяет отказ от 4 колонок 26.11.

Сделано в том же предложении: полоска групп под вкладками; группы с границами и в «Слушаю чаще»; свайп вкладок
«Глубина» (поворот до 14° на дальнем краю, черта и шапка идут за пальцем); мозаика 4 в ряд третьим шагом щипка.
**Решения мои:** касание вкладки делает тот же поворот, что и свайп (вместо прежнего фокуса с размытием в
библиотеке); паттерн вибрации «Перелистнул» на посадке страницы; на графиках и стопке любимых свайп не включается.


## 2026-12-05 — «Спросить» в плеере Android: проявка ответа, разметка, карточки на местах

Слова владельца:
- «Сейчас текст появляется по словам, резко и сразу, в отличие от того, как это выглядит у чат-ботов фронтир
  моделей — слова появляются плавно и строки тоже как бы „разблюрриваются“, поэтому нет резкого ощущения
  появления слов».
- «В чате нет поддержки MD форматирования (жирный, курсив, цитата)». **Жирный в чате плеера теперь рисуется
  (полужирным)** — это отменяет для него правило 2026-10-02 «жирный — обычным текстом»; `Markdown` ассистента
  и поиска пока держит старое правило (параметр `bold`).
- «Что послушать дальше»: фрагменты песен в конце появлялись резко; «хотел бы, чтобы они появлялись там, где
  ИИ сказала в тексте (как бы в конце абзаца и разделяла абзацы)… LLM просить токен какой-то ставить».

Сделано (2.6.3 / 26): `StreamText` («Проявка ответа», `core/designsystem/content`, карточка в «Витрине»). Модель
пишет абзац на трек и метку `[[n]]` в его конце; сервер шлёт кадр `picks` (id треков) до слов, клиент берёт
обложки из своего зеркала библиотеки и ставит карточку на место метки, пока ответ ещё пишется. Треки без метки —
после текста, когда он проявился, по 60 мс друг за другом. **Решения мои, не владельца:** темп — не медленнее
42 знаков/с и не дальше ~0,45 с от модели; знак проявляется 420 мс (размытие 5 dp → резкость, API 31+; ниже —
только прозрачность); новая строка поднимается на 5 dp; карточка — плашка на матовом стекле шита, обложка
проявляется (`Cover(develop)`), «следующим» — галочка с «впрыгиванием» и `HapticCue.Confirm`, играющий трек
показывает эквалайзер. Поле ввода разворачивается в «Спросить ещё…», когда ответ проявился целиком; «стоп» в это
время показывает остаток сразу.

**Обсуждение рекомендаций «Что послушать после?» (2026-12-05, пока не внедряем):**
- Песни из текущей очереди допустимы, но не все — только если рекомендательная оценка действительно очень высокая.
- Подбор **не по смыслу текста**, только по звуку / семплам / общим продюсерам / приглашённым артистам (фитам). «Забытая находка» и «поворот настроения» не нужны.
- Причину «почему» передавать модели аккуратно, чтобы она не повторяла её прямым текстом в каждом абзаце.
- Вариативность при повторном вопросе — нужна.

## 2026-12-05 — ассистент Android «Точки»: Thinking Orbs, Border Beam, быстрые действия (2.7.0)

Слова владельца:
- Полный отказ от «Хрусталя» на экране ассистента в пользу **Thinking Orbs** (вариант Б, без полупрозрачного цветного круга-подложки — раскрашиваются сами точки под тип запроса).
- Поисковую строку (поле ввода) — перевести на **liquid glass** (Kyant `Deep`) с **Border Beam** при фокусе/работе и поставить **ближе к ассистенту** (после 3 быстрых плиток, перед колодой из 5 карточек), чтобы сразу было понятно, что ему можно задать вопрос.
- Кнопку «стоп» не выносить отдельно над полем — встроить внутрь правой части самого поля ввода.
- Кнопки истории запросов и сброса ответа — аккуратный **liquid glass** (`Chip`, без явных граней и рамок, как инструменты в шапке библиотеки).
- Если у слушателя нет активной или недавно игравшей песни — 3 быстрые плитки автоматически меняются на не привязанные к треку («Настроение», «Хиты топ-артиста», «По строчке»).
- Колода из 5 разных по раскладке карточек («Откуда название», «Юбилей», «Гость на фитах», «Строчка-крючок», «Что зашито в битах»); «Рекорд» и отдельную карточку продюсера убрать (продюсер стал быстрой плиткой «К песне»). Проверить размеры шрифтов и отступы, чтобы текст не налезал.
- Голосовой ввод — нет. Все типы ответов (плейлист, по звуку, по тексту, ответ с «Копнуть глубже») — плавные, через `StreamText`, `TrackRow`, `GlassPlayButton`, `MosaicCover`.

Сделано (2.7.0 / 27): `DotOrb` (порт движка `thinking-orbs` 0.3.2, MIT, `core/designsystem/motion`), `BorderBeam` (`core/designsystem/surface`), паттерн `HapticPattern.Absorb`; `PlayerState.hasActiveSong()` (активна или на паузе ≤ 30 мин после воспроизведения); `AssistantTurns.home()` + `sampleHooks()` + `hint` для быстрых путей + `StreamTail`; переписан `feature/assistant` (`AssistantModel`, `AssistantDeck`, `AssistantAnswers`, `AssistantScreen`), удалены старые `AiOrb.kt` и `AssistantCards.kt`.

## 2026-12-15 — нижний Liquid Glass монолит навигации и мини-плеера Android

Слова владельца:
- Сайдбар снизу — парящий **Liquid Glass** монолит: общий корпус из слегка матового стекла **`GlassTone.Deep`**, песня лежит прямо на нём **без вложенного блока-рамки вокруг плеера**, а по нижней дорожке выбора режимов ездит настоящий компонент **`liquidGlass` (`GlassTone.Chip`)** на двух пружинах `FluidHighlight`.
- Подписи под иконками убрать, чтобы сделать сайдбар максимально тонким и эстетичным.
- Режим **«Игра»** (`QuizDest`) убрать из выбора вкладок, но сам экран и маршрут в приложении оставить для будущего рефакторинга.
- Новые иконки 3 вкладок: **Главная** — 5 штрихов логотипа `MusiX`; **Ассистент** — живой 3D-шар с вращением (`DotOrbState.Searching`) + переход в 3D-орбиты (`Working`), когда ИИ думает в фоне (и индикатор готовности, чтобы понять, когда можно вернуться на вкладку), без лишнего расхода батареи в покое; **Фонотека** — конверт пластинки + выезжающий виниловый диск.
- Мини-плеер всегда остаётся активным на экранах (с кнопками `Play/Pause` и `Next`, лучом прогресса, без цифр оставшегося времени песни), сохраняя перелёт обложки `CoverFlight` в мини-плеер и бесшовное раскрытие свайпом вверх `PlayerFold` в полный плеер.
- При скролле вниз на прокручиваемых экранах нижняя навигационная дорожка плавно убирается внутрь монолита (освобождая площадь экрана), при движении чуть вверх — возвращается; на Главной всегда открыта.

Сделано: `BottomMonolith` (`app/ui/BottomTabBar.kt`), `MiniPlayerMonolithCore` (`feature/player/MiniPlayer.kt`), оболочка `GlassScene` + `LocalBottomChromeHeight` + `NestedScrollConnection` + presence-gated `DotOrb` в `MusixApp.kt`, фоновый статус `busy`/`completedSeq` в `AssistantTurns.kt`, иконка винила в `MusixIcons.Library`.

## 2026-12-26 — библиотека Android: полка под настроение, имена разделов вместо вкладок, «История»

Слова владельца:
- «Не запоминается последняя „плотность“ альбомов, артистов после пинча» — вид стены хранится на устройстве.
- «Я бы хотел, чтобы была персонализированная подборка альбомов там (как альбом дня, только под конкретный вайб)… которая бы раз
  в несколько часов обновлялась, или когда вайб поменялся», с полезными сообщениями от LLM.
- «Переиспользуй компоненты обязательно из витрины на андроиде, не делай с нуля то, что уже было».
- «Два ряда вкладок рядом слишком плотно и некрасиво»; «открыл же вкладку библиотеки, но сама библиотека почти не видна внизу».
- История: группы по времени и пять последних песен, остальное под спойлером — «хорошая тактика», но «более воздушной, в стиле
  приложения», плавающая шапка дня в стиле liquid glass.
- Погода: «если весь день дождь, то в спокойном или грустном альбоме подчеркнуть, что подойдёт под дождь за окном».
- «Убери кнопку плей у предлагаемых альбомов в библиотеке — достаточно только кнопки из самого альбома».
- Макет принят 26.12: «Да, переносим».

Сделано: `LargeTitleHeader` — имена разделов и есть крупный заголовок; `WallLine` — заголовок группы, который прилипает стеклянной
капсулой и раскрывает список групп (вместо `QuickJumpChips`), сортировка у него справа; `ShelfView` над стеной альбомов; страница
`HistoryScreen`. Полка не меняется, пока на неё смотрят (`ShelfVisits`); просмотренная складывается в строку со следующего захода;
о новой говорит точка на значке библиотеки. **Решения мои, не владельца:** складывать после открытия альбома или просмотра всех
обложек; новая полка может встать на место старой в первые 4 с захода; смена сортировки оставляет стену под её заголовком;
«ещё раз» в истории играет заход без повторов.

### 2026-12-30 — Android, первый вход и добавление музыки

Владелец отклонил вариант со старой фиолетовой палитрой и цветными карточками.
Для первого запуска выбрал образец библиотеки. «Вход» и «Регистрация» переключаются
крупными заголовками, поля стоят на фоне страницы, основное действие — стеклянная
кнопка со стрелкой. Источники музыки и очередь — открытые списки. Использовать
существующие компоненты приложения, стекло и тактильный отклик дозировать.

## 2026-12-30 — ассистент Android: страница под момент, «Игра дня»

Слова владельца, три раунда макета:
- «Мне нравится большой шар — он красивый и приятный. Я бы оставил его размер таким же». Главное, «чтобы это было очевидно и понятно,
  что ещё контент есть».
- Ничего о песне, которая играет сейчас, и никакого поиска по строчке на этой вкладке. Привязка ко времени суток и погоде.
- Погода физическая: снег лежит на поле и шаре, не пропадает на глазах, высота ограничена, его можно смахнуть с инерцией. Это же
  хочется и на сайте.
- Шар один и переезжает из состояния в состояние, а не гаснет и появляется.
- Переходы без растянутых плиток и без перелёта: «над переходами в андроид апк точно надо будет поработать».
- Чёрные контуры в светлой теме не годятся; плитки должны быть видны и в ней.
- «Спросить ещё» только после своего вопроса или плейлиста. Убрать «ещё 12, 58 минут, всего N», кнопки меньше, содержимое в одной
  строке с «назад».
- История хранит ответы: открытый оттуда ответ «из памяти подтянулся».
- «Из твоей музыки» — знания, без рекомендаций и без продюсеров.
- Игра: без малоизвестных вопросов про фильмы, вопрос о сэмпле без звука, награда только серия дней и счёт.
- Готовому запросу нужен этап обдумывания: «там всегда есть процесс обработки какой-то».
- Песни в ответе появляются одинаково, а не «первые 5 штук выскакивают, а остальные сразу уже есть».
- Принято 30.12: «бери вариант А».

Решения владельца в вопросах: фразу под готовым запросом пишет сервер по заготовкам, без модели; вопросы игры из фактов
готовятся понемногу ночью в запас.

Сделано: `feature/assistant` (`Room.kt` держит оба перехода двумя числами), `feature/quiz` («Игра дня»), в «Витрине» — погода, кольцо и
дуга из точек, колода, линейка, резинка страницы, матовая плитка, свет неба, стеклянное действие, поле запроса, столбики серии.
**Решения мои, не владельца:** шар думает не меньше секунды; карточка статистики появляется, если ждать дольше 0,9 с; отрывок играет
свой плеер, музыка на это время встаёт на паузу и потом продолжается; в истории последние 500 ответов.

## 2026-12-31 — снег и дождь на главной сайта

Макет — копия главной с физикой погоды из ассистента Android. Принят с первого раза: «Давай внедрять в прод».

**Решения мои, не владельца (были названы перед одобрением):** погода идёт за текстом и бледнеет рядом со словами, капли больше не
разбиваются о заголовок; в светлой теме падающие снежинки голубоватые без обводки, лежащий снег белый; шар тёплый, снежинки его огибают.

## 2026-12-31 — Android: ничего не появляется резко

Слова владельца:
- «Ничего не должно появляться резко»: либо плавно, либо загружено заранее. На главной элементы вставали не по порядку.
- Кнопка библиотеки в шапке главной не нужна: библиотека — вкладка внизу.
- Поиск у нового аккаунта ничего не предлагает, пока нет статистики.
- Настройки волны зашиты в приложение; панель не должна заходить под плеер и вкладки. Хочется «физически активный» переключатель:
  виброотклик, перетаскивание, инерция.
- Вкладка ассистента не должна грузиться 3–4 секунды при открытии.
- Фон карточки альбома делать из уже загруженной обложки, размытой.

Сделано: `Arriving` на главной (заглушки держат места, блоки приходят сверху вниз), `CoverField` (поле альбома из обложки, на которую
нажали), `AssistantWarmup` (страница ассистента и её картинки готовятся в фоне), нижний отступ `MorphMenu` по
`LocalBottomChromeHeight`, кольцо «Моей волны» (`WaveRing`, `WaveRingLayer`; макет — `design/reference/home-wave/`).

Кольцо, слова владельца за три раунда макета:
- «Весь остальной интерфейс главной не исчезал, а прям вокруг кнопки появлялось кольцо». Выход — и тапом в пустоту. «Сбросить» не нужно.
- «Понравилась физичность кольца, инерция». Вращение, вибрация и раскрытие — из второго раунда: названия едут вместе с кольцом к окошку.
- Два кольца — «неудобно и сложно понять сразу, что делать».
- Подложка кольца — спокойная, без свечения и бликов.
- Настроения «более воздушные и без яркого цвета тупо на ней»; капли, летящие в шар, «выглядят дёшево, и не очень понятно, что активно».
- Принято: «Берём волну, но при переключении не делай, чтобы кнопка плея тряслась».

**Решения мои, не владельца:** «есть статистика» — от 10 прослушиваний; заглушки видны, если ждать дольше 180 мс; страница ассистента
считается свежей 30 минут; на низком экране кольцо занимает место соседних блоков; цвета шара от выбора волны не меняются.

## 2026-12-31 — Android: библиотека и плеер без рывков

Слова владельца:
- Обложки подборки над альбомами «прозрачные» при первом заходе и мерцают по краям; при разворачивании полки дёргаются в конце.
  После «обновить подборку» пять секунд ничего не происходит — сразу показывать, что обложки меняются.
- «Надо в плеере причесать все такие моменты до идеала»: обложки очереди появляются резко; пока подбираются следующие песни — не
  пустота, а анимация загрузки **без текста**.
- Свайп, открывающий поиск в библиотеке, убрать. В истории справа — время прослушивания. «Необычность» не обрезать.
- «О песне»: факты оставить как есть; «Что значит название» убрать, это есть в ассистенте; низ показать вариантами — с картинками
  продюсеров и семплов, «чтобы и не перегружено было, но и не бесполезно».
- Плейлисты и страница плейлиста — в дизайн-код: легко, понятно, без лишних кнопок.

Сделано: стопка обложек входит непрозрачной (гаснет и появляется только целиком), сворачивается теми же обложками; `CoverWait`,
`SteadyImage`, `StackGather` в библиотеке компонентов; места под песни в «Далее», пока идёт подбор; время в истории; один семпл —
одна строка (`knowledge/twins.py`). Плейлисты и низ «О песне» — макет, ждёт выбора владельца.

**Решения мои, не владельца:** время в истории — когда песня началась в последний раз, «×2» ушло под название; три подписи шкал
«Звука» одного размера и уменьшаются вместе; демо самой песни больше не считается её семплом.

Низ «О песне», слова владельца о первом макете (31.12, «Ряды», «Фразой», «Стопка»):
- Вкладки «Стопки» «не к месту». В «Рядах» нравится, что песни продюсера открываются под спойлером и свёрнутыми почти не занимают
  места; но когда данных много, «приходится листать». Во «Фразе» шрифт большой и скомпоновано хаотично. Объединить первое и второе.
- Жанр и год убрать совсем. Нет сведений — в шторке только факты, и высота по ним.
- Шторка в макете должна быть настоящей высоты (по содержимому, не выше 74 % экрана), а не на весь экран.
- Выбраны «Группы» (31.12): раскрытая группа не меняет размер шторки и не требует прокрутки. Остальные строки уезжают вверх и вниз,
  её песни занимают их место; закрыл — всё возвращается (OpenInPlace в плеере; понадобится второму экрану — в «Витрину»).

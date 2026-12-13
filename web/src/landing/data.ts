export type FactCard = { k: string; t: string; a: string; f: string };

export const coverUrl = (k: string) => `/landing/${k}.webp`;
export const bgUrl = (k: string) => `/landing/${k}-bg.webp`;

export const PALETTES: Record<string, [[number, number, number], [number, number, number], [number, number, number]]> = {
  queen:     [[0.46, 0.51, 0.78], [0.29, 0.28, 0.44], [0.08, 0.08, 0.13]],
  fleetwood: [[0.76, 0.71, 0.48], [0.42, 0.36, 0.24], [0.09, 0.08, 0.07]],
  weeknd:    [[0.75, 0.50, 0.28], [0.42, 0.17, 0.15], [0.07, 0.07, 0.10]],
  mj:        [[0.71, 0.44, 0.29], [0.38, 0.17, 0.18], [0.08, 0.07, 0.09]],
  billie:    [[0.65, 0.54, 0.49], [0.18, 0.30, 0.35], [0.07, 0.08, 0.10]],
  daft:      [[0.72, 0.46, 0.34], [0.36, 0.18, 0.22], [0.07, 0.07, 0.10]],
};

export const HERO_CARDS: FactCard[] = [
  { k: "queen", t: "Bohemian Rhapsody", a: "Queen", f: "Чуть не вышла «Монгольская рапсодия»: в черновике Фредди зачеркнул Mongolian и вписал Bohemian." },
  { k: "fleetwood", t: "Dreams", a: "Fleetwood Mac", f: "Единственный №1 Fleetwood Mac в США. Через 43 года её вернул в чарты парень на скейте с клюквенным соком." },
  { k: "weeknd", t: "Blinding Lights", a: "The Weeknd", f: "The Weeknd пишется без «e», потому что имя The Weekend уже было у канадской группы." },
  { k: "mj", t: "Thriller", a: "Michael Jackson", f: "Волчий вой в Thriller — это сам Майкл Джексон. Собака звукорежиссёра за целую ночь так и не завыла." },
  { k: "billie", t: "bad guy", a: "Billie Eilish", f: "В 18 лет Билли Айлиш за один вечер забрала все четыре главные «Грэмми». Так рано не успевал никто." },
];

export const FACT_SETS: FactCard[][] = [
  [
    { k: "linkin", t: "In the End", a: "Linkin Park", f: "Linkin Park — это парк Линкольна в Санта-Монике. Букву поменяли, чтобы купить свободный домен." },
    { k: "metallica", t: "Nothing Else Matters", a: "Metallica", f: "Вступление Хэтфилд сыграл на открытых струнах одной рукой — другой держал трубку с девушкой." },
    { k: "ed", t: "Shape of You", a: "Ed Sheeran", f: "Эд Ширан писал её для Рианны. Лейбл уговорил оставить себе — вышли первые 3 млрд стримов на Spotify." },
    { k: "lorde", t: "Royals", a: "Lorde", f: "Royals — не про королей: Лорд увидела это слово на форме бейсболиста в старом номере National Geographic." },
  ],
  [
    { k: "gaga", t: "Bad Romance", a: "Lady Gaga", f: "Леди Гагу назвала автозамена: продюсер набирал ей «Radio Ga Ga», а телефон поправил на Lady." },
    { k: "coldplay", t: "Yellow", a: "Coldplay", f: "Почему Yellow? Крис Мартин искал слово, огляделся в студии и увидел справочник «Жёлтые страницы»." },
    { k: "police", t: "Every Breath You Take", a: "The Police", f: "Every Breath You Take Стинг начал писать за столом Яна Флеминга, в поместье, где родился Джеймс Бонд." },
    { k: "rihanna", t: "Umbrella", a: "Rihanna", f: "Бит Umbrella собирается из стандартной петли GarageBand, а саму песню писали для Бритни Спирс." },
  ],
  [
    { k: "mj_smooth", t: "Smooth Criminal", a: "Michael Jackson", f: "Стук в начале Smooth Criminal — настоящее сердце Майкла Джексона. Пульс у хита буквальный." },
    { k: "jamiro_vi", t: "Virtual Insanity", a: "Jamiroquai", f: "В клипе Virtual Insanity пол не движется. Двигались стены, а мебель катали люди за кадром. Никакой графики." },
    { k: "queen", t: "We Will Rock You", a: "Queen", f: "В We Will Rock You нет барабанов: Queen топали по деревянному подиуму студии и размножали звук эхом." },
    { k: "radiohead", t: "Fitter Happier", a: "Radiohead", f: "Fitter Happier на OK Computer читает не человек, а Fred — стандартный голос из программы SimpleText на Mac." },
  ],
  [
    { k: "eminem", t: "Godzilla", a: "Eminem", f: "В Godzilla Eminem выдаёт 224 слова за 31 секунду. Попробуйте хотя бы прочитать их вслух." },
    { k: "adele", t: "Hello", a: "Adele", f: "Hello — первая песня, которую за неделю купили больше миллиона раз. Adele просто сказала «привет»." },
    { k: "post", t: "Sunflower", a: "Post Malone & Swae Lee", f: "Песня из «Человека-паука» стала первой с двойным бриллиантом в США: 20 миллионов проданных единиц." },
    { k: "spice", t: "Wannabe", a: "Spice Girls", f: "Wannabe узнают в среднем за 2,3 секунды — по исследованию 2014 года, это самая узнаваемая поп-песня за 60 лет." },
  ],
  [
    { k: "sia", t: "Cheap Thrills", a: "Sia", f: "Cheap Thrills писали для Рианны, но её команда отказалась. Sia спела сама и взяла свой первый №1 в Hot 100." },
    { k: "rammstein", t: "Du hast", a: "Rammstein", f: "Rammstein начинали как Rammstein-Flugschau — в память о катастрофе на авиашоу в Рамштайне в 1988 году." },
    { k: "kanye", t: "Power", a: "Kanye West", f: "В основе Power — семпл King Crimson, а на запись трека, по словам Канье, ушло 5 000 человеко-часов." },
    { k: "mj", t: "Billie Jean", a: "Michael Jackson", f: "Billie Jean Майкл спел с первого дубля, а подпевки — через картонную трубу почти в два метра." },
  ],
];

export const KNOWN_DECK: [string, string, string][] = [
  ["mj", "Billie Jean", "Michael Jackson"],
  ["daft", "Get Lucky", "Daft Punk"],
  ["fleetwood", "Dreams", "Fleetwood Mac"],
  ["weeknd", "Blinding Lights", "The Weeknd"],
  ["queen", "Bohemian Rhapsody", "Queen"],
  ["linkin", "In the End", "Linkin Park"],
  ["eagles", "Hotel California", "Eagles"],
];

export const NEW_DECK: [string, string, string][] = [
  ["foals", "Exits", "Foals"],
  ["royal", "Million and One", "Royal Blood"],
  ["jungle", "All of the Time", "Jungle"],
  ["tdcc", "Something Good Can Work", "Two Door Cinema Club"],
  ["nbt", "Futureproof", "Nothing But Thieves"],
  ["tove", "Grapefruit", "Tove Lo"],
  ["jamiro", "Talullah", "Jamiroquai"],
];

export const DIAL_ORDER = [3, 1, 5, 0, 6, 2, 4];

export const AI_ASKS = [
  {
    q: "что-нибудь для ночной поездки по пустому городу",
    a: "Неон, пустые проспекты и бас, который качает машину. Вот с чего я бы начал:",
    p: [
      ["weeknd", "Blinding Lights", "The Weeknd"],
      ["tame", "The Less I Know the Better", "Tame Impala"],
      ["am", "Do I Wanna Know?", "Arctic Monkeys"],
    ],
  },
  {
    q: "та песня, где «I tried so hard and got so far»",
    a: "Это Linkin Park, «In the End», 2000. Кстати, Linkin — это парк Линкольна: букву поменяли, чтобы купить свободный домен.",
    p: [["linkin", "In the End", "Linkin Park · Hybrid Theory"]],
  },
  {
    q: "гитары погромче, чтобы проснуться",
    a: "Утро с рифов — проверенный способ. Три трека, после которых кофе уже не нужен:",
    p: [
      ["royal", "Million and One", "Royal Blood"],
      ["nbt", "Futureproof", "Nothing But Thieves"],
      ["foals", "Exits", "Foals"],
    ],
  },
];

export const WALL_KEYS = [
  "queen", "mj", "toto", "billie", "weeknd", "daft", "fleetwood", "am", "gorillaz", "kanye",
  "tame", "sabrina", "aha", "linkin", "lana", "dua", "lorde", "eagles", "foals", "royal",
  "jungle", "tdcc", "nbt", "tove", "jamiro", "alphaville", "rhcp", "harry", "metallica", "ed",
  "gaga", "coldplay", "police", "rihanna", "mj_smooth", "jamiro_vi", "radiohead", "eminem", "adele", "post",
  "spice", "sia", "rammstein",
];

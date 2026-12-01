# TorrServer в MediaHub — архитектура и план

Дата: 2026-12-01
Статус: проект; код приложения пока не менялся

## 1. Коротко

Для MediaHub правильнее не запускать торрент-движок внутри приложения, а работать с TorrServer по HTTP. Приложение уже умеет HTTP, ExoPlayer и хранение настроек; не хватает клиента API, экрана торрентов и передачи выбранного файла в плеер.

Выбранная схема — TorrServer на Raspberry Pi в той же LAN:

```
Raspberry Pi                                  Проектор
TorrServer :8090   <──HTTP-поток──   MediaHub: UI + ExoPlayer
  ├─ база торрентов                     (ничего не качает)
  ├─ BitTorrent-клиент
  └─ кэш/диск
```

Ключевой момент: **проектор не качает торренты сам**. Magnet-ссылка уходит на Raspberry Pi, Pi добавляет торрент, скачивает данные и отдаёт готовый HTTP-поток. Проектор только получает `/play/{hash}/{id}` и декодирует видео. Поэтому на проекторе не нужен ни торрент-движок, ни foreground service, ни 64-МБ бинарник, ни свободное место под раздачи.

Это лучший вариант для данного проектора: Android 9, armeabi-v7a, 2 ГБ ОЗУ и 16 ГБ eMMC. Вся тяжёлая работа (пиры, DHT, кэш, диск) остаётся на Pi.

Варианты для сравнения:

| Вариант | Где работает | Плюсы | Минусы |
|---|---|---|---|
| A. Raspberry Pi / ПК / NAS | отдельная машина в LAN | не грузит проектор, нормальная память и диск, не нужен foreground service | нужна включённая машина |
| B. TorrServe на проекторе | отдельное приложение | всё на одном устройстве, у TorrServe уже есть свой foreground service и автозапуск | +10 МБ APK и отдельная настройка |
| C. Бинарник внутри MediaHub | процесс из APK | один APK | +64 МБ, GPL-3.0, управление процессом, риск нехватки ОЗУ |

Для выбранной схемы нужен только вариант A. B и C остаются как резерв, если Pi выключен или его нет рядом.

### 1.1. Что делает Pi, а что проектор

| Шаг | Raspberry Pi | MediaHub на проекторе |
|---|---|---|
| Добавить magnet | принимает `POST /torrents {"action":"add"}` и хранит запись в своей базе | может отправить magnet, но удобнее добавить с телефона через веб-интерфейс Pi |
| Получить метаданные | качает .torrent-метаданные, находит файлы, подключает пиров | опрашивает `get(hash)` и показывает статус |
| Скачать видео | качает куски в кэш/на диск, отдаёт по HTTP с Range | не качает; ExoPlayer читает поток и буферизует |
| Перемотка | отдаёт `206 Partial Content` на Range-запрос | ExoPlayer сам шлёт Range |
| Хранить список | база TorrServer (`save_to_db: true`) | показывает `list`; своего списка торрентов не ведёт |
| Выключить | может работать 24/7 | закрыл плеер — поток закрылся, Pi может раздавать дальше |

Важно: «хранить magnet-ссылки» в TorrServer — это записи в его базе, а не отдельный текстовый список. При `save_to_db: true` запись остаётся после перезапуска Pi. Если нужен именно полный файл на диске (офлайн-библиотека), это отдельная настройка `UseDisk` + USB SSD, а не просто хранение magnet.

## 2. Что реально умеет API

Проверено по исходникам TorrServer (MatriX.152), а не только по описанию.

### 2.1. Управление торрентами

Все действия — `POST /torrents` с JSON. Это не GET-эндпоинт.

```http
POST /torrents
Content-Type: application/json

{"action":"add","link":"magnet:?xt=urn:btih:...","save_to_db":true}
```

| action | Обязательные поля | Что делает | Ответ |
|---|---|---|---|
| `add` | `link` | добавляет magnet, hash или ссылку на .torrent | `TorrentStatus`, сразу, метаданные могут быть ещё не получены |
| `get` | `hash` | статус одного торрента | `TorrentStatus` или 404 |
| `list` | — | все торренты: активные + из базы | массив `TorrentStatus` |
| `set` | `hash` | меняет title/poster/category/data | 200 |
| `drop` | `hash` | останавливает раздачу, но оставляет запись в базе | 200 |
| `rem` | `hash` | удаляет из памяти, базы и дискового кэша | 200 |
| `wipe` | — | удаляет все торренты | 200 |

`save_to_db: true` сохраняет торрент после получения метаданных. Без этого он живёт только в памяти и исчезнет после перезапуска сервера.

### 2.2. Статус и готовность

У `TorrentStatus` важны поля:

| Поле | Смысл |
|---|---|
| `hash` | info hash в hex; используется в `/play` |
| `title` | название |
| `stat` | 0 added, 1 getting info, 2 preload, 3 working, 4 closed, 5 in DB |
| `stat_string` | текстовое состояние |
| `torrent_size` | полный размер |
| `loaded_size` | сколько уже загружено |
| `download_speed` | байт/с |
| `total_peers`, `connected_seeders` | пиры и сиды |
| `file_stats[]` | файлы: `id` (с 1), `path`, `length` |

Метаданные готовы, когда `file_stats` непустой, а `stat` равен 2 или 3. Записи из базы (`stat = 5`) не содержат `file_stats`, пока сервер не загрузит метаданные. `get` для такой записи запускает загрузку асинхронно, поэтому нужно опрашивать `get`, пока файлы не появятся.

В API нет `waitForReady()`. Это обёртка клиента, а не серверный метод. Правильная логика:

```
add -> получить hash
  -> повторять get(hash) раз в 1-2 с
  -> file_stats непустой и stat 2/3 -> готово
  -> stat 4 -> ошибка
  -> прошло 90 с -> ошибка «нет метаданных / нет сидов»
```

Опционально можно вызвать `GET /stream?link={hash}&index={id}&preload`, чтобы сервер начал качать первые и последние 8 МБ. Это ускоряет старт, но не является обязательным: `/play` сам запускает чтение и буферизацию.

### 2.3. Воспроизведение

После добавления и получения метаданных:

```http
GET /play/{hash}/{fileId}
```

`fileId` — `file_stats[].id`, а не индекс массива. Для однофайлового торрента сервер сам подставляет файл, но в URL всё равно нужен непустой id (можно `1`).

Альтернатива «одним запросом»:

```http
GET /stream?link={magnet}&index={fileId}&play
```

Этот вариант сам добавляет торрент и ждёт метаданные, но для плеера он хуже: magnet длинный, а при каждом seek ExoPlayer снова обращается к тому же URL. Лучше сначала `add` + `get`, затем стабильный `/play/{hash}/{id}`.

Range-запросы поддерживаются: сервер отдаёт файл через `http.ServeContent`, поэтому ExoPlayer получает `206 Partial Content` и может перематывать. Проверка:

```powershell
curl.exe -s -D - -o NUL -H "Range: bytes=0-1023" http://127.0.0.1:8090/play/HASH/1
```

Ожидается `206` и `Content-Range`.

### 2.4. Служебные запросы

| Запрос | Назначение |
|---|---|
| `GET /echo` | проверка живости, возвращает версию TorrServer |
| `POST /torrent/upload` | загрузка .torrent (multipart, поле `file`) |
| `POST /settings` | настройки сервера (`get`/`set`/`def`) |
| `GET /subs/{hash}/{id}` | внешние субтитры, если есть |

Если включён `--httpauth`, все API-запросы и `/play` требуют `Authorization: Basic ...`. Для `/play` этот заголовок должен передавать уже ExoPlayer, а не только OkHttp-клиент.

## 3. Архитектура MediaHub

### 3.1. Новые классы

```
data/TorrServerClient.kt   — OkHttp + org.json, все запросы к серверу
data/TorrentModels.kt      — TorrentInfo, TorrentFile, маппинг stat
ui/TorrentsFragment.kt     — экран «Торренты»: добавление, список, статусы
ui/TorrentAdapter.kt       — строка списка
ui/TorrentFilesDialog.kt   — выбор файла для многофайлового торрента
```

Новые layout:

```
res/layout/fragment_torrents.xml
res/layout/item_torrent.xml
res/layout/dialog_torrent_files.xml
res/layout/item_torrent_file.xml
res/drawable/ic_torrent.xml
```

Изменения в существующих файлах:

| Файл | Что меняется |
|---|---|
| `MainActivity.kt` | новая вкладка «Торренты» |
| `activity_main.xml` | `tabTorrents` |
| `Prefs.kt` | URL, логин, пароль, флаг локального сервера |
| `PlayerActivity.kt` | необязательный `Authorization`, таймауты, понятные ошибки |
| `strings.xml` | тексты раздела |
| `AndroidManifest.xml` | только если включаем встроенный сервер |

Зависимости не нужны: OkHttp, coroutines и `org.json` уже есть. Retrofit добавлять не нужно, запросов мало.

### 3.2. Модель

```kotlin
data class TorrentFile(
    val id: Int,
    val path: String,
    val length: Long
) {
    val name: String get() = path.substringAfterLast('/')
    val isVideo: Boolean get() = name.endsWith(".mkv", true) || ...
}

data class TorrentInfo(
    val hash: String,
    val title: String,
    val stat: Int,
    val size: Long,
    val loadedSize: Long,
    val downloadSpeed: Long,
    val totalPeers: Int,
    val connectedSeeders: Int,
    val files: List<TorrentFile>
)
```

Парсинг — `JSONObject`, как в `Prefs.kt`. Поле `file_stats` может отсутствовать; это нормально для записи из базы.

### 3.3. Клиент

```kotlin
class TorrServerClient(baseUrl: String, authHeader: String?) {

    suspend fun echo(): String
    suspend fun add(link: String): TorrentInfo
    suspend fun list(): List<TorrentInfo>
    suspend fun get(hash: String): TorrentInfo?
    suspend fun drop(hash: String)
    suspend fun remove(hash: String)

    fun playUrl(hash: String, fileId: Int): String
    suspend fun awaitMetadata(hash: String, timeoutMs: Long = 90_000): TorrentInfo
}
```

Детали:

- URL нормализуется: убрать `/` в конце, добавить `http://`, если схема не указана.
- `playUrl` собирается строкой: `"$baseUrl/play/$hash/$fileId"`; hash — hex, id — число, экранирование не нужно.
- Для API-запросов `OkHttpClient` с `connectTimeout = 15s`, `readTimeout = 30s`. Для `/play` таймауты задаются в `PlayerActivity`, а не здесь.
- Ошибки: читать тело ответа, у TorrServer ошибки в виде `{"error":"..."}`. 401 — неверный логин/пароль. 404 в `get` — `null`.
- Basic auth: `Base64.encodeToString("$user:$pass".toByteArray(), Base64.NO_WRAP)`; заголовок добавляется ко всем запросам, включая `/echo`.
- Не логировать magnet, логин и пароль.

`awaitMetadata`:

```kotlin
var delayMs = 500L
while (elapsed < timeoutMs) {
    val info = get(hash)
    if (info != null && info.files.isNotEmpty() && info.stat in 2..3) return info
    if (info != null && info.stat == 4) throw IOException("Торрент закрыт")
    delay(delayMs)
    delayMs = (delayMs * 2).coerceAtMost(3000)
}
throw IOException("Метаданные не получены")
```

Не нужно держать один долгий HTTP-запрос: каждый `get` короткий, UI остаётся отзывчивым.

## 4. Потоки

### 4.1. Добавление magnet

1. Пользователь вставляет magnet в `TorrentsFragment`.
2. `add(link)` → `POST /torrents {"action":"add","link":...,"save_to_db":true}`.
3. Ответ сразу содержит `hash` и, возможно, `stat = 1`.
4. Строка появляется в списке со статусом «Получение метаданных…».
5. Фоновый `awaitMetadata(hash)` опрашивает `get`.
6. Когда файлы появились — статус «Готов», обновить строку.
7. По нажатию на строку:
   - один видеофайл → сразу `PlayerActivity`;
   - несколько → диалог выбора файла;
   - файлов нет → сообщение «В торренте нет видеофайлов».

Ошибки: нет сидов/трекеров, сервер вернул 400, таймаут 90 с. В каждом случае показывать текст, а не молча ждать.

### 4.2. Список и обновление

`POST /torrents {"action":"list"}` раз в 2 секунды, пока экран видим. Это дешево: сервер отдаёт уже посчитанный статус.

- При ошибке связи список не очищать; показывать «Нет связи с TorrServer» и повторять с задержкой.
- Сортировка уже приходит от сервера по `timestamp`.
- Для `stat = 5` показывать «В базе»; при открытии запускать `get` и ждать метаданные.
- Прогресс: `loaded_size / torrent_size`; для базы прогресс не показывать.
- Скорость: `download_speed`, пиры/сиды — мелким текстом.

### 4.3. Воспроизведение

`PlayerActivity` уже принимает `EXTRA_URL`, `EXTRA_TITLE`, `EXTRA_KEY`. Добавляем `EXTRA_AUTH_HEADER`.

```kotlin
val headers = mutableMapOf<String, String>()
intent.getStringExtra(EXTRA_AUTH_HEADER)?.let { headers["Authorization"] = it }

val httpFactory = DefaultHttpDataSource.Factory()
    .setDefaultRequestProperties(headers)
    .setUserAgent("MediaHub/0.1")
    .setAllowCrossProtocolRedirects(true)
    .setConnectTimeoutMs(20_000)
    .setReadTimeoutMs(60_000)
```

Для торрентов:

```
url = "$base/play/$hash/$fileId"
key = "torrent:$hash:$fileId"
title = "$torrentTitle — $fileName"
```

`key` стабилен, поэтому существующее сохранение позиции и «Продолжить» работают без изменений. Если сервер удалил торрент, старый resume-URL даст ошибку; это ожидаемо, можно предложить повторно добавить magnet (в будущем).

Настройки ExoPlayer:

- `bufferDurationsMs`: минимум 15 с, максимум 60 с, старт 2,5 с, после ребуфера 5 с.
- `PlayerView.setShowBuffering(SHOW_BUFFERING_ALWAYS)` уже есть.
- Ошибку HTTP 500 от TorrServer показывать как «Поток не готов: сервер ещё не получил данные»; 401 — «Неверный логин или пароль TorrServer».
- Таймаут чтения 60 с: TorrServer может ждать пиров дольше, чем обычный HTTP-сервер.

### 4.4. Удаление и остановка

- «Остановить» → `drop`: раздача останавливается, запись в базе остаётся. После этого можно снова открыть и посмотреть.
- «Удалить» → `rem`: удаляет запись и дисковый кэш. Подтверждение обязательно.
- Закрытие плеера не удаляет торрент: TorrServer сам закроет поток по таймауту (`TorrentDisconnectTimeout`, по умолчанию 30 с), запись в базе останется.

## 5. UI

### 5.1. Вкладка

Добавить шестую вкладку между «Файлы» и «Приложения»:

```
МЕДИАХАБ    Главная   ТВ   Файлы   Торренты   Приложения   Настройки
```

На 1920×1080 и текущих отступах 32 dp шесть вкладок помещаются. Если начнут не помещаться — оставить «Торренты» внутри «Файлов» как чип, но это менее очевидно.

### 5.2. Экран «Торренты»

```
Торренты                                   6 торрентов   ⟳
┌──────────────────────────────────────────────────────────────┐
│ magnet:?xt=urn:btih:...                            [Добавить]│
└──────────────────────────────────────────────────────────────┘
Статус: TorrServer MatriX.152 · подключён

┌──────────────────────────────────────────────────────────────┐
│ Название раздачи                                             │
│ 12,4 ГБ · Готов · 24 пира / 8 сидов · 3,2 МБ/с              │
│ ████████████████░░░░░░░░  64%                               │
└──────────────────────────────────────────────────────────────┘
```

Состояния:

- сервер не настроен → «Укажи адрес TorrServer в настройках»;
- сервер недоступен → «Нет связи. Проверь адрес и запущен ли TorrServer»;
- пусто → «Вставь magnet-ссылку и нажми «Добавить»»;
- загрузка → строка со статусом, без блокировки экрана;
- ошибка → строка статуса, старый список остаётся.

Управление пультом:

- `OK` на строке — открыть файл/плеер;
- долгое `OK` — меню «Остановить» / «Удалить»;
- `Back` — на главную (как в других разделах);
- поле ввода и кнопка «Добавить» доступны с пульта; клавиатура на проекторе уже есть (LeanKey).

### 5.3. Выбор файла

Диалог со списком `file_stats`:

```
Выбери файл
[ ] Movie.mkv                 12,4 ГБ
[ ] Sample.mkv                 120 МБ
[ ] Отмена
```

Правила:

- сначала видеофайлы, по размеру (крупнейший сверху);
- если видео нет — показать все файлы с предупреждением;
- для сериала показывать `path`, чтобы были видны серии;
- по умолчанию фокус на крупнейшем видео;
- `Back` закрывает диалог.

Для однофайлового торрента диалог не нужен: сразу плеер.

### 5.4. Настройки

Добавить секцию «TorrServer»:

```
TorrServer
[ http://192.168.1.50:8090                    ]
[ Логин (необязательно) ] [ Пароль (необязательно) ]
[Проверить подключение]  [Сохранить]

Статус: TorrServer MatriX.152 · подключён
```

- Пустой URL → `http://127.0.0.1:8090`.
- «Проверить подключение» → `GET /echo`, показать версию или ошибку.
- Пароль хранится в SharedPreferences в открытом виде. Для домашней LAN это допустимо; если нужно, позже заменим на EncryptedSharedPreferences.
- Если включён встроенный сервер (вариант C), здесь же появляется переключатель «Запускать TorrServer на проекторе» и кнопка «Стоп».

## 6. Raspberry Pi

### 6.1. Железо и сеть

- Raspberry Pi 4 или 5, 64-битная Raspberry Pi OS. Pi 3B+ ещё может 1080p, но с ограничениями; Pi Zero не подходит.
- Ethernet от Pi к роутеру, проектор — по Wi-Fi 5 ГГц. Так торрент-трафик и просмотр не делят один радиоканал.
- Статический IP или резервирование DHCP на роутере. В MediaHub указывать IP, а не `raspberrypi.local`: mDNS на Android 9 ненадёжен.
- Для дискового кэша — USB SSD, не SD-карта: постоянная запись быстро изнашивает карту.
- Проверить, что роутер не включает AP isolation: проектор должен открывать `http://PI_IP:8090`.

### 6.2. Установка через Docker

На Pi:

```yaml
# docker-compose.yml
services:
  torrserver:
    image: ghcr.io/yourok/torrserver:latest
    container_name: torrserver
    network_mode: host
    environment:
      - TS_PORT=8090
      - TS_DONTKILL=1
      - TS_CONF_PATH=/opt/ts/config
      - TS_TORR_DIR=/opt/ts/torrents
      - TS_HTTPAUTH=0
    volumes:
      - ./config:/opt/ts/config
      - ./torrents:/opt/ts/torrents
    restart: unless-stopped
```

```bash
docker compose up -d
curl http://127.0.0.1:8090/echo
```

Если нужен Basic auth:

1. В `config/accs.db` положить `{"mediahub":"пароль"}`.
2. Поставить `TS_HTTPAUTH=1`.
3. В MediaHub указать тот же логин и пароль.

Без Docker: скачать `TorrServer-linux-arm64` (для 64-битной Pi OS) или `TorrServer-linux-arm7` (для 32-битной), запустить с `--path` на SSD и оформить systemd-сервис. Docker проще обновлять.

### 6.3. Как добавлять magnet-ссылки

Самый удобный путь — не вводить magnet пультом проектора:

1. Открыть с телефона или ноутбука `http://PI_IP:8090`.
2. Вставить magnet в веб-интерфейсе TorrServer, нажать «Добавить».
3. MediaHub на проекторе сам увидит новую запись через `list` и покажет её в разделе «Торренты».
4. Выбрать файл и смотреть.

Так проектору вообще не нужна клавиатура для magnet. Поле ввода в MediaHub можно оставить как резервный вариант, но основной сценарий — добавление с телефона.

Если хочется добавлять magnet прямо с проектора, поле ввода будет работать через LeanKey; но это медленнее и неудобнее.

### 6.4. Подключение MediaHub

В настройках MediaHub:

```
TorrServer URL: http://192.168.1.50:8090
Логин:         mediahub        (если включён TS_HTTPAUTH)
Пароль:        ...
[Проверить подключение]  ->  TorrServer MatriX.152
```

После этого раздел «Торренты» показывает список с Pi, а плеер открывает `http://PI_IP:8090/play/{hash}/{fileId}`.

### 6.5. Производительность и хранение

- Кэш TorrServer по умолчанию 64 МБ. На Pi 4/5 с 4 ГБ ОЗУ можно поставить 128–256 МБ через `POST /settings` или веб-интерфейс.
- `TorrentDisconnectTimeout` 30–60 с: сколько сервер держит поток без читателя.
- `ResponsiveMode = true` уже по умолчанию: плеер быстрее получает первые байты.
- `UseDisk = true` + `TorrentsSavePath` на USB SSD позволяет перематывать без повторной загрузки и хранить куски между перезапусками. Это не полноценная офлайн-библиотека, а дисковый кэш.
- Если нужен именно полный файл на диске для офлайна — это отдельный торрент-клиент (qBittorrent/Transmission) или полная загрузка, а не режим стриминга TorrServer.
- 1080p remux обычно тянет Pi 4 по Ethernet; 4K HEVC с высоким битрейтом — под вопросом, лучше проверить на конкретном файле.
- Pi должен быть включён, пока идёт просмотр. Если он засыпает или перезагружается, MediaHub покажет ошибку связи.

## 7. Локальный сервер (резерв)

### 7.1. Вариант B: TorrServe на проекторе

На проектор ставится отдельное приложение TorrServe (F-Droid, 10 МБ, есть armeabi-v7a). В нём:

1. Side Menu → Updates → Update server from network.
2. Запустить сервер, включить автозапуск и игнорирование оптимизации батареи.
3. MediaHub настраивается на `http://127.0.0.1:8090`.

Плюсы: foreground service, автозапуск и обновление сервера уже реализованы; MediaHub остаётся лёгким и не тащит GPL-бинарник. Минус: два приложения и загрузка сервера с сайта TorrServe.

### 7.2. Вариант C: бинарник внутри MediaHub

Если нужен один APK:

- Взять `TorrServer-android-arm7` из релизов (около 64 МБ), положить как `app/src/main/jniLibs/armeabi-v7a/libtorrserver.so`.
- В `build.gradle.kts`: `packaging { jniLibs { useLegacyPackaging = true } }`; в манифесте `android:extractNativeLibs="true"`.
- Запускать `File(applicationInfo.nativeLibraryDir, "libtorrserver.so")` через `ProcessBuilder`, а не из `filesDir`: на Android 9 это надёжнее и не упирается в ограничения на исполнение из каталога данных.
- Аргументы: `--port 8090 --ip 127.0.0.1 --path <filesDir>/torrserver --logpath <cacheDir>/torrserver.log`.
- `TorrServerService : Service`:
  - `startForeground` с низкоприоритетным уведомлением «TorrServer работает»;
  - `START_STICKY`;
  - читать stdout/stderr в logcat;
  - watchdog: если процесс умер, перезапустить с задержкой (например, 3 попытки);
  - `onDestroy` → `process.destroy()`, затем `destroyForcibly()` при необходимости;
  - кнопка «Остановить» в уведомлении.
- Разрешения: `FOREGROUND_SERVICE`; для удержания CPU при выключенном экране — `WAKE_LOCK` (но при просмотре экран и так включён).
- Настройки сервера после старта: `POST /settings {"action":"get"}`, изменить `CacheSize = 64 МБ`, `PreloadCache = 50`, `ConnectionsLimit = 25`, `TorrentDisconnectTimeout = 30`, `UseDisk = false`, `EnableDLNA = false`, `EnableBonjour = false`, отправить `{"action":"set","sets":...}`. Делать это до добавления торрентов: `set` перезапускает торрент-клиент.
- Проверка после старта: `GET /echo` с таймаутом 15 с. Если 8090 уже занят живым TorrServer — использовать его, второй процесс не запускать.
- Ограничения: +64 МБ к APK, +потребление ОЗУ, 32-битный процесс, GPL-3.0. Для личной сборки это приемлемо; при раздаче APK нужно соблюдать GPL.

Ориентировочный код сервиса:

```kotlin
val bin = File(applicationInfo.nativeLibraryDir, "libtorrserver.so")
val data = File(filesDir, "torrserver").apply { mkdirs() }
val process = ProcessBuilder(
    bin.absolutePath,
    "--port", "8090",
    "--ip", "127.0.0.1",
    "--path", data.absolutePath
).redirectErrorStream(true).start()
```

## 8. Ошибки и таймауты

| Ситуация | Что показывать |
|---|---|
| `ConnectException` / таймаут | «Нет связи с TorrServer. Проверь адрес и запущен ли сервер» |
| 401 | «Неверный логин или пароль TorrServer» |
| 400 от `add` | текст `error` от сервера |
| 404 в `get` | «Торрент не найден на сервере» |
| 90 с без метаданных | «Не удалось получить метаданные. Нужны сиды или рабочие трекеры» |
| `stat = 4` | «Торрент остановлен» |
| HTTP 500 в плеере | «Поток не готов: сервер ещё не получил данные» |
| нет видеофайлов | «В торренте нет видеофайлов» |
| сервер удалил торрент | «Торрент удалён с сервера» |

Таймауты:

- API: connect 15 с, read 30 с.
- Метаданные: 90 с, опрос с backoff 0,5 → 1 → 2 → 3 с.
- Плеер: connect 20 с, read 60 с.
- Список: опрос 2 с, при ошибке 2 → 5 → 10 с.

## 9. Безопасность

- TorrServer держать только в домашней LAN; не пробрасывать 8090 в интернет.
- Для удалённого сервера включить `--httpauth` и сложный пароль; на проекторе хранить его в настройках.
- Использовать `http://` внутри LAN; самоподписанный HTTPS ExoPlayer отвергнет.
- Не логировать magnet, логин, пароль и URL с токенами.
- `usesCleartextTraffic="true"` уже стоит; это нужно для IPTV и TorrServer.
- Если сервер на ПК, разрешить входящий 8090 только для IP проектора в брандмауэре.

## 10. Этапы

1. **Клиент и настройки.** `TorrServerClient`, `Prefs`, секция в настройках, `GET /echo`, проверка связи с Pi.
2. **Экран «Торренты».** Вкладка, список с Pi, опрос статусов, строки и пустые состояния. Поле magnet — резервный способ; основной — добавление через веб-интерфейс Pi.
3. **Воспроизведение.** Выбор файла, `/play`, передача `Authorization`, таймауты и ошибки плеера.
4. **Жизненный цикл.** `drop`/`rem`, подтверждение удаления, resume, обновление README/дизайн-документа.
5. **Опционально.** Загрузка .torrent с флешки, встроенный сервер + foreground service (резерв, если Pi нет), постеры, Torznab-поиск.

## 11. Проверка

Проверить Pi с компьютера:

```powershell
Invoke-RestMethod http://PI_IP:8090/echo
```

Добавить легальный тестовый торрент (например, Big Buck Bunny) через веб-интерфейс Pi или API, затем:

```powershell
$body = '{"action":"list"}'
Invoke-RestMethod -Method Post -Uri http://PI_IP:8090/torrents `
  -ContentType 'application/json' -Body $body

curl.exe -s -D - -o NUL -H "Range: bytes=0-1023" `
  http://PI_IP:8090/play/HASH/1
```

Для первого теста без Pi можно запустить TorrServer на Windows и указать в MediaHub IP компьютера; API и плеер те же.

Проверить:

- `echo` возвращает версию;
- `add` возвращает hash;
- `get` доходит до `stat = 3` и отдаёт `file_stats`;
- `/play` отвечает `206` на Range;
- ExoPlayer играет, перемотка работает;
- после выхода из плеера позиция сохраняется и «Продолжить» возвращает в тот же файл;
- при остановленном сервере приложение показывает понятную ошибку, а не падает;
- с включённым Basic auth работают и API, и `/play`.

## 12. Открытые вопросы

1. Какая модель Raspberry Pi и какая ОС: 64-битная или 32-битная? От этого зависит `TorrServer-linux-arm64` или `arm7`.
2. Будет ли Pi хранить дисковый кэш на USB SSD или обойдёмся RAM-кэшем 64–128 МБ?
3. Нужен ли Basic auth сразу или Pi доступен только в доверенной LAN?
4. «Торренты» — отдельная вкладка или раздел внутри «Файлов»? В проекте предлагается отдельная.
5. После получения метаданных открывать единственный файл сразу или всегда показывать выбор файла?
6. Нужна ли загрузка .torrent с USB-флешки в первом этапе?

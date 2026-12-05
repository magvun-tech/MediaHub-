# MediaHub

Медиацентр для проектора Xiaomi Mijia Youth Edition 2 (MJTYYQC02FM, Android 9, armeabi-v7a). Простое ТВ-приложение с пульта: IPTV, видеоплеер, файловый менеджер и запуск приложений в одном интерфейсе.

Приложение локальное: без рекламы, аналитики и сети, кроме загрузки плейлиста по ссылке, которую указывает пользователь.

## Возможности

- **Главная** — «Продолжить просмотр», избранные каналы и недавние файлы.
- **ТВ** — IPTV по нескольким M3U-плейлистам: категории, список источников, избранное, HLS; проверка ссылок и скрытие нерабочих каналов, контент 18+ скрыт из общего списка.
- **Файлы** — локальная память и USB: навигация по папкам, запуск видео, перемещение и удаление файлов.
- **Приложения** — список запускаемых приложений проектора.
- **Настройки** — список плейлистов (включая готовый набор), автозапуск, оформление, очистка истории.
- **Плеер** — ExoPlayer (Media3): звуковые дорожки и субтитры, продолжение с места остановки.
- **Возврат к работе** — после перезапуска открывается последняя вкладка; ТВ помнит плейлист и категорию, Настройки — раздел, Файлы — папку.

## Стек

- Kotlin, AndroidX (AppCompat, Fragment, RecyclerView, Lifecycle, ViewBinding)
- Media3 ExoPlayer + HLS, OkHttp, Coil
- `compileSdk 34`, `minSdk 23`, `targetSdk 28` под Android TV-проектор

## Сборка и установка

Все операции автоматизированы в `tools\mediahub.cmd`. CLI сам находит JDK 17, Android SDK, Gradle 8.7 и ADB, собирает APK, подключается к проектору, устанавливает, запускает и проверяет логи.

```powershell
.\tools\mediahub.cmd doctor      # проверить окружение и устройство
.\tools\mediahub.cmd build       # собрать APK
.\tools\mediahub.cmd deploy      # собрать, установить, запустить, проверить
.\tools\mediahub.cmd status      # состояние устройства и приложения
.\tools\mediahub.cmd tab torrents -Shot torrents-final  # вкладка + скриншот
.\tools\mediahub.cmd folder /sdcard  # открыть папку в Файлах
.\tools\mediahub.cmd play -Resume    # открыть первый элемент «Продолжить»
.\tools\mediahub.cmd shot home   # именованный скриншот
.\tools\mediahub.cmd run settings-dim-medium  # сценарий из tools/scenarios.json
.\tools\mediahub.cmd smoke       # автотест: главная + плеер
```

Точечные проверки без полного дампа:

```powershell
.\tools\mediahub.cmd run -Json
.\tools\mediahub.cmd ui -Interactive -Json
.\tools\mediahub.cmd ui -Focus -Json
.\tools\mediahub.cmd ui -Id ru.proektor.mediahub:id/tabHome -Compact -Json
.\tools\mediahub.cmd ui -Text "Настройки" -MaxNodes 5 -Json
.\tools\mediahub.cmd ui -Diff -Json
.\tools\mediahub.cmd assert -Id ru.proektor.mediahub:id/appsSection -Absent -Json
.\tools\mediahub.cmd assert -Id ru.proektor.mediahub:id/exo_progress -Focused -Timeout 3 -Json
.\tools\mediahub.cmd click -Id ru.proektor.mediahub:id/tabSettings -Json
.\tools\mediahub.cmd activity -Expect MainActivity -Json
.\tools\mediahub.cmd state -Json
.\tools\mediahub.cmd crash -Json
.\tools\mediahub.cmd keys "DOWN OK RIGHT RIGHT BACK"
```

`run` выполняет повторяющиеся сценарии одной командой, `tab` открывает вкладку по имени, `folder` — папку в Файлах, `play -Resume` — первый элемент «Продолжить», `state` читает фон/затемнение/анимацию/автозапуск/вкладку без UI, `crash` возвращает только последний `FATAL EXCEPTION`. `ui -Interactive` отдаёт только кликабельные узлы с координатами.

`ui -Focus/-Id/-Text/-Diff/-Compact` и `assert` экономят контекст: не нужно тащить в модель весь UI-дамп. Полный `ui -Json` и `logcat -Lines 200` — только для отладки.

`smoke` покрывает только частый сценарий «главная + плеер». Тестов на настройки, IPTV, Файлы, Приложения и Торренты нет — для них есть `run`, `tab`, `ui`, `assert`, `click` и `keys`.

Для ИИ и автоматизации добавляй `-Json` — на stdout будет только компактный JSON. На успехе `log`, `steps` и dump-пути опускаются; для полного результата добавь `-Full`:

```powershell
.\tools\mediahub.cmd deploy -Json
```

Краткие инструкции для ИИ — в `AGENTS.md`.

Устройство по умолчанию задаётся в `tools\mediahub.config.json`. Если IP проектора изменился:

```powershell
.\tools\mediahub.cmd deploy -Device 192.168.1.107:5555
```

APK: `MediaHub/app/build/outputs/apk/debug/app-debug.apk`. Полная инструкция, ручной вариант сборки и диагностика — в `docs/build-and-deploy.md`.

Автозапуск после включения проектора:

```powershell
.\tools\mediahub.cmd autostart
```

Выключить автозапуск:

```powershell
.\tools\mediahub.cmd autostart -Off
```

FengOS не доставляет сторонним приложениям `BOOT_COMPLETED` и не разрешает назначать их домашним экраном (`cmd package set-home-activity` возвращает `cannot be home on user 0`). Поэтому используется служба доступности: система сама поднимает её при загрузке, а MediaHub через 5 секунд открывает главный экран. Служба не читает содержимое экрана и не обрабатывает события — только ждёт подключения после загрузки. Если другие службы доступности уже включены, их компоненты нужно сохранить в списке через `:` и добавить MediaHub в конец.

Кнопка «Автозапуск» в настройках приложения оставляет службу доступности включённой в системе, но перестаёт открывать MediaHub. Кнопка «Стандартное меню» возвращает в штатный интерфейс проектора.

## Структура

```
MediaHub/                  исходники Android-приложения
  app/src/main/java/ru/proektor/mediahub/
    data/                  плейлисты, файлы, настройки, хранилища
    ui/                    экраны и адаптеры
    util/                  вспомогательные функции
  app/src/main/res/        разметка, стили, строки
tools/                     CLI сборки, установки и диагностики
docs/                      проектная документация (локально)
test/                      тестовые данные: плейлист, файл, настройки
```

## Статус

Версия 0.1.0, сборка debug. Целевое устройство — проектор Mijia Youth Edition 2 с Android 9.

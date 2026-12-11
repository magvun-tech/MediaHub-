# MediaHub — инструкции для ИИ

Для сборки, установки и проверки на проекторе используй CLI. Raw adb — только если нужного действия в CLI ещё нет.

```powershell
.\tools\mediahub.cmd doctor -Json
.\tools\mediahub.cmd build -Json
.\tools\mediahub.cmd deploy -Json
.\tools\mediahub.cmd deploy -Smoke -Json
.\tools\mediahub.cmd smoke -Json
.\tools\mediahub.cmd torrent status -Json
.\tools\mediahub.cmd status -Json
```

Правила:

- Всегда добавляй `-Json`: на stdout будет только компактный JSON. Поле `log` появляется при ошибке или с `-Full`.
- `deploy` сам собирает APK, подключается к проектору, устанавливает, запускает и проверяет краш по logcat.
- `deploy -Smoke` дополнительно прогоняет UI-smoke: главная, пауза по OK, фокус полосы прогресса, отсутствие ±15, перемотка вправо и возврат назад; анимация фона на время проверки выключается и возвращается.
- Торрент-плагин: `torrent status|start|stop|add|add-file|pause|resume|retry|delete-files|files` с `-Json`; PIN и порт CLI находит сам через `adb forward`, raw `adb`/`run-as`/`toybox nc` для этого не нужны.
- `ui -Json` при ошибке `uiautomator` сам переходит на layout-дамп; `-Interactive` по-прежнему только ID и координаты.
- `smoke` запускается отдельно на уже установленном приложении.
- Smoke покрывает только частый сценарий «главная + плеер». Тестов на настройки, IPTV, Файлы, Приложения и Торренты нет — для точечных проверок используй `run`, `tab`, `ui`, `assert`, `click` и `keys`.
- Для повторяющихся действий используй `run <сценарий>`: `run settings-dim-medium -Json`, `run torrents -Json`, `run home -Json`. Список сценариев: `run -Json`.
- Вкладка + скриншот одной командой: `tab torrents -Shot torrents-final -Json`. Просто именованный скриншот: `shot final-home -Json`.
- Папка в Файлах: `folder /sdcard -Json`. Плеер: `play -Resume -Json` или `play <uri> -Title <название> -Json`.
- Проверки без полного дампа: `activity -Expect MainActivity -Json`, `state -Json` (тема/dim/анимация/автозапуск/вкладка), `crash -Json` (только FATAL EXCEPTION).
- `ui -Interactive -Json` отдаёт только кликабельные/фокусируемые узлы с координатами (без текста) — используй, когда нет resource-id.
- Не собирай длинные цепочки `adb input tap`: для нескольких действий есть `run`/`tab`; raw adb оставь как fallback, если нужного действия в CLI нет.
- `-Json` теперь компактный: `log`, `steps` и dump-пути выводятся только при ошибке или с `-Full`. Не добавляй `-Full` без необходимости.
- `ui -Json` отдаёт UI-иерархию (тексты, resource-id, фокус) без скриншотов и vision-токенов.
- Для экономии контекста используй `ui -Interactive`, `ui -Focus`, `ui -Id ... -Compact`, `ui -Text ... -MaxNodes 5` или `ui -Diff`, а не полный дамп.
- `assert -Id ... -Focused/-Selected/-Absent -Timeout 5 -Json` проверяет условие без чтения всего дампа.
- `click -Id ... -Json` нажимает элемент по bounds; `keys "..."` отправляет последовательность кнопок.
- Полный `ui -Json`, `ui -Json -All` и `logcat -Lines 200` — только при отладке или падении.
- Не настраивай `JAVA_HOME`, `ANDROID_HOME`, Gradle и ADB вручную и не создавай `local.properties` — CLI делает это сам.
- Устройство по умолчанию берётся из `tools/mediahub.config.json`. Если IP изменился, передай `-Device <ip>:5555`.
- Явно указанный `-Device` не подменяется другим устройством при ошибке.
- Если `ok=false`, смотри поля `errors`, `failedStep` и `log`.
- Скриншот: `.\tools\mediahub.cmd shot <имя> -Json` или `screenshot -Json`.
- Превью фона «Под водой» на компьютере: `test\prototype\preview_underwater.cmd` — обновляет кадры, рендерит 24-секундный MP4 и открывает страницу в браузере. `-NoVideo` — только кадры, `-NoOpen` — без браузера. Смоук: `python test\prototype\test_underwater_preview.py`.
- Логи: `.\tools\mediahub.cmd crash -Json`; полный `logcat -Json -Lines 200` — только при отладке.
- Подробная инструкция: `docs/build-and-deploy.md`.

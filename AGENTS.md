# MediaHub — инструкции для ИИ

Для сборки, установки и проверки на проекторе используй только CLI:

```powershell
.\tools\mediahub.cmd doctor -Json
.\tools\mediahub.cmd build -Json
.\tools\mediahub.cmd deploy -Json
.\tools\mediahub.cmd status -Json
```

Правила:

- Всегда добавляй `-Json`: на stdout будет только JSON, путь к логу — в поле `log`.
- `deploy` сам собирает APK, подключается к проектору, устанавливает, запускает и проверяет краш по logcat.
- Не настраивай `JAVA_HOME`, `ANDROID_HOME`, Gradle и ADB вручную и не создавай `local.properties` — CLI делает это сам.
- Устройство по умолчанию берётся из `tools/mediahub.config.json`. Если IP изменился, передай `-Device <ip>:5555`.
- Явно указанный `-Device` не подменяется другим устройством при ошибке.
- Если `ok=false`, смотри поля `errors`, `failedStep` и `log`.
- Скриншот: `.\tools\mediahub.cmd screenshot -Json`.
- Логи: `.\tools\mediahub.cmd logcat -Json -Lines 200`.
- Подробная инструкция: `docs/build-and-deploy.md`.

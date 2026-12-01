# MediaHub

Медиацентр для проектора Xiaomi Mijia Youth Edition 2 (MJTYYQC02FM, Android 9, armeabi-v7a). Простое ТВ-приложение с пульта: IPTV, видеоплеер, файловый менеджер и запуск приложений в одном интерфейсе.

Приложение локальное: без рекламы, аналитики и сети, кроме загрузки плейлиста по ссылке, которую указывает пользователь.

## Возможности

- **Главная** — «Продолжить просмотр», избранные каналы, недавние приложения и файлы.
- **ТВ** — IPTV по M3U-плейлисту: группы каналов, поиск, избранное, HLS.
- **Файлы** — локальная память и USB: навигация по папкам, запуск видео, перемещение и удаление файлов.
- **Приложения** — список запускаемых приложений проектора.
- **Настройки** — ссылка на плейлист, выбор домашнего экрана, очистка истории.
- **Плеер** — ExoPlayer (Media3): звуковые дорожки и субтитры, продолжение с места остановки.

## Стек

- Kotlin, AndroidX (AppCompat, Fragment, RecyclerView, Lifecycle, ViewBinding)
- Media3 ExoPlayer + HLS, OkHttp, Coil
- `compileSdk 34`, `minSdk 23`, `targetSdk 28` под Android TV-проектор

## Сборка

Требуется JDK 17 и Android SDK 34.

```bash
cd MediaHub
gradle assembleDebug
```

APK: `MediaHub/app/build/outputs/apk/debug/app-debug.apk`.

Установка на проектор по ADB:

```bash
adb connect <IP>:5555
adb install -r app-debug.apk
```

## Структура

```
MediaHub/                  исходники Android-приложения
  app/src/main/java/ru/proektor/mediahub/
    data/                  плейлисты, файлы, настройки, хранилища
    ui/                    экраны и адаптеры
    util/                  вспомогательные функции
  app/src/main/res/        разметка, стили, строки
docs/                      проектная документация (локально)
test/                      тестовые данные: плейлист, файл, настройки
```

## Статус

Версия 0.1.0, сборка debug. Целевое устройство — проектор Mijia Youth Edition 2 с Android 9.

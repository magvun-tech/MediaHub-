# Русификация проектора Xiaomi Mijia Youth Edition 2

Дата: 2026-12-01
Статус: ADB по Wi-Fi подключён, время исправлено, OTA 2.0.0.2695 ещё не проверялась

## Устройство

Данные с шильдика:

| Параметр | Значение |
|---|---|
| Название | 米家投影仪青春版 2 (Mijia Projector Youth Edition 2) |
| Модель | MJTYYQC02FM |
| SKU | BHR4124CN |
| SN | 27859/00160483 |
| Питание | 19 В ⎓ 3,42 А (65 Вт) |
| CMIIT ID | 2020AP3766 |
| Производитель | 峰米(北京)科技有限公司 (Fengmi/Formovie, Пекин) |
| Заказчик | 小米通讯技术有限公司 (Xiaomi Communications) |
| Страна | Китай |
| Маркировки | HDMI, CCC, «10» (эко-срок) |

## Считанные данные

General → About → System Information:

| Параметр | Значение |
|---|---|
| Система | FengOS for PatchWall 2.0.0.2688 |
| Android | 9 |
| Процессор | Amlogic T972-H |
| Память | DDR + 16 ГБ eMMC (ОЗУ 2 ГБ по XiaomiHive) |
| Разрешение | 1920×1080 |
| Wi-Fi | 802.11 a/b/g/n/ac, MAC `dc:a3:a2:12:8a:e2` |
| Bluetooth | 4.2, MAC `20:9b:e6:a7:a3:ea` |
| Сеть | `ufanet_124`, IP `192.168.1.107` (DHCP), шлюз/DNS `192.168.1.1` |
| SN в системе | `00160483` |

Важно: системная локаль уже `ru` (`persist.sys.locale=ru`), но в FengOS нет русских ресурсов — меню откатывается на английский. Сторонние приложения при этом показывают русский.

IP выдан по DHCP — закреплён на роутере (`192.168.1.107`).

## Текущее состояние

ADB по Wi-Fi уже был включён на проекторе: порт 5555 слушал, после подтверждения RSA-ключа компьютер авторизован. Developer options при этом не включены (`development_settings_enabled` пуст), `adb_enabled=1`, `service.adb.tcp.port=5555`.

Данные из ADB:

| Параметр | Значение |
|---|---|
| `ro.product.model` | `FMProjA2` |
| `ro.product.device` | `ironman` |
| `ro.build.display.id` | `PQ3B.190705.003` |
| `ro.build.version.release` | 9 (SDK 28) |
| `ro.build.fingerprint` | `Fengmi/ironman/ironman:9/PQ3B.190705.003/2.0.0.2688:user/release-keys` |
| Тип сборки | `user`, `release-keys`, `ro.debuggable=0` |
| Root | нет (`su` отсутствует) |
| Патч безопасности | 2019-11-05 |
| Дата сборки | 2024-10-31 |
| Разрешение / плотность | 1920×1080 / 320 |
| `/data` | 10 ГБ, свободно 7,7 ГБ |
| ABI | `armeabi-v7a` (32-бит) |

Сторонние приложения, уже установленные на проекторе:

- `ca.dstudio.atvlauncher.pro` — ATV Launcher Pro 0.1.3, интерфейс на русском;
- `org.liskovsoft.leankeykeyboard.pro` — LeanKey Keyboard Pro 4.3.30;
- `jp.co.c_lis.ccl.morelocale` — MoreLocale 2 2.3.1 (через неё, вероятно, выставлена локаль `ru`);
- `com.example.semitop7.FireTVStyle`, `com.ixigua.android.tv.wasu` (iQiyi).

Характеристики модели (ZOL):

- DLP, чип 0.23″ DMD, 1920×1080, 500 лм, контраст 1000:1
- LED-источник, автофокус, проекционное отношение 1,2:1, экран 40–200″
- HDMI 2.0 ×1, USB 2.0 ×1, аудио 3,5 мм ×1
- 115×150×150 мм, 1,3 кг, 65 Вт

## Где смотреть прошивку и данные

С пульта: **General → About → System Information**. В китайской локализации путь: **设置 → 通用 → 关于 → 系统信息**.

Там видно версию FengOS, Android, процессор, память, разрешение, MAC-адреса. Версия обновления — в **Settings → System update**.

Что ещё проверить:

- **General → Language** — полный список языков (есть ли что-то кроме English/中文);
- **General → Developer options** — есть ли вообще и что внутри;
- **Settings → Security** — установка из неизвестных источников.

Когда ADB поднят, полный набор данных:

```powershell
adb connect <IP>:5555
adb shell getprop ro.product.model
adb shell getprop ro.product.device
adb shell getprop ro.build.display.id
adb shell getprop ro.build.version.incremental
adb shell getprop ro.build.version.release
adb shell getprop ro.build.version.sdk
adb shell getprop ro.build.version.security_patch
adb shell getprop ro.build.fingerprint
adb shell getprop persist.sys.locale
adb shell settings get system system_locales
```

Дополнительно:

```powershell
adb shell wm size                  # фактическое разрешение
adb shell wm density               # плотность
adb shell df -h /data              # свободное место
adb shell pm list packages | findstr /i "google feng mitv xiaomi"
```

## Обновление 2.0.0.2688 → 2.0.0.2695

Причина найдена: часы проектора стояли на **11 января 2025**, часовой пояс `Asia/Shanghai`, автоматическое время было выключено. В логе в момент загрузки:

```
SSLHandshakeException: CertPathValidatorException:
Trust anchor for certification path not found
```

То есть TLS-соединение с OTA-сервером не проходило из-за неверной даты. После установки времени `01.12.2026`, зоны `Europe/Moscow` и `auto_time=1` запросы пошли с `200 OK`.

Повторить обновление: **Settings → System update**. Если снова таймаут:

1. Перезагрузить проектор и роутер.
2. Проверить, что дата и год не сбились.
3. Поставить DNS `1.1.1.1` / `8.8.8.8`, отключить IPv6 для теста.
4. Раздать Wi-Fi с телефона.
5. Свободно 7,7 ГБ — места достаточно.

Обновление не критично: Android 9 и API не меняются. Чего не делать: сброс до заводских, установка случайных «прошивок» с форумов, Recovery без проверенного образа под `MJTYYQC02FM`.

Если 2695 так и не встанет — оставаться на 2688. Для ProjectQ уточнить, поддерживается ли 2688; для HDMI и APK с флешки обновление не нужно.

## Главный вывод

- **ADB уже включён и работает** по Wi-Fi (`192.168.1.107:5555`), доступ с ноутбука есть. Искать Developer options и мучить пульт не нужно.
- Системная локаль уже `ru`, но в FengOS нет русских строк — меню на английском. Это ограничение оболочки, а не настроек.
- **ATV Launcher Pro уже установлен и русифицирован** — бесплатный способ получить русский домашний экран и русские названия приложений.
- Полный русский интерфейс меню и настроек — только через адаптированную сборку ProjectQ (Android 9, 2.0.0.2695, 3 000 ₽; заводская ОС сохраняется). Нужна проверка, что сборка встанет на 2688.
- Root нет: сборка `user`, `su` отсутствует. Менять системные ресурсы напрямую нельзя.

## Рабочие варианты

| Способ | Что даёт | Риски |
|---|---|---|
| HDMI от ноутбука | Проектор как монитор, всё на русском | Нет, самый безопасный |
| Английское меню + русские приложения | Понятный интерфейс без вмешательства в систему | Часть системных строк остаётся английской |
| APK с USB-флешки | Русский лаунчер, клавиатура, приложения | Меню FengOS остаётся английским |
| ADB по Wi-Fi | Удаление софта, установка APK, эксперименты с locale | Нужно включить отладку, можно удалить лишнее |
| ProjectQ под эту модель | Русский домашний экран, меню и настройки, ~3 000 ₽ | Платное, нужна проверка версии прошивки |
| Кастомная прошивка | Максимально полный перевод | Кирпич, гарантии нет; готовых сборок под модель не искали |

## План действий

1. Wi-Fi и IP уже настроены; адрес `192.168.1.107` закреплён, ADB работает.
2. Повторить OTA после исправления времени: **Settings → System update**.
3. Выбрать домашний экран. Бесплатный вариант — уже установленный **ATV Launcher Pro** (русский). Альтернатива — Projectivy Launcher (русский, свежее, есть доступ к инженерным меню FengOS).
4. Проверить ATV Launcher как домашний:

```powershell
adb shell cmd package set-home-activity ca.dstudio.atvlauncher.pro
adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME
```

5. По необходимости удалить китайские предустановленные приложения (только после списка и бэкапа):

```powershell
adb shell pm list packages -3
adb shell pm list packages -s
```

6. Если нужен русский интерфейс меню и настроек — заявка в ProjectQ с моделью `MJTYYQC02FM`, версией `2.0.0.2688` и `ro.build.fingerprint`. Прошивку самостоятельно не трогать.

## Чем ИИ реально поможет

- разобрать английские/китайские пункты меню по фото экрана;
- собрать и проверить ADB-команды;
- подобрать совместимые APK под Android 9 / armeabi-v7a;
- проверить совместимость сборки ProjectQ с 2688;
- аккуратно почистить предустановленный китайский софт.

## Источники

- ProjectQ, карточка Mijia Youth Edition 2: совместимая сборка, Android 9, 2.0.0.2695, 3 000 ₽
- ZOL, параметры 米家投影仪青春版2
- XiaomiHive, спецификации Mijia Projector Youth Edition 2
- 投影网 (touying.com): установка сторонних APK на Youth Edition 2 с USB
- 4PDA: темы по проекторам Mijia / FengOS
- XDA: Guide/Recovery/ROM Xiaomi/Fengmi/Wemax Mi LED/Laser Projector/TV

## Открытые вопросы

- Встанет ли OTA 2.0.0.2695 и нужна ли она ProjectQ.
- Оставить ATV Launcher Pro или поставить Projectivy.
- Достаточно ли русского лаунчера или нужен полный русский интерфейс меню.
- Готовность платить за ProjectQ либо ограничиться бесплатным вариантом.

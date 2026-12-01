# Файловый браузер MediaHub — состояние и наработки

Дата: 2026-12-01
Устройство: Xiaomi Mijia Youth Edition 2, Android 9 (API 28), `192.168.1.107:5555`
Пакет: `ru.proektor.mediahub`, targetSdk 28, minSdk 23

## 1. Что сделано

Браузер по диску проектора на `java.io.File` + `StorageManager.getStorageVolumes()`.

- Экран «Файлы»: список томов (внутренняя память, USB) → папки/файлы, адаптивная сетка 2–4 колонки (на проекторе — 3), компактные карточки 76dp.
- Показываются только папки и поддерживаемые плеером расширения (mp4, mkv, avi, webm, ts, m4v, flv, аудио и т.п.).
- Скрываются `.папки`, `Android`, `LOST.DIR`, `System Volume Information`, `$RECYCLE.BIN`.
- Папки первыми, сортировка по имени (регистронезависимая).
- Навигация: OK — войти/открыть, Back и кнопка «вверх» — на уровень выше; на экране томов Back уходит из вкладки.
- Запоминание последней папки: `Prefs.lastFolder`.
- Долгое OK на файле — меню «Открыть / Переместить / Удалить / Отмена».
- Удаление — с подтверждением («Удалить файл?»).
- Перемещение — режим выбора папки: список только папок, кнопки «Сюда» и «Отмена», подсказка «Перемещение: …».
- Конфликт имён при перемещении — суффикс ` (2)`, ` (3)` и т.д.
- В строке пути подсказка «Удерживай OK на файле — действия».
- Запрос `READ_EXTERNAL_STORAGE` + `WRITE_EXTERNAL_STORAGE` при старте, `requestLegacyExternalStorage="true"`.

Число колонок: `FilesFragment.spanCount()` = `screenWidthDp / 300`, ограничено 2…4
(на проекторе 960dp → 3 колонки). Карточка: высота 76dp, иконка 30dp,
имя 15sp (2 строки), мета 12sp.

### Файлы

| Файл | Роль |
|---|---|
| `MediaHub/app/src/main/java/ru/proektor/mediahub/data/FileBrowser.kt` | тома, листинг, `displayPath`, `volumeOf`, `delete`, `move` |
| `.../data/Models.kt` | `FileKind` (VOLUME/FOLDER/VIDEO), `FileEntry` |
| `.../data/Prefs.kt` | `lastFolder`, `removeResume` |
| `.../data/StorageAccess.kt` | тонкая прослойка над `FileBrowser.delete/move` (оставлена как точка расширения) |
| `.../ui/FilesFragment.kt` | вся логика экрана: навигация, фокус, меню, перемещение, удаление |
| `.../ui/FileAdapter.kt` | карточки, long-click |
| `.../res/layout/fragment_files.xml` | шапка, путь, режим перемещения, оверлей-меню |
| `.../res/layout/item_file.xml` | карточка |
| `.../res/values/strings.xml` | тексты |
| `.../MainActivity.kt` | запрос разрешений READ+WRITE |
| `.../AndroidManifest.xml` | WRITE_EXTERNAL_STORAGE, legacy storage |

### Проверено на проекторе

- Список томов: внутренняя память 7.7 ГБ, USB 37 ГБ свободно.
- Папки, кириллица, видеофайл, меню долгого OK, режим перемещения, пустые состояния, восстановление фокуса.
- Компактная сетка: 3 колонки на 1920×1080 (density 320, 960dp), имена в 2 строки, 9–12 карточек на экране.
- Чтение с USB работает; открытие файла в плеере работает.
- **Удаление и перемещение на USB не работают** — причина ниже.

## 2. Главный блокер: запись на USB

### 2.1 Как смонтирован диск

USB — **NTFS** (Tuxera `tntfs`), не exFAT/FAT32:

```
/dev/block/vold/public:8,2 /mnt/media_rw/F0C817A0C817645E6 tntfs rw,...,
  uid=1023,gid=1023,umask=07,... 
/mnt/media_rw/F0C817A0C817645E6 /mnt/runtime/default/F0C817A0C817645E6 sdcardfs rw,...,gid=1015,mask=6
/mnt/media_rw/F0C817A0C817645E6 /mnt/runtime/read/F0C817A0C817645E6    sdcardfs rw,...,gid=9997,mask=18
/mnt/media_rw/F0C817A0C817645E6 /mnt/runtime/write/F0C817A0C817645E6   sdcardfs rw,...,gid=9997,mask=18
/mnt/media_rw/F0C817A0C817645E6 /storage/F0C817A0C817645E6             sdcardfs rw,...,gid=9997,mask=18
```

У обычного приложения (`ru.proektor.mediahub`) даже точка `/mnt/runtime/write/F0C8…` имеет
`gid=9997 mask=18` — фактически read-only. Поэтому `File.delete()`, `renameTo()`,
`copyTo()` на USB дают `EACCES`.

При этом из shell/`run-as` запись работает: процесс получает namespace shell с группой
`1015 (sdcard_rw)` и другим mount. Проверено:

```
run-as ru.proektor.mediahub sh -c 'echo test > /storage/F0…/_фильмы/mediahub-test-dir/probe.txt'
# rc=True, файл создан
```

Вывод: это не ошибка кода и не отсутствие `WRITE_EXTERNAL_STORAGE`, а политика ROM
для NTFS-томов: приложениям том отдаётся только на чтение.

### 2.2 MediaStore (проверено, не подошло)

Гипотеза: медиапровайдер имеет `WRITE_MEDIA_STORAGE` и сможет писать/удалять на USB.

Что проверено:

- `ContentResolver.insert(MediaStore.Files.getContentUri("external"), values с _data=…)`
  **работает**: строка в БД создаётся (id 2447724–2447726).
- `ContentResolver.delete(uri)` возвращает `removed=true`, **но физический файл остаётся**:

  ```
  12-01 17:48:11.643  StorageAccess: delete content://media/external/file/2447726 removed=true exists=true
  ```

- Смена `media_type` (0 → video) ничего не изменила.
- Причина: `android.process.media` (uid 10010, группы включают `1023 media_rw`)
  имеет `WRITE_MEDIA_STORAGE`, но работает с путём через `/storage/...` (sdcardfs
  с `mask=18`), а не через `/mnt/media_rw/...`; удалить файл не может.
- Побочный эффект: удаление строки MediaStore делает файл «невидимым» для галерей/
  медиа-списков до пересканирования. Поэтому экспериментальный код убран.

### 2.3 SAF / DocumentsContract (реализовано, упёрлось в пикер)

Была реализована полноценная схема SAF:

- `ACTION_OPEN_DOCUMENT_TREE` → `takePersistableUriPermission` (READ|WRITE);
- проверка, что tree document id относится к нужному тому (`F0C8…:` / `primary:`);
- `DocumentsContract.deleteDocument` для удаления;
- `DocumentsContract.createDocument` + копирование потоком + `deleteDocument` для перемещения;
- маппинг путь → documentId: `treeId + "/" + относительный путь`,
  URI через `buildDocumentUriUsingTree`.

Проблема на устройстве:

- Штатный `com.android.documentsui` — заглушка: в манифесте только
  `com.android.documentsui/.picker.DummyPickActivity`.
- `ACTION_OPEN_DOCUMENT_TREE` резолвится в `com.fengos.fmexplorer/.MainActivity`
  (OEM-файловый менеджер).
- В его пикере нет видимой кнопки «Выбрать папку / Use this folder»:
  - `EXTRA_INITIAL_URI` игнорируется (всегда открывается «Устройства»);
  - OK на папке **входит** в неё, а затем открывает `BrowserActivity`
    (обычный файловый менеджер) — контекст пикера теряется;
  - долгое нажатие показывает FAB «Sort by», а не выбор папки;
  - в иерархии UI пикера нет ни одной кнопки подтверждения.
- DEX содержит `com.fengos.fmexplorer.misc.SAFManager` и обёртку над
  `DocumentsContract`, т.е. поддержка SAF в приложении есть, но UX выбора папки
  не найден. Нужен разбор декомпилированного кода (см. «Следующие шаги»).

Провайдеры OEM-менеджера:

```
com.fengos.fmexplorer.externalstorage.documents  -> .provider.ExternalStorageProvider
com.fengos.fmexplorer.media.documents            -> .provider.MediaDocumentsProvider
```

Оба `exported=true`, `grantUriPermissions=true`, но защищены
`android.permission.MANAGE_DOCUMENT` (signature). Прямой доступ без выданного
URI невозможен.

### 2.4 OEM-файловый менеджер

- Пакет `com.fengos.fmexplorer`, uid 10004, priv-app.
- Есть `WRITE_EXTERNAL_STORAGE`, `MANAGE_DOCUMENT`, `MANAGE_PROJECTOR`,
  но **нет** `WRITE_MEDIA_STORAGE` и нет группы `1023 media_rw`.
- Его namespace: `/storage/F0C8…` смонтирован как `gid=1015 mask=6`
  (default mount), в отличие от обычных приложений.
- Может ли он реально удалять файлы на NTFS-USB — **не проверено**.
  Если да, SAF через его провайдер — рабочий путь (нужно только научиться
  выбирать папку в его пикере).

## 3. Гипотезы и следующие шаги

1. **Проверить USB с exFAT/FAT32.** Наиболее вероятное решение: NTFS в этой
   прошивке отдаётся приложениям read-only, а FAT/exFAT — с обычным rw-mount.
   Если на FAT32-флешке `File.delete/renameTo` работают, весь текущий код
   (прямые операции) уже достаточен, SAF/MediaStore не нужны.
2. **Проверить, удаляет ли файлы сам OEM-менеджер** на этом NTFS-диске.
   Создать тестовый файл через shell и попробовать удалить его в
   `com.fengos.fmexplorer`. Если удаляет — искать в его пикере жест/пункт
   «выбрать папку» (декомпиляция `SAFManager`, `MainActivity`,
   `BrowserActivity`; строки/resource id).
3. **Разобрать DEX fmexplorer**:
   `dexdump -d classes.dex | grep -i OPEN_DOCUMENT_TREE` и смотреть вызовы
   `startActivityForResult` / `setResult` / `SAFManager`.
   Инструменты: `sdk/build-tools/34.0.0/dexdump.exe`, `aapt2.exe`.
4. **Fallback без удаления:** разрешить «перемещение» как копирование
   (с предупреждением, что исходник на USB останется), либо складывать
   результаты во внутреннюю память.
5. **MediaStore:** писать через `openOutputStream` можно попробовать, но
   удаление/переименование на NTFS всё равно не работает — путь тупиковый,
   пока не решён вопрос с mount-правами.

## 4. Текущее состояние кода

- `StorageAccess.kt` сведён к прямым операциям:

  ```kotlin
  fun delete(file: File): Boolean = file.isFile && file.delete()
  fun move(file: File, targetDirectory: File): File = FileBrowser.move(file, targetDirectory)
  ```

  Это безопасное состояние: на USB операции возвращают ошибку, побочных
  эффектов в MediaStore нет.
- SAF-код (launcher, `pendingAccessVolume`, диалог «Доступ к накопителю»,
  строки `files_access_*`) удалён из `FilesFragment` и `strings.xml`.
- `FileBrowser.move` умеет `renameTo`, при неудаче copy+delete; на внутренней
  памяти этого достаточно.
- Сборка и установка проходят, APK установлен на проектор.

## 5. Тестовые артефакты (можно удалить)

На USB `/storage/F0C817A0C817645E6/_фильмы`:

- `mediahub-move-test.mp4` — тестовый файл (1 МБ, из `test/sample.mp4`);
- `mediahub-test-dir/` — тестовая папка, внутри `probe.txt`.

В MediaStore остались/удалены служебные строки для
`/storage/F0C817A0C817645E6/mediahub-move-test.mp4` и `mediahub-ms-test.txt`
(строки удалялись через `content delete`; файлов `mediahub-ms-test.txt` не было).

Удаление артефактов (из shell с правами записи на USB):

```bash
adb shell "rm -rf '/storage/F0C817A0C817645E6/_фильмы/mediahub-test-dir'"
adb shell "rm -f '/storage/F0C817A0C817645E6/_фильмы/mediahub-move-test.mp4'"
```

## 6. Полезные команды

Сборка/установка:

```powershell
$env:JAVA_HOME='C:\Users\user\AppData\Local\Temp\opencode\android-build\jdk17'
$env:ANDROID_HOME='C:\Users\user\AppData\Local\Temp\opencode\android-build\sdk'
& 'C:\Users\user\AppData\Local\Temp\opencode\android-build\gradle-8.7\bin\gradle.bat' assembleDebug --console=plain
adb install -r MediaHub\app\build\outputs\apk\debug\app-debug.apk
```

ADB (путь): `C:\Users\user\AppData\Local\Temp\opencode\android-build\sdk\platform-tools\adb.exe`

```bash
adb connect 192.168.1.107:5555
adb shell input keyevent 20        # DOWN
adb shell input keyevent 22        # RIGHT
adb shell input keyevent 23        # OK (KEY_ENTER)
adb shell input keyevent 4         # BACK
adb shell input tap X Y
adb exec-out screencap -p > shot.png
adb shell uiautomator dump /sdcard/window.xml && adb pull /sdcard/window.xml
adb shell dumpsys activity activities | grep mResumedActivity
adb logcat -d -t 400 | grep -E "StorageAccess|MediaProvider|AndroidRuntime"
```

Долгое нажатие для тестов: `input keyevent --longpress 23` **не срабатывает**
(открывает файл), а свайп с нулевой длиной работает:

```bash
adb shell input swipe 1400 520 1400 520 1500
```

`/dev/input/eventN` для пульта меняется после перезагрузки (был event12,
потом пропал); `sendevent` на актуальные узлы может быть недоступен из shell
(права 0644 root:input). Для автотестов надёжнее свайп/тапы.

## 7. Замеченные мелочи

- После установки APK первые keyevent могут теряться, пока окно не получило
  фокус — в тестах нужна пауза 1–2 с и проверка скриншотом.
- В touch-mode `requestFocus()` у обычных View игнорируется (нужен
  `focusableInTouchMode`), поэтому после тапов фокус в оверлее не появляется;
  с пульта (key mode) меню фокусируется нормально.
- Back из папки поднимает на уровень выше; на экране томов выходит из вкладки
  (проверить, что это ожидаемое поведение, при доработке UX).
- `FileBrowser.displayPath` показывает «USB-накопитель / папка / …»;
  `volumeOf` выбирает самый длинный совпавший путь (важно для вложенных томов).
- В `FileBrowser.volumes` для API < 30 путь тома берётся рефлексией
  `StorageVolume.getPath()`; для API 30+ — `volume.directory`.
- `hasWriteAccess()` возвращает `true` для SDK > 28 (scoped storage), но
  целевое устройство — 28, где проверяется `WRITE_EXTERNAL_STORAGE`.

## 8. Итог

- Браузер, навигация, плеер, меню и UX — готовы и проверены.
- Удаление/перемещение работают на внутренней памяти; на NTFS-USB блокируются
  политикой монтирования.
- Следующий практический шаг — проверить флешку в exFAT/FAT32 (или поведение
  OEM-менеджера на этом диске); затем либо оставить прямые операции, либо
  вернуть SAF, когда найдётся рабочий способ выбрать папку в пикере.
- Плеер: выбор звука/субтитров и память по папке — см. `docs/player-tracks.md`.

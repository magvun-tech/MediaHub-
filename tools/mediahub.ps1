#requires -Version 5.1
[CmdletBinding()]
param(
    [Parameter(Position = 0)]
    [string]$Command = "deploy",
    [Parameter(Position = 1)]
    [string]$Sequence,
    [Parameter(Position = 2)]
    [string]$Value,
    [string]$Device,
    [string]$Apk,
    [Alias("Config")]
    [string]$ConfigPath,
    [string]$LogPath,
    [string]$OutFile,
    [string]$Name,
    [string]$Shot,
    [string]$Expect,
    [string]$Title,
    [string]$ScenariosPath,
    [switch]$Base64,
    [int]$Lines = 200,
    [int]$ConnectTimeoutSec = 15,
    [int]$KeyDelayMs = 300,
    [Alias("Timeout")]
    [int]$WaitSec = 0,
    [switch]$Json,
    [switch]$Ascii,
    [switch]$Full,
    [switch]$Resume,
    [switch]$SkipBuild,
    [switch]$NoLaunch,
    [switch]$NoVerify,
    [switch]$Screenshot,
    [switch]$Offline,
    [switch]$Force,
    [switch]$Off,
    [switch]$All,
    [switch]$Smoke,
    [Alias("Focused")]
    [switch]$Focus,
    [Alias("Id")]
    [string]$NodeId,
    [Alias("Text")]
    [string]$TextMatch,
    [switch]$Selected,
    [switch]$Absent,
    [int]$MaxNodes = 50,
    [switch]$Compact,
    [switch]$Diff,
    [switch]$WaitIdle,
    [switch]$Interactive,
    [switch]$Help
)

$ErrorActionPreference = "Stop"
$ProgressPreference = "SilentlyContinue"

try {
    $utf8 = New-Object System.Text.UTF8Encoding($false)
    [Console]::OutputEncoding = $utf8
    $OutputEncoding = $utf8
} catch {
}

$script:JsonMode = [bool]$Json
$script:ExplicitDevice = [bool]$Device
$script:Root = Split-Path -Parent $PSScriptRoot
$script:ToolDir = $PSScriptRoot
$script:ProjectDir = Join-Path $script:Root "MediaHub"
$script:Started = Get-Date
$script:LogLines = New-Object System.Collections.Generic.List[string]
$script:Warnings = New-Object System.Collections.Generic.List[string]
$script:Steps = New-Object System.Collections.Generic.List[object]
$script:Errors = New-Object System.Collections.Generic.List[string]
$script:CurrentStep = "init"
$script:Config = $null
$script:LogFile = $null
$script:TorrentPin = $null
$script:Result = [ordered]@{
    ok = $false
    command = $Command
    project = $script:ProjectDir
    device = $null
    deviceModel = $null
    apk = $null
    steps = @()
    warnings = @()
    errors = @()
    failedStep = $null
    data = $null
    log = $null
    durationMs = 0
}

function Add-Log {
    param([string]$Text)
    if ($null -ne $Text) {
        $script:LogLines.Add($Text)
    }
}

function Write-Human {
    param(
        [string]$Text = "",
        [string]$Color = "Gray"
    )
    if (-not $script:JsonMode) {
        Write-Host $Text -ForegroundColor $Color
    }
}

function Add-Warning {
    param([string]$Text)
    $script:Warnings.Add($Text)
    Add-Log ("WARN: " + $Text)
    if (-not $script:JsonMode) {
        Write-Host ("WARN: " + $Text) -ForegroundColor Yellow
    }
}

function Add-Step {
    param(
        [string]$Name,
        [bool]$Ok,
        [long]$Ms,
        [string]$Detail = ""
    )
    $script:Steps.Add([pscustomobject]@{
        name = $Name
        ok = $Ok
        ms = $Ms
        detail = $Detail
    })
}

function Invoke-Native {
    param(
        [string]$FilePath,
        [string[]]$Arguments = @(),
        [string]$Name = "",
        [switch]$AllowFailure,
        [switch]$Quiet
    )

    Add-Log ("$ " + $FilePath + " " + ($Arguments -join " "))
    $previousPreference = $ErrorActionPreference
    try {
        $ErrorActionPreference = "Continue"
        $output = & $FilePath @Arguments 2>&1
        $code = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $previousPreference
    }
    $text = ($output | Out-String).TrimEnd()
    if ($text) {
        Add-Log $text
    }
    if (-not $Quiet -and -not $script:JsonMode -and $text) {
        Write-Host $text
    }
    if ($code -ne 0 -and -not $AllowFailure) {
        $tail = ($text -split "`r?`n" | Select-Object -Last 30) -join "`n"
        throw ("Команда завершилась с кодом {0}: {1}`n{2}" -f $code, $FilePath, $tail)
    }
    return [pscustomobject]@{
        Code = $code
        Text = $text
    }
}

function ConvertTo-AsciiJson {
    param([string]$Text)
    $builder = New-Object System.Text.StringBuilder
    foreach ($character in $Text.ToCharArray()) {
        $code = [int][char]$character
        if ($code -gt 127) {
            [void]$builder.Append(('\u{0:x4}' -f $code))
        } else {
            [void]$builder.Append($character)
        }
    }
    return $builder.ToString()
}

function Compress-Result {
    param(
        [object]$Result,
        [bool]$Full
    )
    if ($Full) {
        return $Result
    }
    $compact = [ordered]@{}
    foreach ($key in $Result.Keys) {
        $value = $Result[$key]
        $skip = $false
        if ($key -eq "project") {
            $skip = ($Result.command -ne "doctor" -and $Result.command -ne "setup")
        } elseif ($key -eq "deviceModel") {
            $skip = ($Result.command -notin @("doctor", "status", "devices", "connect")) -or ($null -eq $value)
        } elseif ($key -eq "apk" -or $key -eq "pluginApk" -or $key -eq "device" -or $key -eq "data") {
            $skip = ($null -eq $value)
        } elseif ($key -eq "steps") {
            $skip = ($Result.ok -or @($value).Count -eq 0)
        } elseif ($key -eq "warnings" -or $key -eq "errors") {
            $skip = (@($value).Count -eq 0)
        } elseif ($key -eq "failedStep") {
            $skip = ($null -eq $value)
        } elseif ($key -eq "log") {
            $skip = [bool]$Result.ok
        } elseif ($null -eq $value) {
            $skip = $true
        }
        if (-not $skip) {
            $compact[$key] = $value
        }
    }
    return $compact
}

function Compress-SmokeData {
    param([object]$Data)
    if ($Data -isnot [System.Collections.IDictionary]) {
        return $Data
    }
    $Data.Remove("homeDump")
    $Data.Remove("playerDump")
    $player = $Data["player"]
    if ($player -is [System.Collections.IDictionary]) {
        $player.Remove("dump")
        $player.Remove("afterDump")
    }
    return $Data
}

function Get-ScreenshotTarget {
    param(
        [string]$Name,
        [string]$OutFile
    )
    if ($OutFile) {
        return $OutFile
    }
    $directory = Join-Path ([System.IO.Path]::GetTempPath()) "mediahub-deploy"
    New-Item -ItemType Directory -Force $directory | Out-Null
    $value = $Name
    if ([string]::IsNullOrWhiteSpace($value)) {
        $value = "screen-" + (Get-Date -Format "yyyyMMdd-HHmmss")
    }
    $safe = ($value -replace '[^\w\.-]', '_').Trim()
    if ([string]::IsNullOrWhiteSpace($safe)) {
        $safe = "screen-" + (Get-Date -Format "yyyyMMdd-HHmmss")
    }
    if (-not $safe.ToLowerInvariant().EndsWith(".png")) {
        $safe += ".png"
    }
    return (Join-Path $directory $safe)
}

function Get-HelpText {@"
MediaHub CLI — сборка, установка и проверка на проекторе.

Использование:
  mediahub.cmd <команда> [параметры]

Команды:
  doctor       проверить JDK, SDK, Gradle, ADB и устройство
  setup        установить недостающие JDK 17, Android SDK и Gradle 8.7
  build        собрать debug APK
  install      установить готовый APK
  deploy       собрать, установить, запустить и проверить (по умолчанию)
  devices      список ADB-устройств
  connect      подключиться к устройству из конфига
  status       состояние устройства и приложения
  tab <name>   открыть вкладку: home, tv, online, files, torrents, apps, settings
  torrent <op>  плагин торрентов: status, start, stop, add, add-file, pause,
               resume, retry, delete-files, remove, delete-all, files,
               alternatives
  folder <path> открыть папку в разделе Файлы
  play <uri>   открыть плеер; play -Resume — первый элемент «Продолжить»
  activity     текущая Activity; -Expect MainActivity
  state        тема, dim, анимация, автозапуск и вкладка из prefs
  crash        последний FATAL EXCEPTION из logcat
  run [name]   сценарий из tools/scenarios.json (без имени — список)
  launch       запустить приложение
  stop         остановить приложение
  screenshot   сделать скриншот
  logcat       показать последние логи
  ui           дамп UI-иерархии: фокус, тексты, resource-id
  keys <seq>   отправить кнопки: UP DOWN LEFT RIGHT OK BACK MENU ...
  click        нажать на элемент по -Id или -Text
  assert       проверить -Id/-Text/-Focus/-Selected/-Absent
  smoke        автотест частого сценария: главная + плеер
  waitfor      алиас assert с ожиданием; waitgone — assert -Absent
  autostart    включить автозапуск (autostart -Off — выключить)
  clean        очистить сборку
  uninstall    удалить приложение (требует -Force)
  help         эта справка

Параметры:
  -Device <ip:port|serial>   устройство (по умолчанию из mediahub.config.json)
  -Apk <path>                путь к APK
  -SkipBuild                 не собирать перед deploy
  -NoLaunch                  не запускать приложение
  -NoVerify                  не проверять логи и активность
  -Smoke                     после deploy выполнить smoke-тест
  -Screenshot                сделать скриншот после deploy/launch/tab
  -Offline                   собирать Gradle в offline-режиме
  -Off                       выключить автозапуск (для команды autostart)
  -All                       ui: включить все узлы, а не только текст/ID/фокус
  -Focus                     ui/assert: только/требовать фокус
  -Interactive               ui: только кликабельные/фокусируемые узлы с центром (без текста)
  -Full                      полный JSON: steps, log, dump-пути, файлы торрента
  -Id <resource-id>          ui/assert/click: элемент по resource-id
  -Text <substring>          ui/assert/click: текст или content-description
  -Selected                  ui/assert: только/требовать selected
  -Absent                    assert: требовать отсутствие элемента
  -Timeout <sec>             assert/click: ждать до появления
  -WaitIdle                  ui: больше попыток дампа
  -MaxNodes <n>              ui/torrent files: ограничить число узлов (по умолчанию 50; 0 — без лимита)
  -Compact                   ui/assert: только text/id/focused/selected
  -Diff                      ui: только изменения с прошлого дампа
  -Name <name>               screenshot/tab: имя файла без пути
  -Shot <name>               tab: сделать скриншот после открытия вкладки
  -Expect <activity>         activity: ожидаемая Activity (MainActivity, PlayerActivity)
  -Title <title>             play: заголовок ролика
  -Resume                    play: открыть первый элемент «Продолжить»
  -Base64                    folder/play: путь или URI закодирован в base64
  -ScenariosPath <path>      run: путь к файлу сценариев
  -KeyDelayMs <n>            пауза между нажатиями keys (по умолчанию 300)
  -Lines <n>                 строк логов для logcat/crash (по умолчанию 200)
  -OutFile <path>            путь для screenshot
  -ConfigPath <path>         путь к mediahub.config.json
  -ConnectTimeoutSec <n>     сколько секунд ждать adb connect
  -LogPath <path>            путь к логу
  -Json                      вывести только JSON-результат
  -Ascii                     экранировать не-ASCII как \uXXXX
  -Force                     подтвердить uninstall
  -Help                      эта справка

Примеры:
  .\tools\mediahub.cmd doctor -Json
  .\tools\mediahub.cmd deploy -Json
  .\tools\mediahub.cmd deploy -Device 192.168.1.107:5555
  .\tools\mediahub.cmd status -Json
  .\tools\mediahub.cmd tab torrents -Shot torrents-final -Json
  .\tools\mediahub.cmd folder /sdcard -Json
  .\tools\mediahub.cmd play -Resume -Json
  .\tools\mediahub.cmd shot final-home -Json
  .\tools\mediahub.cmd run settings-dim-medium -Json
  .\tools\mediahub.cmd run -Json
  .\tools\mediahub.cmd state -Json
  .\tools\mediahub.cmd activity -Expect MainActivity -Json
  .\tools\mediahub.cmd crash -Json
  .\tools\mediahub.cmd keys "DOWN OK RIGHT RIGHT BACK"
  .\tools\mediahub.cmd torrent status -Json
  .\tools\mediahub.cmd torrent add "magnet:?xt=urn:btih:..." -Json
  .\tools\mediahub.cmd torrent pause Verity -Json
  .\tools\mediahub.cmd torrent add-file D:\movie.torrent -Json
  .\tools\mediahub.cmd torrent files Verity -Json
  .\tools\mediahub.cmd ui -Interactive -Json
  .\tools\mediahub.cmd ui -Focus -Json
  .\tools\mediahub.cmd ui -Id ru.proektor.mediahub:id/exo_progress -Compact -Json
  .\tools\mediahub.cmd ui -Diff -Json
  .\tools\mediahub.cmd assert -Id ru.proektor.mediahub:id/appsSection -Absent -Json
  .\tools\mediahub.cmd click -Id ru.proektor.mediahub:id/tabSettings -Json
  .\tools\mediahub.cmd smoke -Json
"@
}

function Get-Jdk17 {
    $candidates = New-Object System.Collections.Generic.List[string]
    if ($env:JAVA_HOME) {
        $candidates.Add($env:JAVA_HOME)
    }
    $jdks = Join-Path $env:USERPROFILE ".jdks"
    if (Test-Path $jdks) {
        Get-ChildItem $jdks -Directory -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -like "jdk-17*" } |
            Sort-Object Name -Descending |
            ForEach-Object { $candidates.Add($_.FullName) }
    }
    foreach ($base in @("C:\Program Files\Java", "C:\Program Files\Microsoft", "C:\Program Files\Eclipse Adoptium")) {
        if (Test-Path $base) {
            Get-ChildItem $base -Directory -ErrorAction SilentlyContinue |
                Where-Object { $_.Name -like "*17*" } |
                ForEach-Object { $candidates.Add($_.FullName) }
        }
    }
    foreach ($candidate in $candidates) {
        if ($candidate -and (Test-Path (Join-Path $candidate "bin\javac.exe"))) {
            return $candidate
        }
    }
    $javac = Get-Command javac.exe -ErrorAction SilentlyContinue
    if ($javac) {
        $version = (& $javac.Source -version 2>&1 | Out-String)
        if ($version -match "17\.") {
            return (Split-Path (Split-Path $javac.Source -Parent) -Parent)
        }
    }
    return $null
}

function Get-JdkVersion {
    param([string]$Jdk)
    if (-not $Jdk) {
        return ""
    }
    $javac = Join-Path $Jdk "bin\javac.exe"
    if (-not (Test-Path $javac)) {
        return ""
    }
    return ((& $javac -version 2>&1 | Out-String).Trim())
}

function Get-SdkFromLocalProperties {
    $path = Join-Path $script:ProjectDir "local.properties"
    if (-not (Test-Path $path)) {
        return $null
    }
    $line = Get-Content $path -ErrorAction SilentlyContinue |
        Where-Object { $_ -match "^\s*sdk\.dir\s*=" } |
        Select-Object -Last 1
    if (-not $line) {
        return $null
    }
    $value = ($line -split "=", 2)[1].Trim()
    $value = $value -replace '\\:', ':'
    $value = $value -replace '\\\\', '\'
    return $value
}

function Get-AndroidSdk {
    $candidates = New-Object System.Collections.Generic.List[string]
    if ($env:ANDROID_HOME) {
        $candidates.Add($env:ANDROID_HOME)
    }
    if ($env:ANDROID_SDK_ROOT) {
        $candidates.Add($env:ANDROID_SDK_ROOT)
    }
    $localSdk = Get-SdkFromLocalProperties
    if ($localSdk) {
        $candidates.Add($localSdk)
    }
    $candidates.Add((Join-Path $env:LOCALAPPDATA "Android\Sdk"))
    $candidates.Add("C:\Android\Sdk")
    foreach ($candidate in $candidates) {
        if ($candidate -and (Test-Path $candidate)) {
            $hasAdb = Test-Path (Join-Path $candidate "platform-tools\adb.exe")
            $hasPlatform = Test-Path (Join-Path $candidate "platforms\android-34\android.jar")
            $hasBuildTools = Test-Path (Join-Path $candidate "build-tools\34.0.0\aapt2.exe")
            if ($hasAdb -or $hasPlatform -or $hasBuildTools) {
                return $candidate
            }
        }
    }
    return $null
}

function Get-SdkStatus {
    param([string]$Sdk)
    if (-not $Sdk) {
        return [pscustomobject]@{
            Path = $null
            Adb = $false
            Platform = $false
            BuildTools = $false
            Ready = $false
        }
    }
    $adb = Test-Path (Join-Path $Sdk "platform-tools\adb.exe")
    $platform = Test-Path (Join-Path $Sdk "platforms\android-34\android.jar")
    $buildTools = Test-Path (Join-Path $Sdk "build-tools\34.0.0\aapt2.exe")
    return [pscustomobject]@{
        Path = $Sdk
        Adb = $adb
        Platform = $platform
        BuildTools = $buildTools
        Ready = ($adb -and $platform -and $buildTools)
    }
}

function Get-Gradle {
    $candidates = New-Object System.Collections.Generic.List[string]
    if ($env:GRADLE_HOME) {
        $candidates.Add((Join-Path $env:GRADLE_HOME "bin\gradle.bat"))
    }
    $gradleRoot = Join-Path $env:USERPROFILE ".gradle"
    if (Test-Path $gradleRoot) {
        Get-ChildItem $gradleRoot -Directory -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -like "gradle-*" } |
            Sort-Object Name -Descending |
            ForEach-Object {
                Get-ChildItem $_.FullName -Directory -ErrorAction SilentlyContinue |
                    ForEach-Object {
                        $candidates.Add((Join-Path $_.FullName "bin\gradle.bat"))
                    }
            }
    }
    $command = Get-Command gradle.bat -ErrorAction SilentlyContinue
    if (-not $command) {
        $command = Get-Command gradle -ErrorAction SilentlyContinue
    }
    if ($command) {
        $candidates.Add($command.Source)
    }
    foreach ($candidate in $candidates) {
        if ($candidate -and (Test-Path $candidate)) {
            return $candidate
        }
    }
    return $null
}

function Get-Adb {
    param([string]$Sdk)
    if ($Sdk) {
        $adb = Join-Path $Sdk "platform-tools\adb.exe"
        if (Test-Path $adb) {
            return $adb
        }
    }
    $command = Get-Command adb.exe -ErrorAction SilentlyContinue
    if (-not $command) {
        $command = Get-Command adb -ErrorAction SilentlyContinue
    }
    if ($command) {
        return $command.Source
    }
    return $null
}

function Resolve-Toolchain {
    $jdk = Get-Jdk17
    $sdk = Get-AndroidSdk
    return [pscustomobject]@{
        Jdk = $jdk
        Sdk = $sdk
        Gradle = Get-Gradle
        Adb = Get-Adb $sdk
    }
}

function Set-ToolEnvironment {
    param(
        [string]$Jdk,
        [string]$Sdk
    )
    if ($Jdk) {
        $env:JAVA_HOME = $Jdk
        $jdkBin = Join-Path $Jdk "bin"
        if ($env:Path -notlike ("*" + $jdkBin + "*")) {
            $env:Path = $jdkBin + ";" + $env:Path
        }
    }
    if ($Sdk) {
        $env:ANDROID_HOME = $Sdk
        $env:ANDROID_SDK_ROOT = $Sdk
        $platformTools = Join-Path $Sdk "platform-tools"
        if ((Test-Path $platformTools) -and $env:Path -notlike ("*" + $platformTools + "*")) {
            $env:Path = $platformTools + ";" + $env:Path
        }
    }
}

function Write-LocalProperties {
    param([string]$Sdk)
    if (-not $Sdk) {
        return
    }
    $path = Join-Path $script:ProjectDir "local.properties"
    $escaped = $Sdk -replace '\\', '\\'
    $content = "sdk.dir=$escaped`n"
    $utf8 = New-Object System.Text.UTF8Encoding($false)
    [System.IO.File]::WriteAllText($path, $content, $utf8)
}

function Get-Config {
    $path = $ConfigPath
    if (-not $path) {
        $path = Join-Path $script:ToolDir "mediahub.config.json"
    } elseif (-not [System.IO.Path]::IsPathRooted($path)) {
        $path = Join-Path $script:Root $path
    }

    $values = [ordered]@{
        device = "192.168.1.107:5555"
        package = "ru.proektor.mediahub"
        activity = "ru.proektor.mediahub/.MainActivity"
        apk = "MediaHub/app/build/outputs/apk/debug/app-debug.apk"
        pluginPackage = "ru.proektor.mediahub.torrentplugin"
        pluginApk = "MediaHub/torrent-plugin/build/outputs/apk/debug/torrent-plugin-debug.apk"
        gradleTask = "assembleDebug"
        autostartService = "ru.proektor.mediahub/ru.proektor.mediahub.AutostartAccessibilityService"
    }

    if (Test-Path $path) {
        $raw = Get-Content $path -Raw
        if (-not [string]::IsNullOrWhiteSpace($raw)) {
            $configJson = $raw | ConvertFrom-Json
            foreach ($key in @($values.Keys)) {
                $property = $configJson.PSObject.Properties[$key]
                if ($property -and $null -ne $property.Value -and "$($property.Value)" -ne "") {
                    $values[$key] = [string]$property.Value
                }
            }
        }
    }

    $configObject = [pscustomobject]$values
    return $configObject
}

function Normalize-Device {
    param([string]$Value)
    if ([string]::IsNullOrWhiteSpace($Value)) {
        return $Value
    }
    $Value = $Value.Trim()
    if ($Value -match '^\d{1,3}(\.\d{1,3}){3}$') {
        return ($Value + ":5555")
    }
    return $Value
}

function Get-AdbDevices {
    param([string]$Adb)
    $result = Invoke-Native -FilePath $Adb -Arguments @("devices", "-l") -Name "adb devices" -Quiet
    $devices = @()
    foreach ($line in ($result.Text -split "`r?`n")) {
        if ($line -match '^(\S+)\s+(device|unauthorized|offline)\b(.*)$') {
            $serial = $Matches[1]
            $state = $Matches[2]
            $rest = $Matches[3]
            $model = ""
            if ($rest -match 'model:(\S+)') {
                $model = $Matches[1]
            }
            $devices += [pscustomobject]@{
                serial = $serial
                state = $state
                model = $model
            }
        }
    }
    return $devices
}

function Resolve-Device {
    param(
        [string]$Adb,
        [object]$Config,
        [string]$Requested,
        [int]$TimeoutSec,
        [switch]$NoConnect
    )

    $script:CurrentStep = "device"
    $wanted = Normalize-Device $Requested
    $devices = @(Get-AdbDevices $Adb)
    $match = $devices | Where-Object { $_.serial -eq $wanted } | Select-Object -First 1

    if (-not $match -and $wanted -and $wanted.Contains(":") -and -not $NoConnect) {
        Write-Human ("Подключение к " + $wanted + " ...") "Cyan"
        $connect = Invoke-Native -FilePath $Adb -Arguments @("connect", $wanted) -Name "adb connect" -AllowFailure -Quiet
        if ($connect.Text) {
            Write-Human $connect.Text
        }
        $deadline = (Get-Date).AddSeconds([Math]::Max(1, $TimeoutSec))
        while ((Get-Date) -lt $deadline) {
            Start-Sleep -Seconds 1
            $devices = @(Get-AdbDevices $Adb)
            $match = $devices | Where-Object { $_.serial -eq $wanted } | Select-Object -First 1
            if ($match -and $match.state -eq "device") {
                break
            }
        }
    }

    if (-not $match) {
        $connected = @($devices | Where-Object { $_.state -eq "device" })
        if (-not $script:ExplicitDevice -and -not $wanted -and $connected.Count -eq 1) {
            $match = $connected[0]
        } elseif (-not $script:ExplicitDevice -and $wanted -and $connected.Count -eq 1) {
            $match = $connected[0]
            Add-Warning ("Устройство " + $wanted + " не найдено, использую единственное подключённое: " + $match.serial)
        }
    }

    if (-not $match) {
        $known = ($devices | ForEach-Object { $_.serial + " [" + $_.state + "]" }) -join ", "
        if (-not $known) {
            $known = "нет"
        }
        throw ("ADB-устройство не найдено. Подключённые: " + $known + ". Укажите -Device <ip:port>.")
    }
    if ($match.state -eq "unauthorized") {
        throw ("Устройство " + $match.serial + " не авторизовано. Подтвердите отладку на проекторе.")
    }
    if ($match.state -ne "device") {
        throw ("Устройство " + $match.serial + " в состоянии " + $match.state + ".")
    }
    return $match
}

function Get-Component {
    param([object]$Config)
    if ($Config.activity -match '/') {
        return $Config.activity
    }
    return ($Config.package + "/" + $Config.activity)
}

function Get-ApkPath {
    param([object]$Config)
    $value = $Apk
    if (-not $value) {
        $value = $Config.apk
    }
    if ([System.IO.Path]::IsPathRooted($value)) {
        return $value
    }
    return (Join-Path $script:Root $value)
}

function Get-PluginApkPath {
    param([object]$Config)
    $value = $Config.pluginApk
    if (-not $value) {
        return $null
    }
    if ([System.IO.Path]::IsPathRooted($value)) {
        return $value
    }
    return (Join-Path $script:Root $value)
}

function Get-RequiredBuildTools {
    $tools = Resolve-Toolchain
    $missing = @()
    if (-not $tools.Jdk) {
        $missing += "JDK 17"
    }
    if (-not $tools.Sdk) {
        $missing += "Android SDK"
    }
    if (-not $tools.Gradle) {
        $missing += "Gradle 8.7"
    }
    if (-not $tools.Adb) {
        $missing += "ADB"
    }
    if ($missing.Count -gt 0) {
        throw ("Не найдено: " + ($missing -join ", ") + ". Запустите: mediahub.cmd setup")
    }
    $sdkStatus = Get-SdkStatus $tools.Sdk
    if (-not $sdkStatus.Platform) {
        throw "Android SDK: нет platforms;android-34. Запустите: mediahub.cmd setup"
    }
    if (-not $sdkStatus.BuildTools) {
        throw "Android SDK: нет build-tools;34.0.0. Запустите: mediahub.cmd setup"
    }
    Set-ToolEnvironment $tools.Jdk $tools.Sdk
    return $tools
}

function Get-RequiredAdb {
    $tools = Resolve-Toolchain
    if (-not $tools.Adb) {
        throw "ADB не найден. Запустите: mediahub.cmd setup"
    }
    Set-ToolEnvironment $tools.Jdk $tools.Sdk
    return $tools
}

function Invoke-Build {
    param(
        [object]$Tools,
        [object]$Config,
        [bool]$UseOffline
    )

    $script:CurrentStep = "build"
    Set-ToolEnvironment $Tools.Jdk $Tools.Sdk
    Write-LocalProperties $Tools.Sdk
    $started = Get-Date
    Write-Human "Сборка APK..." "Cyan"

    $gradleArgs = @("-p", $script:ProjectDir, $Config.gradleTask, "--console=plain")
    if ($UseOffline) {
        $gradleArgs += "--offline"
    }
    Invoke-Native -FilePath $Tools.Gradle -Arguments $gradleArgs -Name "gradle" | Out-Null

    $ms = [long]((Get-Date) - $started).TotalMilliseconds
    $apkPath = Get-ApkPath $Config
    if (-not (Test-Path $apkPath)) {
        throw ("Gradle завершился, но APK не найден: " + $apkPath)
    }
    $pluginPath = Get-PluginApkPath $Config
    if ($pluginPath -and (Test-Path $pluginPath)) {
        Add-Step "build-plugin" $true 0 $pluginPath
    }
    Add-Step "build" $true $ms $apkPath
    return [pscustomobject]@{
        Path = $apkPath
        PluginPath = $pluginPath
        Ms = $ms
    }
}

function Invoke-InstallApk {
    param(
        [object]$Tools,
        [object]$Config,
        [object]$DeviceInfo,
        [string]$ApkPath,
        [switch]$GrantPermissions
    )

    $script:CurrentStep = "install"
    if (-not (Test-Path $ApkPath)) {
        throw ("APK не найден: " + $ApkPath + ". Сначала выполните build.")
    }

    $started = Get-Date
    Write-Human ("Установка на " + $DeviceInfo.serial + " ...") "Cyan"
    $installArgs = @("-s", $DeviceInfo.serial, "install", "-r")
    if ($GrantPermissions) {
        $installArgs += "-g"
    }
    $installArgs += $ApkPath
    $result = $null
    for ($attempt = 1; $attempt -le 2; $attempt++) {
        $result = Invoke-Native -FilePath $Tools.Adb -Arguments $installArgs -Name "adb install" -AllowFailure
        if ($result.Text -match "Success") {
            break
        }
        if ($result.Text -match "INSTALL_FAILED_UPDATE_INCOMPATIBLE|signatures do not match") {
            throw "APK подписан другим ключом. Удалите приложение: mediahub.cmd uninstall -Force"
        }
        if ($attempt -lt 2) {
            Add-Warning ("adb install не удался, повтор через 1 с: " + $result.Text)
            Start-Sleep -Seconds 1
        }
    }

    if ($result.Text -notmatch "Success") {
        throw ("adb install не сообщил Success: " + $result.Text)
    }

    $ms = [long]((Get-Date) - $started).TotalMilliseconds
    Add-Step "install" $true $ms $DeviceInfo.serial
    return [pscustomobject]@{
        Ms = $ms
        Output = $result.Text
    }
}

function Invoke-LaunchApp {
    param(
        [object]$Tools,
        [object]$Config,
        [object]$DeviceInfo,
        [bool]$Verify
    )

    $script:CurrentStep = "launch"
    $component = Get-Component $Config

    if ($Verify) {
        Invoke-Native -FilePath $Tools.Adb -Arguments @(
            "-s", $DeviceInfo.serial, "logcat", "-c"
        ) -Name "adb logcat -c" -AllowFailure -Quiet | Out-Null
    }

    Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "am", "force-stop", $Config.package
    ) -Name "adb force-stop" -Quiet | Out-Null

    $started = Get-Date
    $result = Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "am", "start", "-W", "-n", $component
    ) -Name "adb am start"

    $launched = ($result.Text -match "Status: ok") -or ($result.Text -match "Warning: Activity not started")
    $ms = [long]((Get-Date) - $started).TotalMilliseconds
    Add-Step "launch" $launched $ms $component

    if (-not $launched) {
        throw ("Не удалось запустить " + $component + ": " + $result.Text)
    }
    return [pscustomobject]@{
        Ms = $ms
        Component = $component
        Output = $result.Text
    }
}

function Invoke-VerifyApp {
    param(
        [object]$Tools,
        [object]$Config,
        [object]$DeviceInfo
    )

    $script:CurrentStep = "verify"
    $started = Get-Date
    Start-Sleep -Seconds 2

    $activityDump = Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "dumpsys", "activity", "activities"
    ) -Name "dumpsys activity" -Quiet

    $resumed = ""
    foreach ($line in ($activityDump.Text -split "`r?`n")) {
        if ($line -match '(mResumedActivity|topResumedActivity).*?([A-Za-z0-9_\.]+/[A-Za-z0-9_\.\$]+)') {
            $resumed = $Matches[2]
            break
        }
    }

    $windowDump = Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "dumpsys", "window", "windows"
    ) -Name "dumpsys window" -Quiet

    $focused = ""
    foreach ($line in ($windowDump.Text -split "`r?`n")) {
        if ($line -match 'mCurrentFocus=.*?([A-Za-z0-9_\.]+/[A-Za-z0-9_\.\$]+)') {
            $focused = $Matches[1]
            break
        }
    }

    $logResult = Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "logcat", "-d", "-t", "400"
    ) -Name "adb logcat" -Quiet

    $crashed = $false
    $logLines = $logResult.Text -split "`r?`n"
    for ($index = 0; $index -lt $logLines.Count; $index++) {
        if ($logLines[$index] -match "FATAL EXCEPTION") {
            $last = [Math]::Min($index + 12, $logLines.Count - 1)
            $chunk = $logLines[$index..$last] -join "`n"
            if ($chunk -match [regex]::Escape($Config.package)) {
                $crashed = $true
                break
            }
        }
    }

    $launched = ($resumed -like ($Config.package + "*")) -or
        ($focused -like ($Config.package + "*")) -or
        ($activityDump.Text -match [regex]::Escape($Config.package))
    $ms = [long]((Get-Date) - $started).TotalMilliseconds
    Add-Step "verify" (-not $crashed) $ms $resumed

    return [pscustomobject]@{
        Resumed = $resumed
        Focused = $focused
        Crashed = $crashed
        Launched = $launched
        Ms = $ms
        Log = $logResult.Text
    }
}

function Invoke-Screenshot {
    param(
        [object]$Tools,
        [object]$DeviceInfo,
        [string]$Target
    )

    $script:CurrentStep = "screenshot"
    if (-not $Target) {
        $Target = Get-ScreenshotTarget -Name $null
    }
    $parent = Split-Path -Parent $Target
    if ($parent) {
        New-Item -ItemType Directory -Force $parent | Out-Null
    }

    $ok = $false
    $process = $null
    $stream = $null
    try {
        $psi = New-Object System.Diagnostics.ProcessStartInfo
        $psi.FileName = $Tools.Adb
        $psi.Arguments = "-s `"$($DeviceInfo.serial)`" exec-out screencap -p"
        $psi.UseShellExecute = $false
        $psi.RedirectStandardOutput = $true
        $psi.RedirectStandardError = $true
        $process = New-Object System.Diagnostics.Process
        $process.StartInfo = $psi
        Add-Log ("$ " + $Tools.Adb + " " + $psi.Arguments)
        [void]$process.Start()
        $stream = [System.IO.File]::Create($Target)
        $process.StandardOutput.BaseStream.CopyTo($stream)
        $stream.Close()
        $stream = $null
        if ($process.WaitForExit(15000)) {
            $stderr = $process.StandardError.ReadToEnd()
            if ($stderr) {
                Add-Log $stderr.TrimEnd()
            }
            $ok = ($process.ExitCode -eq 0) -and (Test-Path $Target) -and ((Get-Item $Target).Length -gt 0)
        } else {
            $process.Kill()
        }
    } catch {
        Add-Log ("screenshot exec-out failed: " + $_.Exception.Message)
    } finally {
        if ($stream) {
            $stream.Close()
        }
        if ($process) {
            try {
                if (-not $process.HasExited) {
                    $process.Kill()
                }
            } catch {
            }
        }
    }

    if (-not $ok) {
        if (Test-Path $Target) {
            Remove-Item $Target -Force -ErrorAction SilentlyContinue
        }
        $remote = "/sdcard/mediahub-screen.png"
        Invoke-Native -FilePath $Tools.Adb -Arguments @(
            "-s", $DeviceInfo.serial, "shell", "screencap", "-p", $remote
        ) -Name "adb screencap" -Quiet | Out-Null
        Invoke-Native -FilePath $Tools.Adb -Arguments @(
            "-s", $DeviceInfo.serial, "pull", $remote, $Target
        ) -Name "adb pull" -Quiet | Out-Null
        Invoke-Native -FilePath $Tools.Adb -Arguments @(
            "-s", $DeviceInfo.serial, "shell", "rm", $remote
        ) -Name "adb rm" -AllowFailure -Quiet | Out-Null
    }

    if (-not (Test-Path $Target) -or (Get-Item $Target).Length -eq 0) {
        throw ("Скриншот не создан: " + $Target)
    }
    return (Resolve-Path $Target).Path
}

function Invoke-Logcat {
    param(
        [object]$Tools,
        [object]$DeviceInfo,
        [int]$Count
    )
    $result = Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "logcat", "-d", "-t", "$Count"
    ) -Name "adb logcat" -Quiet
    return $result.Text
}

function Get-DeviceStatus {
    param(
        [object]$Tools,
        [object]$Config,
        [object]$DeviceInfo
    )

    $model = (Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "getprop", "ro.product.model"
    ) -Name "getprop model" -Quiet).Text.Trim()

    $android = (Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "getprop", "ro.build.version.release"
    ) -Name "getprop android" -Quiet).Text.Trim()

    $packageDump = (Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "dumpsys", "package", $Config.package
    ) -Name "dumpsys package" -Quiet).Text

    $versionName = ""
    $versionCode = ""
    $lastUpdate = ""
    if ($packageDump -match "versionName=([^\s]+)") {
        $versionName = $Matches[1]
    }
    if ($packageDump -match "versionCode=(\d+)") {
        $versionCode = $Matches[1]
    }
    if ($packageDump -match "lastUpdateTime=([^\r\n]+)") {
        $lastUpdate = $Matches[1].Trim()
    }

    $activityDump = (Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "dumpsys", "activity", "activities"
    ) -Name "dumpsys activity" -Quiet).Text
    $resumed = ""
    foreach ($line in ($activityDump -split "`r?`n")) {
        if ($line -match '(mResumedActivity|topResumedActivity).*?([A-Za-z0-9_\.]+/[A-Za-z0-9_\.\$]+)') {
            $resumed = $Matches[2]
            break
        }
    }

    $services = (Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "settings", "get", "secure", "enabled_accessibility_services"
    ) -Name "settings get" -Quiet).Text.Trim()
    $accessibility = (Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "settings", "get", "secure", "accessibility_enabled"
    ) -Name "settings get" -Quiet).Text.Trim()
    $autostart = ($services -like ("*" + $Config.autostartService + "*"))

    return [pscustomobject]@{
        model = $model
        android = $android
        versionName = $versionName
        versionCode = $versionCode
        lastUpdateTime = $lastUpdate
        resumedActivity = $resumed
        autostart = $autostart
        accessibilityEnabled = $accessibility
        accessibilityServices = $services
    }
}

function Get-KeyCode {
    param([string]$Token)
    $value = $Token.Trim().ToUpperInvariant()
    switch ($value) {
        "UP" { return "KEYCODE_DPAD_UP" }
        "DOWN" { return "KEYCODE_DPAD_DOWN" }
        "LEFT" { return "KEYCODE_DPAD_LEFT" }
        "RIGHT" { return "KEYCODE_DPAD_RIGHT" }
        "OK" { return "KEYCODE_DPAD_CENTER" }
        "CENTER" { return "KEYCODE_DPAD_CENTER" }
        "ENTER" { return "KEYCODE_ENTER" }
        "BACK" { return "KEYCODE_BACK" }
        "HOME" { return "KEYCODE_HOME" }
        "MENU" { return "KEYCODE_MENU" }
        "PLAY" { return "KEYCODE_MEDIA_PLAY" }
        "PAUSE" { return "KEYCODE_MEDIA_PAUSE" }
        "PLAY_PAUSE" { return "KEYCODE_MEDIA_PLAY_PAUSE" }
        "NEXT" { return "KEYCODE_MEDIA_NEXT" }
        "PREVIOUS" { return "KEYCODE_MEDIA_PREVIOUS" }
        "REWIND" { return "KEYCODE_MEDIA_REWIND" }
        "FAST_FORWARD" { return "KEYCODE_MEDIA_FAST_FORWARD" }
        default {
            if ($value -match '^\d+$') {
                return $value
            }
            if ($value -like "KEYCODE_*") {
                return $value
            }
            throw ("Неизвестная кнопка: " + $Token)
        }
    }
}

function Send-Key {
    param(
        [object]$Tools,
        [object]$DeviceInfo,
        [string]$Key,
        [int]$DelayMs = 300
    )
    $code = Get-KeyCode $Key
    Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "input", "keyevent", $code
    ) -Name ("input " + $code) -Quiet | Out-Null
    if ($DelayMs -gt 0) {
        Start-Sleep -Milliseconds $DelayMs
    }
    return $code
}

function Get-UiSnapshot {
    param(
        [object]$Tools,
        [object]$DeviceInfo,
        [switch]$AllNodes,
        [switch]$WaitIdle
    )

    $remote = "/sdcard/mediahub-ui.xml"
    $directory = Join-Path ([System.IO.Path]::GetTempPath()) "mediahub-deploy"
    New-Item -ItemType Directory -Force $directory | Out-Null
    $file = Join-Path $directory ("ui-" + (Get-Date -Format "yyyyMMdd-HHmmss-fff") + ".xml")

    Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "rm", $remote
    ) -Name "adb rm ui" -AllowFailure -Quiet | Out-Null

    $ok = $false
    $attempts = if ($WaitIdle) { 6 } else { 3 }
    $delay = if ($WaitIdle) { 700 } else { 500 }
    for ($attempt = 0; $attempt -lt $attempts; $attempt++) {
        $dump = Invoke-Native -FilePath $Tools.Adb -Arguments @(
            "-s", $DeviceInfo.serial, "shell", "timeout", "8", "uiautomator", "dump", "--compressed", $remote
        ) -Name "uiautomator dump" -AllowFailure -Quiet
        if ($dump.Text -match "dumped to") {
            Invoke-Native -FilePath $Tools.Adb -Arguments @(
                "-s", $DeviceInfo.serial, "pull", $remote, $file
            ) -Name "adb pull ui" -AllowFailure -Quiet | Out-Null
            if ((Test-Path $file) -and ((Get-Item $file).Length -gt 0)) {
                $ok = $true
                break
            }
        }
        Start-Sleep -Milliseconds $delay
    }

    Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "rm", $remote
    ) -Name "adb rm ui" -AllowFailure -Quiet | Out-Null

    if (-not $ok) {
        throw "Не удалось снять UI-дамп (uiautomator). Если включена анимация фона, используйте ui -Interactive."
    }

    $raw = [System.IO.File]::ReadAllText($file, [System.Text.Encoding]::UTF8)
    $xml = [xml]$raw
    $nodes = @()
    foreach ($node in $xml.SelectNodes("//node")) {
        $text = $node.GetAttribute("text")
        $resourceId = $node.GetAttribute("resource-id")
        $description = $node.GetAttribute("content-desc")
        $focused = ($node.GetAttribute("focused") -eq "true")
        if ($AllNodes -or $text -or $resourceId -or $description -or $focused) {
            $nodes += [pscustomobject]@{
                text = $text
                resourceId = $resourceId
                contentDescription = $description
                className = $node.GetAttribute("class")
                focused = $focused
                clickable = ($node.GetAttribute("clickable") -eq "true")
                focusable = ($node.GetAttribute("focusable") -eq "true")
                scrollable = ($node.GetAttribute("scrollable") -eq "true")
                selected = ($node.GetAttribute("selected") -eq "true")
                bounds = $node.GetAttribute("bounds")
            }
        }
    }

    $focusedNode = $xml.SelectSingleNode("//node[@focused='true']")
    $focusedInfo = $null
    if ($focusedNode) {
        $focusedInfo = [pscustomobject]@{
            text = $focusedNode.GetAttribute("text")
            resourceId = $focusedNode.GetAttribute("resource-id")
            contentDescription = $focusedNode.GetAttribute("content-desc")
            className = $focusedNode.GetAttribute("class")
            bounds = $focusedNode.GetAttribute("bounds")
        }
    }

    return [pscustomobject]@{
        Path = $file
        Xml = $xml
        Nodes = $nodes
        Focused = $focusedInfo
    }
}

function Get-UiNodeById {
    param(
        [object]$Snapshot,
        [string]$Id
    )
    return $Snapshot.Xml.SelectSingleNode("//node[@resource-id='$Id']")
}

function Get-UiNodeText {
    param(
        [object]$Snapshot,
        [string]$Id
    )
    $node = Get-UiNodeById $Snapshot $Id
    if ($node) {
        return $node.GetAttribute("text")
    }
    return $null
}

function Test-UiNode {
    param(
        [object]$Snapshot,
        [string]$Id
    )
    return ($null -ne (Get-UiNodeById $Snapshot $Id))
}

function Select-UiNodes {
    param(
        [object]$Snapshot,
        [string]$NodeId,
        [string]$Text,
        [switch]$Focus,
        [switch]$Selected,
        [switch]$Interactive
    )
    $nodes = @($Snapshot.Nodes)
    if ($NodeId) {
        $exact = @($nodes | Where-Object { $_.resourceId -eq $NodeId })
        if ($exact.Count -gt 0) {
            $nodes = $exact
        } else {
            $nodes = @($nodes | Where-Object {
                $_.resourceId -and $_.resourceId.IndexOf($NodeId, [System.StringComparison]::OrdinalIgnoreCase) -ge 0
            })
        }
    }
    if ($Text) {
        $nodes = @($nodes | Where-Object {
            ($_.text -and $_.text.IndexOf($Text, [System.StringComparison]::OrdinalIgnoreCase) -ge 0) -or
            ($_.contentDescription -and $_.contentDescription.IndexOf($Text, [System.StringComparison]::OrdinalIgnoreCase) -ge 0)
        })
    }
    if ($Focus) {
        $nodes = @($nodes | Where-Object { $_.focused })
    }
    if ($Selected) {
        $nodes = @($nodes | Where-Object { $_.selected })
    }
    if ($Interactive) {
        $nodes = @($nodes | Where-Object { $_.clickable -or $_.focusable -or $_.selected })
    }
    return $nodes
}

function Get-UiNodeSummary {
    param(
        [object]$Node,
        [switch]$Compact
    )
    $summary = [ordered]@{}
    if ($Node.resourceId) {
        $summary.resourceId = $Node.resourceId
    }
    if ($Node.text) {
        $summary.text = $Node.text
    }
    if (-not $Compact) {
        if ($Node.contentDescription) {
            $summary.contentDescription = $Node.contentDescription
        }
        if ($Node.className) {
            $summary.className = $Node.className
        }
        if ($Node.bounds) {
            $summary.bounds = $Node.bounds
        }
        if ($Node.clickable) {
            $summary.clickable = $true
        }
        if ($Node.focusable) {
            $summary.focusable = $true
        }
        if ($Node.scrollable) {
            $summary.scrollable = $true
        }
    }
    if ($Node.focused) {
        $summary.focused = $true
    }
    if ($Node.selected) {
        $summary.selected = $true
    }
    return $summary
}

function Get-UiPointSummary {
    param([object]$Node)
    $point = [ordered]@{}
    if ($Node.resourceId) {
        $point.id = $Node.resourceId
    }
    if ($Node.text) {
        $point.text = $Node.text
    }
    if ($Node.contentDescription) {
        $point.desc = $Node.contentDescription
    }
    $center = Get-BoundsCenter $Node.bounds
    if ($center) {
        $point.x = $center.X
        $point.y = $center.Y
    }
    if ($Node.focused) {
        $point.focused = $true
    }
    if ($Node.selected) {
        $point.selected = $true
    }
    if ($Node.clickable) {
        $point.clickable = $true
    }
    if ($Node.focusable) {
        $point.focusable = $true
    }
    if ($Node.scrollable) {
        $point.scrollable = $true
    }
    return $point
}

function Get-UiRecords {
    param([object]$Snapshot)
    $records = @()
    foreach ($node in $Snapshot.Nodes) {
        $signature = @(
            [string]$node.resourceId,
            [string]$node.text,
            [string]$node.contentDescription,
            [string]$node.className,
            [string]$node.focused,
            [string]$node.selected,
            [string]$node.clickable,
            [string]$node.focusable,
            [string]$node.scrollable,
            [string]$node.bounds
        ) -join [char]31
        $records += [pscustomobject]@{
            signature = $signature
            text = $node.text
            resourceId = $node.resourceId
            contentDescription = $node.contentDescription
            className = $node.className
            focused = $node.focused
            selected = $node.selected
            clickable = $node.clickable
            focusable = $node.focusable
            scrollable = $node.scrollable
            bounds = $node.bounds
        }
    }
    return $records
}

function Get-UiBaselinePath {
    $directory = Join-Path ([System.IO.Path]::GetTempPath()) "mediahub-deploy"
    New-Item -ItemType Directory -Force $directory | Out-Null
    return (Join-Path $directory "ui-baseline.json")
}

function Read-UiBaseline {
    param([string]$Path)
    if (-not (Test-Path $Path)) {
        return @()
    }
    try {
        $raw = [System.IO.File]::ReadAllText($Path, [System.Text.Encoding]::UTF8)
        if ([string]::IsNullOrWhiteSpace($raw)) {
            return @()
        }
        $object = $raw | ConvertFrom-Json
        if ($object -and $object.nodes) {
            return @($object.nodes)
        }
    } catch {
    }
    return @()
}

function Write-UiBaseline {
    param(
        [string]$Path,
        [object[]]$Records
    )
    $object = [ordered]@{
        savedAt = (Get-Date).ToString("o")
        nodes = @($Records)
    }
    $jsonText = ConvertTo-Json -InputObject $object -Depth 5 -Compress
    $utf8 = New-Object System.Text.UTF8Encoding($false)
    [System.IO.File]::WriteAllText($Path, $jsonText, $utf8)
}

function Get-BoundsCenter {
    param([string]$Bounds)
    if ($Bounds -match '^\[(\d+),(\d+)\]\[(\d+),(\d+)\]$') {
        return [pscustomobject]@{
            X = [int](([int]$Matches[1] + [int]$Matches[3]) / 2)
            Y = [int](([int]$Matches[2] + [int]$Matches[4]) / 2)
        }
    }
    return $null
}

function Send-Tap {
    param(
        [object]$Tools,
        [object]$DeviceInfo,
        [int]$X,
        [int]$Y,
        [int]$DelayMs = 300
    )
    Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "input", "tap", "$X", "$Y"
    ) -Name "input tap" -Quiet | Out-Null
    if ($DelayMs -gt 0) {
        Start-Sleep -Milliseconds $DelayMs
    }
}

function Invoke-ClickNode {
    param(
        [object]$Tools,
        [object]$DeviceInfo,
        [string]$NodeId,
        [string]$Text,
        [int]$WaitSec = 5,
        [string]$StepName = "click"
    )
    $script:CurrentStep = $StepName
    $deadline = (Get-Date).AddSeconds([Math]::Max(1, $WaitSec))

    if (-not $Text -and $NodeId) {
        try {
            $hierarchy = Get-ViewHierarchy -Tools $Tools -DeviceInfo $DeviceInfo -Config $script:Config
            $foundNodes = @(Select-ViewNodes -Hierarchy $hierarchy -NodeId $NodeId)
            if ($foundNodes.Count -gt 0) {
                $node = $foundNodes[0]
                Send-Tap -Tools $Tools -DeviceInfo $DeviceInfo -X $node.x -Y $node.y -DelayMs 400
                Add-Step $StepName $true 0 ($node.resourceId + " @ " + $node.x + "," + $node.y)
                return [pscustomobject]@{
                    Node = $node
                    X = $node.x
                    Y = $node.y
                    Dump = $null
                }
            }
        } catch {
            Add-Log ("view hierarchy click failed: " + $_.Exception.Message)
        }
    }

    $lastSnapshot = $null
    do {
        $snapshot = Get-UiSnapshot -Tools $Tools -DeviceInfo $DeviceInfo
        $lastSnapshot = $snapshot
        $foundNodes = @(Select-UiNodes -Snapshot $snapshot -NodeId $NodeId -Text $Text)
        if ($foundNodes.Count -gt 0) {
            $node = $foundNodes[0]
            $center = Get-BoundsCenter $node.bounds
            if (-not $center) {
                throw ("Не удалось разобрать bounds: " + $node.bounds)
            }
            Send-Tap -Tools $Tools -DeviceInfo $DeviceInfo -X $center.X -Y $center.Y -DelayMs 400
            Add-Step $StepName $true 0 ($node.resourceId + " @ " + $center.X + "," + $center.Y)
            return [pscustomobject]@{
                Node = $node
                X = $center.X
                Y = $center.Y
                Dump = $snapshot.Path
            }
        }
        if ((Get-Date) -ge $deadline) {
            break
        }
        Start-Sleep -Milliseconds 500
    } while ($true)
    throw ("Не найден элемент для click: " + $NodeId + " " + $Text + "; dump: " + $(if ($lastSnapshot) { $lastSnapshot.Path } else { "" }))
}

function Invoke-AssertNode {
    param(
        [object]$Tools,
        [object]$DeviceInfo,
        [string]$NodeId,
        [string]$Text,
        [switch]$Focus,
        [switch]$Selected,
        [switch]$Absent,
        [int]$WaitSec = 0,
        [string]$StepName = "assert"
    )
    $script:CurrentStep = $StepName
    $deadline = (Get-Date).AddSeconds([Math]::Max(0, $WaitSec))
    $lastSnapshot = $null
    $lastMatches = @()
    $success = $false
    $usedViewHierarchy = $false

    if (-not $Text) {
        do {
            $hierarchy = $null
            try {
                $hierarchy = Get-ViewHierarchy -Tools $Tools -DeviceInfo $DeviceInfo -Config $script:Config
            } catch {
                Add-Log ("view hierarchy assert failed: " + $_.Exception.Message)
            }
            if ($null -eq $hierarchy) {
                if ((Get-Date) -ge $deadline) {
                    break
                }
                Start-Sleep -Milliseconds 300
                continue
            }
            $usedViewHierarchy = $true
            $lastMatches = @(Select-ViewNodes -Hierarchy $hierarchy -NodeId $NodeId -Focus:$Focus -Selected:$Selected)
            if ($Absent) {
                $success = ($lastMatches.Count -eq 0)
            } else {
                $success = ($lastMatches.Count -gt 0)
            }
            if ($success -or (Get-Date) -ge $deadline) {
                break
            }
            Start-Sleep -Milliseconds 300
        } while ($true)

        if ($success) {
            $matched = if ($lastMatches.Count -gt 0) { $lastMatches[0] } else { $null }
            Add-Step $StepName $true 0 ($NodeId + " " + $Text)
            return [pscustomobject]@{
                Matched = $lastMatches.Count
                Node = $matched
                Dump = $null
            }
        }
        if ($usedViewHierarchy) {
            $found = if ($lastMatches.Count -gt 0) {
                "найдено: " + $lastMatches[0].resourceId
            } else {
                "не найдено"
            }
            throw ("Assert не прошёл: Id=" + $NodeId + " Text=" + $Text + " Focus=" + [bool]$Focus + " Selected=" + [bool]$Selected + " Absent=" + [bool]$Absent + "; " + $found)
        }
    }

    do {
        $lastSnapshot = Get-UiSnapshot -Tools $Tools -DeviceInfo $DeviceInfo
        $lastMatches = @(Select-UiNodes -Snapshot $lastSnapshot -NodeId $NodeId -Text $Text -Focus:$Focus -Selected:$Selected)
        if ($Absent) {
            $success = ($lastMatches.Count -eq 0)
        } else {
            $success = ($lastMatches.Count -gt 0)
        }
        if ($success) {
            break
        }
        if ((Get-Date) -ge $deadline) {
            break
        }
        Start-Sleep -Milliseconds 400
    } while ($true)

    if (-not $success) {
        $found = if ($lastMatches.Count -gt 0) {
            "найдено: " + $lastMatches[0].resourceId + " " + $lastMatches[0].text
        } else {
            "не найдено"
        }
        throw ("Assert не прошёл: Id=" + $NodeId + " Text=" + $Text + " Focus=" + [bool]$Focus + " Selected=" + [bool]$Selected + " Absent=" + [bool]$Absent + "; " + $found + "; dump: " + $lastSnapshot.Path)
    }

    $matched = if ($lastMatches.Count -gt 0) { $lastMatches[0] } else { $null }
    Add-Step $StepName $true 0 ($NodeId + " " + $Text)
    return [pscustomobject]@{
        Matched = $lastMatches.Count
        Node = $matched
        Dump = $lastSnapshot.Path
    }
}

function Get-TabInfo {
    param([string]$Name)
    $map = @{
        "home" = [pscustomobject]@{ Name = "home"; Index = 0; Id = "ru.proektor.mediahub:id/tabHome" }
        "tv" = [pscustomobject]@{ Name = "tv"; Index = 1; Id = "ru.proektor.mediahub:id/tabTv" }
        "iptv" = [pscustomobject]@{ Name = "tv"; Index = 1; Id = "ru.proektor.mediahub:id/tabTv" }
        "online" = [pscustomobject]@{ Name = "online"; Index = 2; Id = "ru.proektor.mediahub:id/tabOnline" }
        "files" = [pscustomobject]@{ Name = "files"; Index = 3; Id = "ru.proektor.mediahub:id/tabFiles" }
        "torrents" = [pscustomobject]@{ Name = "torrents"; Index = 4; Id = "ru.proektor.mediahub:id/tabTorrents" }
        "apps" = [pscustomobject]@{ Name = "apps"; Index = 5; Id = "ru.proektor.mediahub:id/tabApps" }
        "settings" = [pscustomobject]@{ Name = "settings"; Index = 6; Id = "ru.proektor.mediahub:id/tabSettings" }
    }
    $key = $Name.ToLowerInvariant()
    if (-not $map.ContainsKey($key)) {
        throw ("Неизвестная вкладка: " + $Name + ". Доступно: home, tv, online, files, torrents, apps, settings.")
    }
    return $map[$key]
}

function ConvertTo-ShellValue {
    param([string]$Value)
    return ('"' + $Value.Replace('"', '\"') + '"')
}

function Get-ResumedActivity {
    param(
        [object]$Tools,
        [object]$DeviceInfo
    )
    $result = Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "dumpsys", "activity", "activities"
    ) -Name "dumpsys activity" -Quiet
    $component = ""
    foreach ($line in ($result.Text -split "`r?`n")) {
        if ($line -match '(mResumedActivity|topResumedActivity).*?([A-Za-z0-9_\.]+/[A-Za-z0-9_\.\$]+)') {
            $component = $Matches[2]
            break
        }
    }
    if (-not $component) {
        throw "Не удалось определить активность (mResumedActivity)."
    }
    $short = ($component -split "/")[-1]
    $short = $short.TrimStart([char]'.')
    return [pscustomobject]@{
        Component = $component
        Short = $short
    }
}

function Get-ViewHierarchy {
    param(
        [object]$Tools,
        [object]$DeviceInfo,
        [object]$Config
    )
    $resumed = Get-ResumedActivity -Tools $Tools -DeviceInfo $DeviceInfo
    $result = Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "dumpsys", "activity", "top"
    ) -Name "dumpsys activity top" -Quiet
    $lines = @($result.Text -split "`r?`n")

    $start = -1
    for ($index = 0; $index -lt $lines.Count; $index++) {
        if ($lines[$index] -match '^\s*ACTIVITY\s+(\S+)') {
            if ($Matches[1] -eq $resumed.Component) {
                $start = $index
                break
            }
        }
    }
    if ($start -lt 0) {
        return $null
    }

    $end = $lines.Count
    for ($index = $start + 1; $index -lt $lines.Count; $index++) {
        if ($lines[$index] -match '^\s*ACTIVITY\s+') {
            $end = $index
            break
        }
    }

    $hierarchyStart = -1
    for ($index = $start; $index -lt $end; $index++) {
        if ($lines[$index] -match '^\s*View Hierarchy:\s*$') {
            $hierarchyStart = $index + 1
            break
        }
    }
    if ($hierarchyStart -lt 0) {
        return $null
    }

    $nodes = @()
    $stack = New-Object System.Collections.Generic.List[object]
    $screenWidth = 0
    $screenHeight = 0
    for ($index = $hierarchyStart; $index -lt $end; $index++) {
        $line = $lines[$index]
        if ([string]::IsNullOrWhiteSpace($line)) {
            continue
        }
        if ($line -notmatch '^(?<indent>\s*)(?<class>[^\s{]+)(?:\{(?<body>[^}]*)\})?\s*$') {
            if ($line -match '^\s{0,4}\S') {
                break
            }
            continue
        }

        $indent = $Matches["indent"].Length
        $className = $Matches["class"]
        $body = $Matches["body"]
        if ($null -eq $body) {
            continue
        }

        while ($stack.Count -gt 0 -and $stack[$stack.Count - 1].Indent -ge $indent) {
            $stack.RemoveAt($stack.Count - 1)
        }
        $parentX = 0
        $parentY = 0
        if ($stack.Count -gt 0) {
            $parentX = $stack[$stack.Count - 1].X
            $parentY = $stack[$stack.Count - 1].Y
        }

        $content = $body -replace '^[0-9a-f]+\s*', ''
        $boundsMatch = [regex]::Match($content, '(-?\d+),(-?\d+)-(-?\d+),(-?\d+)')
        $left = 0
        $top = 0
        $right = 0
        $bottom = 0
        $flags = ""
        $hasBounds = $false
        if ($boundsMatch.Success) {
            $hasBounds = $true
            $left = [int]$boundsMatch.Groups[1].Value
            $top = [int]$boundsMatch.Groups[2].Value
            $right = [int]$boundsMatch.Groups[3].Value
            $bottom = [int]$boundsMatch.Groups[4].Value
            $flags = $content.Substring(0, $boundsMatch.Index).Trim()
        } else {
            $flags = $content.Trim()
        }

        $absLeft = $parentX + $left
        $absTop = $parentY + $top
        $absRight = $parentX + $right
        $absBottom = $parentY + $bottom
        if ($absLeft -eq 0 -and $absTop -eq 0) {
            $screenWidth = [Math]::Max($screenWidth, $absRight)
            $screenHeight = [Math]::Max($screenHeight, $absBottom)
        }

        $id = ""
        $idMatch = [regex]::Match($content, '#[0-9a-f]+\s+(\S+)')
        if ($idMatch.Success) {
            $id = $idMatch.Groups[1].Value
            if ($id -like "app:id/*") {
                $id = $Config.package + ":id/" + $id.Substring("app:id/".Length)
            }
        }

        $flagParts = @($flags -split '\s+' | Where-Object { $_ })
        $firstFlags = if ($flagParts.Count -gt 0) { $flagParts[0] } else { "" }
        $secondFlags = if ($flagParts.Count -gt 1) { $flagParts[1] } else { "" }
        $visible = $firstFlags.StartsWith("V")
        $clickable = $firstFlags.Contains("C")
        $focusable = $firstFlags.Contains("F")
        $selected = $secondFlags.Contains("S")
        $focused = $secondFlags.Contains("F")

        $hasSize = ($absRight -gt $absLeft) -and ($absBottom -gt $absTop)
        if ($hasSize -and ($id -or ($visible -and ($clickable -or $focusable)))) {
            $nodes += [pscustomobject]@{
                resourceId = $id
                text = $null
                contentDescription = $null
                className = $className
                bounds = "[$absLeft,$absTop][$absRight,$absBottom]"
                x = [int](($absLeft + $absRight) / 2)
                y = [int](($absTop + $absBottom) / 2)
                focused = $focused
                selected = $selected
                clickable = $clickable
                focusable = $focusable
                scrollable = $false
                visible = $visible
            }
        }

        $stack.Add([pscustomobject]@{
            Indent = $indent
            X = $absLeft
            Y = $absTop
            HasBounds = $hasBounds
        })
    }

    if ($screenWidth -gt 0 -and $screenHeight -gt 0) {
        $nodes = @($nodes | Where-Object {
            $_.x -ge 0 -and $_.x -lt $screenWidth -and $_.y -ge 0 -and $_.y -lt $screenHeight
        })
    }

    return [pscustomobject]@{
        Component = $resumed.Component
        Nodes = $nodes
    }
}

function Select-ViewNodes {
    param(
        [object]$Hierarchy,
        [string]$NodeId,
        [switch]$Focus,
        [switch]$Selected,
        [switch]$Interactive
    )
    if ($null -eq $Hierarchy) {
        return @()
    }
    $nodes = @($Hierarchy.Nodes)
    $nodes = @($nodes | Where-Object { $_.visible })
    if ($NodeId) {
        $name = ($NodeId -split '/')[-1]
        $exact = @($nodes | Where-Object { $_.resourceId -eq $NodeId -or ($_.resourceId -and ($_.resourceId -split '/')[-1] -eq $name) })
        if ($exact.Count -gt 0) {
            $nodes = $exact
        } else {
            $nodes = @($nodes | Where-Object {
                $_.resourceId -and $_.resourceId.IndexOf($NodeId, [System.StringComparison]::OrdinalIgnoreCase) -ge 0
            })
        }
    }
    if ($Focus) {
        $nodes = @($nodes | Where-Object { $_.focused })
    }
    if ($Selected) {
        $nodes = @($nodes | Where-Object { $_.selected })
    }
    if ($Interactive) {
        $nodes = @($nodes | Where-Object { $_.clickable -or $_.selected -or ($_.focusable -and $_.resourceId) })
    }
    return $nodes
}

function Get-PrefsState {
    param(
        [object]$Tools,
        [object]$Config,
        [object]$DeviceInfo
    )
    $result = Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "run-as", $Config.package,
        "grep", "-E", "-e", "background_enabled", "-e", "background_dim",
        "-e", "background_animated", "-e", "autostart", "-e", "last_tab",
        "shared_prefs/mediahub.xml"
    ) -Name "read prefs" -AllowFailure -Quiet

    $text = $result.Text
    $state = [ordered]@{}
    $fields = @(
        @{ Key = "background_enabled"; Name = "background"; Type = "bool" },
        @{ Key = "background_dim"; Name = "dim"; Type = "int" },
        @{ Key = "background_animated"; Name = "animated"; Type = "bool" },
        @{ Key = "autostart"; Name = "autostart"; Type = "bool" },
        @{ Key = "last_tab"; Name = "tabIndex"; Type = "int" }
    )
    foreach ($pair in $fields) {
        $value = $null
        if ($pair.Type -eq "string") {
            $match = [regex]::Match($text, '<string name="' + [regex]::Escape($pair.Key) + '">([^<]*)</string>')
            if ($match.Success) {
                $value = [System.Net.WebUtility]::HtmlDecode($match.Groups[1].Value)
            }
        } else {
            $match = [regex]::Match($text, '<(?:boolean|int|long) name="' + [regex]::Escape($pair.Key) + '" value="([^"]*)"')
            if ($match.Success) {
                if ($pair.Type -eq "int") {
                    $value = [int]$match.Groups[1].Value
                } else {
                    $value = ($match.Groups[1].Value -eq "true")
                }
            }
        }
        if ($null -ne $value) {
            $state[$pair.Name] = $value
        }
    }

    if ($state.Contains("tabIndex")) {
        $tabNames = @("home", "tv", "online", "files", "torrents", "apps", "settings")
        $tabIndex = [int]$state["tabIndex"]
        if ($tabIndex -ge 0 -and $tabIndex -lt $tabNames.Count) {
            $state["tab"] = $tabNames[$tabIndex]
        }
        $state.Remove("tabIndex")
    }

    if ($state.Count -eq 0) {
        if ($result.Text) {
            Add-Log $result.Text
        }
        return [pscustomobject]@{
            Available = $false
            State = $state
            Error = "Не удалось прочитать настройки через run-as."
        }
    }
    return [pscustomobject]@{
        Available = $true
        State = $state
        Error = $null
    }
}

function Set-BackgroundAnimation {
    param(
        [object]$Tools,
        [object]$Config,
        [object]$DeviceInfo,
        [bool]$Enabled
    )
    $state = Get-PrefsState -Tools $Tools -Config $Config -DeviceInfo $DeviceInfo
    if (-not $state.Available) {
        return $false
    }
    $current = if ($state.State.Contains("animated")) { [bool]$state.State["animated"] } else { $true }
    if ($current -eq $Enabled) {
        return $false
    }
    Invoke-OpenTab -Tools $Tools -Config $Config -DeviceInfo $DeviceInfo -Name "settings" -WaitMs 500 | Out-Null
    Invoke-ClickNode -Tools $Tools -DeviceInfo $DeviceInfo -NodeId "ru.proektor.mediahub:id/catBackground" -WaitSec 5 -StepName "animation-category" | Out-Null
    Start-Sleep -Milliseconds 300
    Invoke-ClickNode -Tools $Tools -DeviceInfo $DeviceInfo -NodeId "ru.proektor.mediahub:id/animation" -WaitSec 5 -StepName "animation-toggle" | Out-Null
    Start-Sleep -Milliseconds 500
    $after = Get-PrefsState -Tools $Tools -Config $Config -DeviceInfo $DeviceInfo
    $value = if ($after.State.Contains("animated")) { [bool]$after.State["animated"] } else { $true }
    if ($value -ne $Enabled) {
        Add-Warning ("Не удалось изменить анимацию фона на " + $(if ($Enabled) { "включённую" } else { "выключенную" }) + ".")
        return $false
    }
    return $true
}

function Get-FreeTcpPort {
    $listener = New-Object System.Net.Sockets.TcpListener([System.Net.IPAddress]::Loopback, 0)
    $listener.Start()
    try {
        return [int]$listener.LocalEndpoint.Port
    } finally {
        $listener.Stop()
    }
}

function Get-PluginPin {
    param(
        [object]$Tools,
        [object]$Config,
        [object]$DeviceInfo
    )
    if ($script:TorrentPin) {
        return $script:TorrentPin
    }
    if (-not $Config.pluginPackage) {
        throw "В конфиге не задан pluginPackage."
    }
    $result = Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "run-as", $Config.pluginPackage,
        "grep", "web_pin", "shared_prefs/torrent_plugin.xml"
    ) -Name "read plugin pin" -AllowFailure -Quiet
    $match = [regex]::Match($result.Text, '<string name="web_pin">(\d{6})</string>')
    if (-not $match.Success) {
        throw "Не удалось прочитать PIN торрент-плагина через run-as. Плагин должен быть debug-сборкой."
    }
    $script:TorrentPin = $match.Groups[1].Value
    return $script:TorrentPin
}

function Test-PluginInstalled {
    param(
        [object]$Tools,
        [object]$Config,
        [object]$DeviceInfo
    )
    if (-not $Config.pluginPackage) {
        return $false
    }
    $result = Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "pm", "path", $Config.pluginPackage
    ) -Name "plugin installed" -AllowFailure -Quiet
    return ($result.Text -match "package:")
}

function Get-PluginHttpPorts {
    param(
        [object]$Tools,
        [object]$DeviceInfo
    )
    $ports = New-Object System.Collections.Generic.List[int]
    foreach ($file in @("/proc/net/tcp", "/proc/net/tcp6")) {
        $result = Invoke-Native -FilePath $Tools.Adb -Arguments @(
            "-s", $DeviceInfo.serial, "shell", "cat", $file
        ) -Name "plugin ports" -AllowFailure -Quiet
        foreach ($line in ($result.Text -split "`r?`n")) {
            if ($line -notmatch '^\s*\d+:\s+\S+:([0-9A-Fa-f]{4})\s+\S+\s+0A\s') {
                continue
            }
            $port = [Convert]::ToInt32($Matches[1], 16)
            if ($port -ge 8080 -and $port -le 8090 -and -not $ports.Contains($port)) {
                $ports.Add($port)
            }
        }
    }
    return @($ports)
}

function Open-PluginSession {
    param(
        [object]$Tools,
        [object]$Config,
        [object]$DeviceInfo,
        [int]$ProbeTimeoutSec = 2
    )
    if (-not (Test-PluginInstalled -Tools $Tools -Config $Config -DeviceInfo $DeviceInfo)) {
        return $null
    }
    $pin = Get-PluginPin -Tools $Tools -Config $Config -DeviceInfo $DeviceInfo
    $ports = @(Get-PluginHttpPorts -Tools $Tools -DeviceInfo $DeviceInfo)
    if ($ports.Count -eq 0) {
        $ports = @(8080)
    }
    $localPort = Get-FreeTcpPort
    foreach ($remotePort in $ports) {
        $forward = Invoke-Native -FilePath $Tools.Adb -Arguments @(
            "-s", $DeviceInfo.serial, "forward", ("tcp:" + $localPort), ("tcp:" + $remotePort)
        ) -Name "adb forward" -AllowFailure -Quiet
        if ($forward.Code -ne 0) {
            continue
        }
        try {
            $url = "http://127.0.0.1:$localPort/api/status?pin=$pin"
            $response = Invoke-WebRequest -UseBasicParsing -Uri $url -TimeoutSec ([Math]::Max(1, $ProbeTimeoutSec))
            $status = $response.Content | ConvertFrom-Json
            return [pscustomobject]@{
                Port = $localPort
                RemotePort = $remotePort
                Pin = $pin
                Status = $status
                Tools = $Tools
                Serial = $DeviceInfo.serial
            }
        } catch {
            Add-Log ("plugin probe " + $remotePort + " failed: " + $_.Exception.Message)
            Invoke-Native -FilePath $Tools.Adb -Arguments @(
                "-s", $DeviceInfo.serial, "forward", "--remove", ("tcp:" + $localPort)
            ) -Name "adb forward remove" -AllowFailure -Quiet | Out-Null
        }
    }
    return $null
}

function Close-PluginSession {
    param([object]$Session)
    if ($null -eq $Session) {
        return
    }
    Invoke-Native -FilePath $Session.Tools.Adb -Arguments @(
        "-s", $Session.Serial, "forward", "--remove", ("tcp:" + $Session.Port)
    ) -Name "adb forward remove" -AllowFailure -Quiet | Out-Null
}

function Invoke-PluginRequest {
    param(
        [object]$Session,
        [string]$Path,
        [string]$Method = "GET",
        [object]$Body = $null,
        [string]$InFile,
        [int]$TimeoutSec = 30
    )
    $join = if ($Path.Contains("?")) { "&" } else { "?" }
    $url = "http://127.0.0.1:$($Session.Port)$Path$join" + "pin=" + [System.Uri]::EscapeDataString($Session.Pin)
    $params = @{
        Uri = $url
        UseBasicParsing = $true
        Method = $Method
        TimeoutSec = [Math]::Max(1, $TimeoutSec)
    }
    if ($InFile) {
        $params["InFile"] = $InFile
        $params["ContentType"] = "application/octet-stream"
    } elseif ($null -ne $Body) {
        $params["Body"] = $Body
        $params["ContentType"] = "application/x-www-form-urlencoded"
    }
    try {
        return Invoke-WebRequest @params
    } catch {
        $details = $_.ErrorDetails.Message
        if (-not [string]::IsNullOrWhiteSpace($details)) {
            throw ("HTTP error: " + $details)
        }
        $response = $_.Exception.Response
        if ($null -ne $response) {
            if ($response -is [System.Net.Http.HttpResponseMessage]) {
                throw ("HTTP " + [int]$response.StatusCode + ": " + $response.ReasonPhrase)
            }
            $reader = New-Object System.IO.StreamReader($response.GetResponseStream())
            $text = $reader.ReadToEnd()
            $reader.Dispose()
            throw ("HTTP " + [int]$response.StatusCode + ": " + $text)
        }
        throw
    }
}

function Get-TorrentSummary {
    param(
        [object]$Status,
        [bool]$WithFiles = $false,
        [int]$MaxFiles = 50
    )
    $items = New-Object System.Collections.Generic.List[object]
    foreach ($t in @($Status.torrents)) {
        $item = [ordered]@{
            hash = $t.hash
            name = $t.name
            state = $t.state
            percent = [math]::Round(([double]$t.progress) * 100, 1)
            peers = [int]$t.peers
            seeds = [int]$t.seeds
            rate = [long]$t.downloadRate
            done = [long]$t.done
            size = [long]$t.size
            paused = [bool]$t.paused
            detached = [bool]$t.detached
            finished = [bool]$t.finished
            error = $t.error
        }
        if ($t.awaitingSelection) {
            $item["awaitingSelection"] = $true
        }
        if ($WithFiles) {
            $files = @($t.files)
            $limited = @($files | Select-Object -First ([Math]::Max(1, $MaxFiles)))
            $item["files"] = @($limited | ForEach-Object {
                [ordered]@{
                    path = $_.path
                    size = [long]$_.size
                    done = [long]$_.done
                    percent = [math]::Round(([double]$_.progress) * 100, 1)
                    wanted = [bool]$_.wanted
                }
            })
            if ($files.Count -gt $limited.Count) {
                $item["filesTruncated"] = $true
            }
        }
        $items.Add($item)
    }
    return [ordered]@{
        installed = $true
        running = [bool]$Status.running
        webUrl = $Status.webUrl
        pin = $Status.pin
        savePath = $Status.savePath
        freeSpace = [long]$Status.freeSpace
        totalSpace = [long]$Status.totalSpace
        dhtRunning = [bool]$Status.dhtRunning
        dhtNodes = [int]$Status.dhtNodes
        warning = $Status.warning
        error = $Status.error
        torrents = $items.ToArray()
    }
}

function Resolve-TorrentEntry {
    param(
        [object]$Status,
        [string]$Target
    )
    if ([string]::IsNullOrWhiteSpace($Target)) {
        throw "Укажите hash или имя торрента."
    }
    $items = @($Status.torrents)
    $exact = @($items | Where-Object { $_.hash -ieq $Target })
    if ($exact.Count -eq 1) {
        return $exact[0]
    }
    $matches = @($items | Where-Object {
        ($_.hash -and $_.hash.StartsWith($Target, [System.StringComparison]::OrdinalIgnoreCase)) -or
        ($_.name -and $_.name.IndexOf($Target, [System.StringComparison]::OrdinalIgnoreCase) -ge 0)
    })
    if ($matches.Count -eq 1) {
        return $matches[0]
    }
    if ($matches.Count -eq 0) {
        throw ("Торрент не найден: " + $Target)
    }
    $choices = ($matches | ForEach-Object { $_.hash.Substring(0, 8) + " " + $_.name }) -join "; "
    throw ("Уточните торрент: " + $choices)
}

function Start-TorrentMode {
    param(
        [object]$Tools,
        [object]$Config,
        [object]$DeviceInfo,
        [int]$WaitSec = 20
    )
    $session = Open-PluginSession -Tools $Tools -Config $Config -DeviceInfo $DeviceInfo -ProbeTimeoutSec 1
    if ($session) {
        return $session
    }
    if (-not (Test-PluginInstalled -Tools $Tools -Config $Config -DeviceInfo $DeviceInfo)) {
        return $null
    }
    Invoke-OpenTab -Tools $Tools -Config $Config -DeviceInfo $DeviceInfo -Name "torrents" -WaitMs 700 | Out-Null
    Start-Sleep -Milliseconds 700
    Invoke-ClickNode -Tools $Tools -DeviceInfo $DeviceInfo -NodeId "ru.proektor.mediahub:id/toggleMode" -WaitSec 8 -StepName "torrent-start" | Out-Null
    $deadline = (Get-Date).AddSeconds([Math]::Max(8, $WaitSec))
    do {
        Start-Sleep -Milliseconds 700
        $session = Open-PluginSession -Tools $Tools -Config $Config -DeviceInfo $DeviceInfo -ProbeTimeoutSec 1
        if ($session) {
            return $session
        }
    } while ((Get-Date) -lt $deadline)
    return $null
}

function Stop-TorrentMode {
    param(
        [object]$Tools,
        [object]$Config,
        [object]$DeviceInfo,
        [int]$WaitSec = 15
    )
    $session = Open-PluginSession -Tools $Tools -Config $Config -DeviceInfo $DeviceInfo -ProbeTimeoutSec 1
    if ($null -eq $session) {
        return $true
    }
    Close-PluginSession $session
    Invoke-OpenTab -Tools $Tools -Config $Config -DeviceInfo $DeviceInfo -Name "torrents" -WaitMs 700 | Out-Null
    Start-Sleep -Milliseconds 700
    Invoke-ClickNode -Tools $Tools -DeviceInfo $DeviceInfo -NodeId "ru.proektor.mediahub:id/toggleMode" -WaitSec 8 -StepName "torrent-stop" | Out-Null
    $deadline = (Get-Date).AddSeconds([Math]::Max(8, $WaitSec))
    do {
        Start-Sleep -Milliseconds 700
        $probe = Open-PluginSession -Tools $Tools -Config $Config -DeviceInfo $DeviceInfo -ProbeTimeoutSec 1
        if ($null -eq $probe) {
            return $true
        }
        Close-PluginSession $probe
    } while ((Get-Date) -lt $deadline)
    return $false
}

function Get-CrashReport {
    param(
        [object]$Tools,
        [object]$DeviceInfo,
        [int]$Count = 400,
        [string]$Package
    )
    $text = Invoke-Logcat -Tools $Tools -DeviceInfo $DeviceInfo -Count $Count
    $lines = @($text -split "`r?`n")
    for ($index = $lines.Count - 1; $index -ge 0; $index--) {
        if ($lines[$index] -notmatch "FATAL EXCEPTION") {
            continue
        }
        $last = [Math]::Min($index + 40, $lines.Count - 1)
        $block = @($lines[$index..$last])
        if (-not $Package -or (($block -join "`n") -match [regex]::Escape($Package))) {
            return [pscustomobject]@{
                Crashed = $true
                Lines = $block
            }
        }
    }
    return [pscustomobject]@{
        Crashed = $false
        Lines = @()
    }
}

function Invoke-OpenTab {
    param(
        [object]$Tools,
        [object]$Config,
        [object]$DeviceInfo,
        [string]$Name,
        [int]$WaitMs = 600
    )
    $script:CurrentStep = "tab"
    $tab = Get-TabInfo $Name
    $resumed = $null
    try {
        $resumed = Get-ResumedActivity -Tools $Tools -DeviceInfo $DeviceInfo
    } catch {
        Add-Log ("tab resumed activity failed: " + $_.Exception.Message)
    }
    $alreadyOpen = $resumed -and ($resumed.Short -eq "MainActivity") -and ($resumed.Component -like ($Config.package + "/*"))

    $startArgs = @("-s", $DeviceInfo.serial, "shell", "am", "start")
    if (-not $alreadyOpen) {
        $startArgs += "-W"
    }
    $startArgs += @("-n", (Get-Component $Config), "--es", "mediahub.tab", $tab.Name)
    Invoke-Native -FilePath $Tools.Adb -Arguments $startArgs -Name "am start" -Quiet | Out-Null
    Start-Sleep -Milliseconds $(if ($alreadyOpen) { 300 } else { $WaitMs })

    $source = "click"
    $fast = $false
    for ($attempt = 0; $attempt -lt 3; $attempt++) {
        try {
            $state = Get-PrefsState -Tools $Tools -Config $Config -DeviceInfo $DeviceInfo
            if (-not $state.Available) {
                break
            }
            if ($state.State["tab"] -eq $tab.Name) {
                $fast = $true
                $source = "intent"
                break
            }
        } catch {
            Add-Log ("tab state check failed: " + $_.Exception.Message)
        }
        Start-Sleep -Milliseconds 200
    }

    $clicked = $null
    $restarted = $false
    if (-not $fast) {
        try {
            $clicked = Invoke-ClickNode -Tools $Tools -DeviceInfo $DeviceInfo -NodeId $tab.Id -WaitSec 5 -StepName "tab"
        } catch {
            Add-Warning "UI-дамп не отвечал, приложение перезапущено для восстановления."
            Invoke-Native -FilePath $Tools.Adb -Arguments @(
                "-s", $DeviceInfo.serial, "shell", "am", "force-stop", $Config.package
            ) -Name "tab force-stop" -Quiet | Out-Null
            Invoke-Native -FilePath $Tools.Adb -Arguments @(
                "-s", $DeviceInfo.serial, "shell", "am", "start", "-W", "-n", (Get-Component $Config),
                "--es", "mediahub.tab", $tab.Name
            ) -Name "tab restart" -Quiet | Out-Null
            Start-Sleep -Milliseconds 1200
            $clicked = Invoke-ClickNode -Tools $Tools -DeviceInfo $DeviceInfo -NodeId $tab.Id -WaitSec 8 -StepName "tab"
            $restarted = $true
        }
    }

    if ($WaitMs -gt 0) {
        Start-Sleep -Milliseconds $WaitMs
    }
    return [pscustomobject]@{
        Tab = $tab
        Click = $clicked
        Restarted = $restarted
        Source = $source
        Fast = $fast
    }
}

function Get-ScenarioPath {
    param([string]$Path)
    if ($Path) {
        if ([System.IO.Path]::IsPathRooted($Path)) {
            return $Path
        }
        return (Join-Path $script:Root $Path)
    }
    return (Join-Path $script:ToolDir "scenarios.json")
}

function Get-Scenarios {
    param([string]$Path)
    if (-not (Test-Path $Path)) {
        throw ("Файл сценариев не найден: " + $Path)
    }
    $raw = [System.IO.File]::ReadAllText($Path, [System.Text.Encoding]::UTF8)
    if ([string]::IsNullOrWhiteSpace($raw)) {
        throw ("Файл сценариев пуст: " + $Path)
    }
    $scenarios = $raw | ConvertFrom-Json
    if ($scenarios -is [System.Array]) {
        throw "scenarios.json должен быть объектом: имя сценария -> шаги."
    }
    return $scenarios
}

function Get-ScenarioSteps {
    param([object]$Scenario)
    if ($null -eq $Scenario) {
        return @()
    }
    if ($Scenario.PSObject.Properties.Name -contains "steps") {
        return @($Scenario.steps)
    }
    return @($Scenario)
}

function Invoke-ScenarioStep {
    param(
        [object]$Tools,
        [object]$Config,
        [object]$DeviceInfo,
        [object]$Step,
        [int]$Index,
        [string]$ScenarioName
    )
    $script:CurrentStep = "run:" + $ScenarioName + ":" + $Index
    if ($null -eq $Step) {
        throw "Пустой шаг сценария."
    }

    if ($null -ne $Step.PSObject.Properties["tab"]) {
        $opened = Invoke-OpenTab -Tools $Tools -Config $Config -DeviceInfo $DeviceInfo -Name ([string]$Step.tab)
        return [ordered]@{
            index = $Index
            action = "tab"
            tab = $opened.Tab.Name
            id = $opened.Tab.Id
        }
    }

    if ($null -ne $Step.PSObject.Properties["wait"]) {
        $ms = [int]$Step.wait
        Start-Sleep -Milliseconds ([Math]::Max(0, $ms))
        return [ordered]@{ index = $Index; action = "wait"; ms = $ms }
    }

    if ($null -ne $Step.PSObject.Properties["click"]) {
        $click = $Step.click
        if (-not $click.id -and -not $click.text) {
            throw "Шаг click требует id или text."
        }
        $timeout = if ($click.timeout) { [int]$click.timeout } else { 5 }
        $result = Invoke-ClickNode -Tools $Tools -DeviceInfo $DeviceInfo -NodeId $click.id -Text $click.text -WaitSec $timeout -StepName "run-click"
        return [ordered]@{
            index = $Index
            action = "click"
            id = $result.Node.resourceId
            text = $result.Node.text
            x = $result.X
            y = $result.Y
        }
    }

    if ($null -ne $Step.PSObject.Properties["assert"]) {
        $assert = $Step.assert
        if (-not $assert.id -and -not $assert.text -and -not $assert.focused -and -not $assert.selected -and -not $assert.absent) {
            throw "Шаг assert требует id, text, focused, selected или absent."
        }
        $timeout = if ($assert.timeout) { [int]$assert.timeout } else { 3 }
        $result = Invoke-AssertNode -Tools $Tools -DeviceInfo $DeviceInfo -NodeId $assert.id -Text $assert.text -Focus:([bool]$assert.focused) -Selected:([bool]$assert.selected) -Absent:([bool]$assert.absent) -WaitSec $timeout -StepName "run-assert"
        return [ordered]@{ index = $Index; action = "assert"; matched = $result.Matched }
    }

    if ($null -ne $Step.PSObject.Properties["keys"]) {
        $sequence = (@($Step.keys) -join " ")
        $tokens = @($sequence -split '[,\s]+' | Where-Object { $_ })
        $sent = @()
        foreach ($token in $tokens) {
            $sent += Send-Key -Tools $Tools -DeviceInfo $DeviceInfo -Key $token -DelayMs $KeyDelayMs
        }
        return [ordered]@{ index = $Index; action = "keys"; keys = $sent }
    }

    if ($null -ne $Step.PSObject.Properties["shot"] -or $null -ne $Step.PSObject.Properties["screenshot"]) {
        $rawName = if ($null -ne $Step.PSObject.Properties["shot"]) { $Step.shot } else { $Step.screenshot }
        $name = if ($rawName -is [bool]) { "" } else { [string]$rawName }
        $target = Get-ScreenshotTarget -Name $name
        $path = Invoke-Screenshot -Tools $Tools -DeviceInfo $DeviceInfo -Target $target
        return [ordered]@{ index = $Index; action = "shot"; path = $path }
    }

    if ($null -ne $Step.PSObject.Properties["activity"]) {
        $expected = [string]$Step.activity
        $resumed = Get-ResumedActivity -Tools $Tools -DeviceInfo $DeviceInfo
        $matched = ($resumed.Short -ieq $expected) -or ($resumed.Component -ieq $expected) -or ($resumed.Component.IndexOf($expected, [System.StringComparison]::OrdinalIgnoreCase) -ge 0)
        if (-not $matched) {
            throw ("Ожидалась активность " + $expected + ", сейчас " + $resumed.Component)
        }
        return [ordered]@{ index = $Index; action = "activity"; activity = $resumed.Short }
    }

    if ($null -ne $Step.PSObject.Properties["tap"]) {
        $tap = @($Step.tap)
        if ($tap.Count -lt 2) {
            throw "Шаг tap требует [x, y]."
        }
        Send-Tap -Tools $Tools -DeviceInfo $DeviceInfo -X ([int]$tap[0]) -Y ([int]$tap[1]) -DelayMs 300
        return [ordered]@{ index = $Index; action = "tap"; x = [int]$tap[0]; y = [int]$tap[1] }
    }

    if ($null -ne $Step.PSObject.Properties["launch"]) {
        $launch = Invoke-LaunchApp -Tools $Tools -Config $Config -DeviceInfo $DeviceInfo -Verify $false
        Start-Sleep -Milliseconds 800
        return [ordered]@{ index = $Index; action = "launch"; ms = $launch.Ms }
    }

    if ($null -ne $Step.PSObject.Properties["stop"]) {
        Invoke-Native -FilePath $Tools.Adb -Arguments @(
            "-s", $DeviceInfo.serial, "shell", "am", "force-stop", $Config.package
        ) -Name "force-stop" -Quiet | Out-Null
        return [ordered]@{ index = $Index; action = "stop" }
    }

    throw ("Неизвестный шаг сценария: " + (($Step.PSObject.Properties.Name) -join ", "))
}

function Invoke-Run {
    param(
        [object]$Tools,
        [object]$Config,
        [object]$DeviceInfo,
        [string]$Name,
        [string]$Path
    )
    $scenarios = Get-Scenarios -Path $Path
    $property = $scenarios.PSObject.Properties | Where-Object { $_.Name -ieq $Name } | Select-Object -First 1
    if ($null -eq $property) {
        $available = @($scenarios.PSObject.Properties.Name) -join ", "
        throw ("Сценарий не найден: " + $Name + ". Доступно: " + $available)
    }

    $steps = @(Get-ScenarioSteps -Scenario $property.Value)
    if ($steps.Count -eq 0) {
        throw ("Сценарий пуст: " + $Name)
    }

    $started = Get-Date
    $results = New-Object System.Collections.Generic.List[object]
    $lastShot = $null

    for ($index = 0; $index -lt $steps.Count; $index++) {
        $step = $steps[$index]
        try {
            $stepResult = Invoke-ScenarioStep -Tools $Tools -Config $Config -DeviceInfo $DeviceInfo -Step $step -Index $index -ScenarioName $Name
            $results.Add($stepResult)
            if ($stepResult.action -eq "shot") {
                $lastShot = $stepResult.path
            }
        } catch {
            $message = $_.Exception.Message
            $failedAction = "unknown"
            if ($null -ne $step -and @($step.PSObject.Properties.Name).Count -gt 0) {
                $failedAction = @($step.PSObject.Properties.Name)[0]
            }
            $screenshot = $null
            try {
                $screenshot = Invoke-Screenshot -Tools $Tools -DeviceInfo $DeviceInfo -Target (Get-ScreenshotTarget -Name ("fail-" + $Name + "-" + (Get-Date -Format "HHmmss")))
            } catch {
            }
            $data = [ordered]@{
                scenario = $Name
                failedStep = $index
                action = $failedAction
                stepsCompleted = $results.Count
                error = $message
            }
            if ($screenshot) {
                $data["screenshot"] = $screenshot
            }
            if ($Full) {
                $data["steps"] = $results.ToArray()
            }
            $script:Result["data"] = $data
            $script:Result["failedStep"] = "run:" + $index
            $script:Errors.Add($message)
            return $false
        }
    }

    $data = [ordered]@{
        scenario = $Name
        steps = $steps.Count
        ms = [long]((Get-Date) - $started).TotalMilliseconds
    }
    if ($lastShot) {
        $data["screenshot"] = $lastShot
    }
    if ($Full) {
        $data["stepResults"] = $results.ToArray()
    }
    $script:Result["data"] = $data
    return $true
}

function Convert-TimeTextToSeconds {
    param([string]$Text)
    if ([string]::IsNullOrWhiteSpace($Text)) {
        return $null
    }
    $parts = $Text.Trim().Split(":")
    if ($parts.Count -eq 2) {
        return ([int]$parts[0] * 60 + [int]$parts[1])
    }
    if ($parts.Count -eq 3) {
        return ([int]$parts[0] * 3600 + [int]$parts[1] * 60 + [int]$parts[2])
    }
    return $null
}

function Assert-True {
    param(
        [bool]$Condition,
        [string]$Message
    )
    if (-not $Condition) {
        throw $Message
    }
}

function Invoke-Smoke {
    param(
        [object]$Tools,
        [object]$Config,
        [object]$DeviceInfo
    )

    $script:Result["data"] = [ordered]@{
        homeDump = $null
        playerDump = $null
    }

    try {
        $script:CurrentStep = "smoke-home"
        Invoke-Native -FilePath $Tools.Adb -Arguments @(
            "-s", $DeviceInfo.serial, "shell", "am", "force-stop", $Config.package
        ) -Name "smoke force-stop" -Quiet | Out-Null
        Invoke-Native -FilePath $Tools.Adb -Arguments @(
            "-s", $DeviceInfo.serial, "shell", "am", "start", "-n", (Get-Component $Config)
        ) -Name "smoke start" -Quiet | Out-Null
        Start-Sleep -Seconds 2

        $homeSnapshot = Get-UiSnapshot -Tools $Tools -DeviceInfo $DeviceInfo
        $script:Result["data"]["homeDump"] = $homeSnapshot.Path

        $tabHome = Get-UiNodeById $homeSnapshot "ru.proektor.mediahub:id/tabHome"
        Assert-True ($null -ne $tabHome) "На главной не найден tabHome."
        Assert-True (-not (Test-UiNode $homeSnapshot "ru.proektor.mediahub:id/appsSection")) "На главной всё ещё есть секция appsSection."
        Add-Step "smoke-home" $true 0 $homeSnapshot.Path

        $resumeList = Get-UiNodeById $homeSnapshot "ru.proektor.mediahub:id/resumeList"
        if ($null -eq $resumeList) {
            Add-Warning "Нет элементов в «Продолжить», smoke-тест плеера пропущен."
            Add-Step "smoke-player" $true 0 "skipped"
            $script:Result["data"]["player"] = "skipped"
            return
        }

        $cards = @($resumeList.ChildNodes | Where-Object { $_.Name -eq "node" })
        $cardIndex = -1
        $cardName = ""
        $fallbackIndex = -1
        $fallbackName = ""
        for ($index = 0; $index -lt $cards.Count; $index++) {
            $card = $cards[$index]
            $durationNode = $card.SelectSingleNode(".//node[contains(@resource-id,'id/duration')]")
            if ($null -eq $durationNode) {
                continue
            }
            $durationText = $durationNode.GetAttribute("text")
            if ($durationText -match '/\s*(.+)$') {
                $total = Convert-TimeTextToSeconds $Matches[1]
                if ($null -ne $total -and $total -gt 60) {
                    $nameNode = $card.SelectSingleNode(".//node[contains(@resource-id,'id/name')]")
                    $name = if ($nameNode) { $nameNode.GetAttribute("text") } else { "" }
                    if ($fallbackIndex -lt 0) {
                        $fallbackIndex = $index
                        $fallbackName = $name
                    }
                    if ($total -le 900) {
                        $cardIndex = $index
                        $cardName = $name
                        break
                    }
                }
            }
        }
        if ($cardIndex -lt 0 -and $fallbackIndex -ge 0) {
            $cardIndex = $fallbackIndex
            $cardName = $fallbackName
        }

        if ($cardIndex -lt 0) {
            Add-Warning "Нет ролика длиннее минуты в «Продолжить», smoke-тест плеера пропущен."
            Add-Step "smoke-player" $true 0 "skipped"
            $script:Result["data"]["player"] = "skipped"
            return
        }

        $script:Result["data"]["resumeCard"] = [ordered]@{
            index = $cardIndex
            name = $cardName
        }

        $null = Send-Key -Tools $Tools -DeviceInfo $DeviceInfo -Key "DOWN" -DelayMs 300
        for ($index = 0; $index -lt $cardIndex; $index++) {
            $null = Send-Key -Tools $Tools -DeviceInfo $DeviceInfo -Key "RIGHT" -DelayMs 200
        }
        $null = Send-Key -Tools $Tools -DeviceInfo $DeviceInfo -Key "CENTER" -DelayMs 500
        Start-Sleep -Seconds 5
        $null = Send-Key -Tools $Tools -DeviceInfo $DeviceInfo -Key "CENTER" -DelayMs 700

        $script:CurrentStep = "smoke-player"
        $readyDeadline = (Get-Date).AddSeconds(25)
        $player = $null
        do {
            try {
                $player = Get-UiSnapshot -Tools $Tools -DeviceInfo $DeviceInfo
            } catch {
                if ((Get-Date) -ge $readyDeadline) {
                    throw
                }
                Start-Sleep -Milliseconds 800
                continue
            }
            $progressNode = Get-UiNodeById $player "ru.proektor.mediahub:id/exo_progress"
            $durationText = Get-UiNodeText $player "ru.proektor.mediahub:id/exo_duration"
            $buffering = (Test-UiNode $player "ru.proektor.mediahub:id/exo_buffering") -or (Test-UiNode $player "ru.proektor.mediahub:id/loading")
            if ($progressNode -and $progressNode.GetAttribute("enabled") -eq "true" -and -not $buffering -and $durationText -and $durationText -ne "00:00") {
                break
            }
            if ((Get-Date) -ge $readyDeadline) {
                break
            }
            Start-Sleep -Milliseconds 800
        } while ($true)

        if (-not (Test-UiNode $player "ru.proektor.mediahub:id/exo_progress")) {
            $null = Send-Key -Tools $Tools -DeviceInfo $DeviceInfo -Key "UP" -DelayMs 500
            $player = Get-UiSnapshot -Tools $Tools -DeviceInfo $DeviceInfo
        }
        $script:Result["data"]["playerDump"] = $player.Path
        Assert-True (Test-UiNode $player "ru.proektor.mediahub:id/exo_progress") "Плеер не показал полосу прогресса. Дамп: $($player.Path)"
        $progress = Get-UiNodeById $player "ru.proektor.mediahub:id/exo_progress"
        Assert-True ($progress.GetAttribute("enabled") -eq "true") "Плеер не загрузился за 25 секунд. Дамп: $($player.Path)"
        Assert-True ($progress.GetAttribute("focused") -eq "true") "Полоса прогресса не в фокусе. Дамп: $($player.Path)"
        $playPause = Get-UiNodeById $player "ru.proektor.mediahub:id/exo_play_pause"
        Assert-True ($null -ne $playPause) "Нет кнопки play/pause."
        $playDescription = $playPause.GetAttribute("content-desc")
        Assert-True ($playDescription -match "Воспроизвести|Play") ("Центральная кнопка не показывает паузу: " + $playDescription)
        foreach ($forbidden in @("exo_rew", "exo_ffwd", "exo_prev", "exo_next")) {
            Assert-True (-not (Test-UiNode $player ("ru.proektor.mediahub:id/" + $forbidden))) ("Найдена лишняя кнопка: " + $forbidden)
        }
        Add-Step "smoke-player" $true 0 $player.Path

        $script:CurrentStep = "smoke-seek"
        $beforeText = Get-UiNodeText $player "ru.proektor.mediahub:id/exo_position"
        $before = Convert-TimeTextToSeconds $beforeText
        Assert-True ($null -ne $before) ("Не удалось прочитать позицию плеера: " + $beforeText)

        $durationText = Get-UiNodeText $player "ru.proektor.mediahub:id/exo_duration"
        $duration = Convert-TimeTextToSeconds $durationText
        if ($null -ne $duration -and ($duration - $before) -lt 60) {
            for ($index = 0; $index -lt 8; $index++) {
                $null = Send-Key -Tools $Tools -DeviceInfo $DeviceInfo -Key "LEFT" -DelayMs 150
            }
            Start-Sleep -Milliseconds 800
            $player = Get-UiSnapshot -Tools $Tools -DeviceInfo $DeviceInfo
            $script:Result["data"]["playerDump"] = $player.Path
            $beforeText = Get-UiNodeText $player "ru.proektor.mediahub:id/exo_position"
            $before = Convert-TimeTextToSeconds $beforeText
            Assert-True ($null -ne $before) ("Не удалось прочитать позицию после возврата от конца: " + $beforeText)
        }

        $null = Send-Key -Tools $Tools -DeviceInfo $DeviceInfo -Key "RIGHT" -DelayMs 250
        $null = Send-Key -Tools $Tools -DeviceInfo $DeviceInfo -Key "RIGHT" -DelayMs 250
        Start-Sleep -Milliseconds 800
        $afterSnapshot = Get-UiSnapshot -Tools $Tools -DeviceInfo $DeviceInfo
        $afterText = Get-UiNodeText $afterSnapshot "ru.proektor.mediahub:id/exo_position"
        $after = Convert-TimeTextToSeconds $afterText
        Assert-True ($null -ne $after) ("Не удалось прочитать позицию после перемотки: " + $afterText)
        $delta = $after - $before
        Assert-True ($delta -ge 15 -and $delta -le 40) ("Перемотка вправо не сработала: " + $beforeText + " -> " + $afterText)
        Add-Step "smoke-seek" $true 0 ($beforeText + " -> " + $afterText)

        $script:Result["data"]["player"] = [ordered]@{
            dump = $player.Path
            afterDump = $afterSnapshot.Path
            progressFocused = $true
            positionBefore = $beforeText
            positionAfter = $afterText
            seekDeltaSec = $delta
        }

        $script:CurrentStep = "smoke-exit"
        $null = Send-Key -Tools $Tools -DeviceInfo $DeviceInfo -Key "BACK" -DelayMs 800
        $activity = Invoke-Native -FilePath $Tools.Adb -Arguments @(
            "-s", $DeviceInfo.serial, "shell", "dumpsys", "activity", "activities"
        ) -Name "smoke activity" -Quiet
        Assert-True ($activity.Text -match "mResumedActivity.*ru\.proektor\.mediahub") "После Back приложение не вернулось на главную."
        Add-Step "smoke-exit" $true 0 "MainActivity"
    } catch {
        $failedStep = $script:CurrentStep
        try {
            if ($null -eq $script:Result["data"]) {
                $script:Result["data"] = [ordered]@{}
            }
            $shot = Invoke-Screenshot -Tools $Tools -DeviceInfo $DeviceInfo -Target $null
            $script:Result["data"]["screenshot"] = $shot
        } catch {
        }
        $script:CurrentStep = $failedStep
        throw
    }
}

function Invoke-SmokeStable {
    param(
        [object]$Tools,
        [object]$Config,
        [object]$DeviceInfo
    )
    $animationChanged = $false
    try {
        $animationChanged = Set-BackgroundAnimation -Tools $Tools -Config $Config -DeviceInfo $DeviceInfo -Enabled $false
        if ($animationChanged) {
            Add-Warning "Анимация фона временно выключена для UI-дампа."
        }
        Invoke-Smoke -Tools $Tools -Config $Config -DeviceInfo $DeviceInfo
    } finally {
        if ($animationChanged) {
            try {
                Set-BackgroundAnimation -Tools $Tools -Config $Config -DeviceInfo $DeviceInfo -Enabled $true | Out-Null
            } catch {
                Add-Warning ("Не удалось вернуть анимацию фона: " + $_.Exception.Message)
            }
        }
        try {
            Invoke-OpenTab -Tools $Tools -Config $Config -DeviceInfo $DeviceInfo -Name "home" -WaitMs 300 | Out-Null
        } catch {
            Add-Log ("smoke home restore failed: " + $_.Exception.Message)
        }
    }
}

function Invoke-Autostart {
    param(
        [object]$Tools,
        [object]$Config,
        [object]$DeviceInfo,
        [bool]$Disable
    )

    $script:CurrentStep = "autostart"
    $component = $Config.autostartService
    $current = (Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "settings", "get", "secure", "enabled_accessibility_services"
    ) -Name "settings get" -Quiet).Text.Trim()
    if ($current -eq "null") {
        $current = ""
    }

    $parts = @($current -split ":" | Where-Object { $_ -and $_ -ne "null" })
    if ($Disable) {
        $parts = @($parts | Where-Object { $_ -ne $component })
    } elseif ($parts -notcontains $component) {
        $parts += $component
    }

    $newValue = $parts -join ":"
    if ($newValue) {
        Invoke-Native -FilePath $Tools.Adb -Arguments @(
            "-s", $DeviceInfo.serial, "shell", "settings", "put", "secure", "enabled_accessibility_services", $newValue
        ) -Name "settings put" -Quiet | Out-Null
        if (-not $Disable) {
            Invoke-Native -FilePath $Tools.Adb -Arguments @(
                "-s", $DeviceInfo.serial, "shell", "settings", "put", "secure", "accessibility_enabled", "1"
            ) -Name "settings put" -Quiet | Out-Null
        }
    } else {
        Invoke-Native -FilePath $Tools.Adb -Arguments @(
            "-s", $DeviceInfo.serial, "shell", "settings", "delete", "secure", "enabled_accessibility_services"
        ) -Name "settings delete" -AllowFailure -Quiet | Out-Null
    }

    return [pscustomobject]@{
        enabled = (-not $Disable)
        services = $newValue
    }
}

function Invoke-Download {
    param(
        [string]$Url,
        [string]$Destination
    )
    Write-Human ("Скачивание " + $Url) "Cyan"
    Add-Log ("DOWNLOAD " + $Url + " -> " + $Destination)
    $curl = Get-Command curl.exe -ErrorAction SilentlyContinue
    if ($curl) {
        Invoke-Native -FilePath $curl.Source -Arguments @(
            "-L", "--fail", "--retry", "3", "--silent", "--show-error", "-o", $Destination, $Url
        ) -Name "curl" -Quiet | Out-Null
    } else {
        Invoke-WebRequest -Uri $Url -OutFile $Destination -UseBasicParsing
    }
}

function Expand-Zip {
    param(
        [string]$Zip,
        [string]$Destination
    )
    New-Item -ItemType Directory -Force $Destination | Out-Null
    Expand-Archive -Path $Zip -DestinationPath $Destination -Force
}

function Install-Jdk {
    Write-Human "JDK 17 не найден, устанавливаю..." "Cyan"
    $zip = Join-Path $env:TEMP "mediahub-jdk17.zip"
    Invoke-Download "https://aka.ms/download-jdk/microsoft-jdk-17-windows-x64.zip" $zip
    Expand-Zip $zip (Join-Path $env:USERPROFILE ".jdks")
    Remove-Item $zip -Force -ErrorAction SilentlyContinue
}

function Install-Gradle {
    Write-Human "Gradle 8.7 не найден, устанавливаю..." "Cyan"
    $zip = Join-Path $env:TEMP "mediahub-gradle-8.7.zip"
    $target = Join-Path $env:USERPROFILE ".gradle\gradle-8.7"
    Invoke-Download "https://services.gradle.org/distributions/gradle-8.7-bin.zip" $zip
    Expand-Zip $zip $target
    Remove-Item $zip -Force -ErrorAction SilentlyContinue
}

function Install-AndroidSdk {
    param([string]$Jdk)

    $sdk = Get-AndroidSdk
    if (-not $sdk) {
        if ($env:ANDROID_HOME) {
            $sdk = $env:ANDROID_HOME
        } elseif ($env:ANDROID_SDK_ROOT) {
            $sdk = $env:ANDROID_SDK_ROOT
        } elseif ($env:LOCALAPPDATA) {
            $sdk = Join-Path $env:LOCALAPPDATA "Android\Sdk"
        } else {
            $sdk = "C:\Android\Sdk"
        }
    }
    New-Item -ItemType Directory -Force $sdk | Out-Null

    if (-not (Test-Path (Join-Path $sdk "platform-tools\adb.exe"))) {
        $zip = Join-Path $env:TEMP "mediahub-platform-tools.zip"
        Invoke-Download "https://dl.google.com/android/repository/platform-tools-latest-windows.zip" $zip
        Expand-Zip $zip $sdk
        Remove-Item $zip -Force -ErrorAction SilentlyContinue
    }

    $sdkManager = Join-Path $sdk "cmdline-tools\latest\bin\sdkmanager.bat"
    if (-not (Test-Path $sdkManager)) {
        $zip = Join-Path $env:TEMP "mediahub-cmdline-tools.zip"
        Invoke-Download "https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip" $zip
        Expand-Zip $zip $sdk
        Remove-Item $zip -Force -ErrorAction SilentlyContinue

        $latest = Join-Path $sdk "cmdline-tools\latest"
        New-Item -ItemType Directory -Force $latest | Out-Null
        Get-ChildItem (Join-Path $sdk "cmdline-tools") -Force |
            Where-Object { $_.Name -ne "latest" } |
            Move-Item -Destination $latest -Force
    }

    Set-ToolEnvironment $Jdk $sdk
    $sdkManager = Join-Path $sdk "cmdline-tools\latest\bin\sdkmanager.bat"
    (1..50 | ForEach-Object { "y" }) | & $sdkManager --sdk_root="$sdk" --licenses 2>&1 | Out-Null

    $packages = @()
    if (-not (Test-Path (Join-Path $sdk "platforms\android-34\android.jar"))) {
        $packages += "platforms;android-34"
    }
    if (-not (Test-Path (Join-Path $sdk "build-tools\34.0.0\aapt2.exe"))) {
        $packages += "build-tools;34.0.0"
    }
    if ($packages.Count -gt 0) {
        $arguments = @("--sdk_root=$sdk") + $packages
        Invoke-Native -FilePath $sdkManager -Arguments $arguments -Name "sdkmanager" | Out-Null
    }
    return $sdk
}

function Invoke-Setup {
    $script:CurrentStep = "setup"
    Write-Human "Проверка инструментов..." "Cyan"

    $jdk = Get-Jdk17
    if (-not $jdk) {
        Install-Jdk
        $jdk = Get-Jdk17
    }
    if (-not $jdk) {
        throw "Не удалось установить JDK 17."
    }

    $sdk = Get-AndroidSdk
    $sdkStatus = Get-SdkStatus $sdk
    if (-not $sdkStatus.Ready) {
        $sdk = Install-AndroidSdk $jdk
    }

    $gradle = Get-Gradle
    if (-not $gradle) {
        Install-Gradle
        $gradle = Get-Gradle
    }
    if (-not $gradle) {
        throw "Не удалось установить Gradle 8.7."
    }

    Set-ToolEnvironment $jdk $sdk
    Write-LocalProperties $sdk

    Add-Step "setup" $true 0 $sdk
    return [pscustomobject]@{
        Jdk = $jdk
        Sdk = $sdk
        Gradle = $gradle
        Adb = Get-Adb $sdk
    }
}

function Invoke-Doctor {
    $script:CurrentStep = "doctor"
    $tools = Resolve-Toolchain
    $sdkStatus = Get-SdkStatus $tools.Sdk
    $jdkReady = [bool]$tools.Jdk
    $gradleReady = [bool]$tools.Gradle
    $adbReady = [bool]$tools.Adb
    $ready = $jdkReady -and $gradleReady -and $sdkStatus.Ready

    if ($tools.Jdk) {
        Set-ToolEnvironment $tools.Jdk $tools.Sdk
    }

    $devices = @()
    if ($tools.Adb) {
        $devices = @(Get-AdbDevices $tools.Adb)
    }

    $config = $script:Config
    $requested = $null
    if ($Device) {
        $requested = $Device
    } elseif ($env:MEDIAHUB_DEVICE) {
        $requested = $env:MEDIAHUB_DEVICE
    } else {
        $requested = $config.device
    }
    $requested = Normalize-Device $requested

    $selected = $devices | Where-Object { $_.serial -eq $requested } | Select-Object -First 1
    if (-not $selected -and -not $script:ExplicitDevice) {
        $connected = @($devices | Where-Object { $_.state -eq "device" })
        if ($connected.Count -eq 1) {
            $selected = $connected[0]
        }
    }

    $jdkVersion = Get-JdkVersion $tools.Jdk
    $gradleVersion = ""
    if ($tools.Gradle -and $tools.Jdk) {
        $gradleVersion = (Invoke-Native -FilePath $tools.Gradle -Arguments @("--version") -Name "gradle --version" -AllowFailure -Quiet).Text
            if ($gradleVersion -match "Gradle ([0-9\.]+)") {
                $gradleVersion = "Gradle " + $Matches[1]
            } else {
                $gradleVersion = ""
            }
    }
    $adbVersion = ""
    if ($tools.Adb) {
        $adbVersion = (Invoke-Native -FilePath $tools.Adb -Arguments @("version") -Name "adb version" -Quiet).Text
        if ($adbVersion -match "Android Debug Bridge version ([^\s]+)") {
            $adbVersion = $Matches[1]
        }
    }

    $data = [ordered]@{
        ready = $ready
        jdk = [ordered]@{
            found = $jdkReady
            path = $tools.Jdk
            version = $jdkVersion
        }
        sdk = [ordered]@{
            found = [bool]$tools.Sdk
            path = $tools.Sdk
            platform = $sdkStatus.Platform
            buildTools = $sdkStatus.BuildTools
            adb = $sdkStatus.Adb
            ready = $sdkStatus.Ready
        }
        gradle = [ordered]@{
            found = $gradleReady
            path = $tools.Gradle
            version = $gradleVersion
        }
        adb = [ordered]@{
            found = $adbReady
            path = $tools.Adb
            version = $adbVersion
        }
        devices = @($devices)
        selectedDevice = $selected
    }

    Add-Step "tools" $ready 0 ""
    Add-Step "device" ([bool]$selected) 0 $(if ($selected) { $selected.serial } else { "" })

    Write-Human "" 
    Write-Human ("JDK 17:       " + $(if ($jdkReady) { "OK  " + $tools.Jdk } else { "НЕ НАЙДЕН" })) $(if ($jdkReady) { "Green" } else { "Red" })
    Write-Human ("Android SDK:  " + $(if ($sdkStatus.Ready) { "OK  " + $tools.Sdk } else { "НЕ ГОТОВ" })) $(if ($sdkStatus.Ready) { "Green" } else { "Red" })
    Write-Human ("Gradle 8.7:   " + $(if ($gradleReady) { "OK  " + $tools.Gradle } else { "НЕ НАЙДЕН" })) $(if ($gradleReady) { "Green" } else { "Red" })
    Write-Human ("ADB:          " + $(if ($adbReady) { "OK  " + $adbVersion } else { "НЕ НАЙДЕН" })) $(if ($adbReady) { "Green" } else { "Red" })
    if ($selected) {
        Write-Human ("Устройство:   OK  " + $selected.serial + " " + $selected.model) "Green"
    } else {
        Write-Human "Устройство:   не подключено (deploy попробует adb connect)" "Yellow"
    }

    return [pscustomobject]@{
        Data = $data
        Ready = $ready
        Selected = $selected
    }
}

function Invoke-Clean {
    $tools = Get-RequiredBuildTools
    $script:CurrentStep = "clean"
    Invoke-Native -FilePath $tools.Gradle -Arguments @("-p", $script:ProjectDir, "clean", "--console=plain") -Name "gradle clean" | Out-Null
    Add-Step "clean" $true 0 ""
}

function Invoke-Uninstall {
    param(
        [object]$Tools,
        [object]$Config,
        [object]$DeviceInfo
    )
    $script:CurrentStep = "uninstall"
    if (-not $Force) {
        throw "Удаление приложения требует -Force."
    }
    $result = Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "uninstall", $Config.package
    ) -Name "adb uninstall" -AllowFailure
    if ($result.Text -notmatch "Success") {
        throw ("Не удалось удалить " + $Config.package + ": " + $result.Text)
    }
    Add-Step "uninstall" $true 0 $Config.package
}

$commandName = $Command.ToLowerInvariant()
if ($commandName -eq "test") {
    $commandName = "smoke"
}
if ($commandName -eq "scenario") {
    $commandName = "run"
}
if ($commandName -eq "shot" -or $commandName -eq "screen") {
    $commandName = "screenshot"
}
if ($commandName -eq "iptv") {
    $commandName = "tab"
    if (-not $Sequence) {
        $Sequence = "tv"
    }
}
if ($Help -or $commandName -eq "help" -or $commandName -eq "-h" -or $commandName -eq "--help") {
    if ($JsonMode) {
        $helpJson = [ordered]@{
            ok = $true
            command = "help"
            text = (Get-HelpText)
        }
        $text = ConvertTo-Json -InputObject $helpJson -Depth 5 -Compress
        if ($Ascii) {
            $text = ConvertTo-AsciiJson $text
        }
        $text
    } else {
        Write-Host (Get-HelpText)
    }
    exit 0
}

$logDirectory = Join-Path ([System.IO.Path]::GetTempPath()) "mediahub-deploy"
New-Item -ItemType Directory -Force $logDirectory | Out-Null
if ($LogPath) {
    if ([System.IO.Path]::IsPathRooted($LogPath)) {
        $script:LogFile = $LogPath
    } else {
        $script:LogFile = Join-Path $script:Root $LogPath
    }
    $logParent = Split-Path -Parent $script:LogFile
    if ($logParent) {
        New-Item -ItemType Directory -Force $logParent | Out-Null
    }
} else {
    $script:LogFile = Join-Path $logDirectory ("mediahub-" + $commandName + ".log")
}

try {
    $script:Config = Get-Config

    switch ($commandName) {
        "doctor" {
            $doctor = Invoke-Doctor
            $script:Result["data"] = $doctor.Data
            $script:Result["device"] = if ($doctor.Selected) { $doctor.Selected.serial } else { $null }
            $script:Result["deviceModel"] = if ($doctor.Selected) { $doctor.Selected.model } else { $null }
            $script:Result["ok"] = [bool]$doctor.Ready
        }
        "setup" {
            $tools = Invoke-Setup
            $doctor = Invoke-Doctor
            $script:Result["data"] = $doctor.Data
            $script:Result["device"] = if ($doctor.Selected) { $doctor.Selected.serial } else { $null }
            $script:Result["deviceModel"] = if ($doctor.Selected) { $doctor.Selected.model } else { $null }
            $script:Result["ok"] = [bool]$doctor.Ready
        }
        "build" {
            $tools = Get-RequiredBuildTools
            $build = Invoke-Build -Tools $tools -Config $script:Config -UseOffline ([bool]$Offline)
            $script:Result["apk"] = $build.Path
            $script:Result["pluginApk"] = $build.PluginPath
            $script:Result["ok"] = $true
        }
        "install" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            $script:Result["deviceModel"] = $deviceInfo.model
            $pluginPath = Get-PluginApkPath $script:Config
            if ($pluginPath -and (Test-Path $pluginPath)) {
                $pluginInstall = Invoke-InstallApk -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo -ApkPath $pluginPath -GrantPermissions
                $script:Result["pluginApk"] = $pluginPath
            }

            $apkPath = Get-ApkPath $script:Config
            $install = Invoke-InstallApk -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo -ApkPath $apkPath
            $script:Result["apk"] = $apkPath
            $script:Result["data"] = [ordered]@{
                installMs = $install.Ms
                output = $install.Output
                pluginInstalled = [bool]($pluginPath -and (Test-Path $pluginPath))
            }
            $script:Result["ok"] = $true
        }
        "deploy" {
            $tools = Get-RequiredBuildTools
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            $script:Result["deviceModel"] = $deviceInfo.model

            $apkPath = Get-ApkPath $script:Config
            if (-not $SkipBuild) {
                $build = Invoke-Build -Tools $tools -Config $script:Config -UseOffline ([bool]$Offline)
                $apkPath = $build.Path
            }
            if (-not (Test-Path $apkPath)) {
                throw ("APK не найден: " + $apkPath + ". Сначала выполните build.")
            }
            $script:Result["apk"] = $apkPath

            $pluginPath = Get-PluginApkPath $script:Config
            if ($pluginPath -and (Test-Path $pluginPath)) {
                Invoke-InstallApk -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo -ApkPath $pluginPath -GrantPermissions | Out-Null
                $script:Result["pluginApk"] = $pluginPath
            } elseif ($pluginPath) {
                Add-Warning ("Плагин Torrent не найден: " + $pluginPath)
            }

            $install = Invoke-InstallApk -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo -ApkPath $apkPath

            if (-not $NoLaunch) {
                $launch = Invoke-LaunchApp -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo -Verify (-not $NoVerify)
                if (-not $NoVerify) {
                    $verify = Invoke-VerifyApp -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo
                    $script:Result["device"] = $deviceInfo.serial
                    $script:Result["data"] = [ordered]@{
                        installMs = $install.Ms
                        resumedActivity = $verify.Resumed
                        focusedActivity = $verify.Focused
                        launched = $verify.Launched
                        crashed = $verify.Crashed
                        verifyMs = $verify.Ms
                    }
                    if ($verify.Crashed) {
                        throw "Приложение упало после запуска. Смотрите лог: $script:LogFile"
                    }
                } else {
                    $script:Result["data"] = [ordered]@{
                        installMs = $install.Ms
                        launched = $true
                    }
                }
                if ($Screenshot) {
                    $screenshotPath = Invoke-Screenshot -Tools $tools -DeviceInfo $deviceInfo -Target $OutFile
                    $script:Result["data"]["screenshot"] = $screenshotPath
                    Write-Human ("Скриншот: " + $screenshotPath) "Green"
                }
            } else {
                $script:Result["data"] = [ordered]@{
                    installMs = $install.Ms
                    launched = $false
                }
            }
            if ($Smoke) {
                $deployData = $script:Result["data"]
                Invoke-SmokeStable -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo
                $smokeData = $script:Result["data"]
                if (-not $Full) {
                    $smokeData = Compress-SmokeData $smokeData
                }
                $script:Result["data"] = [ordered]@{
                    deploy = $deployData
                    smoke = $smokeData
                }
            }
            $script:Result["ok"] = $true
        }
        "devices" {
            $tools = Get-RequiredAdb
            $devices = @(Get-AdbDevices $tools.Adb)
            $script:Result["data"] = [ordered]@{ devices = @($devices) }
            $script:Result["ok"] = $true
            Write-Human ""
            if ($devices.Count -eq 0) {
                Write-Human "ADB-устройства не найдены." "Yellow"
            } else {
                foreach ($item in $devices) {
                    Write-Human ($item.serial + "  [" + $item.state + "]  " + $item.model)
                }
            }
        }
        "connect" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            $script:Result["deviceModel"] = $deviceInfo.model
            $script:Result["ok"] = $true
            Write-Human ("Подключено: " + $deviceInfo.serial + " " + $deviceInfo.model) "Green"
        }
        "keys" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            if ([string]::IsNullOrWhiteSpace($Sequence)) {
                throw "Укажите последовательность: mediahub.cmd keys ""DOWN OK RIGHT RIGHT BACK"""
            }
            $tokens = @($Sequence -split '[,\s]+' | Where-Object { $_ })
            if ($tokens.Count -eq 0) {
                throw "Пустая последовательность кнопок."
            }
            $script:CurrentStep = "keys"
            $sent = @()
            foreach ($token in $tokens) {
                $sent += Send-Key -Tools $tools -DeviceInfo $deviceInfo -Key $token -DelayMs $KeyDelayMs
            }
            Add-Step "keys" $true 0 ($sent -join " ")
            $script:Result["data"] = [ordered]@{
                keys = $sent
                delayMs = $KeyDelayMs
            }
            $script:Result["ok"] = $true
            Write-Human ("Кнопки: " + ($sent -join " ")) "Green"
        }
        "tab" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            if ([string]::IsNullOrWhiteSpace($Sequence)) {
                throw "Укажите вкладку: tab home|tv|online|files|torrents|apps|settings"
            }
            $waitMs = if ($WaitSec -gt 0) { $WaitSec * 1000 } else { 600 }
            $opened = Invoke-OpenTab -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo -Name $Sequence -WaitMs $waitMs
            $data = [ordered]@{
                tab = $opened.Tab.Name
                index = $opened.Tab.Index
                id = $opened.Tab.Id
                selected = $true
            }
            if ($opened.Restarted) {
                $data["restarted"] = $true
            }
            if ($opened.Source) {
                $data["source"] = $opened.Source
            }
            $shotName = $null
            if ($Shot) {
                $shotName = $Shot
            } elseif ($Screenshot) {
                $shotName = if ($Name) { $Name } else { $opened.Tab.Name }
            }
            if ($shotName) {
                Start-Sleep -Milliseconds 600
                $target = Get-ScreenshotTarget -Name $shotName
                $data["screenshot"] = Invoke-Screenshot -Tools $tools -DeviceInfo $deviceInfo -Target $target
            }
            if ($Full -and $opened.Click -and $opened.Click.Dump) {
                $data["dump"] = $opened.Click.Dump
            }
            $script:Result["data"] = $data
            $script:Result["ok"] = $true
            Write-Human ("Вкладка: " + $opened.Tab.Name) "Green"
        }
        "folder" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            if ([string]::IsNullOrWhiteSpace($Sequence)) {
                throw "Укажите путь: folder /storage/emulated/0/Movies"
            }
            $path = $Sequence
            if ($Base64) {
                try {
                    $path = [System.Text.Encoding]::UTF8.GetString([System.Convert]::FromBase64String($path))
                } catch {
                    throw "Некорректный base64 путь для folder."
                }
            }
            Invoke-Native -FilePath $Tools.Adb -Arguments @(
                "-s", $deviceInfo.serial, "shell", "am", "start", "-W", "-n", (Get-Component $script:Config),
                "--es", "mediahub.folder", (ConvertTo-ShellValue $path)
            ) -Name "am start folder" -Quiet | Out-Null
            Start-Sleep -Milliseconds 600
            $resumed = Get-ResumedActivity -Tools $tools -DeviceInfo $deviceInfo
            $data = [ordered]@{
                folder = $path
                activity = $resumed.Short
            }
            if ($resumed.Short -eq "MainActivity") {
                $script:Result["ok"] = $true
                Write-Human ("Папка: " + $path) "Green"
            } else {
                $script:Result["ok"] = $false
                $script:Result["failedStep"] = "folder"
                $script:Errors.Add("Не удалось открыть папку: " + $path + ", сейчас " + $resumed.Component)
            }
            $script:Result["data"] = $data
        }
        "play" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            $uri = $Sequence
            if ($Base64 -and -not [string]::IsNullOrWhiteSpace($uri)) {
                try {
                    $uri = [System.Text.Encoding]::UTF8.GetString([System.Convert]::FromBase64String($uri))
                } catch {
                    throw "Некорректный base64 URI для play."
                }
            }
            if (-not $Resume -and [string]::IsNullOrWhiteSpace($uri)) {
                throw "Укажите URI: play <uri>, file path или play -Resume"
            }
            $args = @(
                "-s", $deviceInfo.serial, "shell", "am", "start", "-W", "-n", (Get-Component $script:Config)
            )
            if ($Resume -and [string]::IsNullOrWhiteSpace($uri)) {
                $args += @("--ez", "mediahub.resume", "true")
            } else {
                if ($uri.StartsWith("/")) {
                    $uri = "file://" + $uri
                }
                $args += @("--es", "mediahub.play", (ConvertTo-ShellValue $uri))
                if ($Title) {
                    $args += @("--es", "mediahub.title", (ConvertTo-ShellValue $Title))
                }
            }
            Invoke-Native -FilePath $Tools.Adb -Arguments $args -Name "am start play" -Quiet | Out-Null
            $resumed = $null
            for ($attempt = 0; $attempt -lt 8; $attempt++) {
                Start-Sleep -Milliseconds 400
                $resumed = Get-ResumedActivity -Tools $tools -DeviceInfo $deviceInfo
                if ($resumed.Short -eq "PlayerActivity") {
                    break
                }
            }
            $data = [ordered]@{
                activity = $resumed.Short
            }
            if ($uri) {
                $data["uri"] = $uri
            } else {
                $data["resume"] = $true
            }
            if ($Title) {
                $data["title"] = $Title
            }
            if ($resumed.Short -eq "PlayerActivity") {
                $script:Result["ok"] = $true
                Write-Human "Плеер открыт" "Green"
            } else {
                $script:Result["ok"] = $false
                $script:Result["failedStep"] = "play"
                $script:Errors.Add("PlayerActivity не открылась, сейчас " + $resumed.Component)
            }
            $script:Result["data"] = $data
        }
        "ui" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            $script:CurrentStep = "ui"

            $layoutMode = $Interactive -and -not $TextMatch -and -not $Diff
            if ($layoutMode) {
                $hierarchy = $null
                try {
                    $hierarchy = Get-ViewHierarchy -Tools $tools -DeviceInfo $deviceInfo -Config $script:Config
                } catch {
                    Add-Log ("view hierarchy ui failed: " + $_.Exception.Message)
                }
                if ($null -ne $hierarchy) {
                    $filtered = @(Select-ViewNodes -Hierarchy $hierarchy -NodeId $NodeId -Focus:$Focus -Selected:$Selected -Interactive)
                    $total = $filtered.Count
                    $limited = $filtered
                    if ($MaxNodes -gt 0) {
                        $limited = @($filtered | Select-Object -First $MaxNodes)
                    }
                    $data = [ordered]@{ source = "layout" }
                    $focusedNode = $hierarchy.Nodes | Where-Object { $_.focused } | Select-Object -First 1
                    if ($focusedNode) {
                        $focusedSummary = Get-UiPointSummary $focusedNode
                        $focusedSummary["focused"] = $true
                        $data["focused"] = $focusedSummary
                    }
                    $data["total"] = $total
                    $data["truncated"] = ($total -gt $limited.Count)
                    $data["nodes"] = @($limited | ForEach-Object { Get-UiPointSummary $_ })
                    $script:Result["data"] = $data
                    $script:Result["ok"] = $true
                    Add-Step "ui" $true 0 "layout"
                    if (-not $script:JsonMode) {
                        foreach ($node in $limited) {
                            $parts = @()
                            if ($node.resourceId) { $parts += $node.resourceId }
                            if ($node.selected) { $parts += "SELECTED" }
                            if ($node.focused) { $parts += "FOCUSED" }
                            Write-Human ($parts -join " | ")
                        }
                        if ($data.truncated) {
                            Write-Human ("Показано " + $limited.Count + " из " + $total + " узлов.") "Yellow"
                        }
                    }
                    break
                }
            }

            try {
                $snapshot = Get-UiSnapshot -Tools $tools -DeviceInfo $deviceInfo -AllNodes:([bool]$All) -WaitIdle:([bool]$WaitIdle)
            } catch {
                $uiDumpError = $_
                if ($TextMatch -or $Diff) {
                    throw
                }
                $hierarchy = $null
                try {
                    $hierarchy = Get-ViewHierarchy -Tools $tools -DeviceInfo $deviceInfo -Config $script:Config
                } catch {
                    Add-Log ("view hierarchy fallback failed: " + $_.Exception.Message)
                }
                if ($null -eq $hierarchy) {
                    throw $uiDumpError
                }
                Add-Warning "uiautomator не снял дамп (анимация фона): показываю узлы layout без текста."
                $filtered = @(Select-ViewNodes -Hierarchy $hierarchy -NodeId $NodeId -Focus:$Focus -Selected:$Selected -Interactive)
                $total = $filtered.Count
                $limited = $filtered
                if ($MaxNodes -gt 0) {
                    $limited = @($filtered | Select-Object -First $MaxNodes)
                }
                $data = [ordered]@{
                    source = "layout"
                    fallback = $true
                }
                $focusedNode = $hierarchy.Nodes | Where-Object { $_.focused } | Select-Object -First 1
                if ($focusedNode) {
                    $focusedSummary = Get-UiPointSummary $focusedNode
                    $focusedSummary["focused"] = $true
                    $data["focused"] = $focusedSummary
                }
                $data["total"] = $total
                $data["truncated"] = ($total -gt $limited.Count)
                $data["nodes"] = @($limited | ForEach-Object { Get-UiPointSummary $_ })
                $script:Result["data"] = $data
                $script:Result["ok"] = $true
                Add-Step "ui" $true 0 "layout-fallback"
                if (-not $script:JsonMode) {
                    foreach ($node in $limited) {
                        Write-Human $node.resourceId
                    }
                }
                break
            }

            $baselinePath = Get-UiBaselinePath
            $previousRecords = @(Read-UiBaseline $baselinePath)
            $records = @(Get-UiRecords $snapshot)
            $previousSignatures = @($previousRecords | ForEach-Object { $_.signature })
            $currentSignatures = @($records | ForEach-Object { $_.signature })
            $addedRecords = @($records | Where-Object { $previousSignatures -notcontains $_.signature })
            $removedRecords = @($previousRecords | Where-Object { $currentSignatures -notcontains $_.signature })
            Write-UiBaseline -Path $baselinePath -Records $records

            $focusedSummary = $null
            if ($snapshot.Focused) {
                $focusedSummary = Get-UiPointSummary $snapshot.Focused
                $focusedSummary["focused"] = $true
            }

            $data = [ordered]@{}
            if ($focusedSummary) {
                $data["focused"] = $focusedSummary
            }
            if ($Diff) {
                $added = @($addedRecords | ForEach-Object { Get-UiNodeSummary $_ -Compact })
                $removed = @($removedRecords | ForEach-Object { Get-UiNodeSummary $_ -Compact })
                if ($MaxNodes -gt 0) {
                    $added = @($added | Select-Object -First $MaxNodes)
                    $removed = @($removed | Select-Object -First $MaxNodes)
                }
                $data["diff"] = [ordered]@{
                    addedCount = $addedRecords.Count
                    removedCount = $removedRecords.Count
                    unchanged = [Math]::Max(0, $records.Count - $addedRecords.Count)
                    added = $added
                    removed = $removed
                }
            } else {
                $filtered = @(Select-UiNodes -Snapshot $snapshot -NodeId $NodeId -Text $TextMatch -Focus:$Focus -Selected:$Selected -Interactive:$Interactive)
                $total = $filtered.Count
                $limited = $filtered
                if ($MaxNodes -gt 0) {
                    $limited = @($filtered | Select-Object -First $MaxNodes)
                }
                if ($Interactive) {
                    $nodes = @($limited | ForEach-Object { Get-UiPointSummary $_ })
                } else {
                    $nodes = @($limited | ForEach-Object { Get-UiNodeSummary $_ -Compact:$Compact })
                }
                $data["total"] = $total
                $data["truncated"] = ($total -gt $nodes.Count)
                $data["nodes"] = $nodes
            }
            if ($Full) {
                $data["dump"] = $snapshot.Path
                if ($Diff) {
                    $data["baseline"] = $baselinePath
                }
            }

            $script:Result["data"] = $data
            $script:Result["ok"] = $true
            Add-Step "ui" $true 0 $snapshot.Path

            if (-not $script:JsonMode) {
                if ($snapshot.Focused) {
                    Write-Human ("Фокус: " + $snapshot.Focused.resourceId + " | " + $snapshot.Focused.text + " | " + $snapshot.Focused.className) "Green"
                }
                if ($Diff) {
                    Write-Human ("Diff: +" + $data.diff.addedCount + " -" + $data.diff.removedCount + " (baseline: " + $baselinePath + ")")
                    foreach ($node in $data.diff.added) {
                        Write-Human ("+ " + $node.resourceId + " | " + $node.text)
                    }
                    foreach ($node in $data.diff.removed) {
                        Write-Human ("- " + $node.resourceId + " | " + $node.text)
                    }
                } else {
                    foreach ($node in $limited) {
                        $parts = @()
                        if ($node.resourceId) { $parts += $node.resourceId }
                        if ($node.text) { $parts += $node.text }
                        if ($node.contentDescription) { $parts += ("desc=" + $node.contentDescription) }
                        if ($node.focused) { $parts += "FOCUSED" }
                        if ($node.selected) { $parts += "SELECTED" }
                        Write-Human ($parts -join " | ")
                    }
                    if ($data.truncated) {
                        Write-Human ("Показано " + $limited.Count + " из " + $total + " узлов.") "Yellow"
                    }
                }
                Write-Human ("Дамп: " + $snapshot.Path)
            }
        }
        "smoke" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            $script:Result["deviceModel"] = $deviceInfo.model
            Invoke-SmokeStable -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo
            if (-not $Full) {
                $script:Result["data"] = Compress-SmokeData $script:Result["data"]
            }
            Write-Human "Smoke OK" "Green"
            $script:Result["ok"] = $true
        }
        "run" {
            $scenarioPath = Get-ScenarioPath -Path $ScenariosPath
            if ([string]::IsNullOrWhiteSpace($Sequence)) {
                $scenarios = Get-Scenarios -Path $scenarioPath
                $list = @()
                foreach ($property in $scenarios.PSObject.Properties) {
                    $entry = [ordered]@{ name = $property.Name }
                    if ($property.Value -and $property.Value.PSObject.Properties["description"]) {
                        $entry["description"] = [string]$property.Value.description
                    }
                    $list += $entry
                }
                $script:Result["data"] = [ordered]@{ scenarios = @($list) }
                $script:Result["ok"] = $true
                break
            }
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            $script:Result["deviceModel"] = $deviceInfo.model
            $script:CurrentStep = "run"
            $ok = Invoke-Run -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo -Name $Sequence -Path $scenarioPath
            $script:Result["ok"] = [bool]$ok
            if ($ok) {
                Write-Human ("Сценарий: " + $Sequence) "Green"
            }
        }
        "click" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            if ([string]::IsNullOrWhiteSpace($NodeId) -and [string]::IsNullOrWhiteSpace($TextMatch)) {
                throw "Укажите элемент: click -Id <resource-id> или click -Text <текст>"
            }
            $wait = if ($WaitSec -gt 0) { $WaitSec } else { 5 }
            $clicked = Invoke-ClickNode -Tools $tools -DeviceInfo $deviceInfo -NodeId $NodeId -Text $TextMatch -WaitSec $wait -StepName "click"
            $data = [ordered]@{}
            if ($clicked.Node.resourceId) { $data["resourceId"] = $clicked.Node.resourceId }
            if ($clicked.Node.text) { $data["text"] = $clicked.Node.text }
            if ($clicked.Node.bounds) { $data["bounds"] = $clicked.Node.bounds }
            $data["tap"] = @($clicked.X, $clicked.Y)
            if ($Full) { $data["dump"] = $clicked.Dump }
            $script:Result["data"] = $data
            $script:Result["ok"] = $true
            Write-Human ("Клик: " + $clicked.Node.resourceId + " @ " + $clicked.X + "," + $clicked.Y) "Green"
        }
        "assert" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            if ([string]::IsNullOrWhiteSpace($NodeId) -and [string]::IsNullOrWhiteSpace($TextMatch) -and -not $Focus -and -not $Selected) {
                throw "Укажите условие: -Id, -Text, -Focus или -Selected"
            }
            $checked = Invoke-AssertNode -Tools $tools -DeviceInfo $deviceInfo -NodeId $NodeId -Text $TextMatch -Focus:$Focus -Selected:$Selected -Absent:$Absent -WaitSec $WaitSec -StepName "assert"
            $data = [ordered]@{
                matched = $checked.Matched
                absent = [bool]$Absent
            }
            if ($checked.Node) {
                $data["node"] = Get-UiNodeSummary $checked.Node -Compact
            }
            if ($Full) {
                $data["dump"] = $checked.Dump
            }
            $script:Result["data"] = $data
            $script:Result["ok"] = $true
            Write-Human "Assert OK" "Green"
        }
        "waitfor" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            if ([string]::IsNullOrWhiteSpace($NodeId) -and [string]::IsNullOrWhiteSpace($TextMatch) -and -not $Focus -and -not $Selected) {
                throw "Укажите условие: -Id, -Text, -Focus или -Selected"
            }
            $checked = Invoke-AssertNode -Tools $tools -DeviceInfo $deviceInfo -NodeId $NodeId -Text $TextMatch -Focus:$Focus -Selected:$Selected -WaitSec $WaitSec -StepName "waitfor"
            $data = [ordered]@{ matched = $checked.Matched }
            if ($checked.Node) {
                $data["node"] = Get-UiNodeSummary $checked.Node -Compact
            }
            if ($Full) {
                $data["dump"] = $checked.Dump
            }
            $script:Result["data"] = $data
            $script:Result["ok"] = $true
            Write-Human "WaitFor OK" "Green"
        }
        "waitgone" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            if ([string]::IsNullOrWhiteSpace($NodeId) -and [string]::IsNullOrWhiteSpace($TextMatch) -and -not $Focus -and -not $Selected) {
                throw "Укажите условие: -Id, -Text, -Focus или -Selected"
            }
            $checked = Invoke-AssertNode -Tools $tools -DeviceInfo $deviceInfo -NodeId $NodeId -Text $TextMatch -Focus:$Focus -Selected:$Selected -Absent -WaitSec $WaitSec -StepName "waitgone"
            $data = [ordered]@{
                matched = $checked.Matched
                absent = $true
            }
            if ($checked.Node) {
                $data["node"] = Get-UiNodeSummary $checked.Node -Compact
            }
            if ($Full) {
                $data["dump"] = $checked.Dump
            }
            $script:Result["data"] = $data
            $script:Result["ok"] = $true
            Write-Human "WaitGone OK" "Green"
        }
        "torrent" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            $action = if ($Sequence) { $Sequence.ToLowerInvariant() } else { "status" }
            if ($action -eq "list" -or $action -eq "ls" -or $action -eq "info") {
                $action = "status"
            } elseif ($action -eq "retry") {
                $action = "resume"
            }
            $script:CurrentStep = "torrent-" + $action
            $target = $Value

            if ($action -eq "status") {
                $session = Open-PluginSession -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo
                if ($null -eq $session) {
                    $installed = Test-PluginInstalled -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo
                    $data = [ordered]@{
                        installed = $installed
                        running = $false
                        torrents = @()
                    }
                    if ($installed) {
                        $data["pin"] = Get-PluginPin -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo
                    }
                    $script:Result["data"] = $data
                    $script:Result["ok"] = $true
                    Write-Human "Торрент-режим выключен." "Yellow"
                    break
                }
                try {
                    $data = Get-TorrentSummary -Status $session.Status -WithFiles:([bool]$Full) -MaxFiles $MaxNodes
                } finally {
                    Close-PluginSession $session
                }
                $script:Result["data"] = $data
                $script:Result["ok"] = $true
                $checking = @($data.torrents | Where-Object { $_.state -like "checking*" }).Count
                Write-Human ("Торрент-режим: " + $(if ($data.running) { "включён" } else { "выключен" }) + ", раздач: " + $data.torrents.Count + $(if ($checking -gt 0) { ", проверка: " + $checking } else { "" })) "Green"
                foreach ($item in $data.torrents) {
                    Write-Human ($item.hash.Substring(0, 8) + "  " + $item.state + "  " + $item.percent + "%  " + $item.name)
                }
                break
            }

            if ($action -eq "start") {
                $session = Start-TorrentMode -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo -WaitSec $WaitSec
                if ($null -eq $session) {
                    throw "Не удалось включить торрент-режим. Проверьте плагин и вкладку «Торренты»."
                }
                try {
                    $data = Get-TorrentSummary -Status $session.Status -MaxFiles $MaxNodes
                } finally {
                    Close-PluginSession $session
                }
                $script:Result["data"] = $data
                $script:Result["ok"] = $true
                Write-Human "Торрент-режим включён." "Green"
                break
            }

            if ($action -eq "stop") {
                $stopped = Stop-TorrentMode -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo -WaitSec $WaitSec
                if (-not $stopped) {
                    throw "Торрент-режим не выключился за отведённое время."
                }
                $script:Result["data"] = [ordered]@{ running = $false }
                $script:Result["ok"] = $true
                Write-Human "Торрент-режим выключен." "Green"
                break
            }

            $session = Open-PluginSession -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo
            if ($null -eq $session -and ($action -eq "add" -or $action -eq "add-file")) {
                $session = Start-TorrentMode -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo -WaitSec $WaitSec
            }
            if ($null -eq $session) {
                throw "Торрент-режим выключен или web-интерфейс плагина недоступен."
            }

            try {
                if ($action -eq "add") {
                    if ([string]::IsNullOrWhiteSpace($target)) {
                        throw "Укажите magnet-ссылку, ссылку на .torrent или info hash."
                    }
                    try {
                        $response = Invoke-PluginRequest -Session $session -Path "/api/add" -Method "POST" -Body @{ text = $target } -TimeoutSec 60
                    } catch {
                        $message = $_.Exception.Message
                        $jsonStart = $message.IndexOf("{")
                        if ($jsonStart -ge 0) {
                            $payload = $message.Substring($jsonStart) | ConvertFrom-Json
                            $reasons = @($payload.errors)
                            if ($reasons.Count -gt 0) {
                                throw ("Не удалось добавить торрент: " + ($reasons -join "; "))
                            }
                        }
                        throw
                    }
                    $addResult = $response.Content | ConvertFrom-Json
                    $added = @($addResult.hashes)
                    $errors = @($addResult.errors)
                    $data = [ordered]@{
                        added = $added
                        errors = $errors
                    }
                    if ($added.Count -gt 0) {
                        $status = (Invoke-PluginRequest -Session $session -Path "/api/status" -TimeoutSec 30).Content | ConvertFrom-Json
                        $summary = Get-TorrentSummary -Status $status
                        $data["torrents"] = @($summary.torrents | Where-Object { $added -contains $_.hash })
                    }
                    $script:Result["data"] = $data
                    $script:Result["ok"] = ($added.Count -gt 0)
                    if ($added.Count -eq 0) {
                        throw ("Не удалось добавить торрент: " + (($errors -join "; ")))
                    }
                    Write-Human ("Добавлено: " + $added.Count) "Green"
                    break
                }

                if ($action -eq "add-file") {
                    if ([string]::IsNullOrWhiteSpace($target)) {
                        throw "Укажите путь к .torrent-файлу."
                    }
                    if (-not (Test-Path $target)) {
                        throw ("Файл не найден: " + $target)
                    }
                    $fullPath = (Resolve-Path $target).Path
                    $fileName = [System.IO.Path]::GetFileName($fullPath)
                    $path = "/api/add-file?name=" + [System.Uri]::EscapeDataString($fileName)
                    $response = Invoke-PluginRequest -Session $session -Path $path -Method "PUT" -InFile $fullPath -TimeoutSec 120
                    $fileResult = $response.Content | ConvertFrom-Json
                    $script:Result["data"] = [ordered]@{
                        added = $fileResult.hash
                        name = $fileName
                    }
                    $script:Result["ok"] = $true
                    Write-Human ("Добавлено: " + $fileName) "Green"
                    break
                }

                $entry = Resolve-TorrentEntry -Status $session.Status -Target $target
                if ($action -eq "files") {
                    $summary = Get-TorrentSummary -Status $session.Status -WithFiles $true -MaxFiles $MaxNodes
                    $torrent = @($summary.torrents | Where-Object { $_.hash -eq $entry.hash })
                    if ($torrent.Count -eq 0) {
                        throw "Торрент не найден в статусе."
                    }
                    $script:Result["data"] = $torrent[0]
                    $script:Result["ok"] = $true
                    Write-Human ("Файлы: " + $torrent[0].files.Count + ", " + $entry.name) "Green"
                    break
                }

                if ($action -eq "alternatives") {
                    $path = "/api/alternatives?hash=" + [System.Uri]::EscapeDataString($entry.hash) + "&refresh=1"
                    $response = Invoke-PluginRequest -Session $session -Path $path -TimeoutSec 60
                    $result = $response.Content | ConvertFrom-Json
                    $sources = @($result.sources | ForEach-Object {
                        [ordered]@{
                            source = $_.source
                            count = [int]$_.count
                            error = $_.error
                        }
                    })
                    $candidates = @($result.candidates | ForEach-Object {
                        [ordered]@{
                            hash = $_.hash
                            name = $_.name
                            size = [long]$_.size
                            seeds = [int]$_.seeders
                            peers = [int]$_.leechers
                            source = $_.source
                        }
                    })
                    $script:Result["data"] = [ordered]@{
                        hash = $entry.hash
                        name = $entry.name
                        query = $result.query
                        candidates = $candidates
                        sources = $sources
                    }
                    $script:Result["ok"] = $true
                    Write-Human ("Зеркала: " + $candidates.Count + " (" + $entry.name + ")") "Green"
                    foreach ($candidate in $candidates) {
                        Write-Human ("  " + $candidate.seeds + " сидов  " + [math]::Round($candidate.size / 1MB) + " МБ  " + $candidate.source + "  " + $candidate.name)
                    }
                    break
                }

                $allowed = @("pause", "resume", "remove", "delete-files", "delete-all")
                if ($allowed -notcontains $action) {
                    throw ("Неизвестное действие torrent: " + $action)
                }
                Add-Log ("torrent action start: " + $action + " " + $entry.hash)
                $response = Invoke-PluginRequest -Session $session -Path "/api/action" -Method "POST" -Body @{
                    hash = $entry.hash
                    action = $action
                } -TimeoutSec ([Math]::Max(120, $WaitSec))
                Add-Log ("torrent action response: " + $response.Content)
                $actionResult = $response.Content | ConvertFrom-Json
                $data = [ordered]@{
                    action = $action
                    hash = $entry.hash
                    name = $entry.name
                    resultOk = [bool]$actionResult.ok
                }
                $script:Result["data"] = $data
                $script:Result["ok"] = $true
                Write-Human ("Торрент " + $action + ": " + $entry.name) "Green"
            } finally {
                Close-PluginSession $session
            }
            break
        }
        "status" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            $script:Result["deviceModel"] = $deviceInfo.model
            $status = Get-DeviceStatus -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo
            $script:Result["data"] = $status
            $script:Result["ok"] = $true
            Write-Human ""
            Write-Human ("Устройство: " + $status.model + " (Android " + $status.android + ")")
            Write-Human ("Приложение: " + $script:Config.package + " " + $status.versionName + " (" + $status.versionCode + ")")
            Write-Human ("Активность: " + $status.resumedActivity)
            Write-Human ("Автозапуск: " + $(if ($status.autostart) { "включён" } else { "выключен" }))
        }
        "activity" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            $resumed = Get-ResumedActivity -Tools $tools -DeviceInfo $deviceInfo
            $data = [ordered]@{
                activity = $resumed.Short
                component = $resumed.Component
            }
            if ($Expect) {
                $matched = ($resumed.Short -ieq $Expect) -or ($resumed.Component -ieq $Expect) -or ($resumed.Component.IndexOf($Expect, [System.StringComparison]::OrdinalIgnoreCase) -ge 0)
                $data["expected"] = $Expect
                $data["matched"] = $matched
                if (-not $matched) {
                    $script:Errors.Add("Ожидалась активность " + $Expect + ", сейчас " + $resumed.Component)
                    $script:Result["failedStep"] = "activity"
                    $script:Result["data"] = $data
                    $script:Result["ok"] = $false
                    break
                }
            }
            $script:Result["data"] = $data
            $script:Result["ok"] = $true
            Write-Human ("Активность: " + $resumed.Short) "Green"
        }
        "state" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            $state = Get-PrefsState -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo
            $data = [ordered]@{ available = $state.Available }
            foreach ($key in $state.State.Keys) {
                $data[$key] = $state.State[$key]
            }
            $script:Result["data"] = $data
            if ($state.Available) {
                $script:Result["ok"] = $true
                Write-Human ("Тема: " + $data["theme"] + ", dim: " + $data["dim"]) "Green"
            } else {
                $script:Result["ok"] = $false
                $script:Result["failedStep"] = "state"
                $script:Errors.Add($state.Error)
            }
        }
        "crash" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            $count = [Math]::Max($Lines, 400)
            $report = Get-CrashReport -Tools $tools -DeviceInfo $deviceInfo -Count $count -Package $script:Config.package
            $script:Result["data"] = [ordered]@{
                crashed = [bool]$report.Crashed
                lines = @($report.Lines)
            }
            if ($report.Crashed) {
                $script:Result["ok"] = $false
                $script:Result["failedStep"] = "crash"
                $script:Errors.Add("Найден FATAL EXCEPTION в logcat.")
            } else {
                $script:Result["ok"] = $true
                Write-Human "Крашей нет" "Green"
            }
        }
        "launch" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            $script:Result["deviceModel"] = $deviceInfo.model
            $launch = Invoke-LaunchApp -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo -Verify (-not $NoVerify)
            if ($null -eq $script:Result["data"]) {
                $script:Result["data"] = [ordered]@{ launched = $true }
            }
            if (-not $NoVerify) {
                $verify = Invoke-VerifyApp -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo
                $script:Result["data"] = [ordered]@{
                    launched = $verify.Launched
                    crashed = $verify.Crashed
                    resumedActivity = $verify.Resumed
                    focusedActivity = $verify.Focused
                }
                if ($verify.Crashed) {
                    throw "Приложение упало после запуска. Смотрите лог: $script:LogFile"
                }
            }
            if ($Screenshot) {
                $screenshotPath = Invoke-Screenshot -Tools $tools -DeviceInfo $deviceInfo -Target $OutFile
                if ($null -eq $script:Result["data"]) {
                    $script:Result["data"] = [ordered]@{ launched = $true }
                }
                $script:Result["data"]["screenshot"] = $screenshotPath
                Write-Human ("Скриншот: " + $screenshotPath) "Green"
            }
            $script:Result["ok"] = $true
        }
        "stop" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            Invoke-Native -FilePath $tools.Adb -Arguments @(
                "-s", $deviceInfo.serial, "shell", "am", "force-stop", $script:Config.package
            ) -Name "adb force-stop" -Quiet | Out-Null
            Start-Sleep -Milliseconds 300
            Add-Step "stop" $true 0 $script:Config.package
            $script:Result["ok"] = $true
        }
        "screenshot" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            $shotName = $null
            if ($Name) {
                $shotName = $Name
            } elseif ($Shot) {
                $shotName = $Shot
            } elseif ($Sequence) {
                $shotName = $Sequence
            }
            $target = Get-ScreenshotTarget -Name $shotName -OutFile $OutFile
            $path = Invoke-Screenshot -Tools $tools -DeviceInfo $deviceInfo -Target $target
            $script:Result["data"] = [ordered]@{ path = $path }
            $script:Result["ok"] = $true
            Write-Human ("Скриншот: " + $path) "Green"
        }
        "logcat" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            $text = Invoke-Logcat -Tools $tools -DeviceInfo $deviceInfo -Count $Lines
            $script:Result["data"] = [ordered]@{ text = $text }
            $script:Result["ok"] = $true
            if (-not $script:JsonMode) {
                Write-Host $text
            }
        }
        "autostart" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            $state = Invoke-Autostart -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo -Disable ([bool]$Off)
            $script:Result["data"] = $state
            $script:Result["ok"] = $true
            Write-Human ("Автозапуск: " + $(if ($state.enabled) { "включён" } else { "выключен" })) "Green"
        }
        "clean" {
            $null = Invoke-Clean
            $script:Result["ok"] = $true
        }
        "uninstall" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            Invoke-Uninstall -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo
            $script:Result["ok"] = $true
        }
        default {
            throw ("Неизвестная команда: " + $Command + ". Запустите: mediahub.cmd help")
        }
    }
} catch {
    $script:Result["ok"] = $false
    $script:Result["failedStep"] = $script:CurrentStep
    $message = $_.Exception.Message
    $script:Errors.Add($message)
    Add-Log ("ERROR: " + $_.Exception.ToString())
    Add-Log ("POSITION: " + $_.InvocationInfo.PositionMessage)
    Add-Log ("STACK: " + $_.ScriptStackTrace)
    Add-Step $script:CurrentStep $false 0 $message
    if (-not $script:JsonMode) {
        Write-Host ""
        Write-Host ("ОШИБКА (" + $script:CurrentStep + "): " + $message) -ForegroundColor Red
    }
} finally {
    $script:Result["durationMs"] = [long]((Get-Date) - $script:Started).TotalMilliseconds
    $script:Result["steps"] = $script:Steps.ToArray()
    $script:Result["warnings"] = $script:Warnings.ToArray()
    $script:Result["errors"] = $script:Errors.ToArray()
    $script:Result["log"] = $script:LogFile
    try {
        Set-Content -Path $script:LogFile -Value ($script:LogLines -join "`n") -Encoding UTF8
    } catch {
        if (-not $script:JsonMode) {
            Write-Host ("Не удалось записать лог: " + $script:LogFile) -ForegroundColor Yellow
        }
    }

    if ($script:JsonMode) {
        try {
            $jsonText = ConvertTo-Json -InputObject (Compress-Result -Result $script:Result -Full ([bool]$Full)) -Depth 12 -Compress
            if ($Ascii) {
                $jsonText = ConvertTo-AsciiJson $jsonText
            }
            $jsonText
        } catch {
            $debugPath = Join-Path ([System.IO.Path]::GetTempPath()) "mediahub-json-error.txt"
            $details = $_.Exception.ToString() + "`n" + $_.InvocationInfo.PositionMessage + "`n" + $_.ScriptStackTrace
            [System.IO.File]::WriteAllText($debugPath, $details)
            throw
        }
    } else {
        Write-Host ""
        if ($script:Result["ok"]) {
            Write-Human ("Готово: " + $commandName) "Green"
        } else {
            Write-Human ("Не удалось: " + $commandName) "Red"
        }
        if ($script:Result["device"]) {
            Write-Human ("Устройство: " + $script:Result["device"] + $(if ($script:Result["deviceModel"]) { " " + $script:Result["deviceModel"] } else { "" }))
        }
        if ($script:Result["apk"]) {
            Write-Human ("APK: " + $script:Result["apk"])
        }
        if ($script:Result["data"] -and $script:Result["data"].screenshot) {
            Write-Human ("Скриншот: " + $script:Result["data"].screenshot)
        }
        Write-Human ("Лог: " + $script:LogFile)
        if (-not $script:Result["ok"] -and $script:Errors.Count -gt 0) {
            Write-Human ("Ошибка: " + $script:Errors[0]) "Red"
        }
    }
}

$exitCode = 0
if (-not $script:Result["ok"]) {
    $exitCode = 1
}
exit $exitCode

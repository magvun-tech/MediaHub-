#requires -Version 5.1
[CmdletBinding()]
param(
    [Parameter(Position = 0)]
    [string]$Command = "deploy",
    [Parameter(Position = 1)]
    [string]$Sequence,
    [string]$Device,
    [string]$Apk,
    [Alias("Config")]
    [string]$ConfigPath,
    [string]$LogPath,
    [string]$OutFile,
    [int]$Lines = 200,
    [int]$ConnectTimeoutSec = 15,
    [int]$KeyDelayMs = 300,
    [switch]$Json,
    [switch]$SkipBuild,
    [switch]$NoLaunch,
    [switch]$NoVerify,
    [switch]$Screenshot,
    [switch]$Offline,
    [switch]$Force,
    [switch]$Off,
    [switch]$All,
    [switch]$Smoke,
    [switch]$Help
)

$ErrorActionPreference = "Stop"
$ProgressPreference = "SilentlyContinue"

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
    $output = & $FilePath @Arguments 2>&1
    $code = $LASTEXITCODE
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
  launch       запустить приложение
  stop         остановить приложение
  screenshot   сделать скриншот
  logcat       показать последние логи
  ui           дамп UI-иерархии: фокус, тексты, resource-id
  keys <seq>   отправить кнопки: UP DOWN LEFT RIGHT OK BACK MENU ...
  smoke        автотест: главная + плеер (фокус, перемотка, отсутствие ±15)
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
  -Screenshot                сделать скриншот после deploy/launch
  -Offline                   собирать Gradle в offline-режиме
  -Off                       выключить автозапуск (для команды autostart)
  -All                       ui: включить все узлы, а не только текст/ID/фокус
  -KeyDelayMs <n>            пауза между нажатиями keys (по умолчанию 300)
  -Lines <n>                 строк логов для logcat (по умолчанию 200)
  -OutFile <path>            путь для screenshot
  -ConfigPath <path>         путь к mediahub.config.json
  -ConnectTimeoutSec <n>     сколько секунд ждать adb connect
  -LogPath <path>            путь к логу
  -Json                      вывести только JSON-результат
  -Force                     подтвердить uninstall
  -Help                      эта справка

Примеры:
  .\tools\mediahub.cmd doctor -Json
  .\tools\mediahub.cmd deploy -Json
  .\tools\mediahub.cmd deploy -Device 192.168.1.107:5555
  .\tools\mediahub.cmd status -Json
  .\tools\mediahub.cmd keys "DOWN OK RIGHT RIGHT BACK"
  .\tools\mediahub.cmd ui -Json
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
    $result = Invoke-Native -FilePath $Tools.Adb -Arguments $installArgs -Name "adb install"

    if ($result.Text -match "INSTALL_FAILED_UPDATE_INCOMPATIBLE|signatures do not match") {
        throw "APK подписан другим ключом. Удалите приложение: mediahub.cmd uninstall -Force"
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
    $remote = "/sdcard/mediahub-screen.png"
    Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "screencap", "-p", $remote
    ) -Name "adb screencap" -Quiet | Out-Null

    if (-not $Target) {
        $directory = Join-Path ([System.IO.Path]::GetTempPath()) "mediahub-deploy"
        New-Item -ItemType Directory -Force $directory | Out-Null
        $Target = Join-Path $directory ("screen-" + (Get-Date -Format "yyyyMMdd-HHmmss") + ".png")
    }

    Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "pull", $remote, $Target
    ) -Name "adb pull" -Quiet | Out-Null

    Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "rm", $remote
    ) -Name "adb rm" -AllowFailure -Quiet | Out-Null

    if (-not (Test-Path $Target)) {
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
        [switch]$AllNodes
    )

    $remote = "/sdcard/mediahub-ui.xml"
    $directory = Join-Path ([System.IO.Path]::GetTempPath()) "mediahub-deploy"
    New-Item -ItemType Directory -Force $directory | Out-Null
    $file = Join-Path $directory ("ui-" + (Get-Date -Format "yyyyMMdd-HHmmss-fff") + ".xml")

    Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "rm", $remote
    ) -Name "adb rm ui" -AllowFailure -Quiet | Out-Null

    $ok = $false
    for ($attempt = 0; $attempt -lt 5; $attempt++) {
        $dump = Invoke-Native -FilePath $Tools.Adb -Arguments @(
            "-s", $DeviceInfo.serial, "shell", "uiautomator", "dump", "--compressed", $remote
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
        Start-Sleep -Milliseconds 500
    }

    Invoke-Native -FilePath $Tools.Adb -Arguments @(
        "-s", $DeviceInfo.serial, "shell", "rm", $remote
    ) -Name "adb rm ui" -AllowFailure -Quiet | Out-Null

    if (-not $ok) {
        throw "Не удалось снять UI-дамп (uiautomator)."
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
                    $cardIndex = $index
                    $nameNode = $card.SelectSingleNode(".//node[contains(@resource-id,'id/name')]")
                    if ($nameNode) {
                        $cardName = $nameNode.GetAttribute("text")
                    }
                    break
                }
            }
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
        $player = Get-UiSnapshot -Tools $Tools -DeviceInfo $DeviceInfo
        if (-not (Test-UiNode $player "ru.proektor.mediahub:id/exo_progress")) {
            $null = Send-Key -Tools $Tools -DeviceInfo $DeviceInfo -Key "UP" -DelayMs 500
            $player = Get-UiSnapshot -Tools $Tools -DeviceInfo $DeviceInfo
        }
        if (-not (Test-UiNode $player "ru.proektor.mediahub:id/exo_progress")) {
            $null = Send-Key -Tools $Tools -DeviceInfo $DeviceInfo -Key "CENTER" -DelayMs 700
            $player = Get-UiSnapshot -Tools $Tools -DeviceInfo $DeviceInfo
        }
        $script:Result["data"]["playerDump"] = $player.Path
        Assert-True (Test-UiNode $player "ru.proektor.mediahub:id/exo_progress") "Плеер не показал полосу прогресса. Дамп: $($player.Path)"
        $progress = Get-UiNodeById $player "ru.proektor.mediahub:id/exo_progress"
        Assert-True ($progress.GetAttribute("focused") -eq "true") "Полоса прогресса не в фокусе. Дамп: $($player.Path)"
        foreach ($forbidden in @("exo_rew", "exo_ffwd", "exo_prev", "exo_next")) {
            Assert-True (-not (Test-UiNode $player ("ru.proektor.mediahub:id/" + $forbidden))) ("Найдена лишняя кнопка: " + $forbidden)
        }
        Add-Step "smoke-player" $true 0 $player.Path

        $script:CurrentStep = "smoke-seek"
        $beforeText = Get-UiNodeText $player "ru.proektor.mediahub:id/exo_position"
        $before = Convert-TimeTextToSeconds $beforeText
        Assert-True ($null -ne $before) ("Не удалось прочитать позицию плеера: " + $beforeText)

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
if ($Help -or $commandName -eq "help" -or $commandName -eq "-h" -or $commandName -eq "--help") {
    if ($JsonMode) {
        $helpJson = [ordered]@{
            ok = $true
            command = "help"
            text = (Get-HelpText)
        }
        $text = ConvertTo-Json -InputObject $helpJson -Depth 5 -Compress
        ConvertTo-AsciiJson $text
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
                Invoke-Smoke -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo
                $smokeData = $script:Result["data"]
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
        "ui" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            $script:CurrentStep = "ui"
            $snapshot = Get-UiSnapshot -Tools $tools -DeviceInfo $deviceInfo -AllNodes:([bool]$All)
            $script:Result["data"] = [ordered]@{
                dump = $snapshot.Path
                focused = $snapshot.Focused
                nodes = @($snapshot.Nodes)
            }
            $script:Result["ok"] = $true
            Add-Step "ui" $true 0 $snapshot.Path
            if (-not $script:JsonMode) {
                if ($snapshot.Focused) {
                    Write-Human ("Фокус: " + $snapshot.Focused.resourceId + " | " + $snapshot.Focused.text + " | " + $snapshot.Focused.className) "Green"
                }
                foreach ($node in $snapshot.Nodes) {
                    $parts = @()
                    if ($node.resourceId) { $parts += $node.resourceId }
                    if ($node.text) { $parts += $node.text }
                    if ($node.contentDescription) { $parts += ("desc=" + $node.contentDescription) }
                    if ($node.focused) { $parts += "FOCUSED" }
                    Write-Human ($parts -join " | ")
                }
                Write-Human ("Дамп: " + $snapshot.Path)
            }
        }
        "smoke" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            $script:Result["deviceModel"] = $deviceInfo.model
            Invoke-Smoke -Tools $tools -Config $script:Config -DeviceInfo $deviceInfo
            $script:Result["ok"] = $true
            Write-Human "Smoke OK" "Green"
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
            Add-Step "stop" $true 0 $script:Config.package
            $script:Result["ok"] = $true
        }
        "screenshot" {
            $tools = Get-RequiredAdb
            $deviceInfo = Resolve-Device -Adb $tools.Adb -Config $script:Config -Requested $(if ($Device) { $Device } elseif ($env:MEDIAHUB_DEVICE) { $env:MEDIAHUB_DEVICE } else { $script:Config.device }) -TimeoutSec $ConnectTimeoutSec
            $script:Result["device"] = $deviceInfo.serial
            $path = Invoke-Screenshot -Tools $tools -DeviceInfo $deviceInfo -Target $OutFile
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
            $jsonText = ConvertTo-Json -InputObject $script:Result -Depth 12 -Compress
            ConvertTo-AsciiJson $jsonText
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

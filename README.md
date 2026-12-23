<p align="center"><img src="logo.png" width="220" alt="STORM DS Logo" /></p>
<h1 align="center">STORM DS</h1>
<img src="https://img.shields.io/badge/Platform-Nintendo%20DS%20%2F%20DSi-00E5FF?style=flat-square" alt="Platform Nintendo DS / DSi" />
<img src="https://img.shields.io/badge/Core-melonDS%20%2F%20WatermelonDS%20JIT-7B2CBF?style=flat-square" alt="Core melonDS / WatermelonDS JIT" />
<img src="https://img.shields.io/badge/Android-10%2B%20(arm64--v8a%2C%20armv7%2C%20x86__64)-3DDC84?style=flat-square" alt="Android 10+" />
<img src="https://img.shields.io/badge/Desktop-Windows%2010%2F11%20x64-0078D6?style=flat-square" alt="Windows 10/11 x64" />
<img src="https://img.shields.io/badge/Graphics-Vulkan%20%2F%20OpenGL%20ES%203.0%2B-FF2E55?style=flat-square" alt="Graphics Vulkan / OpenGL ES 3.0+" />
<img src="https://img.shields.io/badge/License-GPL--3.0--or--later-22C55E?style=flat-square" alt="License GPL-3.0-or-later" />

> Кроссплатформенный двухэкранный эмулятор Nintendo DS и Nintendo DSi для Android и Windows x64 с двухпрофильным рендерером Vulkan, OpenGL ES 3.0+, 3D-глубиной, librashader (Slang), Nintendo Pokewalker, RetroAchievements и встроенным AI-переводчиком с озвучкой.

**Версия:** `9.8.8` | **GitHub:** [ReiKatari/STORM_DS](https://github.com/ReiKatari/STORM_DS) | **Релизы:** [9.8.8](https://github.com/ReiKatari/STORM_DS/releases/tag/9.8.8) | **STORM GAMES WORLD:** [STORM_DS](https://stormgamesworld.ru/programs?repo=STORM_DS) | **Конфиденциальность:** [PRIVACY.md](PRIVACY.md) | **Лицензии:** [LICENSES.md](LICENSES.md)

## О проекте

**STORM DS** - это бесплатный эмулятор с открытым исходным кодом для портативных двухэкранных консолей **Nintendo DS (NTR)** и **Nintendo DSi / DSiWare (TWL)** на **Android** и **Windows 10/11 (x64)**. Проект является расширенным форком **WatermelonDS** (от **SapphireRhodonite**), основанного на порте **melonDS Android** (от **rafaelvcaetano**) и оригинальном ядре **melonDS** (от **Arisotura / StapleButter**).

## Технологический стек

- **Языки**: Kotlin, Java, C++17, C, C# (.NET 10), Rust (librashader C-ABI)
- **Эмуляционное ядро**: melonDS Core (`ARM946E-S` + `ARM7TDMI` JIT Recompiler), FreeBIOS, DSi DSP Teakra
- **Графика и шейдеры**: Vulkan 1.1+ (`FastPath` и `Compatibility`), OpenGL ES 3.0+, Software Rasterizer, librashader (`.slangp`), xBRZ, CRT, LCD Grid, HQ2x/HQ4x, FXAA, 3D Depth Engine + 3D SSAO
- **Драйверы GPU**: libadrenotools, Qualcomm Adreno, Mesa Turnip, ARM Mali PanVK (`malisx2`)
- **Аудио и сжатие**: Google Oboe (AAudio / OpenSL ES, lock-free SPSC микрофон), Dual-Stage Stereo Panorama DSP, SoundTouch, blip_buf, FAAD2, Zstandard (zstd), FastLZ, miniz, xxHash
- **UI и платформа**: Jetpack Compose, Material 3, Android Views, Dagger Hilt, Room SQLite, Coil, Avalonia UI, SkiaSharp
- **Сеть, читы и AI**: RetroAchievements (rcheevos), ENet, libslirp, Wiimmfi / AltWFC, `usrcheat.dat`, RAM Cheat Finder, Google ML Kit OCR + Translation

## Поддерживаемые платформы и форматы

| Платформа | Расширения и архивы | BIOS / Примечания |
| --- | --- | --- |
| **Nintendo DS (NTR)** | `.nds`, `.ids`, `.zip`, `.7z`, `.rar` | Встроенный FreeBIOS или оригинальные `bios7.bin`, `bios9.bin`, `firmware.bin` |
| **Nintendo DSi / DSiWare (TWL)** | `.nds`, `.dsi`, `.app`, NAND | Поддержка `bios7i.bin`, `bios9i.bin`, `nand.bin` и менеджера DSiWare |
| **Периферия Slot-1 / Slot-2** | GBA-картриджи, `.sav` | Solar Sensor, DS Motion Pak, Guitar Grip, Taito Paddle, Rumble Pak, RAM Expansion Pak, Nintendo Pokewalker (`NTR-032`) |

| Пакет релиза | Платформа | Описание |
| --- | --- | --- |
| `STORM_DS_9.8.6.apk` | Android 10+ (`arm64-v8a`, `armeabi-v7a`, `x86_64`) | Универсальный подписанный APK с Vulkan/GLES, `librashader`, Pokewalker, RetroAchievements и AI OCR+TTS |
| `STORM_DS_9.8.6_Setup.exe` | Windows 10/11 (x64) | Подписанный установщик Windows x64 на базе Avalonia UI + SkiaSharp |
| `STORM_DS_9.8.6_Windows.zip` | Windows 10/11 (x64) | Портативная сборка Windows x64 без установки в систему |

## Ключевые возможности

- **Двухпрофильный Vulkan 3D и 3D-глубина**: профили `FastPath` (64 сэмплера) и `Compatibility` (16 сэмплеров для старых Mali/Adreno/PowerVR), масштабирование `1x-16x (4096x3072)`, гироскопический 3D-параллакс, анаглиф, SBS XR/VR и `3D SSAO`, плюс цветовые профили DS Phat (`NTR-001`), DS Lite (`USG-001`) и DSi XL IPS (`UTL-001`).
- **3D-скины, Pokewalker и редактор экранов**: портретные и альбомные раскладки, внешний второй дисплей, профессиональный редактор с привязкой к сетке, отменой (`Undo`) и живым тестом касаний, аксессуар **Nintendo Pokewalker** с ИК-эмуляцией и шагомером, защита `bezelInvariantRail`.
- **Чистый звук и плавный Rewind**: lock-free SPSC буфер микрофона без мьютексов и `std::tanh` в RT-коллбэке `MicInputOboeCallback`, двухступенчатая стереопанорама с кэшем `std::exp`, SIMD `diff_segment_64` для перемотки времени назад.
- **Быстрые сохранения, читы и RetroAchievements**: карусель слотов, стек отмены перезаписи, автобэкапы `.sav.bak1..3`, импорт `usrcheat.dat`, встроенный `RAM Cheat Finder` (8/16/32-bit), RetroAchievements (Softcore и Hardcore), облачная синхронизация и мультиплеер Local Wi-Fi / NiFi / Wiimmfi.
- **Экранный AI-переводчик и 12 языков**: живое распознавание (ML Kit OCR), перевод и нативная пиксельная перерисовка текста (Fusion Pixel, Ark Pixel, Galmuri, Cubic 11), журнал реплик (`Dialogue Backlog`), озвучка персонажей, единые диалоги `StormModalDialog` и 12 локалей интерфейса.
- **Единое хранилище**: `/storage/emulated/0/STORM DS/` со всеми 13 стандартными подпапками (`bios`, `saves`, `states`, `cheats`, `covers`, `screenshots`, `shaders`, `bezels`, `roms`, `logs`, `settings`, `drivers`, `cache`), асинхронной миграцией и безопасным откатом Scoped Storage.

## Инструкция по использованию и горячие клавиши

### Быстрый старт (Android и Windows)
1. Запустите **STORM DS** и добавьте папку с играми `.nds`/`.dsi`/`.zip`/`.7z`/`.rar` (или поместите их в `/storage/emulated/0/STORM DS/roms/`).
2. Для запуска игр Nintendo DS достаточно встроенного FreeBIOS; для режима DSi поместите дампы BIOS/NAND в папку `bios/`.
3. Настройте расположение двух экранов, компенсацию петли, рендерер Vulkan/GLES, драйвер Adreno/Turnip/PanVK и шейдер `.slangp` в меню настроек или паузы.
4. Для использования базы читов импортируйте `usrcheat.dat` или воспользуйтесь встроенным сканером `RAM Cheat Finder`.

### Горячие клавиши (Windows)
- **Управление**: Стрелки / `WASD` (D-Pad), кнопки `A/B/X/Y/L/R`, `Enter` (Start), `Backspace` (Select), мышь (нижний сенсорный экран) и полная поддержка геймпадов **XInput**
- **`F5` / `F8`** - Быстрое сохранение / Быстрая загрузка (Quick Save / Quick Load)
- **`Esc`** - Открыть / закрыть меню паузы
- **`F11`** - Полноэкранный режим
- **`Space`** - Ускорение эмуляции (Fast-Forward)
- **`R`** - Перемотка времени назад (Rewind)
- **`F12`** - Сохранить скриншот

## Сборка из исходного кода

### Требования
- **Android**: JDK 21, Android SDK 36 (`compileSdk = 36`), NDK `28.0.13004108`, CMake `3.22.1+`, Ninja, Rust (`aarch64-linux-android`, `armv7-linux-androideabi`, `x86_64-linux-android`)
- **Windows x64**: Visual Studio 2022 / Insiders (MSVC), CMake, Ninja, Windows SDK 10.0, .NET 10 SDK

### Команды сборки
```bash
git clone --recurse-submodules https://github.com/ReiKatari/STORM_DS.git
cd STORM_DS

# 1. Релизная сборка Android APK (низконагруженная сборка)
./gradlew assembleGitHubProdRelease --max-workers=2 -Dorg.gradle.priority=low

# 2. Клиент Windows x64 (.NET 10 + Avalonia)
dotnet publish multiplatform/src/StormDs.Desktop/StormDs.Desktop.csproj -c Release -r win-x64 --self-contained true -m:2
```

## Благодарности и открытые проекты (Credits)

- **SapphireRhodonite (автор WatermelonDS)** - за создание эмулятора WatermelonDS, послужившего фундаментальной основой этого форка, разработку высокопроизводительного порта на Android, аппаратный рендерер Vulkan, внедрение шейдерного конвейера librashader и современный интерфейс.
- **rafaelvcaetano** - за создание оригинального порта melonDS для Android, оптимизацию сенсорного управления, эргономику раскладок экранов и вклад в мобильную эмуляцию Nintendo DS.
- **Arisotura (StapleButter) и MelonDS Team** - за выдающийся эмулятор melonDS и безупречную эмуляцию архитектуры Nintendo DS и Nintendo DSi.
- **RSDuck, Nadia, GenericHeroGuy** - за фундаментальный вклад в развитие ядра melonDS, поддержку DSi и JIT-рекомпилятор ARM9/ARM7.
- **Yopolo и Guillaume** - за разработку оригинального порта melonDS Android.
- **JesseTG и команда melonDS DS (Libretro)** - за исследования структуры автозагрузки DSiWare и оптимизацию архитектуры ядра.
- **Команда DeSmuME (Yabause, Zeromus, rogerman)** - за фундаментальные исследования архитектуры процессоров ARM9 и ARM7 консоли Nintendo DS.
- **Exophase и создатели DraStic / fastDS** - за открытую реализацию FreeBIOS и концепции удобных пресетов двух экранов.
- **JPeacekeeper (4PDA)** - за неоценимый вклад в тестирование, детальные отчеты об ошибках DSi/NAND, стандартизацию кадровой синхронизации и развитие проекта.
- **Dolphin Emulator Team** - за высокопроизводительные JIT-эмиттеры ARM64 и x64 (`ARMJIT`), используемые при динамической рекомпиляции ЦП.
- **Команда Teakra, SoundTouch, blip_buf и FAAD2** - за эмуляцию звукового процессора Nintendo DSi DSP, точный ресемплинг и декодирование аудиопотока.
- **ChaN (FatFs), Zstandard (zstd), miniz, tiny-AES-c и xxHash** - за работу с файловой системой NAND/SD, криптографию и сверхбыструю компрессию.
- **Apache Commons Compress, junrar и Tukaani XZ** - за встроенную распаковку игровых архивов ZIP, 7z и RAR.
- **Khronos Group (Vulkan, OpenGL ES, SPIR-V), Mesa Freedreno / Turnip, malisx2 PanVK и bylaws (libadrenotools)** - за открытые графические API, драйверы Qualcomm Adreno и ARM Mali и их динамическую загрузку.
- **SnowflakePowered (librashader), Libretro (Slang Shaders и Thumbnails) и Zenju (xBRZ)** - за конвейер шейдеров RetroArch Slang на Rust, библиотеку шейдеров/обложек и алгоритмы пиксельного апскейлинга.
- **Google Oboe Team** - за создание высокопроизводительной аудиобиблиотеки с поддержкой AAudio и OpenSL ES.
- **ENet, libslirp и команды Wiimmfi, Kaeru WFC и AltWFC / WFCZwei** - за сетевые стеки локальной игры NiFi/LAN и поддержку онлайн-серверов Nintendo WFC.
- **Команда RetroAchievements (rcheevos)** - за открытую платформу достижений, таблиц рекордов и соревновательных режимов в классических играх.
- **TakWolf (Fusion Pixel Font, Ark Pixel Font), Galmuri и Cubic 11** - за пиксельные шрифты с поддержкой кириллицы, латиницы и CJK для нативной отрисовки перевода в играх.
- **xperia64 (Jusrcheat) и DeadSkullzJr** - за архитектуру бинарного редактора чит-кодов формата R4 и полную базу кодов Action Replay для библиотеки игр Nintendo DS и DSi.
- **Google ML Kit, Jetpack Compose, Material 3, AndroidX, CameraX, Dagger Hilt, Kotlin Coroutines, OkHttp, Retrofit, Room, Gson, Markwon, Picasso и Coil** - за фундамент мобильного приложения, офлайн-перевод и работу с медиа.
- **Avalonia UI, SkiaSharp и .NET 10** - за кроссплатформенный графический движок и интерфейс Windows-версии.

## Лицензия, конфиденциальность и информация о бесплатности

**STORM DS** - 100% бесплатный некоммерческий проект с открытым исходным кодом: реклама, платные подписки, скрытая монетизация и телеметрия полностью отсутствуют. Исходный код распространяется под лицензией **GPL-3.0-or-later** ([LICENSE](LICENSE)).

- Политика конфиденциальности: [PRIVACY.md](PRIVACY.md)
- Сторонние лицензии и компоненты: [LICENSES.md](LICENSES.md)
- Официальная страница проекта: [stormgamesworld.ru/programs?repo=STORM_DS](https://stormgamesworld.ru/programs?repo=STORM_DS)

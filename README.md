<p align="center"><img src="logo.png" alt="STORM DS" width="128" height="128" /></p>

<h1 align="center">STORM DS</h1>

<p align="center">
<img src="https://img.shields.io/badge/Rust-Native_Desktop-8b5cf6?style=for-the-badge&logo=rust&logoColor=white" alt="Rust" />
<img src="https://img.shields.io/badge/WebView2-Tao_%2F_Wry-06b6d4?style=for-the-badge" alt="WebView2" />
<img src="https://img.shields.io/badge/Android-Jetpack_Compose-10b981?style=for-the-badge&logo=android&logoColor=white" alt="Android Jetpack Compose" />
<img src="https://img.shields.io/badge/Core-Native_C%2B%2B-3b82f6?style=for-the-badge" alt="Native C++ Core" />
<img src="https://img.shields.io/badge/Graphics-Vulkan_%2F_GLES_%2F_WebGL2-f59e0b?style=for-the-badge" alt="Vulkan / GLES / WebGL2" />
<img src="https://img.shields.io/badge/Languages-16-ec4899?style=for-the-badge" alt="16 Languages" />
</p>

## Описание

**STORM DS** - полностью бесплатный эмулятор без рекламы, без платных подписок и без телеметрии для систем **Nintendo DS (NTR) и Nintendo DSi / DSiWare (TWL)** на **Windows** и **Android**.

Новый настольный клиент Windows перенесен на единую высокопроизводительную архитектуру **Rust** (`Tao`, `Wry/WebView2`, `Axum`, `Tokio`, `WASAPI`, `XInput`, `WebGL2`) в фирменной дизайн-системе **STORM AURORA FLUID**. Клиент Android построен на **Jetpack Compose** с хранением пользовательских данных в открытой папке `/storage/emulated/0/STORM DS/` и поддержкой полноэкранного режима без системных панелей.

Полезные документы и ссылки: [Политика конфиденциальности](PRIVACY_POLICY.md) | [Сторонние компоненты](THIRD_PARTY_LICENSES.md) | [Страница на STORM GAMES WORLD](https://stormgamesworld.ru/programs?repo=STORM_DS) | [Репозиторий GitHub](https://github.com/ReiKatari/STORM_DS).

<details>
<summary><strong>Скриншоты интерфейса</strong></summary>

<p align="center"><img src="assets/screenshots/01_library.png" alt="Библиотека игр STORM DS" width="900" /></p>
<p align="center"><img src="assets/screenshots/02_settings.png" alt="Настройки STORM DS" width="900" /></p>
<p align="center"><img src="assets/screenshots/03_gameplay.png" alt="Игровой процесс STORM DS" width="900" /></p>
<p align="center"><img src="assets/screenshots/04_sgw.png" alt="Каталог STORM GAMES WORLD в STORM DS" width="900" /></p>
<p align="center"><img src="assets/screenshots/05_guide.png" alt="Интерактивная инструкция STORM DS" width="900" /></p>

</details>

## Происхождение и форки

Расширенный кроссплатформенный форк **WatermelonDS** (от **SapphireRhodonite**), основанного на порте **melonDS Android** (от **rafaelvcaetano**) и оригинальном ядре **melonDS** (от **Arisotura / StapleButter**).

В рамках экосистемы **STORM** проект STORM DS использует единую архитектуру настольной оболочки на Rust, общий установщик Windows, унифицированное окно обновлений с зеркалами **GitHub** и **STORM GAMES WORLD**, а также общий стандарт локализации на 16 языков.

## Описание технологического стека
- **Настольный клиент Windows (Rust)**: `Rust`, `Tao`, `Wry/WebView2`, `Axum`, `Tokio`, локальный loopback-сервер с сессионным токеном, кастомное окно без системных рамок, системный трей и дизайн-система **STORM AURORA FLUID**.
- **Аудио и ввод Windows**: низколатентный вывод звука **WASAPI**, нативная поддержка геймпадов **XInput**, прямой проброс клавиатуры и мыши.
- **Графика Windows**: аппаратный рендеринг **WebGL2**, многопроходная постобработка **librashader** и масштабирование **AMD FidelityFX FSR**.
- **Клиент Android**: `Kotlin`, `Jetpack Compose`, `Material 3`, `Android NDK`, низколатентный звук **Google Oboe** (AAudio / OpenSL ES), `Coil` и загрузка пользовательских драйверов GPU через `libadrenotools`.
- **Нативные ядра эмуляции (C/C++)**: melonDS (ARM9 / ARM7 JIT, Teakra DSP) внутри оптимизированной среды **STORM COMPILER** (SIMD AVX2 / SSE2 / ARM64 NEON, выровненные структуры памяти и быстрые кэши).
- **Онлайн, архивы и обложки**: `rcheevos` (RetroAchievements), поддержка архивов ZIP/7Z и сжатых образов, база обложек **Libretro Thumbnails**.
- **Установщик Windows**: единый однофайловый установщик на **.NET Windows Forms** со сжатием, чистым путем `C:\Program Files\STORM DS`, тихим режимом `/S` и безопасным удалением.

## Ключевые возможности

- **Точная эмуляция и производительность**: нативные ядра C++ (melonDS (ARM9 / ARM7 JIT, Teakra DSP)) с ускорителем **STORM COMPILER** (SIMD AVX2 / SSE2 / ARM64 NEON, выравнивание структур по кэш-линиям, быстрые неблокирующие счетчики).
- **Профильные возможности платформ**: Два экрана с гибкими раскладками, точный сенсорный ввод стилусом, микрофон, закрытие крышки, периферия Slot-1/Slot-2 (включая Pokewalker), чит-коды и локальная/сетевая игра NiFi/LAN/WFC.
- **Современный интерфейс STORM AURORA FLUID**: единая дизайн-система для Windows (`Rust` + `WebView2`) и Android (`Jetpack Compose`), 9 тем оформления, 13 акцентов, плавная анимация, кастомные выпадающие списки, переносимые вкладки и системный трей на Windows.
- **Библиотека игр и быстрый поиск**: сетка обложек, компактный список, автоматическое сканирование каталогов и архивов (ZIP, 7Z и поддерживаемые форматы образов), фильтрация по платформам и моментальный поиск.
- **Графика, шейдеры и безели**: аппаратный вывод **Vulkan**, **OpenGL ES** и **WebGL2**, многопроходной конвейер шейдеров **librashader** (`.slangp` / `.glslp`), пространственное масштабирование **AMD FidelityFX FSR**, библиотека аутентичных 3D-скинов и безелей.
- **Низколатентный звук**: вывод звука через **WASAPI** на Windows и **Google Oboe** (AAudio / OpenSL ES) на Android со стереообработкой без щелчков и рассинхронизации.
- **Управление и периферия**: полная поддержка геймпадов **XInput** и Android HID, гибкое переназначение клавиш, горячие клавиши, профили управления и экранный оверлей с настройкой прозрачности и масштаба.
- **Удобство игры**: быстрые сохранения и загрузка, ускорение времени, перемотка назад, пауза с единым меню, скриншоты, локальные патчи и читы.
- **Онлайн-функции**: интеграция **RetroAchievements (`rcheevos`)** (достижения, таблицы лидеров, Rich Presence, режим Hardcore), загрузка обложек **Libretro Thumbnails** и единое окно обновлений с выбором зеркал (`GitHub` / `STORM GAMES WORLD`).
- **16 языков и интерактивная инструкция (`F1`)**: полная локализация интерфейса, установщика, трея и руководства с алфавитным списком языков на родном языке и поддержкой RTL (`ar` / `ur`).

## Поддерживаемые платформы и форматы

| Платформа | Расширения и архивы | BIOS / Примечания |
| --- | --- | --- |
| **Nintendo DS (NTR)** | `.nds`, `.ids`, `.zip`, `.7z`, `.rar` | Встроенный FreeBIOS или оригинальные `bios7.bin`, `bios9.bin`, `firmware.bin` |
| **Nintendo DSi / DSiWare (TWL)** | `.nds`, `.dsi`, `.app`, NAND | Поддержка `bios7i.bin`, `bios9i.bin`, `nand.bin` и менеджера DSiWare |
| **Периферия Slot-1 / Slot-2** | GBA-картриджи, `.sav` | Solar Sensor, DS Motion Pak, Guitar Grip, Taito Paddle, Rumble Pak, RAM Expansion Pak, Nintendo Pokewalker (`NTR-032`) |

**Примечание по BIOS:** Встроенный FreeBIOS работает из коробки; для полной совместимости DSi/DSiWare поддерживаются оригинальные `bios7.bin`, `bios9.bin`, `firmware.bin`, `bios7i.bin`, `bios9i.bin` и `nand.bin`.

## Установка и запуск

- **Windows (Установщик)**: скачайте файл `Setup.exe` со страницы релизов [GitHub](https://github.com/ReiKatari/STORM_DS/releases) или [STORM GAMES WORLD](https://stormgamesworld.ru/programs?repo=STORM_DS) и запустите мастер установки. Путь по умолчанию: `C:\Program Files\STORM DS`. Поддерживается тихая установка с ключом `/S`.
- **Windows (Портативный режим)**: скачайте архив `Portable.zip`, распакуйте в любую папку и запустите `STORM DS.exe`. Рядом создается маркер `.portable` и каталог `data/`, без записей в реестр.
- **Android (APK)**: скачайте файл `.apk` со страницы релизов [GitHub](https://github.com/ReiKatari/STORM_DS/releases) или [STORM GAMES WORLD](https://stormgamesworld.ru/programs?repo=STORM_DS) и установите на смартфон или планшет (единая подпись позволяет обновлять поверх без удаления сохранений). Рабочий каталог: `/storage/emulated/0/STORM DS/`.
- **Горячие клавиши и инструкция**: нажмите `F1` для открытия встроенной интерактивной инструкции на вашем языке, `Ctrl+O` для запуска образа, `F11` для полноэкранного режима и `Esc` для меню паузы.
- **Обновления**: встроенное окно обновлений проверяет свежие релизы через зеркала **STORM GAMES WORLD** и **GitHub** и поддерживает установку прямо из приложения.

## Благодарности

### Ядра эмуляции и референсы

- **rafaelvcaetano** - за создание оригинального порта melonDS для Android, оптимизацию сенсорного управления, эргономику раскладок экранов и вклад в мобильную эмуляцию Nintendo DS.
- **Arisotura (StapleButter) и MelonDS Team** - за выдающийся эмулятор melonDS и безупречную эмуляцию архитектуры Nintendo DS и Nintendo DSi.
- **RSDuck, Nadia, GenericHeroGuy** - за фундаментальный вклад в развитие ядра melonDS, поддержку DSi и JIT-рекомпилятор ARM9/ARM7.
- **Yopolo и Guillaume** - за разработку оригинального порта melonDS Android.
- **JesseTG и команда melonDS DS (Libretro)** - за исследования структуры автозагрузки DSiWare и оптимизацию архитектуры ядра.
- **Команда DeSmuME (Yabause, Zeromus, rogerman)** - за фундаментальные исследования архитектуры процессоров ARM9 и ARM7 консоли Nintendo DS.
- **Exophase и создатели DraStic / fastDS** - за открытую реализацию FreeBIOS и концепции удобных пресетов двух экранов.

### Форматы, архивы, аудио и образы

- **Команда Teakra, SoundTouch, blip_buf и FAAD2** - за эмуляцию звукового процессора Nintendo DSi DSP, точный ресемплинг и декодирование аудиопотока.
- **ChaN (FatFs), Zstandard (zstd), miniz, tiny-AES-c и xxHash** - за работу с файловой системой NAND/SD, криптографию и сверхбыструю компрессию.
- **Apache Commons Compress, junrar и Tukaani XZ** - за встроенную распаковку игровых архивов ZIP, 7z и RAR.
- **Google Oboe Team** - за создание высокопроизводительной аудиобиблиотеки с поддержкой AAudio и OpenSL ES.

### Шейдеры, графика и масштабирование

- **SapphireRhodonite (автор WatermelonDS)** - за создание эмулятора WatermelonDS, послужившего фундаментальной основой этого форка, разработку высокопроизводительного порта на Android, аппаратный рендерер Vulkan, внедрение шейдерного конвейера librashader и современный интерфейс.
- **SnowflakePowered (librashader), Libretro (Slang Shaders и Thumbnails) и Zenju (xBRZ)** - за конвейер шейдеров RetroArch Slang на Rust, библиотеку шейдеров/обложек и алгоритмы пиксельного апскейлинга.

### Библиотеки, интерфейсные фреймворки и рантаймы

- **Dolphin Emulator Team** - за высокопроизводительные JIT-эмиттеры ARM64 и x64 (`ARMJIT`), используемые при динамической рекомпиляции ЦП.
- **TakWolf (Fusion Pixel Font, Ark Pixel Font), Galmuri и Cubic 11** - за пиксельные шрифты с поддержкой кириллицы, латиницы и CJK для нативной отрисовки перевода в играх.
- **Google ML Kit, Jetpack Compose, Material 3, AndroidX, CameraX, Dagger Hilt, Kotlin Coroutines, OkHttp, Retrofit, Room, Gson, Markwon, Picasso и Coil** - за фундамент мобильного приложения, офлайн-перевод и работу с медиа.
- **Rust, Tao, Wry, Axum, Tokio, WebView2, WASAPI, XInput, WebGL2:** авторы и сообщества соответствующих открытых проектов - основа нового настольного клиента Windows.

### Драйверы GPU

- **Khronos Group (Vulkan, OpenGL ES, SPIR-V), Mesa Freedreno / Turnip, malisx2 PanVK и bylaws (libadrenotools)** - за открытые графические API, драйверы Qualcomm Adreno и ARM Mali и их динамическую загрузку.

### Инструменты, сервисы и тестирование

- **JPeacekeeper (4PDA)** - за неоценимый вклад в тестирование, детальные отчеты об ошибках DSi/NAND, стандартизацию кадровой синхронизации и развитие проекта.
- **ENet, libslirp и команды Wiimmfi, Kaeru WFC и AltWFC / WFCZwei** - за сетевые стеки локальной игры NiFi/LAN и поддержку онлайн-серверов Nintendo WFC.
- **Команда RetroAchievements (rcheevos)** - за открытую платформу достижений, таблиц рекордов и соревновательных режимов в классических играх.
- **xperia64 (Jusrcheat) и DeadSkullzJr** - за архитектуру бинарного редактора чит-кодов формата R4 и полную базу кодов Action Replay для библиотеки игр Nintendo DS и DSi.

## Локализация и описание на 16 языках

<details>
<summary><strong>Deutsch</strong></summary>

<div>

**STORM DS** - Kostenloser Emulator ohne Werbung, Abonnements und Telemetrie für **Nintendo DS, Nintendo DSi, DSiWare**.

- Neue Windows-Desktop-App auf **Rust** (`Tao`, `Wry/WebView2`, `Axum`, `Tokio`, `WASAPI`, `XInput`, `WebGL2`) im Design **STORM AURORA FLUID**, Android-App mit **Jetpack Compose** und native C++-Kerne (**Kerne:** melonDS (ARM9 / ARM7 JIT, Teakra DSP)).
- Bibliothek mit Covern, Shader-Pipeline (`librashader`), Rahmen- und Bezel-Bibliothek, Speicherstände, Zeitraffer, Rücklauf, RetroAchievements, Gamepad-Unterstützung und interaktive Anleitung (F1).
- Windows: `Setup.exe` (`C:\Program Files\STORM DS`, silent `/S`) oder `Portable.zip` (`.portable` + `data/`). Android: `.apk`-Datei installieren (einheitliche Signatur für direkte Updates).

</div>

</details>

<details>
<summary><strong>English</strong></summary>

<div>

**STORM DS** - Free emulator with no ads, no subscriptions, and no telemetry for **Nintendo DS, Nintendo DSi, DSiWare**.

- Built on a new **Rust** Windows desktop shell (`Tao`, `Wry/WebView2`, `Axum`, `Tokio`, `WASAPI`, `XInput`, `WebGL2`) with **STORM AURORA FLUID**, **Android Jetpack Compose**, and native C++ emulation cores (**Cores:** melonDS (ARM9 / ARM7 JIT, Teakra DSP)).
- Cover-art library, `librashader` shader pipeline, bezels and skins, save states, fast forward, rewind, RetroAchievements, full controller mapping, and an interactive built-in guide (F1).
- Windows: run `Setup.exe` (`C:\Program Files\STORM DS`, silent `/S`) or extract `Portable.zip` (`.portable` + `data/`). Android: install the `.apk` package (unified signature supports in-place updates).

</div>

</details>

<details>
<summary><strong>Español</strong></summary>

<div>

**STORM DS** - Emulador gratuito, sin anuncios, sin suscripciones y sin telemetría para **Nintendo DS, Nintendo DSi, DSiWare**.

- Nueva aplicación de escritorio en Windows con **Rust** (`Tao`, `Wry/WebView2`, `Axum`, `Tokio`, `WASAPI`, `XInput`, `WebGL2`) y **STORM AURORA FLUID**, cliente **Android Jetpack Compose** y núcleos nativos en C++ (**Núcleos:** melonDS (ARM9 / ARM7 JIT, Teakra DSP)).
- Biblioteca con carátulas, shaders (`librashader`), marcos y biseles, estados guardados, avance rápido, rebobinado, RetroAchievements, soporte completo de mandos y guía interactiva (F1).
- Windows: ejecuta `Setup.exe` (`C:\Program Files\STORM DS`, silencioso `/S`) o descomprime `Portable.zip` (`.portable` + `data/`). Android: instala el archivo `.apk`.

</div>

</details>

<details>
<summary><strong>Français</strong></summary>

<div>

**STORM DS** - Émulateur gratuit, sans publicité, sans abonnement et sans télémétrie pour **Nintendo DS, Nintendo DSi, DSiWare**.

- Nouvelle application Windows en **Rust** (`Tao`, `Wry/WebView2`, `Axum`, `Tokio`, `WASAPI`, `XInput`, `WebGL2`) avec **STORM AURORA FLUID**, client **Android Jetpack Compose** et cœurs natifs C++ (**Cœurs:** melonDS (ARM9 / ARM7 JIT, Teakra DSP)).
- Bibliothèque avec jaquettes, shaders (`librashader`), habillages et bordures, sauvegardes instantanées, avance rapide, rembobinage, RetroAchievements, prise en charge complète des manettes et guide interactif (F1).
- Windows : lancez `Setup.exe` (`C:\Program Files\STORM DS`, silencieux `/S`) ou extrayez `Portable.zip` (`.portable` + `data/`). Android : installez le fichier `.apk`.

</div>

</details>

<details>
<summary><strong>Italiano</strong></summary>

<div>

**STORM DS** - Emulatore gratuito, senza pubblicità, senza abbonamenti e senza telemetria per **Nintendo DS, Nintendo DSi, DSiWare**.

- Nuova app desktop Windows in **Rust** (`Tao`, `Wry/WebView2`, `Axum`, `Tokio`, `WASAPI`, `XInput`, `WebGL2`) con **STORM AURORA FLUID**, client **Android Jetpack Compose** e core nativi C++ (**Core:** melonDS (ARM9 / ARM7 JIT, Teakra DSP)).
- Libreria con copertine, pipeline shader (`librashader`), cornici e skin, salvataggi rapidi, avanzamento veloce, riavvolgimento, RetroAchievements, supporto controller completo e guida interattiva (F1).
- Windows: avvia `Setup.exe` (`C:\Program Files\STORM DS`, silenzioso `/S`) o estrai `Portable.zip` (`.portable` + `data/`). Android: installa il pacchetto `.apk`.

</div>

</details>

<details>
<summary><strong>Português (Brasil)</strong></summary>

<div>

**STORM DS** - Emulador gratuito, sem anúncios, sem assinaturas e sem telemetria para **Nintendo DS, Nintendo DSi, DSiWare**.

- Novo cliente desktop Windows em **Rust** (`Tao`, `Wry/WebView2`, `Axum`, `Tokio`, `WASAPI`, `XInput`, `WebGL2`) com **STORM AURORA FLUID**, cliente **Android Jetpack Compose** e núcleos nativos em C++ (**Núcleos:** melonDS (ARM9 / ARM7 JIT, Teakra DSP)).
- Biblioteca com capas, shaders (`librashader`), molduras e skins, estados salvos, avanço rápido, retrocesso, RetroAchievements, suporte completo a controles e guia interativo (F1).
- Windows: execute `Setup.exe` (`C:\Program Files\STORM DS`, silencioso `/S`) ou extraia `Portable.zip` (`.portable` + `data/`). Android: instale o arquivo `.apk`.

</div>

</details>

<details>
<summary><strong>Tiếng Việt</strong></summary>

<div>

**STORM DS** - Trình giả lập miễn phí, không quảng cáo, không đăng ký trả phí và không thu thập dữ liệu cho **Nintendo DS, Nintendo DSi, DSiWare**.

- Ứng dụng Windows mới viết bằng **Rust** (`Tao`, `Wry/WebView2`, `Axum`, `Tokio`, `WASAPI`, `XInput`, `WebGL2`) với giao diện **STORM AURORA FLUID**, ứng dụng **Android Jetpack Compose** và lõi C++ gốc (**Lõi:** melonDS (ARM9 / ARM7 JIT, Teakra DSP)).
- Thư viện ảnh bìa, bộ đổ bóng `librashader`, khung viền, lưu trạng thái tức thì, tua nhanh, tua lại, RetroAchievements, hỗ trợ tay cầm đầy đủ và hướng dẫn tương tác (F1).
- Windows: chạy `Setup.exe` (`C:\Program Files\STORM DS`, cài đặt im lặng `/S`) hoặc giải nén `Portable.zip` (`.portable` + `data/`). Android: cài đặt tệp `.apk`.

</div>

</details>

<details>
<summary><strong>Беларуская</strong></summary>

<div>

**STORM DS** - Бясплатны эмулятар без рэкламы, падпісак і тэлеметрыі для **Nintendo DS, Nintendo DSi, DSiWare**.

- Новае настольнае прыкладанне Windows на **Rust** (`Tao`, `Wry/WebView2`, `Axum`, `Tokio`, `WASAPI`, `XInput`, `WebGL2`) у сістэме **STORM AURORA FLUID**, кліент **Android Jetpack Compose** і натыўныя ядры C++ (**Ядры:** melonDS (ARM9 / ARM7 JIT, Teakra DSP)).
- Бібліятэка з вокладкамі, шэйдары `librashader`, безэлі і скіны, хуткія захаванні, паскарэнне, перамотка назад, RetroAchievements, поўная падтрымка геймпадаў і інтэрактыўная інструкцыя (F1).
- Windows: запусціце `Setup.exe` (`C:\Program Files\STORM DS`, ціхі рэжым `/S`) або распакуйце `Portable.zip` (`.portable` + `data/`). Android: усталюйце файл `.apk`.

</div>

</details>

<details>
<summary><strong>Русский</strong></summary>

<div>

**STORM DS** - Бесплатный эмулятор без рекламы, подписок и телеметрии для **Nintendo DS, Nintendo DSi, DSiWare**.

- Новый клиент Windows на **Rust** (`Tao`, `Wry/WebView2`, `Axum`, `Tokio`, `WASAPI`, `XInput`, `WebGL2`) в дизайн-системе **STORM AURORA FLUID**, клиент **Android Jetpack Compose** и нативные ядра C++ (**Ядра:** melonDS (ARM9 / ARM7 JIT, Teakra DSP)).
- Библиотека с обложками, шейдеры `librashader`, безели и скины, быстрые сохранения, ускорение, перемотка назад, RetroAchievements, полная поддержка геймпадов и интерактивная инструкция (F1).
- Windows: запустите `Setup.exe` (`C:\Program Files\STORM DS`, тихий режим `/S`) или распакуйте `Portable.zip` (`.portable` + `data/`). Android: установите файл `.apk` (единая подпись для обновления поверх).

</div>

</details>

<details>
<summary><strong>Українська</strong></summary>

<div>

**STORM DS** - Безкоштовний емулятор без реклами, підписок і телеметрії для **Nintendo DS, Nintendo DSi, DSiWare**.

- Новий клієнт Windows на **Rust** (`Tao`, `Wry/WebView2`, `Axum`, `Tokio`, `WASAPI`, `XInput`, `WebGL2`) у системі **STORM AURORA FLUID**, клієнт **Android Jetpack Compose** та нативні ядра C++ (**Ядра:** melonDS (ARM9 / ARM7 JIT, Teakra DSP)).
- Бібліотека з обкладинками, шейдери `librashader`, безелі та скіни, швидкі збереження, прискорення, перемотування назад, RetroAchievements, повна підтримка геймпадів та інтерактивна інструкція (F1).
- Windows: запустіть `Setup.exe` (`C:\Program Files\STORM DS`, тихий режим `/S`) або розпакуйте `Portable.zip` (`.portable` + `data/`). Android: встановіть файл `.apk`.

</div>

</details>

<details>
<summary><strong>اردو</strong></summary>

<div dir="rtl">

**STORM DS** - اشتہارات، سبسکرپشن اور ٹیلی میٹری کے بغیر مفت ایمولیٹر: **Nintendo DS, Nintendo DSi, DSiWare**.

- **Rust** (`Tao`, `Wry/WebView2`, `Axum`, `Tokio`, `WASAPI`, `XInput`, `WebGL2`) پر مبنی نیا Windows کلائنٹ اور **STORM AURORA FLUID** ڈیزائن، **Android Jetpack Compose** ایپ اور نیٹو C++ کورز (**کورز:** melonDS (ARM9 / ARM7 JIT, Teakra DSP)).
- کور آرٹ لائبریری، `librashader` شیڈرز، فریم اور اسکنز، فوری سیو اسٹیٹس، فاسٹ فارورڈ، ریوائنڈ، RetroAchievements، مکمل گیم پیڈ سپورٹ اور انٹرایکٹو گائیڈ (F1)۔
- Windows: `Setup.exe` (`C:\Program Files\STORM DS`, خاموش انسٹال `/S`) چلائیں یا `Portable.zip` نکالیں۔ Android: `.apk` فائل انسٹال کریں۔

</div>

</details>

<details>
<summary><strong>العربية</strong></summary>

<div dir="rtl">

**STORM DS** - محاكي مجاني بدون إعلانات وبدون اشتراكات وبدون تتبع لـ **Nintendo DS, Nintendo DSi, DSiWare**.

- تطبيق سطح مكتب جديد لنظام Windows بلغة **Rust** (`Tao` و`Wry/WebView2` و`Axum` و`Tokio` و`WASAPI` و`XInput` و`WebGL2`) بتصميم **STORM AURORA FLUID** وتطبيق **Android Jetpack Compose** وأنوية C++ أصلية (**الأنوية:** melonDS (ARM9 / ARM7 JIT, Teakra DSP)).
- مكتبة أغلفة ألعاب، مظللات `librashader`، إطارات ومظاهر، حفظ فوري، تسريع وإرجاع، RetroAchievements، دعم كامل لأذرع التحكم ودليل تفاعلي (F1).
- Windows: شغّل `Setup.exe` (`C:\Program Files\STORM DS`، وضع صامت `/S`) أو فك ضغط `Portable.zip`. Android: ثبّت ملف `.apk`.

</div>

</details>

<details>
<summary><strong>हिन्दी</strong></summary>

<div>

**STORM DS** - बिना विज्ञापन, बिना सदस्यता और बिना टेलीमेट्री के नि:शुल्क एमुलेटर: **Nintendo DS, Nintendo DSi, DSiWare**.

- **STORM AURORA FLUID** के साथ **Rust** Windows डेस्कटॉप क्लाइंट (`Tao`, `Wry/WebView2`, `Axum`, `Tokio`, `WASAPI`, `XInput`, `WebGL2`), **Android Jetpack Compose** और नेटिव C++ कोर (**कोर:** melonDS (ARM9 / ARM7 JIT, Teakra DSP)).
- कवर आर्ट लाइब्रेरी, `librashader` शेडर पाइपलाइन, फ्रेम और स्किन, सेव स्टेट्स, फास्ट फॉरवर्ड, रिवाइंड, RetroAchievements, पूर्ण कंट्रोलर समर्थन और इंटरैक्टिव गाइड (F1)।
- Windows: `Setup.exe` (`C:\Program Files\STORM DS`, साइलेंट `/S`) चलाएं या `Portable.zip` अनज़िप करें। Android: `.apk` पैकेज इंस्टॉल करें।

</div>

</details>

<details>
<summary><strong>বাংলা</strong></summary>

<div>

**STORM DS** - বিজ্ঞাপন, সাবস্ক্রিপশন ও টেলিমেট্রি ছাড়া বিনামূল্যের এমুলেটর: **Nintendo DS, Nintendo DSi, DSiWare**.

- **STORM AURORA FLUID** ডিজাইনে **Rust** Windows ক্লায়েন্ট (`Tao`, `Wry/WebView2`, `Axum`, `Tokio`, `WASAPI`, `XInput`, `WebGL2`), **Android Jetpack Compose** ও নেটিভ C++ কোর (**কোর:** melonDS (ARM9 / ARM7 JIT, Teakra DSP)).
- কভার আর্ট লাইব্রেরি, `librashader` শেডার পাইপলাইন, ফ্রেম ও স্কিন, সেভ স্টেট, ফাস্ট ফরোয়ার্ড, রিওয়াইন্ড, RetroAchievements, পূর্ণ কন্ট্রোলার সাপোর্ট ও ইন্টারঅ্যাকটিভ গাইড (F1)।
- Windows: `Setup.exe` (`C:\Program Files\STORM DS`, সাইলেন্ট `/S`) চালান অথবা `Portable.zip` এক্সট্র্যাক্ট করুন। Android: `.apk` ফাইল ইনস্টল করুন।

</div>

</details>

<details>
<summary><strong>日本語</strong></summary>

<div>

**STORM DS** - 広告・サブスクリプション・テレメトリなしの無料エミュレーター: **Nintendo DS, Nintendo DSi, DSiWare**.

- **STORM AURORA FLUID** デザインの **Rust** 製 Windows クライアント (`Tao`, `Wry/WebView2`, `Axum`, `Tokio`, `WASAPI`, `XInput`, `WebGL2`)、**Android Jetpack Compose** アプリ、ネイティブ C++ コアを搭載 (**コア:** melonDS (ARM9 / ARM7 JIT, Teakra DSP)).
- カバーアート付きライブラリ、`librashader` シェーダー、ベゼルとスキン、ステートセーブ、早送り・巻き戻し、RetroAchievements、コントローラー対応、対話型ガイド (F1)。
- Windows: `Setup.exe` (`C:\Program Files\STORM DS`、サイレント `/S`) を実行するか `Portable.zip` を展開。Android: `.apk` をインストール。

</div>

</details>

<details>
<summary><strong>简体中文</strong></summary>

<div>

**STORM DS** - 无广告、无订阅、无遥测的免费模拟器: **Nintendo DS, Nintendo DSi, DSiWare**.

- 采用 **STORM AURORA FLUID** 设计的全新 **Rust** Windows 桌面端 (`Tao`, `Wry/WebView2`, `Axum`, `Tokio`, `WASAPI`, `XInput`, `WebGL2`)、**Android Jetpack Compose** 客户端与原生 C++ 核心 (**核心:** melonDS (ARM9 / ARM7 JIT, Teakra DSP)).
- 封面库、`librashader` 着色器管线、边框与皮肤、即时存档、快进与倒带、RetroAchievements 成就、完整手柄映射和交互式指南 (F1)。
- Windows: 运行 `Setup.exe` (`C:\Program Files\STORM DS`，静默参数 `/S`) 或解压 `Portable.zip`。Android: 安装 `.apk` 安装包。

</div>

</details>

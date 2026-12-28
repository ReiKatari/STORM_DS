# Third-Party Notices - STORM DS

**STORM DS** incorporates or interacts with open-source software, emulation cores, libraries, standards, and utilities developed by their respective authors. All trademarks and copyrights belong to their respective owners.

## Attributed Components and Upstream Projects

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

## License Compliance

Upstream third-party components retain their original licenses (MIT, Apache-2.0, BSD, MPL-2.0, LGPL, or GPL as specified in their respective source trees and upstream repositories).

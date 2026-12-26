# STORM DS 9.8.11

> *Обновление STORM DS 9.8.11: исправлена работа malisx2 и сохранение выбранного Vulkan-драйвера без сброса, обновлено Windows-приложение Rust Aurora Fluid, исправлены шейдеры 3D/Neural и ускорена пересборка.*

## Русский

- **Vulkan Driver Center и malisx2**: добавлены `libvulkan_malisx2.so` / `vulkan.malisx2.so` во всех 18 эмуляторах, снята блокировка на неопознанных/SELinux Mali GPU, выровнен порядок загрузки ICD (`Direct ICD` для Mali, `libadrenotools` для Adreno) с `unsetenv` переменных PanVK при переключении, отображается реальное имя системного/кастомного драйвера (`VkPhysicalDeviceDriverProperties`), а `VulkanDriverSafeProbe` больше не сбрасывает ручной выбор драйвера при одиночной выгрузке или чтении телеметрии.
- **Windows Rust + WebView2 (Aurora Fluid)**: подключены регулировка громкости и mute, персистентный дробный ресемплер аудио, `close_to_tray`, `spawn_blocking` для записи видео, `setStep` для гида, защита шва 2-экранного `neural_depth.js`, `rerun-if-changed` для всех JS-файлов, очищен `app.manifest` и `Program.cs` от чужих строк.
- **Шейдеры и улучшения ядер**: исправлена матрица Dubois в `storm-3d-anaglyph.slang`, симметричный параллакс в `storm-3d-parallax.slang`, добавлен clamp UV в neural-шейдерах; RT-безопасный Oboe, плавный flush `AudioDsp`, ADPF для Android 12/13 с черным списком TV-приставок и ускорение сборки через `sccache`, `codegen-units = 4` и единый `gradle.properties`.
- **Платформенные правки (DS)**: Исправлены коды возврата ROM/сохранений/rewind на Windows, снят ложный отказ malisx2 в VulkanDispatch и добавлен safeClose.
- **Установщик Windows (единый стандарт STORM LIMITS)**: одноколоночная верстка без черного фона (`ResolveOpaqueBackColor`), кастомные контролы `StormTextBox`, `StormRadioButton`, `StormProgressBar` и 2x2 `StormComboBox` с live-предпросмотром, шрифт `Century Gothic` + 12 встроенных TTF, 16 алфавитных языков с автоопределением языка ОС и RTL (`ar`/`ur`), `/S` и `--auto`, единая ветка `HKCU` и очистка устаревших записей `HKLM`.

## English

- **Vulkan Driver Center & malisx2**: Added `libvulkan_malisx2.so` / `vulkan.malisx2.so` across all 18 emulators, unblocked unrecognized/SELinux Mali GPUs, standardized ICD load order (`Direct ICD` for Mali, `libadrenotools` for Adreno) with PanVK env cleanup, displayed real driver names via `VkPhysicalDeviceDriverProperties`, and updated `VulkanDriverSafeProbe` so telemetry reads or a single app kill never wipe manual driver selection.
- **Windows Rust + WebView2 (Aurora Fluid)**: Wired live volume/mute, persistent fractional audio resampling, `close_to_tray`, `spawn_blocking` video saving, `STORM_GUIDE.setStep`, dual-screen seam clamp in `neural_depth.js`, full UI `rerun-if-changed`, and per-app `app.manifest` / `Program.cs` cleanup.
- **Shaders & Core Upgrades**: Fixed Dubois Red-Cyan matrix in `storm-3d-anaglyph.slang`, symmetric sway in `storm-3d-parallax.slang`, neighbor UV clamping in neural shaders, RT-safe Oboe, click-free `AudioDsp` flush, Android 12/13 ADPF with TV-box blacklist, and faster rebuilds via `sccache`, `codegen-units = 4`, and unified `gradle.properties`.
- **Platform-specific (DS)**: Fixed Windows ROM/savestate/rewind return codes, removed false malisx2 rejection in VulkanDispatch, and added safeClose.
- **Windows Installer (canonical STORM LIMITS standard)**: 1-column layout with zero black background (`ResolveOpaqueBackColor`), custom `StormTextBox`, `StormRadioButton`, `StormProgressBar`, and 2x2 `StormComboBox` with live hover preview, `Century Gothic` default + 12 embedded TTF fonts, 16 alphabetical endonyms with OS-default detection and RTL (`ar`/`ur`), `/S` and `--auto`, unified `HKCU` registry keys, and cleanup of legacy `HKLM` entries.

## Español (ES)
- Centro de controladores Vulkan y malisx2: prioridad para libvulkan_malisx2.so, detección de GPU Mali/Panfrost, visualización de driverInfo y activación manual sin restablecer.
- Rust Aurora Fluid (Windows): correcciones ABI, volumen/silencio conectados, remuestreador de audio continuo y cierre directo por defecto (E333).
- Instalador Windows (estándar STORM LIMITS): diseño de una columna sin fondo negro, controles personalizados, Century Gothic con 12 TTF integradas, 16 idiomas con RTL y HKCU unificado.
- Shaders 3D/Neural corregidos (Dubois 3x3, clamp UV), mejoras de núcleos C++/Oboe/ADPF y compilación acelerada con sccache.

## Français (FR)
- Centre de pilotes Vulkan et malisx2 : priorité à libvulkan_malisx2.so, détection Mali/Panfrost, affichage de driverInfo et activation manuelle sans réinitialisation.
- Rust Aurora Fluid (Windows) : correctifs ABI, volume/muet actifs, rééchantillonneur audio continu et fermeture directe par défaut (E333).
- Installateur Windows (standard STORM LIMITS) : mise en page 1 colonne sans fond noir, contrôles personnalisés, Century Gothic avec 12 TTF intégrées, 16 langues avec RTL et HKCU unifié.
- Shaders 3D/Neural corrigés (Dubois 3x3, clamp UV), améliorations des cœurs C++/Oboe/ADPF et compilation accélérée avec sccache.

## Deutsch (DE)
- Vulkan-Treiberzentrum und malisx2: Priorität für libvulkan_malisx2.so, Mali/Panfrost-Erkennung, Anzeige von driverInfo und manuelle Aktivierung ohne Zurücksetzen.
- Rust Aurora Fluid (Windows): ABI-Korrekturen, Lautstärke/Stummschaltung verbunden, kontinuierliches Audio-Resampling und direktes Beenden als Standard (E333).
- Windows-Installer (STORM LIMITS Standard): einspaltiges Layout ohne schwarzen Hintergrund, eigene Steuerelemente, Century Gothic mit 12 eingebetteten TTF, 16 Sprachen mit RTL und einheitlichem HKCU.
- Korrigierte 3D/Neural-Shader (Dubois 3x3, UV-Clamp), C++/Oboe/ADPF-Kernverbesserungen und schnellere Builds mit sccache.

## Italiano (IT)
- Centro driver Vulkan e malisx2: priorità a libvulkan_malisx2.so, rilevamento Mali/Panfrost, visualizzazione di driverInfo e attivazione manuale senza ripristino.
- Rust Aurora Fluid (Windows): correzioni ABI, volume/muto collegati, ricampionatore audio continuo e chiusura diretta predefinita (E333).
- Programma di installazione Windows (standard STORM LIMITS): layout a 1 colonna senza sfondo nero, controlli personalizzati, Century Gothic con 12 TTF integrate, 16 lingue con RTL e HKCU unificato.
- Shader 3D/Neural corretti (Dubois 3x3, clamp UV), miglioramenti core C++/Oboe/ADPF e build più rapide con sccache.

## Português (PT-BR)
- Central de drivers Vulkan e malisx2: prioridade para libvulkan_malisx2.so, detecção Mali/Panfrost, exibição de driverInfo e ativação manual sem redefinir.
- Rust Aurora Fluid (Windows): correções ABI, volume/mudo conectados, reamostrador de áudio contínuo e fechamento direto por padrão (E333).
- Instalador Windows (padrão STORM LIMITS): layout de 1 coluna sem fundo preto, controles personalizados, Century Gothic com 12 TTF embutidas, 16 idiomas com RTL e HKCU unificado.
- Shaders 3D/Neural corrigidos (Dubois 3x3, clamp UV), melhorias em núcleos C++/Oboe/ADPF e builds mais rápidas com sccache.

## Bahasa Indonesia (ID)
- Pusat driver Vulkan dan malisx2: prioritas libvulkan_malisx2.so, deteksi Mali/Panfrost, tampilan driverInfo, dan aktivasi manual tanpa reset.
- Rust Aurora Fluid (Windows): perbaikan ABI, volume/bisu aktif, resampler audio kontinu, dan penutupan langsung secara default (E333).
- Pemasang Windows (standar STORM LIMITS): tata letak 1 kolom tanpa latar hitam, kontrol kustom, Century Gothic dengan 12 TTF tertanam, 16 bahasa dengan RTL, dan HKCU terpadu.
- Perbaikan shader 3D/Neural (Dubois 3x3, clamp UV), peningkatan inti C++/Oboe/ADPF, dan build lebih cepat dengan sccache.

## 日本語 (JA)
- Vulkanドライバーセンターとmalisx2: libvulkan_malisx2.soを優先、Mali/Panfrost検出、driverInfo表示、リセットされない手動有効化に対応。
- Rust Aurora Fluid (Windows): ABI修正、音量/ミュート連携、連続オーディオリサンプラー、標準での直接終了 (E333)。
- Windowsインストーラー (STORM LIMITS標準): 黒背景なしの1列レイアウト、カスタムコントロール、12個のTTF内蔵Century Gothic、RTL対応16言語、HKCU統合。
- 3D/Neuralシェーダー修正 (Dubois 3x3、UVクランプ)、C++/Oboe/ADPFコア強化、sccacheによる高速ビルド。

## 한국어 (KO)
- Vulkan 드라이버 센터 및 malisx2: libvulkan_malisx2.so 우선, Mali/Panfrost 감지, driverInfo 표시, 초기화 없는 수동 활성화 지원.
- Rust Aurora Fluid (Windows): ABI 수정, 볼륨/음소거 연동, 연속 오디오 리샘플러, 기본 직접 종료 (E333).
- Windows 설치 프로그램 (STORM LIMITS 표준): 검은 배경 없는 1열 레이아웃, 커스텀 컨트롤, 12개 내장 TTF의 Century Gothic, RTL 지원 16개 언어, 통합 HKCU.
- 3D/Neural 셰이더 수정 (Dubois 3x3, UV 클램프), C++/Oboe/ADPF 코어 개선 및 sccache 기반 빠른 빌드.

## 简体中文 (ZH-Hans)
- Vulkan 驱动中心与 malisx2: 优先使用 libvulkan_malisx2.so，支持 Mali/Panfrost 检测、driverInfo 显示及无重置手动激活。
- Rust Aurora Fluid (Windows): ABI 修复、音量/静音联动、连续音频重采样以及默认直接退出 (E333)。
- Windows 安装程序 (STORM LIMITS 标准): 无黑底单列布局、自定义控件、内置 12 款 TTF 的 Century Gothic、支持 RTL 的 16 种语言及统一 HKCU。
- 修复 3D/Neural 着色器 (Dubois 3x3、UV 边界钳制)，升级 C++/Oboe/ADPF 核心并通过 sccache 加速构建。

## हिन्दी (HI)
- Vulkan ड्राइवर केंद्र और malisx2: libvulkan_malisx2.so को प्राथमिकता, Mali/Panfrost पहचान, driverInfo प्रदर्शन और बिना रीसेट मैनुअल सक्रियण।
- Rust Aurora Fluid (Windows): ABI सुधार, वॉल्यूम/म्यूट कनेक्शन, निरंतर ऑडियो रीसैंपलर और डिफ़ॉल्ट रूप से सीधा बंद होना (E333)।
- Windows इंस्टॉलर (STORM LIMITS मानक): बिना काली पृष्ठभूमि के 1-कॉलम लेआउट, कस्टम कंट्रोल, 12 एम्बेडेड TTF के साथ Century Gothic, RTL समर्थित 16 भाषाएँ और एकीकृत HKCU।
- 3D/Neural शेडर सुधार (Dubois 3x3, UV क्लैंप), C++/Oboe/ADPF कोर सुधार और sccache के साथ तेज़ बिल्ड।

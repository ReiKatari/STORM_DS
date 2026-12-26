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

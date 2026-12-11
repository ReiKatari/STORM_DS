# STORM DS 9.7.0

## Русский (RU)
- **Единые оверлеи, 3D-анимации и 8-осевой аркадный рычаг:** обновлена анимация утапливания крестовины во всех эмуляторах, добавлен анимированный 8-осевой рычаг для аркадных платформ, горячие клавиши скрываются по умолчанию в аккуратную 2-рядную панель с быстрой заменой и переменой местами стика и крестовины.
- **Стабильный Vulkan 1.0 и поворот экрана:** устранен ложный откат Vulkan на OpenGL при повороте в ландшафтный режим и добавлены безопасные фоллбэки Vulkan 1.0 для старых устройств.
- **Ядро, производительность и исправления:** унифицирована анимация утапливания крестовины по стандарту STORM и подтверждена стабильная работа Vulkan 1.0.

## English (EN)
- **Unified Overlays, 3D Press Animations & 8-Way Arcade Lever:** upgraded inward-depress D-Pad animations across all emulators, added an animated 8-way arcade lever for arcade systems, and unified hotkeys into a hidden-by-default 2-row drawer with 1-tap D-Pad/Stick toggle and position swap.
- **Stable Vulkan 1.0 & Landscape Rotation:** eliminated false Vulkan-to-OpenGL fallbacks during landscape rotation and added safe Vulkan 1.0 fallbacks for older devices.
- **Core, Performance & Fixes:** unified inward-depress D-Pad animation to the STORM standard and verified stable Vulkan 1.0 rendering.

## Español (ES)
- **STORM DS 9.7.0:** Animaciones unificadas de cruceta hundida, palanca arcade de 8 direcciones, panel desplegable de 2 filas para teclas rapidas con intercambio de cruceta y stick, correccion de Vulkan 1.0 en horizontal y mejoras de rendimiento y estabilidad.

## Français (FR)
- **STORM DS 9.7.0:** Animations unifiees de croix directionnelle, levier arcade 8 directions, tiroir de raccourcis sur 2 lignes masque par defaut avec permutation croix/stick, correctif Vulkan 1.0 en mode paysage et optimisations de performances.

## Deutsch (DE)
- **STORM DS 9.7.0:** Einheitliche 3D-Steuerkreuz-Animationen, animierter 8-Wege-Arcade-Hebel, standardmaessig ausgeblendete 2-zeilige Hotkey-Leiste mit D-Pad/Stick-Tausch, Vulkan-1.0-Querformat-Fix sowie Leistungs- und Stabilitaetsverbesserungen.

## Italiano (IT)
- **STORM DS 9.7.0:** Animazioni unificate del D-Pad, leva arcade a 8 direzioni, pannello tasti rapidi su 2 righe nascosto di default con scambio D-Pad/Stick, correzione Vulkan 1.0 in orizzontale e miglioramenti di prestazioni e stabilita.

## Português (PT-BR)
- **STORM DS 9.7.0:** Animacoes unificadas do D-Pad, alavanca arcade de 8 direcoes, painel recolhivel de atalhos em 2 linhas com troca de posicao D-Pad/Stick, correcao do Vulkan 1.0 no modo paisagem e melhorias de desempenho e estabilidade.

## Bahasa Indonesia (ID)
- **STORM DS 9.7.0:** Animasi D-Pad terpadu, tuas arkade 8 arah, panel tombol pintas 2 baris tersembunyi secara default dengan penukaran posisi D-Pad/Stick, perbaikan Vulkan 1.0 mode lanskap, serta peningkatan performa dan stabilitas.

## 日本語 (JA)
- **STORM DS 9.7.0:** 全エミュレータ共通の十字キー押し込みアニメーション、8方向アーケードレバー、標準非表示の2段ホットキーパネル(十字キー/スティック切替・位置入替対応)、横画面Vulkan 1.0修正、パフォーマンスと安定性の向上を実施しました。

## 한국어 (KO)
- **STORM DS 9.7.0:** 통합 십자키 눌림 애니메이션, 8방향 아케이드 레버, 기본 숨김 2줄 단축키 패널(십자키/스틱 전환 및 위치 교환 지원), 가로 화면 Vulkan 1.0 수정 및 성능/안정성 개선을 적용했습니다.

## 简体中文 (ZH-Hans)
- **STORM DS 9.7.0:** 统一十字键下沉按压动画与8方向街机摇杆，新增默认隐藏的双行快捷键抽屉(支持十字键与摇杆切换及位置互换)，修复横屏 Vulkan 1.0 回退问题并全面优化核心性能与稳定性。

## हिन्दी (HI)
- **STORM DS 9.7.0:** एकीकृत D-Pad एनिमेशन, 8-दिशा आर्केड लीवर, डिफॉल्ट रूप से छिपा हुआ 2-पंक्ति हॉटकी पैनल (D-Pad/स्टिक स्विच और स्थान अदला-बदली सहित), लैंडस्केप Vulkan 1.0 सुधार तथा प्रदर्शन और स्थिरता अनुकूलन शामिल हैं।

---

# STORM DS 9.6.0

## Русский (RU)
- **Vulkan 1.0 и поддержка драйвера MaliSX2 0.7.0:** снижено минимальное требование Vulkan с 1.1 до 1.0 для старых устройств и внедрена полная поддержка драйвера `bmdhacks/malisx2` 0.7.0 (включая GPU Mali 5-го поколения и Android 9+).
- **Гибкая настройка управления и оверлеев:** расширены настройки оверлея (иконки, цветовые акценты, стили стиков и кнопок) и исправлено срабатывание анимации левого стика при нажатии на крестовину.
- **Оптимизация и исправления платформы:** исправлено переключение режимов производительности (`Упрощенный` -> `Стандартный` / `Авто`) без вылетов, переименованы платформы `Nintendo DS`, `Nintendo DSi Enhanced`, `Nintendo DSi`.

## English (EN)
- **Vulkan 1.0 & MaliSX2 0.7.0 Driver Support:** lowered minimum Vulkan requirement from 1.1 to 1.0 for older devices and integrated full `bmdhacks/malisx2` 0.7.0 driver support (including 5th-gen Mali GPUs and Android 9+).
- **Flexible Controls & Overlay Customization:** expanded touch overlay customization (icons, accent colors, stick and button styles) and fixed D-Pad presses triggering left stick animation.
- **Platform Optimizations & Fixes:** fixed switching performance modes (`Simplified` -> `Standard` / `Auto`) without crashes and standardized platform names to `Nintendo DS`, `Nintendo DSi Enhanced`, and `Nintendo DSi`.

## Español (ES)
- **STORM DS 9.6.0:** Soporte completo de Vulkan 1.0 y controlador `bmdhacks/malisx2` 0.7.0, personalizacion flexible de controles y superposiciones, ademas de mejoras de rendimiento y estabilidad de plataforma.

## Français (FR)
- **STORM DS 9.6.0:** Prise en charge de Vulkan 1.0 et du pilote `bmdhacks/malisx2` 0.7.0, personnalisation avancee des commandes tactiles, ainsi que des optimisations de performances et correctifs de plateforme.

## Deutsch (DE)
- **STORM DS 9.6.0:** Volle Vulkan-1.0-Unterstuetzung und `bmdhacks/malisx2` 0.7.0 Treiberintegration, flexible Overlay- und Steuerungsanpassung sowie Plattform-Optimierungen und Fehlerbehebungen.

## Italiano (IT)
- **STORM DS 9.6.0:** Supporto completo Vulkan 1.0 e driver `bmdhacks/malisx2` 0.7.0, personalizzazione avanzata dei controlli e degli overlay, insieme a miglioramenti di prestazioni e stabilita.

## Português (PT-BR)
- **STORM DS 9.6.0:** Suporte a Vulkan 1.0 e driver `bmdhacks/malisx2` 0.7.0, personalizacao flexivel de controles e overlays, alem de otimizacoes de desempenho e correcoes de plataforma.

## Bahasa Indonesia (ID)
- **STORM DS 9.6.0:** Dukungan penuh Vulkan 1.0 dan driver `bmdhacks/malisx2` 0.7.0, kustomisasi kontrol dan overlay yang fleksibel, serta optimasi performa dan perbaikan platform.

## 日本語 (JA)
- **STORM DS 9.6.0:** Vulkan 1.0対応および `bmdhacks/malisx2` 0.7.0 ドライバー統合、柔軟なオーバーレイ・操作カスタマイズ、プラットフォーム最適化と不具合修正を実施しました。

## 한국어 (KO)
- **STORM DS 9.6.0:** Vulkan 1.0 지원 및 `bmdhacks/malisx2` 0.7.0 드라이버 통합, 유연한 오버레이 및 컨트롤 사용자 지정, 플랫폼 성능 최적화와 오류 수정을 적용했습니다.

## 简体中文 (ZH-Hans)
- **STORM DS 9.6.0:** 完整支持 Vulkan 1.0 与 `bmdhacks/malisx2` 0.7.0 驱动，新增灵活的触控覆盖层与按键定制，并进行平台性能优化与问题修复。

## हिन्दी (HI)
- **STORM DS 9.6.0:** Vulkan 1.0 और `bmdhacks/malisx2` 0.7.0 ड्राइवर समर्थन, लचीला कंट्रोल व ओवरले कस्टमाइजेशन, तथा प्लेटफॉर्म प्रदर्शन अनुकूलन और बग सुधार शामिल किए गए हैं।

---

# STORM DS 9.5.1

## Русский (RU)
- **STORM GAMES WORLD - вкладка «Все» по умолчанию:** вкладка «Все» («All») добавлена первой в списке платформ и открывается автоматически при входе в каталог SGW с полной поддержкой локализации (RU «Все», EN «All» и все языки интерфейса).
- **Обложки и BoxArt (Android + Windows):** добавлен надежный резервный источник обложек из поля `coverUrl` каталога SGW для локальных карточек игр, расширен индекс `boxart_index` и маппинг репозиториев Libretro для Nintendo DS, Nintendo DSi и Nintendo DSiWare, а также санитизация символов (`&` -> `_` и `*/:?<>|`) перед URL-кодированием.
- **Встроенные BIOS и системные файлы:** улучшена распаковка и автоматическая привязка встроенных файлов `bios7.bin`, `bios9.bin`, `firmware.bin` для DS/DSi и `TWLFontTable.dat` на Android (включая повторную проверку после выдачи разрешения к хранилищу) и на Windows (корректная маршрутизация `dsi_firmware_path` в нативном ядре и изоляция DS/DSi путей).
- **Единый компактный значок «RA»:** унифицировано отображение компактного золотого бейджа `RA` на карточках и в списках игр на Android и Windows (`RomGridCard`, `RomListRow`, `BentoRomCard`, `BentoHeroCard`, `RomInspectorPane`).

## English (EN)
- **STORM GAMES WORLD - Default "All" Filter:** added the "All" ("Все") chip first in the platform tabs and made it the default tab when opening the SGW catalog across all UI localizations.
- **Cover Art & BoxArt Loading (Android + Windows):** added reliable SGW `coverUrl` fallback on local library cards, expanded `boxart_index` and Libretro repository mapping for Nintendo DS, Nintendo DSi, and Nintendo DSiWare, and added `&` -> `_` and `*/:?<>|` filename sanitization before URL encoding when fetching from Libretro.
- **Embedded BIOS & System Files:** verified and hardened bundled DS/DSi BIOS/firmware (`bios7.bin`, `bios9.bin`, `firmware.bin`) and `TWLFontTable.dat` extraction and wiring on Android (recovering seamlessly after storage permission grant) and Windows (proper DSi firmware path routing in the native core and isolated DS/DSi path resolution).
- **Unified Compact "RA" Badge:** standardized the compact gold `RA` badge across Android and Windows game cards and inspector views (`RomGridCard`, `RomListRow`, `BentoRomCard`, `BentoHeroCard`, `RomInspectorPane`).

## Español (ES)
- **STORM DS 9.5.1:** Filtro "Todos" primero y predeterminado en STORM GAMES WORLD, respaldo `coverUrl` de SGW para portadas locales con mapeo Libretro (Nintendo DS, DSi, DSiWare) y saneamiento de caracteres, extraccion fiable de BIOS integrados DS/DSi y badge compacto unificado `RA` en Android y Windows.

## Français (FR)
- **STORM DS 9.5.1:** Filtre "Tout" en premiere position et par defaut dans STORM GAMES WORLD, repli `coverUrl` SGW pour les jaquettes locales avec index Libretro (Nintendo DS, DSi, DSiWare) et nettoyage des caracteres, extraction fiable des BIOS DS/DSi integres et badge compact unifie `RA` sur Android et Windows.

## Deutsch (DE)
- **STORM DS 9.5.1:** Filter "Alle" an erster Stelle und als Standard in STORM GAMES WORLD, SGW-`coverUrl`-Fallback fuer lokale Cover inkl. Libretro-Mapping (Nintendo DS, DSi, DSiWare) und Zeichenbereinigung, zuverlaessige Extraktion integrierter DS/DSi-BIOS-Dateien sowie einheitliches kompaktes `RA`-Abzeichen auf Android und Windows.

## Italiano (IT)
- **STORM DS 9.5.1:** Filtro "Tutti" al primo posto e predefinito in STORM GAMES WORLD, fallback `coverUrl` SGW per le copertine locali con mappatura Libretro (Nintendo DS, DSi, DSiWare) e sanitizzazione dei caratteri, estrazione affidabile dei BIOS DS/DSi integrati e badge compatto unificato `RA` su Android e Windows.

## Português (PT-BR)
- **STORM DS 9.5.1:** Filtro "Todos" em primeiro lugar e padrao no STORM GAMES WORLD, fallback `coverUrl` SGW para capas locais com mapeamento Libretro (Nintendo DS, DSi, DSiWare) e sanitizacao de caracteres, extracao confiavel de BIOS DS/DSi embutidos e selo compacto unificado `RA` no Android e Windows.

## Bahasa Indonesia (ID)
- **STORM DS 9.5.1:** Filter "Semua" di posisi pertama dan default pada STORM GAMES WORLD, fallback `coverUrl` SGW untuk sampul lokal dengan pemetaan Libretro (Nintendo DS, DSi, DSiWare) dan sanitasi karakter, ekstraksi BIOS DS/DSi terintegrasi yang andal, serta lencana `RA` ringkas terpadu di Android dan Windows.

## 日本語 (JA)
- **STORM DS 9.5.1:** STORM GAMES WORLDで「すべて」タブを先頭・デフォルト化し、ローカルカードでのSGW `coverUrl` フォールバックとLibretroマッピング（Nintendo DS / DSi / DSiWare）および記号サニタイズ、内蔵DS/DSi BIOS展開の安定化、Android・Windows共通のコンパクトな `RA` バッジ統一を実施しました。

## 한국어 (KO)
- **STORM DS 9.5.1:** STORM GAMES WORLD에서 "전체" 필터를 첫 번째 기본 탭으로 설정하고, 로컬 카드의 SGW `coverUrl` 폴백 및 Libretro 매핑(Nintendo DS, DSi, DSiWare)과 파일명 문자 정제, 내장 DS/DSi BIOS 추출 안정화, Android 및 Windows용 통합 컴팩트 `RA` 배지를 적용했습니다.

## 简体中文 (ZH-Hans)
- **STORM DS 9.5.1:** 将 STORM GAMES WORLD 的“全部”筛选标签置于首位并设为默认，新增本地游戏卡的 SGW `coverUrl` 回退与 Libretro 仓库映射（Nintendo DS、DSi、DSiWare）及字符清洗，完善内置 DS/DSi BIOS 提取与路径绑定，并在 Android 和 Windows 端统一紧凑型 `RA` 徽章。

## हिन्दी (HI)
- **STORM DS 9.5.1:** STORM GAMES WORLD में "All" फ़िल्टर को पहले और डिफ़ॉल्ट के रूप में जोड़ा गया, स्थानीय कार्ड के लिए SGW `coverUrl` फ़ॉलबैक व Libretro मैपिंग (Nintendo DS, DSi, DSiWare) और कैरेक्टर सैनिटाइज़ेशन, एम्बेडेड DS/DSi BIOS एक्सट्रैक्शन सुधार, तथा Android और Windows पर एकीकृत कॉम्पैक्ट `RA` बैज लागू किया गया।

---

# STORM DS 9.5.0

## Русский (RU)
- **Кристально четкое изображение без размытия и сдвига цвета:** по умолчанию включен режим пиксельной резкости, сохранение оригинальной цветопередачи во всех шейдерах/бэкендах и 100% заполнение экрана по высоте в горизонтальной ориентации с сохранением исходных пропорций.
- **Студийные рамки и защита от конфликтов:** добавлены высокодетализированные безелы (альбомный и портретный режимы в стиле Mega Bezel / Duimon) и автоматическая взаимная блокировка конфликтующих опций (3D-скины и рамки, шейдеры и встроенные фильтры, FSR 3.1, соотношение сторон).
- **AMD FSR 3.1 (6 профилей):** добавлен полный 6-уровневый масштабатор AMD FSR 3.1 с режимом «Супер качество (80%)» по умолчанию.
- **STORM GAMES WORLD и платформы:** устранено дублирование карточек обновлений, добавлено мгновенное обновление статуса при установке, обновлении и удалении игр, возвращены полные названия платформ, связанные вкладки фильтров, встроенные BIOS-файлы и оптимизации производительности.
- **Мультиплеер (4 режима):** полная поддержка локальной игры, локальной сети (LAN), игры через интернет по коду комнаты и режима «Локальный через интернет».

## English (EN)
- **Crisp Zero-Blur Video & Color Fidelity:** pixel-sharp default filtering, color-neutral swapchains/shaders, and full top-to-bottom height scaling in landscape while preserving original aspect ratio.
- **Studio Bezels & Setting Interlocks:** high-resolution landscape and portrait Mega Bezel / Duimon studio bezels plus automatic mutual exclusion for conflicting video/netplay options (including 3D Skin vs Bezel).
- **AMD FSR 3.1 (6 Tiers):** full 6-tier AMD FidelityFX FSR 3.1 pipeline defaulting to Super Quality (80%).
- **STORM GAMES WORLD, Platforms & Core Speed:** canonical update card deduplication, live install/update/delete status sync, full official platform names with linked tabs, and embedded BIOS assets.
- **4-Mode Multiplayer:** Local, LAN Discovery/TCP, Internet Room Code Relay, and Local-over-Internet tunneling.

## Español (ES)
- **STORM DS 9.5.0:** Video nitido sin desenfoque ni alteracion de color, altura completa en horizontal con proporcion original, biseles HD en vertical y horizontal, AMD FSR 3.1 (Super Quality 80%), bloqueo automatico de ajustes conflictivos, BIOS integrados y multijugador Local, LAN, Internet y Local por Internet.

## Français (FR)
- **STORM DS 9.5.0:** Image nette sans flou ni derive de couleur, hauteur 100% en paysage avec ratio original, bordures HD portrait/paysage, AMD FSR 3.1 (Super Quality 80%), verrouillage mutuel des options conflictuelles, BIOS integres et multijoueur Local, LAN, Internet et Local sur Internet.

## Deutsch (DE)
- **STORM DS 9.5.0:** Gestochen scharfes Bild ohne Unschaerfe oder Farbverschiebung, volle Hoehe im Querformat bei Original-Seitenverhaeltnis, HD-Bezels im Hoch- und Querformat, AMD FSR 3.1 (Super Quality 80%), automatische Konfliktsperre, integrierte BIOS-Dateien und Mehrspieler (Lokal, LAN, Internet, Lokal ueber Internet).

## Italiano (IT)
- **STORM DS 9.5.0:** Video nitido pixel-perfetto senza alterazioni di colore, schermo a tutta altezza in orizzontale con proporzioni originali, cornici HD verticali e orizzontali, AMD FSR 3.1 (Super Quality 80%), blocco automatico delle impostazioni in conflitto, BIOS integrati e multigiocatore Locale, LAN, Internet e Locale via Internet.

## Português (PT-BR)
- **STORM DS 9.5.0:** Imagem nitida sem desfoque ou desvio de cor, altura total na horizontal mantendo proporcao original, molduras HD em retrato e paisagem, AMD FSR 3.1 (Super Quality 80%), bloqueio mutuo de opcoes conflitantes, BIOS embutidos e multiplayer Local, LAN, Internet e Local pela Internet.

## Bahasa Indonesia (ID)
- **STORM DS 9.5.0:** Tampilan tajam tanpa blur atau pergeseran warna, tinggi layar penuh di lanskap dengan rasio asli, bezel HD potret & lanskap, AMD FSR 3.1 (Super Quality 80%), penguncian otomatis pengaturan bentrok, BIOS terintegrasi, serta multipemain Lokal, LAN, Internet, dan Lokal via Internet.

## 日本語 (JA)
- **STORM DS 9.5.0:** 滲み・色ずれゼロの鮮明映像、横向きフルハイト表示 (元アスペクト比維持)、縦横高精細スタジオベゼル、AMD FSR 3.1 (Super Quality 80%)、競合設定の相互ロック、BIOS内蔵、ローカル・LAN・インターネット・インターネット経由ローカルマルチプレイに対応しました。

## 한국어 (KO)
- **STORM DS 9.5.0:** 흐림 및 색상 왜곡 없는 선명한 화질, 원본 비율 유지 가로 전체 높이, 가로/세로 고해상도 베젤, AMD FSR 3.1 (Super Quality 80%), 충돌 설정 상호 잠금, BIOS 내장, 로컬/LAN/인터넷/인터넷 경유 로컬 멀티플레이를 지원합니다.

## 简体中文 (ZH-Hans)
- **STORM DS 9.5.0:** 清晰无模糊、无偏色画面输出，横屏全高保持原始比例，横竖屏高分辨率边框，AMD FSR 3.1（80% 超级质量），冲突设置自动互斥锁定，内置 BIOS，以及本地、局域网、互联网与互联网联机隧道多人模式。

## हिन्दी (HI)
- **STORM DS 9.5.0:** बिना धुंधलापन व रंग बदलाव के स्पष्ट वीडियो, मूल अनुपात में पूर्ण ऊंचाई लैंडस्केप, पोर्ट्रेट/लैंडस्केप HD बेज़ेल, AMD FSR 3.1 (Super Quality 80%), परस्पर विरोधी सेटिंग लॉक, एम्बेडेड BIOS और लोकल, LAN, इंटरनेट व इंटरनेट-द्वारा-लोकल मल्टीप्लेयर।

---

# STORM DS 9.4.9

## Русский (RU)
- **Управление геймпадом:** расширено распознавание физических геймпадов и добавлена плавная анимация скрытия сенсорного оверлея.

## English (EN)
- **Controller Overlay Fade:** broadened physical controller detection and added smooth alpha transition when auto-hiding touch controls.

## Español (ES)
- **STORM DS 9.4.9:** Actualizacion de estabilidad, ocultacion suave de controles con gamepad y escalado de resolucion real.

## Français (FR)
- **STORM DS 9.4.9:** Mise a jour de stabilite, masquage fluide de l'overlay avec manette et mise a l'echelle de resolution.

## Deutsch (DE)
- **STORM DS 9.4.9:** Stabilitaetsupdate mit sanftem Controller-Overlay-Fade und echter Aufloesungsskalierung.

## Italiano (IT)
- **STORM DS 9.4.9:** Aggiornamento stabilita con dissolvenza fluida dell'overlay con gamepad e scaling reale della risoluzione.

## Português (PT)
- **STORM DS 9.4.9:** Atualizacao de estabilidade com ocultacao suave do overlay com controle e escala de resolucao real.

## Bahasa Indonesia (ID)
- **STORM DS 9.4.9:** Pembaruan stabilitas dengan transisi sembunyi kontrol halus saat gamepad terhubung dan skala resolusi penuh.

## 日本語 (JA)
- **STORM DS 9.4.9:** 映像描画の安定化、ゲームパッド接続時のオーバーレイ滑らかフェード、解像度スケーリング動作を改善しました。

## 한국어 (KO)
- **STORM DS 9.4.9:** 영상 갱신 안정화, 게임패드 연결 시 오버레이 부드러운 페이드 및 해상도 스케일링 동작을 개선했습니다.

## 简体中文 (ZH)
- **STORM DS 9.4.9:** 修复画面刷新与渲染问题，新增手柄连接平滑淡出并完善全平台分辨率缩放功能。

## हिन्दी (HI)
- **STORM DS 9.4.9:** वीडियो रेंडरिंग स्थिरता, गेमपैड कनेक्ट होने पर स्मूद ओवरले फेड और पूर्ण रिज़ॉल्यूशन स्केलिंग में सुधार।
# STORM DS 9.4.8

## Русский (RU)
- **Обложки DSi / Nintendo DSi Enhanced в STORM GAMES WORLD:** сохранены ссылки на обложки при объединении каталога и переводов, добавлен 90-секундный TTL для повторной загрузки и резервный DNS для GameTDB/CDN.
- **Поворот экрана и эргономика кнопок:** синхронизировано обновление размера Vulkan-поверхности при смене ориентации, исправлен порог компактной раскладки и увеличены кнопки A/B/X/Y и крестовина.

## English (EN)
- **DSi & DSi Enhanced SGW Covers:** preserved cover URLs across catalog/translation merges, added transient 90s retry TTL, and resilient DNS fallback for CDN/GameTDB hosts.
- **Rotation Viewport & Controls:** synchronized Vulkan extent on layout orientation changes, refined compact height threshold, and enlarged X/Y/A/B and landscape D-Pad controls.

## Español (ES)
- **STORM DS 9.4.8:** Actualizacion de rendimiento, portadas de STORM GAMES WORLD, rotacion de pantalla, botones comodos y nombres completos de plataformas.

## Français (FR)
- **STORM DS 9.4.8:** Mise a jour des performances, jaquettes STORM GAMES WORLD, rotation de l'ecran, boutons tactiles agrandis et noms complets des plateformes.

## Deutsch (DE)
- **STORM DS 9.4.8:** Leistungsverbesserungen, STORM GAMES WORLD Cover, stabiler Bildschirm-Drehungs-Viewport, groessere Tasten und vollstaendige Plattformnamen.

## Italiano (IT)
- **STORM DS 9.4.8:** Miglioramenti delle prestazioni, copertine STORM GAMES WORLD, rotazione schermo stabile, tasti piu comodi e nomi completi delle piattaforme.

## Português (PT)
- **STORM DS 9.4.8:** Melhorias de desempenho, capas STORM GAMES WORLD, rotacao de tela estavel, botoes maiores e nomes completos das plataformas.

## Bahasa Indonesia (ID)
- **STORM DS 9.4.8:** Pembaruan performa, sampul STORM GAMES WORLD, rotasi layar stabil, ukuran tombol nyaman, dan nama platform lengkap.

## 日本語 (JA)
- **STORM DS 9.4.8:** パフォーマンス改善、STORM GAMES WORLDカバー表示修正、画面回転時のビューポート安定化、ボタンサイズ最適化、プラットフォーム正式名称統一。

## 한국어 (KO)
- **STORM DS 9.4.8:** 성능 최적화, STORM GAMES WORLD 커버 표시 수정, 화면 회전 뷰포트 안정화, 버튼 크기 개선 및 정식 플랫폼 명칭 적용.

## 简体中文 (ZH)
- **STORM DS 9.4.8:** 性能优化、STORM GAMES WORLD封面加载修复、横竖屏旋转视口同步修复、触控按键尺寸优化以及完整平台名称统一。

## हिन्दी (HI)
- **STORM DS 9.4.8:** प्रदर्शन सुधार, STORM GAMES WORLD कवर लोडिंग, स्क्रीन रोटेशन व्यूपोर्ट फिक्स, बड़े टच बटन और पूर्ण प्लेटफ़ॉर्म नाम।
# STORM DS 9.4.7

## Русский (RU)
- исправлен вылет экрана Настройки -> Видео и графика, добавлен фильтр Nintendo DSi Enhanced и 57 3D-скинов, унифицирована кнопка перевода.

## English (EN)
- fixed Settings -> Video and Graphics crash, restored Nintendo DSi Enhanced filter and 57 3D skins, unified Translate button icon and default visibility.

## Español (ES)
- Correcciones de plataformas, >=10 skins 3D por sistema, overlays sin solapamiento, perfiles STORM COMPILER unificados y botón de traducción oculto por defecto.

## Français (FR)
- Correctifs par plateforme, >=10 habillages 3D par système, overlays sans chevauchement, profils STORM COMPILER unifiés et bouton Traduire masqué par défaut.

## Deutsch (DE)
- Plattform-Korrekturen, >=10 3D-Skins pro System, überlappungsfreie Overlays, einheitliche STORM COMPILER Profile und standardmäßig ausgeblendete Übersetzen-Taste.

## Italiano (IT)
- Correzioni per piattaforma, >=10 skin 3D per sistema, overlay senza sovrapposizioni, profili STORM COMPILER unificati e tasto Traduci nascosto di default.

## Português (PT)
- Correções de plataforma, >=10 skins 3D por sistema, overlays sem sobreposição, perfis STORM COMPILER unificados e botão Traduzir oculto por padrão.

## Bahasa Indonesia (ID)
- Perbaikan platform, >=10 skin 3D per sistem, overlay tanpa tumpang tindih, profil STORM COMPILER terpadu, dan tombol Terjemahkan tersembunyi bawaan.

## 日本語 (JA)
- 各プラットフォーム修正、システム毎10種以上の3Dスキン、重なりのないオーバーレイ、統一STORM COMPILERプロファイル、翻訳ボタン標準非表示化を実装。

## 한국어 (KO)
- 플랫폼별 수정, 시스템당 10개 이상 3D 스킨, 겹침 없는 오버레이, 통합 STORM COMPILER 프로필 및 번역 버튼 기본 숨김 적용.

## 简体中文 (ZH)
- 各平台修复、每系统至少10款3D外观、无重叠按键布局、统一STORM COMPILER配置及默认隐藏翻译按钮。

## हिन्दी (HI)
- प्लेटफॉर्म सुधार, प्रति सिस्टम >=10 3D स्किन, बिना ओवरलैप ओवरले, एकीकृत STORM COMPILER प्रोफाइल और डिफ़ॉल्ट रूप से छिपा अनुवाद बटन।

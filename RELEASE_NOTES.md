# STORM DS 9.8.5

## Русский (RU)
- Исправлены разрешения хранилища Android 13 (post-frame диалог с `.commit()`, защита `SDK_INT < 33` и фоновая изоляция операций внешнего хранилища).
- Обновлены аутентичные испытательные таблицы ТВ (УЭИТ, Таблица 0249 бис, Philips PM5544, EBU, Telefunken FuBK, Indian Head) и прозрачность живого фона на Android и Windows.
- Исправлены благодарности: `rafaelvcaetano` указан как автор порта melonDS для Android, `SapphireRhodonite` - как автор WatermelonDS (все 12 локалей).
- Улучшена синхронизация и скачивание SGW: сохранение `md5`/`crc`/`fileSizeBytes`/`chdSha1`, приоритет `/dl/<releaseId>`, проверка `.part` и размера файла.
- Удален дублирующийся пункт `[MOD]` в фильтре библиотеки.
- Внедрен двухступенчатый DSP `StormAudioStereoPanorama` (моно-бас ~140 Гц, псевдостерео декоррелятор, soft-knee лимитер) с живым обновлением на Android и Windows.

## English (EN)
- Fixed Android 13 storage permission flow (post-frame dialog with `.commit()`, `SDK_INT < 33` guard, safe background external-storage checks).
- Updated authentic TV calibration test cards (UEIT, TIT-0249 bis, Philips PM5544, EBU, Telefunken FuBK, Indian Head) and transparent live background layers on Android and Windows.
- Corrected upstream credits: `rafaelvcaetano` credited for the melonDS Android port and `SapphireRhodonite` for WatermelonDS across all 12 locales.
- Improved SGW matching and downloads: preserved `md5`/`crc`/`fileSizeBytes`/`chdSha1`, `/dl/<releaseId>` priority, release-aware `.part` and size checks.
- Removed duplicate `[MOD]` entry from the library MOD filter dropdown.
- Upgraded to Dual-Stage `StormAudioStereoPanorama` DSP (mono-bass anchor ~140 Hz, pseudo-stereo decorrelator, soft-knee limiter) with live updates on Android and Windows.

## Español (ES)
- STORM DS 9.8.5: permisos de almacenamiento Android 13 seguros, cartas de ajuste de TV autenticas con fondo transparente, creditos corregidos (`melonDS` Android / `WatermelonDS`), mejoras de SGW, filtro MOD sin duplicados y DSP estereo Dual-Stage en Android y Windows.

## Français (FR)
- STORM DS 9.8.5: permissions de stockage Android 13 securisees, mires TV authentiques avec fond transparent, credits corriges (`melonDS` Android / `WatermelonDS`), ameliorations SGW, filtre MOD sans doublon et DSP stereo Dual-Stage sur Android et Windows.

## Deutsch (DE)
- STORM DS 9.8.5: sichere Android-13-Speicherberechtigungen, authentische TV-Testbilder mit transparentem Hintergrund, korrigierte Credits (`melonDS` Android / `WatermelonDS`), SGW-Verbesserungen, bereinigter MOD-Filter und Dual-Stage Stereo-Panorama-DSP unter Android und Windows.

## Italiano (IT)
- STORM DS 9.8.5: permessi di archiviazione Android 13 sicuri, monoscopi TV autentici con sfondo trasparente, crediti corretti (`melonDS` Android / `WatermelonDS`), miglioramenti SGW, filtro MOD senza duplicati e DSP stereo Dual-Stage su Android e Windows.

## Português (PT-BR)
- STORM DS 9.8.5: permissoes de armazenamento Android 13 seguras, tabelas de calibracao de TV autenticas com fundo transparente, creditos corrigidos (`melonDS` Android / `WatermelonDS`), melhorias SGW, filtro MOD sem duplicatas e DSP estereo Dual-Stage no Android e Windows.

## Bahasa Indonesia (ID)
- STORM DS 9.8.5: izin penyimpanan Android 13 aman, kartu uji TV autentik dengan latar transparan, kredit diperbaiki (`melonDS` Android / `WatermelonDS`), peningkatan SGW, filter MOD tanpa duplikat, dan DSP stereo Dual-Stage di Android dan Windows.

## 日本語 (JA)
- STORM DS 9.8.5: Android 13ストレージ権限フローの安全化、認証済みTVテストカードと透過ライブ背景、クレジット修正(`melonDS` Android / `WatermelonDS`)、SGW改善、重複MOD項目削除、Android/Windows向けDual-StageステレオパノラマDSPを追加しました。

## 한국어 (KO)
- STORM DS 9.8.5: Android 13 저장소 권한 흐름 안전화, 정통 TV 테스트 카드 및 투명 라이브 배경, 크레딧 수정(`melonDS` Android / `WatermelonDS`), SGW 개선, 중복 MOD 항목 제거, Android/Windows Dual-Stage 스테레오 파노라마 DSP를 적용했습니다.

## 简体中文 (ZH-Hans)
- STORM DS 9.8.5: 修复 Android 13 存储权限流程，更新真实电视测试卡及透明动态背景，更正致谢信息（`melonDS` Android / `WatermelonDS`），改进 SGW 下载与校验，移除重复 MOD 项，并在 Android 与 Windows 上启用 Dual-Stage 立体声全景 DSP。

## हिन्दी (HI)
- STORM DS 9.8.5: Android 13 स्टोरेज अनुमति प्रवाह को सुरक्षित किया गया, प्रामाणिक TV परीक्षण कार्ड और पारदर्शी लाइव पृष्ठभूमि, सही क्रेडिट (`melonDS` Android / `WatermelonDS`), SGW सुधार, डुप्लिकेट MOD विकल्प हटाया गया और Android व Windows में Dual-Stage स्टीरियो पैनोरमा DSP जोड़ा गया।

---

## 9.8.3 (EQ8 UX & Core Polish Wave)
- Stretched Home Category/Platform (50/50) and Sort dropdowns to full responsive width via StormIconDropdown.
- Replaced chaotic Pause Menu toggle labels with sleek uniform colored hotkey icon tiles and StormPauseTileIcon squircles.
- Improved SGW HTTP 404 download/update resilience with /dl/game fallbacks and URI bracket encoding.
- Unified Home screen with MOD dropdown, 4-mode Sort bar with Platform sort, compact title, TV-only Exit, and STORM COMPILER branding.

# STORM DS 9.8.2

## Русский (RU)
- **Кристально чистый звук и стабильность Android 13 / TV Box:** полностью устранены принудительные глухие low-pass фильтры звука и инверсия Oboe DRC (возвращено чистое звучание эталона 1.3.0), перенесены защита пересоздания Vulkan-семафоров, безопасный жизненный цикл пользовательских ICD-драйверов (`safe_close_vk_lib`), единственная активная видеоповерхность и троттленный ADPF, исключающие белый экран и вылеты на Android 13 и ТВ-приставках.
- **Истинно замедленная перемотка Rewind:** скорость 0.5x откалибрована до плавного покадрового замедления (~6 кадров/сек назад с учетом интервала снимков) для миллисекундного контроля, сохранены единые 3 жеста (короткое нажатие, удержание, двойной клик для кругового меню скорости) для Ускорения и Перемотки.
- **Крупные горячие клавиши и идеальные оверлеи:** горячие клавиши в горизонтальном режиме увеличены в 1.5+ раза (от 44dp) с гарантированным резервом пространства без наложения и обрезки кнопок платформ (MIC, COIN, L/R, ZL/ZR), во всех эмуляторах применена единая прямоугольная портретная панель горячих клавиш и аутентичная ровная геометрия реальных контроллеров без наклонов.
- **Полная унификация главного экрана, Настроек и Windows x64:** внедрена единая строка сортировки в стиле STORM GCW (выпадающий список с иконками A-Z, Недавние, По времени, Платформа + счетчик игр + Сетка/Список), двойные выпадающие фильтры Категорий и Платформ с иконками, единый 12-раздельный хаб Настроек, 5 канонических профилей STORM COMPILER, 4 профиля производительности, очищенные рабочие шейдеры и уникальные безели.
- **Платформенные улучшения STORM DS:** Калибрована замедленная перемотка 0.5x с шагом 60 Гц и сбросом звука в RewindSpeedStepper и Windows, защищён ADPF на Android 13 и ТВ-приставках (H96 MAX V58), унифицированы 12 страниц настроек (SettingsPage), 4 профиля оптимизации, панель сортировки в стиле STORM GCW, увеличенные горячие клавиши, портретная панель без скруглений и управление вторым игроком.

## English (EN)
- **Crystal-Clear Audio & Android 13 / TV Box Stability:** eliminated forced muffled audio low-pass filters and Oboe DRC issues (restoring crystal-clear 1.3.0-grade fidelity), deployed Vulkan acquire semaphore recreation, safe custom ICD lifecycle (`safe_close_vk_lib`), single active video surface allocation, and throttled ADPF to eliminate 2-3 minute white-screen exits on Android 13 TV boxes.
- **True Slow-Motion Rewind Calibration:** calibrated 0.5x rewind to smooth millisecond-accurate slow motion (~6 game frames/sec backward, capture-interval compensated) with unified 3-gesture controls (tap toggle, hold momentary, double-tap radial speed wheel) for both Fast-Forward and Rewind.
- **Larger Landscape Hotkeys & Authentic Overlays:** enlarged landscape wing hotkeys by 1.5x+ (>= 44dp) with dedicated clearance preventing MIC/COIN/shoulder overlap, unified edge-to-edge rectangular portrait hotkey bars, and authentic straight real-hardware controller geometry across all platforms.
- **Full Home, Settings & Windows x64 Unification:** unified STORM GCW-style Sort Bar (icon dropdown + game counter + Grid/List toggle), dual Category + Platform icon dropdowns, 12-section Settings hub, 5 canonical STORM COMPILER modes, 4 Performance modes, deduplicated working shaders, and unique platform bezels.
- **STORM DS Highlights:** Calibrated true 0.5x slow-motion rewind with 60Hz pacing and clean audio flush across Android and Windows, hardened Oboe ADPF for Android 13 and Rockchip/Amlogic/Allwinner TV boxes, unified 12 SettingsPage navigation, 4 Optimization Profiles, STORM GCW Sort Bar, enlarged landscape hotkeys, rectangular portrait dock bar, and Player 2 port swapping.

## Español (ES)
- **STORM DS 9.8.2:** Audio cristalino sin filtro low-pass forzado, estabilidad total en Android 13 y TV Box (semaforos Vulkan y superficie unica), rebobinado 0.5x en camara lenta real, teclas rapidas horizontales 1.5x mas grandes sin solapamiento, barra de ordenacion unificada estilo STORM GCW, 12 secciones de Ajustes y paridad completa en Windows x64.

## Français (FR)
- **STORM DS 9.8.2:** Audio cristallin sans filtre passe-bas force, stabilite Android 13 / TV Box (semaphores Vulkan et surface unique), rembobinage 0.5x au ralenti precis, raccourcis paysage agrandis 1.5x sans chevauchement, barre de tri unifiee style STORM GCW, 12 sections de Parametres et parite Windows x64 complete.

## Deutsch (DE)
- **STORM DS 9.8.2:** Kristallklarer Ton ohne erzwungenen Tiefpassfilter, volle Android 13 / TV-Box-Stabilitaet (Vulkan-Semaphoren und Einzelflaeche), echtes Zeitlupen-Rewind bei 0.5x, 1.5x groessere Querformat-Hotkeys ohne Ueberlappung, einheitliche STORM GCW-Sortierleiste, 12 Einstellungsbereiche und Windows x64 Paritaet.

## Italiano (IT)
- **STORM DS 9.8.2:** Audio cristallino senza filtro passa-basso forzato, stabilita completa su Android 13 e TV Box (semafori Vulkan e superficie singola), riavvolgimento 0.5x al rallentatore reale, tasti rapidi orizzontali 1.5x piu grandi senza sovrapposizioni, barra ordinamento stile STORM GCW, 12 sezioni Impostazioni e parita Windows x64.

## Português (PT-BR)
- **STORM DS 9.8.2:** Audio cristalino sem filtro passa-baixa forcado, estabilidade total no Android 13 e TV Box (semaforos Vulkan e superficie unica), retrocesso 0.5x em camera lenta real, atalhos horizontais 1.5x maiores sem sobreposicao, barra de ordenacao unificada estilo STORM GCW, 12 secoes de Configuracoes e paridade Windows x64.

## Bahasa Indonesia (ID)
- **STORM DS 9.8.2:** Audio jernih tanpa filter low-pass paksa, stabilitas penuh Android 13 / TV Box (semafor Vulkan dan permukaan tunggal), rewind 0.5x gerak lambat presisi, tombol pintas lanskap 1.5x lebih besar tanpa tumpang tindih, bilah urut terpadu gaya STORM GCW, 12 halaman Pengaturan, dan paritas Windows x64.

## 日本語 (JA)
- **STORM DS 9.8.2:** 強制ローパスフィルタを除去したクリアな音質、Android 13 / TV Box向けVulkanセマフォ再生成・単一サーフェスによる安定化、真のスローモーション0.5x巻き戻し、重なりのない1.5倍大型横画面ホットキー、STORM GCW形式の並び替えバー、12カテゴリ統一設定およびWindows x64完全統一を実現しました。

## 한국어 (KO)
- **STORM DS 9.8.2:** 강제 로우패스 필터를 제거한 선명한 오디오, Android 13 / TV 박스 안정화(Vulkan 세마포어 재생성 및 단일 서피스), 진정한 슬로우모션 0.5x 되감기, 겹침 없는 1.5배 대형 가로 핫키, STORM GCW 스타일 정렬 바, 12개 통합 설정 페이지 및 Windows x64 완전 통일을 적용했습니다.

## 简体中文 (ZH-Hans)
- **STORM DS 9.8.2:** 彻底移除强制闷音低通滤波并恢复清澈音质，全面加固 Android 13 与电视盒子稳定性（Vulkan 信号量重建与单一画面层），精准校准 0.5x 慢动作倒带，横屏快捷键放大 1.5 倍以上且零重叠，统一 STORM GCW 风格排序栏、12 大设置页面及 Windows x64 完整体验。

## हिन्दी (HI)
- **STORM DS 9.8.2:** जबरन मफल लो-पास ऑडियो हटाकर साफ ध्वनि, Android 13 और TV Box स्थिरता (Vulkan सेमाफोर और सिंगल सरफेस), सटीक स्लो-मोशन 0.5x रिवाइंड, बिना ओवरलैप 1.5x बड़े लैंडस्केप हॉटकी, STORM GCW शैली की सॉर्ट बार, 12 एकीकृत सेटिंग पेज और Windows x64 पूर्ण समानता जोड़ी गई है।

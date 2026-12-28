# STORM DS 9.8.13

## Русский

- **Единая каноническая круглая панель горячих кнопок (Android и Windows)**: во всех 18 эмуляторах (включая полную переработку портретной панели `STORM 3DS`, исправление удержания Rewind/FF в `STORM DS`, выравнивание `STORM SATURN`/`WINDOS`/`WII U`/`N64`/`NES`) внедрена единая темная 48dp-панель с 8 круглыми кнопками, цветными иконками `var(--ico-*)`, живым бейджем скорости, рабочей кнопкой «Прохождение» и без наложений.
- **Полный спектр скоростей `0.5X, 1X, 2X, 3X, 4X, 5X, 6X, MAX` и плавная перемотка без глитчей**: точное замедление `0.5X` и честный разгон до `MAX` без потолка `8X`, WSOLA-аудио без заикания на `0.5X` и без отключения звука выше `4X`, применение расширения Oboe-буфера при xrun, WASAPI `GetMixFormat` на Windows, сжатые XOR/Zlib-буферы перемотки и устранение всех гонок Vulkan/потоков.
- **Точная геометрия экранов, 3D-скинов и безелей всех платформ**: у Nintendo Virtual Boy (`STORM 3DS`, Android и Windows) полностью удален ложный второй экран (один экран `384:224`, 5 новых одноэкранных portrait WebP скинов и удобная раскладка контролов); исправлены одноэкранный режим DS/Pokewalker, Wii U TV+GamePad (`16:9`), Wii `16:9`, Dreamcast VMU `3:2`, удалены следы GBCA/Pokemon Mini из ATARI/JAGUAR/NEOGEO/3DO с нативными разрешениями.
- **STORM HYPER VELVET 2.0.0, единая навигация и 100% рабочие настройки**: круглая кнопка «Назад» внизу по центру во всех экранах и диалогах Android (с фокусом TV), скрытые системные панели во всех диалогах и Activity, полная привязка автосохранений и 20+ настроек, `LaunchAppDeElevated` + elevated `WM_DROPFILES` Drag-and-Drop (Закон 71), 1-в-1 чекбоксы/списки/скроллбары/таблицы (Закон 72), ресайз-сайдбар (Закон 75) и Win11 Snap.

## English

- **Unified Canonical Circular Hotkey Dock (Android & Windows)**: standardized the sleek dark 48dp 8-button circular hotkey bar across all 18 emulators (replacing the boxy portrait grid in `STORM 3DS`, fixing immediate hold-to-Rewind/FF in `STORM DS`, aligning `SATURN`/`WINDOS`/`WII U`/`N64`/`NES`), with multi-color `var(--ico-*)` icons, live speed badge, wired Walkthrough button, and zero HUD overlap.
- **Full Speed Spectrum (`0.5X, 1X, 2X, 3X, 4X, 5X, 6X, MAX`), Smooth Rewind & Glitch-Free Audio**: true `0.5X` slow-motion and unthrottled `MAX`, WSOLA audio stretching without `0.5X` stutter or `>4X` hard mute, active Oboe xrun buffer expansion, WASAPI `GetMixFormat` negotiation, compressed XOR/Zlib rewind rings, and zero lifecycle/Vulkan hangs.
- **Accurate Multi-Platform 3D-Skins, Bezels & Screen Counts**: fixed Nintendo Virtual Boy (`STORM 3DS`, Android & Windows) to authentic single-screen `384:224` with 5 regenerated single-cutout portrait WebP skins and balanced controls; fixed DS single-screen/Pokewalker `3:2`, Wii U TV+GamePad `16:9`, Wii `16:9`, Dreamcast VMU `3:2`, and replaced leaked GBCA skins/resolutions in ATARI/JAGUAR/NEOGEO/3DO with native hardware profiles.
- **STORM HYPER VELVET 2.0.0, Unified Navigation & 100% Wired Settings**: bottom-center circular Back button across all Android screens/dialogs, immersive hidden system bars across all dialogs/Activities, 20+ wired settings & auto-saves, `LaunchAppDeElevated` + elevated `WM_DROPFILES` DnD (Law 71), 1-to-1 controls/scrollbars/tables (Law 72), resizable sidebar (Law 75), and Win11 Snap.

## Español

- **Barra de accesos circulares unificada (Android y Windows)**: barra canónica de 8 botones circulares en los 18 emuladores (rediseño en `STORM 3DS`, Rewind/FF inmediato en `STORM DS`, botón Guía funcional).
- **Velocidades completas `0.5X..6X, MAX`, rebobinado y audio sin fallos**: WSOLA sin cortes en `0.5X` ni silencio por encima de `4X`, recuperación Oboe xrun, WASAPI `GetMixFormat` y sin bloqueos.
- **Skins 3D y biseles por plataforma**: pantalla única `384:224` real en Virtual Boy (`STORM 3DS`), DS/Wii U/GCW/DREAM y resoluciones nativas en ATARI/JAGUAR/NEOGEO/3DO.
- **STORM HYPER VELVET 2.0.0 y navegación unificada**: botón circular Atrás abajo al centro, barras del sistema ocultas, ajustes 100% funcionales, `LaunchAppDeElevated` + DnD (Ley 71) y barra lateral redimensionable (Ley 75).

## Français

- **Barre de raccourcis circulaires unifiée (Android et Windows)** : barre canonique à 8 boutons ronds sur les 18 émulateurs (refonte `STORM 3DS`, maintien Rewind/FF immédiat `STORM DS`, bouton Soluce actif).
- **Vitesses `0.5X..6X, MAX`, rembobinage et audio fluide** : WSOLA sans saccades en `0.5X` ni coupure au-delà de `4X`, extension tampon Oboe xrun, WASAPI `GetMixFormat` et zéro blocage.
- **Skins 3D et bordures multi-plateformes** : écran unique `384:224` sur Virtual Boy (`STORM 3DS`), modes DS/Wii U/Wii/VMU et résolutions natives sur ATARI/JAGUAR/NEOGEO/3DO.
- **STORM HYPER VELVET 2.0.0 et réglages complets** : bouton Retour rond centré en bas, barres système masquées, `LaunchAppDeElevated` + glisser-déposer (Loi 71), contrôles 1-à-1 (Loi 72) et barre latérale redimensionnable (Loi 75).

## Deutsch

- **Einheitliche runde Schnellzugriffsleiste (Android und Windows)**: kanonische 8-Button-Leiste in allen 18 Emulatoren (Neugestaltung in `STORM 3DS`, sofortiges Halten für Rewind/FF in `STORM DS`, funktionierender Guide-Button).
- **Geschwindigkeiten `0.5X..6X, MAX`, Rückspulen und fehlerfreies Audio**: WSOLA ohne Stottern bei `0.5X` und ohne Stummschaltung über `4X`, Oboe-xrun-Puffer, WASAPI `GetMixFormat`, keine Hänger.
- **Plattformgenaue 3D-Skins und Bezels**: echter Einzelbildschirm `384:224` für Virtual Boy (`STORM 3DS`), korrekte Seitenverhältnisse für DS/Wii U/Wii/VMU/ATARI/JAGUAR/NEOGEO/3DO.
- **STORM HYPER VELVET 2.0.0 & 100% verdrahtete Einstellungen**: runder Zurück-Button unten mittig, versteckte Systemleisten, `LaunchAppDeElevated` + DnD (Gesetz 71), 1:1-Steuerelemente (Gesetz 72) und skalierbare Sidebar (Gesetz 75).

## Italiano

- **Barra rapida circolare unificata (Android e Windows)**: barra canonica a 8 pulsanti circolari in tutti i 18 emulatori (rinnovata in `STORM 3DS`, Rewind/FF immediato in `STORM DS`, pulsante Guida collegato).
- **Velocità `0.5X..6X, MAX`, rewind fluido e audio senza glitch**: WSOLA pulito a `0.5X` e oltre `4X`, espansione buffer Oboe xrun, WASAPI `GetMixFormat` e zero blocchi.
- **Skin 3D e bezel accurati per piattaforma**: schermo singolo `384:224` reale per Virtual Boy (`STORM 3DS`), DS/Wii U/Wii/VMU e profili nativi per ATARI/JAGUAR/NEOGEO/3DO.
- **STORM HYPER VELVET 2.0.0 e impostazioni complete**: pulsante Indietro rotondo in basso al centro, barre di sistema nascoste, `LaunchAppDeElevated` + DnD (Legge 71), controlli 1:1 (Legge 72) e barra laterale ridimensionabile (Legge 75).

## Português (Brasil)

- **Barra de atalhos circular unificada (Android e Windows)**: barra canônica de 8 botões circulares nos 18 emuladores (redesenho no `STORM 3DS`, Rewind/FF imediato no `STORM DS`, botão Guia funcional).
- **Velocidades `0.5X..6X, MAX`, retrocesso e áudio sem falhas**: WSOLA suave em `0.5X` e acima de `4X`, expansão de buffer Oboe xrun, WASAPI `GetMixFormat` e zero travamentos.
- **Skins 3D e molduras fiéis por plataforma**: tela única `384:224` autêntica no Virtual Boy (`STORM 3DS`), proporções corretas em DS/Wii U/Wii/VMU e perfis nativos em ATARI/JAGUAR/NEOGEO/3DO.
- **STORM HYPER VELVET 2.0.0 e ajustes 100% funcionais**: botão Voltar circular centralizado embaixo, barras do sistema ocultas, `LaunchAppDeElevated` + DnD (Lei 71), controles 1:1 (Lei 72) e barra lateral redimensionável (Lei 75).

## Bahasa Indonesia

- **Bilah Tombol Cepat Melingkar Terpadu (Android & Windows)**: bilah 8 tombol melingkar kanonis di semua 18 emulator (perombakan `STORM 3DS`, tahan Rewind/FF langsung di `STORM DS`, tombol Panduan aktif).
- **Kecepatan Lengkap `0.5X..6X, MAX`, Rewind & Audio Mulus**: WSOLA tanpa patah di `0.5X` dan tidak bisu di atas `4X`, ekspansi buffer Oboe xrun, WASAPI `GetMixFormat`, bebas macet.
- **Skin 3D & Bezel Akurat Multi-Platform**: layar tunggal `384:224` asli pada Virtual Boy (`STORM 3DS`), rasio tepat DS/Wii U/Wii/VMU, serta profil asli ATARI/JAGUAR/NEOGEO/3DO.
- **STORM HYPER VELVET 2.0.0 & Pengaturan Aktif 100%**: tombol Kembali bundar di tengah bawah, bilah sistem tersembunyi, `LaunchAppDeElevated` + DnD (Hukum 71), kontrol 1:1 (Hukum 72), dan sidebar dapat diubah ukurannya (Hukum 75).

## 日本語

- **統一された円形ホットキーバー (Android / Windows)**: 全18エミュレーターで標準8ボタン円形ドックを統一（`STORM 3DS` の角型バーを刷新、`STORM DS` の巻き戻し/早送り長押し修正、攻略ガイドボタン接続）。
- **`0.5X..6X, MAX` 全速度対応・巻き戻し・高音質オーディオ**: `0.5X` の音切れや `4X` 超の無音化を解消した WSOLA 処理、Oboe xrun バッファ拡張、WASAPI `GetMixFormat` 対応、フリーズ解消。
- **全プラットフォームの正確な3Dスキンとベゼル**: Virtual Boy (`STORM 3DS`) の不要な第2画面を完全削除（`384:224` 単画面と専用スキン5種）、DS/Wii U/Wii/VMU および ATARI/JAGUAR/NEOGEO/3DO のネイティブ比率を修正。
- **STORM HYPER VELVET 2.0.0 と完全動作設定**: 下部中央の円形戻るボタン、全ダイアログ/画面でのシステムバー非表示、`LaunchAppDeElevated` + DnD (Law 71)、1対1 UI部品 (Law 72)、リサイズ可能サイドバー (Law 75)。

## 한국어

- **통합 원형 단축키 바 (Android 및 Windows)**: 18개 모든 에뮬레이터에 표준 8버튼 원형 독 통일 (`STORM 3DS` 사각형 바 전면 교체, `STORM DS` 되감기/빨리감기 즉시 홀드 수정, 공략 버튼 연결).
- **`0.5X..6X, MAX` 전체 배속, 되감기 및 끊김 없는 오디오**: `0.5X` 끊김 및 `4X` 초과 음소거를 제거한 WSOLA 오디오, Oboe xrun 버퍼 확장, WASAPI `GetMixFormat`, 멈춤 현상 제거.
- **정확한 멀티플랫폼 3D 스킨 및 베젤**: Virtual Boy (`STORM 3DS`)의 가짜 2번째 화면 완전 제거 (`384:224` 단일 화면), DS/Wii U/Wii/VMU 및 ATARI/JAGUAR/NEOGEO/3DO 네이티브 비율 수정.
- **STORM HYPER VELVET 2.0.0 및 100% 작동 설정**: 하단 중앙 원형 뒤로가기 버튼, 전체 시스템 바 숨김, `LaunchAppDeElevated` + DnD (Law 71), 1:1 컨트롤/스크롤바/표 (Law 72), 크기 조절 사이드바 (Law 75).

## 简体中文

- **统一圆形快捷键栏 (Android 与 Windows)**：全部 18 款模拟器统一为标准 8 键圆形快捷栏（重构 `STORM 3DS` 方形快捷栏、修复 `STORM DS` 长按倒带/加速、修复攻略按钮并消除遮挡）。
- **完整倍速 `0.5X..6X, MAX`、流畅倒带与无杂音音频**：WSOLA 拉伸消除 `0.5X` 卡顿与 `>4X` 静音、激活 Oboe xrun 缓冲扩展、WASAPI `GetMixFormat` 协商、压缩倒带环并消除卡死。
- **多平台精确 3D 皮肤与边框**：彻底移除 Virtual Boy (`STORM 3DS`) 虚假第二屏（`384:224` 单屏与 5 套新竖屏皮肤），修正 DS/Wii U/Wii/VMU 及 ATARI/JAGUAR/NEOGEO/3DO 原生分辨率与边框。
- **STORM HYPER VELVET 2.0.0 与全功能设置**：全界面底部居中圆形返回键、全弹窗/页面隐藏系统栏、`LaunchAppDeElevated` + 拖放 (Law 71)、1:1 控件/滚动条/表格 (Law 72)、可调侧边栏 (Law 75)。

## हिन्दी

- **एकीकृत गोल हॉटकी बार (Android और Windows)**: सभी 18 एमुलेटर में मानक 8-बटन गोल डॉक बार (`STORM 3DS` का चौकोर बार बदला गया, `STORM DS` Rewind/FF होल्ड ठीक, वॉकथ्रू बटन सक्रिय)।
- **पूर्ण गति `0.5X..6X, MAX`, रिवाइंड और साफ ऑडियो**: `0.5X` स्टटर और `>4X` म्यूट हटाकर WSOLA ऑडियो, Oboe xrun बफ़र विस्तार, WASAPI `GetMixFormat` और बिना हैंग प्रदर्शन।
- **सटीक मल्टी-प्लेटफॉर्म 3D-स्किन और बेज़ल**: Virtual Boy (`STORM 3DS`) से नकली दूसरी स्क्रीन हटाई गई (`384:224` सिंगल स्क्रीन), DS/Wii U/Wii/VMU और ATARI/JAGUAR/NEOGEO/3DO नेटिव अनुपात ठीक।
- **STORM HYPER VELVET 2.0.0 और 100% कार्यशील सेटिंग्स**: नीचे बीच में गोल बैक बटन, छिपे सिस्टम बार, `LaunchAppDeElevated` + DnD (Law 71), 1:1 कंट्रोल/स्क्रॉलबार/टेबल (Law 72), रिसाइज़ेबल साइडबार (Law 75)।

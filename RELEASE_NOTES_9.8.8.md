# STORM DS 9.8.8

## Русский (RU)
- Объемные 3D-кнопки и 3D-крестовина оверлея с наклоном по эталону `STORM NES` (горячие клавиши сохранены без изменений); исправлена ширина панели в портретном режиме.
- Унификация UI/UX, подсказок и синхронизации настроек: переведены всплывающие подсказки на единый диалог `StormModalDialog` и `StormTooltipHelper`, согласованы отступы системных панелей, громкость 0-200%, цветовые токены и сохранение параметров на Android и Windows. Улучшена загрузка безелей и 3D-скинов (асинхронно, inSampleSize, 16 МБ LruCache), выровнены подсказки меню паузы и поведение сворачивания в трей.
- Локализация (12 языков) и терминология: закрыты все пропуски строк в Android XML и Windows C#, проверены плейсхолдеры и полностью заменены некорректные формы множественного числа на канонические «безели / безелей / безелям / безелями / безелях» (0 остатков).
- Аппаратные функции, оверлеи и панель горячих клавиш: проверены платформенные функции, убраны лишние элементы чужих платформ, унифицированы размеры, отклик и индикация активных переключателей панели горячих клавиш.
- 3D-скины и безели (Portrait / Landscape): перегенерированы и выровнены текстуры с альфа-вырезами без отверстий и зазоров (синхронизированы манифесты и `touchRegions` для Android и Windows), внедрена кэшируемая загрузка и 9-slice масштабирование.

## English (EN)
- Upgraded gameplay overlay controls to volumetric 3D buttons and perspective-tilting D-pad matching `STORM NES` (hotkeys untouched); fixed portrait utility strip width calculation.
- UI/UX, tooltips, and settings sync unification: upgraded Android hint triggers to `StormModalDialog` and Windows tooltips to `StormTooltipHelper`, unified safe system bar insets, 0-200% volume range, theme tokens, and setting synchronization. Added async inSampleSize 16 MB LruCache loading for bezels and 3D skins, pause menu hints, and MinimizeToTrayOnClose parity.
- Full 12-locale i18n and terminology cleanup: closed missing keys across Android XML and Windows C#, verified format placeholders, and enforced canonical Russian bezel plural forms (`безели`) with zero legacy occurrences.
- Platform hardware, overlays, and hotkeys bar: audited platform-specific features, removed foreign-console controls, and unified hotkeys bar layout, hit feedback, and active toggle indicators.
- 3D skins and bezels (Portrait / Landscape): regenerated alpha-clean textures and synchronized cutout manifests and `touchRegions` across Android and Windows with cached decoding and 9-slice scaling.

## Español (ES)
- Unificación de UI/UX, sugerencias (`StormModalDialog` / `StormTooltipHelper`), márgenes seguros del sistema, tokens visuales y sincronización de ajustes en Android y Windows.
- Localización completa en 12 idiomas: claves faltantes completadas en Android XML y Windows C#, marcadores de posición verificados y terminología unificada.
- Funciones de plataforma, superposiciones táctiles y barra de accesos rápidos unificadas; pieles 3D y biseles (vertical y horizontal) regenerados con recortes alfa precisos y `touchRegions` sincronizados.

## Français (FR)
- Unification UI/UX, info-bulles (`StormModalDialog` / `StormTooltipHelper`), marges système, jetons visuels et synchronisation des réglages sur Android et Windows.
- Localisation complète en 12 langues : clés manquantes complétées dans Android XML et Windows C#, variables de format vérifiées et terminologie harmonisée.
- Fonctions matérielles, superpositions tactiles et barre de raccourcis unifiées ; habillages 3D et bordures (portrait / paysage) régénérés avec découpes alpha précises et `touchRegions` synchronisées.

## Deutsch (DE)
- Vereinheitlichung von UI/UX, Hinweisen (`StormModalDialog` / `StormTooltipHelper`), Systemleisten-Abständen, Design-Tokens und Einstellungssynchronisation auf Android und Windows.
- Vollständige Lokalisierung in 12 Sprachen: fehlende Schlüssel in Android XML und Windows C# ergänzt, Platzhalter geprüft und Terminologie vereinheitlicht.
- Plattformfunktionen, Touch-Overlays und Hotkey-Leiste vereinheitlicht; 3D-Skins und Rahmen (Hoch-/Querformat) mit sauberen Alpha-Ausschnitten und synchronisierten `touchRegions` aktualisiert.

## Italiano (IT)
- Unificazione UI/UX, suggerimenti (`StormModalDialog` / `StormTooltipHelper`), margini di sistema, token visivi e sincronizzazione delle impostazioni su Android e Windows.
- Localizzazione completa in 12 lingue: chiavi mancanti completate in Android XML e Windows C#, segnaposto verificati e terminologia unificata.
- Funzioni hardware, overlay touch e barra dei tasti rapidi unificate; skin 3D e cornici (verticale / orizzontale) rigenerate con ritagli alfa precisi e `touchRegions` sincronizzate.

## Português (PT-BR)
- Unificação de UI/UX, dicas (`StormModalDialog` / `StormTooltipHelper`), áreas seguras do sistema, tokens visuais e sincronização de ajustes no Android e Windows.
- Localização completa em 12 idiomas: chaves ausentes preenchidas no Android XML e Windows C#, placeholders validados e terminologia padronizada.
- Recursos de plataforma, sobreposições e barra de atalhos unificados; skins 3D e molduras (retrato / paisagem) regeneradas com recortes alfa precisos e `touchRegions` sincronizados.

## Bahasa Indonesia (ID)
- Penyatuan UI/UX, petunjuk (`StormModalDialog` / `StormTooltipHelper`), batas aman sistem, token visual, dan sinkronisasi pengaturan di Android dan Windows.
- Lokalisasi lengkap 12 bahasa: kunci yang hilang di Android XML dan Windows C# telah dilengkapi, placeholder diverifikasi, dan terminologi diseragamkan.
- Fitur platform, overlay sentuh, dan bilah pintasan diseragamkan; skin 3D dan bezel (potret / lanskap) diperbarui dengan potongan alfa presisi dan `touchRegions` tersinkronisasi.

## 日本語 (JA)
- UI/UX、ヒント (`StormModalDialog` / `StormTooltipHelper`)、システムバー余白、デザイントークン、設定同期を Android と Windows で統一しました。
- 12 言語ローカライズ完了: Android XML と Windows C# の不足キーを補完し、プレースホルダーと用語を検証しました。
- プラットフォーム機能、タッチオーバーレイ、ホットキーバーを統一し、縦・横両対応の 3D スキンとベゼルのアルファ切り抜きおよび `touchRegions` を同期しました。

## 한국어 (KO)
- Android 및 Windows 전반의 UI/UX, 툴팁(`StormModalDialog` / `StormTooltipHelper`), 시스템 여백, 디자인 토큰 및 설정 동기화를 통일했습니다.
- 12개 언어 현지화 완료: Android XML 및 Windows C# 누락 키를 보완하고 서식 지정자와 용어를 검증했습니다.
- 플랫폼 기능, 터치 오버레이 및 단축키 바를 통일했으며 세로/가로 3D 스킨과 베젤의 알파 컷아웃 및 `touchRegions`를 동기화했습니다.

## 简体中文 (ZH-Hans)
- 统一了 Android 与 Windows 的 UI/UX、提示框（`StormModalDialog` / `StormTooltipHelper`）、系统安全边距、设计令牌及设置同步。
- 完成 12 种语言本地化：补齐 Android XML 与 Windows C# 缺失键值，校验占位符并统一术语。
- 统一平台功能、触控覆盖层与快捷键栏，并重新生成和同步竖屏/横屏 3D 皮肤与边框的透明镂空及 `touchRegions`。

## हिन्दी (HI)
- Android और Windows पर UI/UX, टूलटिप्स (`StormModalDialog` / `StormTooltipHelper`), सिस्टम सेफ इनसेट, डिज़ाइन टोकन और सेटिंग सिंक को एकरूप किया गया।
- 12 भाषाओं का पूर्ण स्थानीयकरण: Android XML और Windows C# में छूटी हुई कुंजियां जोड़ी गईं, प्लेसहोल्डर और शब्दावली सत्यापित की गईं।
- प्लेटफॉर्म फीचर्स, टच ओवरले और हॉटकी बार को एकसमान बनाया गया तथा पोर्ट्रेट/लैंडस्केप 3D स्किन और बेज़ेल कटआउट व `touchRegions` को सिंक किया गया।

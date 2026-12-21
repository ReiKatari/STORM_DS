# STORM DS 9.8.6

## Русский (RU)
- Унифицирована терминология настроек и 12 локалей: убраны сокращения и лишние пометки (`Вкл.` -> `Включено`, удалено слово `сейчас` и `(ТИТ)`), сохранены точные благодарности `rafaelvcaetano` (melonDS Android) и `SapphireRhodonite` (WatermelonDS).
- Все диалоги переведены на единую темную тему `WatermelonAlertDialog` и обертку `StormModalDialog` с гарантированным закрытием по Back/ESC.
- Заменены горизонтальные ленты элементов на адаптивные `FlowRow` и `WrapPanel`, добавлено ограничение переполнения текста в компактных строках.
- Улучшена геометрия наэкранного управления (`bezelInvariantRail`, переименование смещений рамки, детерминированный тест перекрытий `OverlayHotkeyGeometryTest`).
- Оптимизация сборки и горячих путей: выравнивание страниц 16 КБ (`max-page-size=16384`) для Android, флаги MSVC Release (`/O2 /Oi /Ot /Gy /OPT:REF /OPT:ICF /MP2`), lock-free SPSC кольцевой буфер микрофона без мьютекса и `tanh` в `onAudioReady`, кэширование коэффициентов `StormAudioStereoPanorama`, SIMD diff/XOR для перемотки (`RewindManager`), стабильные ключи `LazyColumn`.

## English (EN)
- Unified settings nomenclature across 12 locales (removed RU abbreviations and clutter while preserving `rafaelvcaetano` melonDS Android and `SapphireRhodonite` WatermelonDS credits).
- Unified all dialogs with `R.style.WatermelonAlertDialog` and `StormModalDialog` wrapper with guaranteed Back/ESC dismissal.
- Replaced non-exempt horizontal scroll control strips with adaptive `FlowRow` and `WrapPanel` layouts and constrained multi-`Text` rows with ellipsis.
- Hardened touch overlay geometry (`bezelInvariantRail`, renamed rail-width variables, deterministic `OverlayHotkeyGeometryTest`).
- Build and hot-path optimizations: Android 16 KB page alignment (`max-page-size=16384`), Windows MSVC Release flags (`/O2 /Oi /Ot /Gy /OPT:REF /OPT:ICF /MP2`), lock-free SPSC mic ring buffer with fast rational soft-knee limiter (zero mutex/tanh in `onAudioReady`), cached `StormAudioStereoPanorama` filter coefficients, SIMD rewind diff/XOR (`RewindManager`), and stable `LazyColumn` keys.

## Español (ES)
- STORM DS 9.8.6: terminologia unificada en 12 idiomas, dialogos unificados `WatermelonAlertDialog`/`StormModalDialog`, sustitucion de desplazamientos horizontales por `FlowRow`/`WrapPanel`, prueba de geometria tactil, alineacion de pagina Android 16 KB, flags MSVC Release, bufer de microfono SPSC sin bloqueos, cache de coeficientes DSP estereo y SIMD diff/XOR en rebobinado.

## Français (FR)
- STORM DS 9.8.6: nomenclature unifiee en 12 langues, boites de dialogue unifiees `WatermelonAlertDialog`/`StormModalDialog`, remplacement des defilements horizontaux par `FlowRow`/`WrapPanel`, test de geometrie tactile, alignement 16 Ko Android, flags MSVC Release, tampon micro SPSC sans verrou, coefficients DSP stereo mis en cache et SIMD diff/XOR pour le rembobinage.

## Deutsch (DE)
- STORM DS 9.8.6: vereinheitlichte Benennung in 12 Sprachen, einheitliche Dialoge `WatermelonAlertDialog`/`StormModalDialog`, `FlowRow`/`WrapPanel` statt horizontaler Scroll-Leisten, Overlay-Geometrietest, 16-KB-Seitenausrichtung unter Android, MSVC-Release-Flags, sperrfreier SPSC-Mikrofonpuffer, gecachte Stereo-DSP-Koeffizienten und SIMD-Diff/XOR beim Zuruckspulen.

## Italiano (IT)
- STORM DS 9.8.6: terminologia unificata in 12 lingue, finestre di dialogo `WatermelonAlertDialog`/`StormModalDialog`, `FlowRow`/`WrapPanel` al posto dello scorrimento orizzontale, test geometria overlay, allineamento pagine Android 16 KB, flag MSVC Release, buffer microfono SPSC lock-free, coefficienti DSP stereo in cache e SIMD diff/XOR per il riavvolgimento.

## Português (PT-BR)
- STORM DS 9.8.6: nomenclatura unificada em 12 idiomas, dialogos unificados `WatermelonAlertDialog`/`StormModalDialog`, `FlowRow`/`WrapPanel` no lugar de rolagem horizontal, teste de geometria do overlay, alinhamento de pagina 16 KB no Android, flags MSVC Release, buffer de microfone SPSC sem lock, cache de coeficientes DSP estereo e SIMD diff/XOR no retrocesso.

## Bahasa Indonesia (ID)
- STORM DS 9.8.6: penamaan pengaturan terpadu di 12 bahasa, dialog terpadu `WatermelonAlertDialog`/`StormModalDialog`, `FlowRow`/`WrapPanel` menggantikan gulir horizontal, uji geometri overlay, penyelarasan halaman 16 KB Android, flag MSVC Release, buffer mikrofon SPSC lock-free, cache koefisien DSP stereo, dan SIMD diff/XOR untuk rewind.

## 日本語 (JA)
- STORM DS 9.8.6: 12言語の設定用語を統一し、`WatermelonAlertDialog`/`StormModalDialog`によるダイアログ統一、横スクロールの`FlowRow`/`WrapPanel`化、オーバーレイ配置テスト追加、Android 16KBページ整列、MSVC Release最適化フラグ、ロックフリーSPSCマイクバッファ、ステレオDSP係数キャッシュ、巻き戻しSIMD diff/XORを実装しました。

## 한국어 (KO)
- STORM DS 9.8.6: 12개 언어 설정 용어를 통일하고, `WatermelonAlertDialog`/`StormModalDialog`로 대화상자를 통합하며, 가로 스크롤을 `FlowRow`/`WrapPanel`로 교체, 오버레이 배치 테스트 추가, Android 16KB 페이지 정렬, MSVC Release 최적화 플래그, 락프리 SPSC 마이크 버퍼, 스테레오 DSP 계수 캐싱, 되감기 SIMD diff/XOR을 적용했습니다.

## 简体中文 (ZH-Hans)
- STORM DS 9.8.6: 统一12种语言设置术语，使用 `WatermelonAlertDialog`/`StormModalDialog` 统一弹窗，以 `FlowRow`/`WrapPanel` 替代横向滚动条，新增触控布局几何测试，启用 Android 16KB 页对齐与 MSVC Release 优化参数，实装无锁 SPSC 麦克风缓冲、立体声 DSP 系数缓存和回溯 SIMD diff/XOR。

## हिन्दी (HI)
- STORM DS 9.8.6: 12 भाषाओं में सेटिंग्स शब्दावली को एकीकृत किया गया, `WatermelonAlertDialog`/`StormModalDialog` के साथ डायलॉग एकरूप किए गए, क्षैतिज स्क्रॉल को `FlowRow`/`WrapPanel` से बदला गया, ओवरले ज्यामिति परीक्षण जोड़ा गया, Android 16KB पेज संरेखण, MSVC Release फ़्लैग, लॉक-फ्री SPSC माइक बफर, कैश्ड स्टीरियो DSP गुणांक और रिवाइंड SIMD diff/XOR लागू किए गए।

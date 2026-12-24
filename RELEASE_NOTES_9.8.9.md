# STORM DS 9.8.9

## Русский (RU)
- Унификация фильтров и локализации (12 языков): оставлен фильтр «Все игры», заменены все старые подписи на «Все платформы» и «Все моды» (Android XML и Windows C#), сохранены канонические формы «безели / безелей / безелям / безелями / безелях» (0 остатков).
- Оверлеи, горячие клавиши и политика турбо: выровнены кластеры 2x2 с зазором не менее 12 dp над плечевыми кнопками, унифицирован жирный шрифт SpaceGrotesk, ненативные турбо-кнопки отключены с миграцией layoutVersion (сохранены только в NES, GBCA и GRAFX). Внедрен вертикальный стек экранов по умолчанию в альбомном режиме с однократной миграцией, объемная 3D-крестовина с наклоном Camera+Matrix, обновлены 3D-скины dsi_enhanced без лишнего 3-го экрана и заменен glFinish на glFlush.
- Форматы, дедупликация оптических дисков и производительность: проверена поддержка форматов и парсинг .cue/.gdi/.ccd/.mds/.m3u без дубликатов треков, изолировано обновление FPS на уровне листа, проверены 3D-скины и безели на полной скорости.

## English (EN)
- Unified filters and 12-locale i18n: kept "All Games", replaced legacy labels with "All Platforms" and "All Mods" across Android XML and Windows C#, and enforced canonical Russian bezel plurals.
- Overlays, hotkeys, and turbo policy: aligned 2x2 landscape hotkey clusters with >=12 dp clearance above shoulder controls, unified bold SpaceGrotesk fonts, and removed non-native turbo buttons with layoutVersion migration (kept only on NES, GBCA, and GRAFX). Switched landscape default to vertical stacked screens with one-time migration, upgraded volumetric 3D D-pad with Camera+Matrix tilt, regenerated clean 2-screen dsi_enhanced 3D skins, and replaced glFinish with glFlush.
- Formats, optical disc dedup, and performance: verified platform format sets and .cue/.gdi/.ccd/.mds/.m3u manifest dedup with zero duplicate tracks, leaf-isolated FPS updates, and full-speed 3D skin and bezel rendering.

## Español (ES)
- Filtros unificados («Todos los juegos», «Todas las plataformas», «Todos los mods») en 12 idiomas, accesos rápidos 2x2 alineados, política de turbo depurada, deduplicación de discos ópticos y rendimiento completo.

## Français (FR)
- Filtres unifiés (« Tous les jeux », « Toutes les plateformes », « Tous les mods ») en 12 langues, raccourcis 2x2 alignés, politique turbo nettoyée, déduplication des disques optiques et fluidité maximale.

## Deutsch (DE)
- Einheitliche Filter («Alle Spiele», «Alle Plattformen», «Alle Mods») in 12 Sprachen, saubere 2x2-Hotkey-Cluster, bereinigte Turbo-Standardwerte, optische Datenträger-Deduplizierung und volle Geschwindigkeit.

## Italiano (IT)
- Filtri unificati («Tutti i giochi», «Tutte le piattaforme», «Tutte le mod») in 12 lingue, cluster 2x2 di tasti rapidi allineati, policy turbo pulita, deduplicazione dei dischi ottici e piena velocità.

## Português (PT-BR)
- Filtros unificados («Todos os jogos», «Todas as plataformas», «Todos os mods») em 12 idiomas, clusters 2x2 de atalhos alinhados, política de turbo ajustada, deduplicação de discos ópticos e desempenho total.

## Bahasa Indonesia (ID)
- Filter terpadu («Semua Game», «Semua Platform», «Semua Mod») dalam 12 bahasa, kluster hotkey 2x2 sejajar, kebijakan turbo bersih, deduplikasi cakram optik, dan performa kecepatan penuh.

## 日本語 (JA)
- 12言語のフィルター表記を統一し、2x2ホットキー配置とフォントを整え、非ネイティブのターボ既定値を削除、光学ディスクの重複排除とフルスピード性能を検証しました。

## 한국어 (KO)
- 12개 언어 필터 라벨을 통일하고 2x2 단축키 클러스터와 굵은 글꼴을 정렬했으며, 비기본 터보 버튼 정리, 광학 디스크 중복 제거 및 풀스피드 성능을 검증했습니다.

## 简体中文 (ZH-Hans)
- 统一12种语言筛选标签，对齐2x2快捷键分组与粗体字体，移除非原生连发默认按钮，完善光盘清单去重并验证全速性能。

## हिन्दी (HI)
- 12 भाषाओं में फिल्टर लेबल एकसमान किए गए, 2x2 हॉटकी क्लस्टर और बोल्ड फ़ॉन्ट संरेखित किए गए, गैर-नेटिव टर्बो बटन हटाए गए, ऑप्टिकल डिस्क डिडुप्लिकेशन और फुल-स्पीड प्रदर्शन सत्यापित किया गया।

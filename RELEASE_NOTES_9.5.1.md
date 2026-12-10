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

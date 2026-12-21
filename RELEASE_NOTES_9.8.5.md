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

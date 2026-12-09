# Chinese Study

A private, offline Mandarin Chinese dictionary and flashcard app for Android. It replaces SuperChinese for my own use.

- **No internet permission**, no accounts, no ads, no analytics, no crash reporting. `allowBackup=false` and data extraction rules keep progress off Google backup.
- All content is bundled in the APK.

## Features

- **Dictionary search** over CC-CEDICT (about 125,000 entries) by characters, by pinyin with tone numbers (`ni3hao3`), tone marks (`nǐhǎo`) or no tones (`nihao`), and by English. Results show tone-coloured pinyin and HSK levels. A 简/繁 toggle switches simplified and traditional characters everywhere.
- **Word pages**: tone-coloured pinyin and characters, all meanings, other readings, animated stroke order (tap to replay), example sentences from Tatoeba, and other HSK words that use the character.
- **Study by HSK level**: HSK 2.0 levels 1–6 and HSK 3.0 levels 1–6 and 7–9. Spaced repetition with FSRS-4.5 (default parameters, 90% target retention). New words start as recognition cards (characters → pinyin and meaning); once you answer Good, a recall card (English → characters) follows the next day. The new-words-per-day limit is a setting.
- **Tone practice**: hear a syllable and pick its tone, or hear a two-syllable word and pick the tone pair. Words affected by tone sandhi (一, 不, 3+3) are left out.
- **Audio** is built in: native-speaker recordings of 1,707 toned syllables and about 8,600 HSK words. Words without their own recording play their syllables in sequence, with the 3+3, 不 and 一 tone changes applied. This works offline on any phone, including GrapheneOS, whose speech service has no Mandarin voice. Example sentences use the phone's `TextToSpeech` engine if it has a zh-CN voice, and are otherwise pieced together from the word recordings.
- **Personal lists** and a **Starred** list. Any list or HSK level can be studied.
- **Progress**: learned and known words per level (known = stability of three weeks or more), today's reviews, a 7-day strip and a streak.
- **Export**: CSV export of any list or level, and **Send to AnkiDroid**, which adds notes (note type and deck "Chinese Study", recognition and recall templates) through AnkiDroid's public content provider. The `com.ichi2.anki.permission.READ_WRITE_DATABASE` permission is requested only when you first use it. Words already in the deck are skipped.
- **Backup**: JSON export and import of all progress, lists and settings.
- Material 3 with dynamic colour. Characters are drawn with the system Noto CJK fonts, with the text locale set to zh-CN or zh-TW so Android picks Chinese rather than Japanese glyph forms. Sans or serif is a setting.

## Building

Needs JDK 21 and the Android SDK (compileSdk 37.2). The dictionary database and audio files are generated, not checked in:

```bash
tools/download.sh                 # fetches the sources into data-src/ (git-ignored)
python3 -I tools/build_assets.py  # writes app/src/main/assets/chinese.db (about 41 MB) and assets/audio/ (about 44 MB)
JAVA_HOME=~/.local/jdk-21 ./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

The release build is signed with the debug key so it can be sideloaded.

Check the permissions with `aapt2 dump permissions app/build/outputs/apk/release/app-release.apk`. The only one requested is AnkiDroid's, plus the `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` that AndroidX adds for itself.

## Data sources and licences

The app's code is under the MIT License (see `LICENSE`). **The bundled data keeps its own licences:**

| Data | Source | Licence |
|---|---|---|
| Dictionary | [CC-CEDICT](https://www.mdbg.net/chinese/dictionary?page=cc-cedict), MDBG and contributors, based on CEDICT © 1997, 1998 Paul Andrew Denisowski | [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). The generated database is a converted copy and is shared under the same licence. |
| HSK 2.0 and 3.0 word lists | [Complete HSK Vocabulary](https://github.com/drkameleon/complete-hsk-vocabulary) © 2026 Yanis Zafirópulos, commit `7ac65bf` | MIT. Only words and levels are used; meanings come from CC-CEDICT. The "newest" (2025 revision) lists in that repository are not used. |
| Example sentences | [Tatoeba](https://tatoeba.org) Mandarin–English pairs, 30 characters or fewer | [CC BY 2.0 FR](https://creativecommons.org/licenses/by/2.0/fr/) |
| Audio | [audio-cmn](https://github.com/hugolpz/audio-cmn) by Hugo Lopez, commit `f759a0f`: syllables read by Chen Wang, HSK words read by Yue Tan (Shtooka cmn-caen-tan). The 24 kbps MP3s are bundled unchanged; word files are renamed to hex code points because Android build tools drop non-ASCII asset names. | CC BY-SA |
| Stroke order | [Make Me a Hanzi](https://github.com/skishore/makemeahanzi) `graphics.txt`, commit `bddc96d`, derived from Arphic PL KaitiM GB and Arphic PL UKai | Arphic Public License, included at `app/src/main/assets/licenses/ARPHICPL.TXT` and shown in the app. Modified by `tools/build_assets.py`: only characters used in HSK words are kept, and each entry is stored as zlib-compressed JSON. The `strokes_notice` row in the database's `meta` table records this. |

The About screen in the app lists the same attributions.

## Layout

- `tools/download.sh`, `tools/build_assets.py`: fetch sources and build the SQLite asset (tables `entries`, `defs_fts` (FTS4), `hsk`, `sentences`, `strokes`, `audio`, `meta`) plus the audio assets.
- `Dict.kt`: read-only database access and search. `Pinyin.kt`: tone marks, colours and pinyin query parsing.
- `Model.kt`: progress data, FSRS scheduler and JSON backup format. `Store.kt`: state, decks and sessions, saved to `progress.json` in app storage.
- `Speech.kt`: recordings playback, with text-to-speech for sentences when available. `Export.kt`: CSV and AnkiDroid.
- Screens: `HomeScreen.kt` (Search, Study, Tones, Lists, More tabs), `WordScreen.kt` (word page and stroke animation), `StudyScreen.kt` (deck page and flashcards), `ToneScreen.kt`, `AboutScreen.kt`.

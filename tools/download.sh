#!/usr/bin/env bash
# Downloads the freely licensed data sources into data-src/ (git-ignored).
# Run from the repository root:  tools/download.sh
# Then build the bundled assets:   python3 -I tools/build_assets.py
set -euo pipefail
cd "$(dirname "$0")/.."

HSK_COMMIT=7ac65bf1a6387d35f1ade478906172a19311c7f9      # drkameleon/complete-hsk-vocabulary (MIT)
HANZI_COMMIT=bddc96d41bef78427ed0e034e9f7e31d71fd1b92    # skishore/makemeahanzi (graphics.txt: Arphic Public License)

mkdir -p data-src/cedict data-src/hsk data-src/hanzi data-src/tatoeba

# CC-CEDICT, CC BY-SA 4.0, https://www.mdbg.net/chinese/dictionary?page=cedict
curl -fSL -o data-src/cedict/cedict.txt.gz \
  https://www.mdbg.net/chinese/export/cedict/cedict_1_0_ts_utf-8_mdbg.txt.gz

# Complete HSK Vocabulary (HSK 2.0 levels 1-6 and HSK 3.0 levels 1-7/9), MIT
curl -fSL -o data-src/hsk/complete.json \
  "https://raw.githubusercontent.com/drkameleon/complete-hsk-vocabulary/$HSK_COMMIT/complete.json"
curl -fSL -o data-src/hsk/LICENSE \
  "https://raw.githubusercontent.com/drkameleon/complete-hsk-vocabulary/$HSK_COMMIT/LICENSE"

# Make Me a Hanzi stroke data (graphics.txt) and its licence texts
curl -fSL -o data-src/hanzi/graphics.txt \
  "https://raw.githubusercontent.com/skishore/makemeahanzi/$HANZI_COMMIT/graphics.txt"
curl -fSL -o data-src/hanzi/COPYING \
  "https://raw.githubusercontent.com/skishore/makemeahanzi/$HANZI_COMMIT/COPYING"
curl -fSL -o data-src/hanzi/ARPHICPL.TXT \
  "https://raw.githubusercontent.com/skishore/makemeahanzi/$HANZI_COMMIT/APL/english/ARPHICPL.TXT"

# Tatoeba example sentences, CC BY 2.0 FR, https://tatoeba.org/en/downloads
for f in cmn/cmn_sentences.tsv.bz2 cmn/cmn-eng_links.tsv.bz2 eng/eng_sentences.tsv.bz2; do
  curl -fSL -o "data-src/tatoeba/$(basename "$f")" "https://downloads.tatoeba.org/exports/per_language/$f"
done

echo "Downloaded. Now run: python3 -I tools/build_assets.py"

#!/usr/bin/env python3
"""Builds app/src/main/assets/chinese.db from the sources fetched by tools/download.sh.

Run from the repository root:  python3 -I tools/build_assets.py

Tables:
  entries     CC-CEDICT, one row per entry, with search keys and HSK levels
  defs_fts    FTS4 index over entries.defs for English search
  hsk         HSK 2.0 (sys=2, levels 1-6) and HSK 3.0 (sys=3, levels 1-6, 7 = "7-9") word lists
  sentences   Tatoeba Mandarin sentences with one English translation each
  strokes     Make Me a Hanzi stroke outlines and medians (zlib-compressed JSON) for every character used in an HSK word
  audio       names of bundled recordings ("s:zhong1" syllables, "w:中国" words), copied to assets/audio/ (word files named by hex code points)
  meta        build date and source versions
"""
import bz2
import gzip
import json
import os
import re
import shutil
import sqlite3
import sys
import zlib
from datetime import date

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "data-src")
OUT_DIR = os.path.join(ROOT, "app", "src", "main", "assets")
OUT = os.path.join(OUT_DIR, "chinese.db")

CEDICT_LINE = re.compile(r"^(\S+) (\S+) \[([^\]]*)\] /(.*)/\s*$")


def norm_py(p):
    """CEDICT pinyin -> (toneless key, toned key). 'Zhong1 guo2' -> ('zhongguo', 'zhong1guo2')."""
    p = p.lower().replace("u:", "v").replace("ü", "v")
    toned = re.sub(r"[^a-z0-9]", "", p)
    return re.sub(r"[0-9]", "", toned), toned


def same_py(a, b):
    return norm_py(a)[1].replace("5", "") == norm_py(b)[1].replace("5", "")


DEMOTE = re.compile(r"^(old variant|variant of|archaic variant|surname|used in|see |\(archaic\)|\(old\)|japanese variant|erhua variant)", re.I)


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    if os.path.exists(OUT):
        os.remove(OUT)
    db = sqlite3.connect(OUT)
    db.executescript(
        """
        PRAGMA page_size = 4096;
        CREATE TABLE android_metadata (locale TEXT);
        INSERT INTO android_metadata VALUES ('en_US');
        CREATE TABLE meta (k TEXT PRIMARY KEY, v TEXT);
        CREATE TABLE entries (
            id INTEGER PRIMARY KEY, simp TEXT NOT NULL, trad TEXT NOT NULL, pinyin TEXT NOT NULL,
            defs TEXT NOT NULL, pykey TEXT NOT NULL, pytone TEXT NOT NULL,
            hsk2 INTEGER NOT NULL DEFAULT 0, hsk3 INTEGER NOT NULL DEFAULT 0, rank INTEGER NOT NULL);
        CREATE TABLE hsk (sys INTEGER NOT NULL, level INTEGER NOT NULL, ord INTEGER NOT NULL,
            simp TEXT NOT NULL, pinyin TEXT NOT NULL, PRIMARY KEY (sys, level, simp, pinyin)) WITHOUT ROWID;
        CREATE TABLE sentences (id INTEGER PRIMARY KEY, cmn TEXT NOT NULL, simp TEXT NOT NULL, eng TEXT NOT NULL);
        CREATE TABLE audio (name TEXT PRIMARY KEY) WITHOUT ROWID;
        CREATE TABLE strokes (cp INTEGER PRIMARY KEY, data BLOB NOT NULL);  -- cp = Unicode code point
        """
    )

    # ---------- CC-CEDICT ----------
    cedict_date = ""
    entries = []
    with gzip.open(os.path.join(SRC, "cedict", "cedict.txt.gz"), "rt", encoding="utf-8") as f:
        for line in f:
            if line.startswith("#! date="):
                cedict_date = line.strip()[8:]
            if line.startswith("#"):
                continue
            m = CEDICT_LINE.match(line)
            if not m:
                continue
            trad, simp, py, defs = m.groups()
            defs = [d for d in defs.split("/") if d]
            entries.append([simp, trad, py, defs])
    print("CC-CEDICT entries:", len(entries))

    by_simp = {}
    for i, e in enumerate(entries):
        by_simp.setdefault(e[0], []).append(i)

    # Traditional -> simplified character map, for normalising Tatoeba sentences.
    t2s = {}
    for simp, trad, _, _ in entries:
        if len(simp) == 1 and len(trad) == 1 and simp != trad:
            t2s.setdefault(trad, simp)

    # ---------- HSK lists ----------
    hsk = json.load(open(os.path.join(SRC, "hsk", "complete.json"), encoding="utf-8"))
    hsk2 = {}  # entry index -> lowest level
    hsk3 = {}
    freq = {}
    hsk_rows = []
    missing = 0
    synthetic = []
    for w in hsk:
        simp = w["simplified"]
        levels = [(2 if l.startswith("old-") else 3, int(l.split("-")[1])) for l in w["level"]
                  if l.startswith("old-") or l.startswith("new-")]
        if not levels:
            continue
        form = w["forms"][0]
        num = form["transcriptions"]["numeric"]
        cands = [i for i in by_simp.get(simp, []) if same_py(entries[i][2], num)]
        if not cands:
            cands = by_simp.get(simp, [])[:1]
        if not cands:
            missing += 1
            entries.append([simp, form["traditional"], num, form["meanings"] or ["?"]])
            idx = len(entries) - 1
            by_simp.setdefault(simp, []).append(idx)
            synthetic.append(simp)
            cands = [idx]
        # Prefer the lower-case (common noun) reading when CEDICT has both cases.
        pinyin = sorted((entries[i][2] for i in cands), key=lambda p: (p != p.lower(), p))[0]
        same = [i for i in by_simp[simp] if entries[i][2] == pinyin]
        for i in same:
            freq[i] = min(freq.get(i, 10**9), w.get("frequency") or 10**6)
        for sys_, lvl in levels:
            target = hsk2 if sys_ == 2 else hsk3
            for i in same:
                target[i] = min(target.get(i, 99), lvl)
            hsk_rows.append((sys_, lvl, w.get("frequency") or 10**6, simp, pinyin))
    print("HSK rows:", len(hsk_rows), "words missing from CC-CEDICT (added from HSK list):", missing, synthetic[:20])

    rows = []
    for i, (simp, trad, py, defs) in enumerate(entries):
        k, t = norm_py(py)
        if i in freq:
            rank = freq[i]
        else:
            rank = 100000 + 1000 * len(simp) + (300000 if DEMOTE.match(defs[0]) else 0) + (50000 if py[:1].isupper() else 0)
        rows.append((i + 1, simp, trad, py, "\n".join(defs), k, t, hsk2.get(i, 0), hsk3.get(i, 0), rank))
    db.executemany("INSERT INTO entries VALUES (?,?,?,?,?,?,?,?,?,?)", rows)
    db.executemany("INSERT OR IGNORE INTO hsk VALUES (?,?,?,?,?)", hsk_rows)
    db.executescript(
        """
        CREATE INDEX entries_simp ON entries(simp);
        CREATE INDEX entries_trad ON entries(trad);
        CREATE INDEX entries_pykey ON entries(pykey);
        CREATE INDEX entries_pytone ON entries(pytone);
        CREATE VIRTUAL TABLE defs_fts USING fts4(content="entries", defs, tokenize=porter);
        INSERT INTO defs_fts(defs_fts) VALUES ('rebuild');
        INSERT INTO defs_fts(defs_fts) VALUES ('optimize');
        """
    )

    # ---------- Tatoeba ----------
    cmn = {}
    with bz2.open(os.path.join(SRC, "tatoeba", "cmn_sentences.tsv.bz2"), "rt", encoding="utf-8") as f:
        for line in f:
            p = line.rstrip("\n").split("\t")
            if len(p) >= 3 and len(p[2]) <= 30:
                cmn[int(p[0])] = p[2]
    links = {}
    with bz2.open(os.path.join(SRC, "tatoeba", "cmn-eng_links.tsv.bz2"), "rt", encoding="utf-8") as f:
        for line in f:
            p = line.rstrip("\n").split("\t")
            if len(p) >= 2 and int(p[0]) in cmn:
                links.setdefault(int(p[0]), []).append(int(p[1]))
    wanted = {e for v in links.values() for e in v}
    eng = {}
    with bz2.open(os.path.join(SRC, "tatoeba", "eng_sentences.tsv.bz2"), "rt", encoding="utf-8") as f:
        for line in f:
            p = line.rstrip("\n").split("\t")
            if len(p) >= 3 and int(p[0]) in wanted:
                eng[int(p[0])] = p[2]
    sents = []
    seen = set()
    for cid, text in cmn.items():
        trans = [eng[e] for e in links.get(cid, []) if e in eng]
        if not trans:
            continue
        simp = "".join(t2s.get(c, c) for c in text)
        if simp in seen:
            continue
        seen.add(simp)
        sents.append((cid, text, simp, min(trans, key=len)))
    db.executemany("INSERT INTO sentences VALUES (?,?,?,?)", sents)
    print("Tatoeba sentence pairs:", len(sents))

    # ---------- Make Me a Hanzi ----------
    chars = set()
    for _, _, _, simp, pinyin in hsk_rows:
        chars.update(simp)
        for i in by_simp[simp]:
            if entries[i][2] == pinyin:
                chars.update(entries[i][1])
    strokes = []
    with open(os.path.join(SRC, "hanzi", "graphics.txt"), encoding="utf-8") as f:
        for line in f:
            d = json.loads(line)
            if d["character"] in chars:
                payload = json.dumps({"s": d["strokes"], "m": d["medians"]}, ensure_ascii=False, separators=(",", ":"))
                strokes.append((ord(d["character"]), zlib.compress(payload.encode("utf-8"), 9)))
    db.executemany("INSERT INTO strokes VALUES (?,?)", strokes)
    print("Stroke data characters:", len(strokes), "of", len(chars))

    # ---------- audio-cmn recordings ----------
    audio_src = os.path.join(SRC, "audio", "24k-abr")
    audio_out = os.path.join(OUT_DIR, "audio")
    shutil.rmtree(audio_out, ignore_errors=True)
    names = []
    for sub, prefix in (("syllabs", "s"), ("hsk", "w")):
        os.makedirs(os.path.join(audio_out, prefix))
        for fn in sorted(os.listdir(os.path.join(audio_src, sub))):
            if not (fn.startswith("cmn-") and fn.endswith(".mp3")):
                continue
            name = fn[4:-4]
            if prefix == "s" and not re.fullmatch(r"[a-z]+[1-5]", name):
                continue
            # Android build tools drop asset files with non-ASCII names, so word files are named by code points: 中文 -> 4e2d-6587.mp3
            out_name = name if prefix == "s" else "-".join("%x" % ord(c) for c in name)
            shutil.copyfile(os.path.join(audio_src, sub, fn), os.path.join(audio_out, prefix, out_name + ".mp3"))
            names.append(prefix + ":" + name)
    db.executemany("INSERT OR IGNORE INTO audio VALUES (?)", [(n,) for n in names])
    print("Audio recordings:", len(names))

    # Valid pinyin syllables (toneless, ü written v), for segmenting pinyin search queries in the app.
    syl_count = {}
    for _, _, py, _ in entries:
        for syl in py.lower().replace("u:", "v").split():
            syl = re.sub(r"[0-9]", "", syl)
            if re.fullmatch(r"[a-z]+", syl):
                syl_count[syl] = syl_count.get(syl, 0) + 1
    syllables = sorted(k for k, v in syl_count.items()
                       if v >= 5 and len(k) <= 6 and k != "u" and re.search(r"[aeiouv]", k))
    print("Pinyin syllables:", len(syllables))

    meta = {
        "syllables": " ".join(syllables),
        "built": date.today().isoformat(),
        "cedict_date": cedict_date,
        "hsk_source": "drkameleon/complete-hsk-vocabulary",
        "strokes_notice": "Modified from Make Me a Hanzi graphics.txt (Arphic Public License) by tools/build_assets.py on "
        + date.today().isoformat()
        + ": kept only characters used in HSK words and re-encoded each line as zlib-compressed JSON {s: strokes, m: medians}.",
    }
    db.executemany("INSERT INTO meta VALUES (?,?)", meta.items())
    db.commit()
    db.execute("VACUUM")
    db.close()
    print("Wrote", OUT, os.path.getsize(OUT) // 1024, "KiB")


if __name__ == "__main__":
    sys.exit(main())

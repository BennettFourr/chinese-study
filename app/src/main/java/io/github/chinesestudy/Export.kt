package io.github.chinesestudy

import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat

object CsvExport {
    private fun cell(s: String) = if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    fun build(keys: List<String>): String = buildString {
        append('﻿') // BOM so spreadsheet apps detect UTF-8
        append("simplified,traditional,pinyin,pinyin_numbered,meaning,hsk2,hsk3\r\n")
        for (k in keys) {
            val w = Dict.word(k) ?: continue
            val row = listOf(w.simp, w.trad, Pinyin.marked(w.pinyin, spaced = true), w.pinyin, w.gloss(), w.hsk2.takeIf { it > 0 }?.toString() ?: "", w.hsk3.takeIf { it > 0 }?.toString() ?: "")
            append(row.joinToString(",") { cell(it) }).append("\r\n")
        }
    }
}

/**
 * Adds notes to AnkiDroid through its public content provider (FlashCardsContract).
 * Uses the "Chinese Study" note type and deck, creating them on first use.
 */
object Anki {
    const val PACKAGE = "com.ichi2.anki"
    const val PERMISSION = "com.ichi2.anki.permission.READ_WRITE_DATABASE"
    private const val AUTHORITY = "com.ichi2.anki.flashcards"
    private val NOTES = Uri.parse("content://$AUTHORITY/notes")
    private val MODELS = Uri.parse("content://$AUTHORITY/models")
    private val DECKS = Uri.parse("content://$AUTHORITY/decks")
    private const val MODEL_NAME = "Chinese Study"
    private const val DECK_NAME = "Chinese Study"
    private val FIELDS = listOf("Hanzi", "Traditional", "Pinyin", "Meaning", "HSK")
    private const val SEP = "\u001f"

    fun installed(ctx: Context) = ctx.packageManager.resolveContentProvider(AUTHORITY, 0) != null
    fun hasPermission(ctx: Context) = ContextCompat.checkSelfPermission(ctx, PERMISSION) == PackageManager.PERMISSION_GRANTED

    private const val CSS = ".card { font-family: sans-serif; font-size: 22px; text-align: center; } .hanzi { font-size: 56px; } .pinyin { font-size: 24px; color: #888; }"
    private const val Q1 = "<div class=hanzi lang=zh-CN>{{Hanzi}}</div>"
    private const val A1 = "{{FrontSide}}<hr id=answer><div class=pinyin>{{Pinyin}}</div><div>{{Meaning}}</div>"
    private const val Q2 = "<div>{{Meaning}}</div>"
    private const val A2 = "{{FrontSide}}<hr id=answer><div class=hanzi lang=zh-CN>{{Hanzi}}</div><div class=pinyin>{{Pinyin}}</div>"

    private fun findModel(ctx: Context): Long? =
        ctx.contentResolver.query(MODELS, null, null, null, null)?.use { c ->
            val id = c.getColumnIndex("_id"); val name = c.getColumnIndex("name")
            while (c.moveToNext()) if (c.getString(name) == MODEL_NAME) return c.getLong(id)
            null
        }

    private fun findDeck(ctx: Context): Long? =
        ctx.contentResolver.query(DECKS, null, null, null, null)?.use { c ->
            val id = c.getColumnIndex("deck_id"); val name = c.getColumnIndex("deck_name")
            while (c.moveToNext()) if (c.getString(name) == DECK_NAME) return c.getLong(id)
            null
        }

    private fun createDeck(ctx: Context): Long =
        ctx.contentResolver.insert(DECKS, ContentValues().apply { put("deck_name", DECK_NAME) })!!.lastPathSegment!!.toLong()

    private fun createModel(ctx: Context, deckId: Long): Long {
        val cr = ctx.contentResolver
        val modelUri = cr.insert(MODELS, ContentValues().apply {
            put("name", MODEL_NAME)
            put("field_names", FIELDS.joinToString(SEP))
            put("num_cards", 2)
            put("css", CSS)
            put("deck_id", deckId)
            put("sort_field_index", 0)
        })!!
        val templates = listOf(Triple("Recognition", Q1, A1), Triple("Recall", Q2, A2))
        templates.forEachIndexed { i, (name, q, a) ->
            cr.update(Uri.withAppendedPath(Uri.withAppendedPath(modelUri, "templates"), i.toString()), ContentValues().apply {
                put("card_template_name", name); put("question_format", q); put("answer_format", a)
            }, null, null)
        }
        return modelUri.lastPathSegment!!.toLong()
    }

    /** Hanzi + pinyin of notes already in the deck, to skip duplicates. */
    private fun existing(ctx: Context): Set<String> =
        ctx.contentResolver.query(NOTES, arrayOf("_id", "flds"), "note:\"$MODEL_NAME\"", null, null)?.use { c ->
            val f = c.getColumnIndex("flds")
            buildSet { while (c.moveToNext()) c.getString(f).split(SEP).let { if (it.size >= 3) add(it[0] + "\t" + it[2]) } }
        }.orEmpty()

    data class Result(val added: Int, val skipped: Int)

    /** Blocking; call off the main thread. */
    fun add(ctx: Context, keys: List<String>, tag: String): Result {
        val cr = ctx.contentResolver
        val deckId = findDeck(ctx) ?: createDeck(ctx)
        val modelId = findModel(ctx) ?: createModel(ctx, deckId)
        val have = existing(ctx).toMutableSet()
        var added = 0; var skipped = 0
        for (k in keys) {
            val w = Dict.word(k) ?: continue
            val py = Pinyin.marked(w.pinyin, spaced = true)
            if (!have.add(w.simp + "\t" + py)) { skipped++; continue }
            val hsk = listOfNotNull(w.hsk2.takeIf { it > 0 }?.let { "HSK2.0-$it" }, w.hsk3.takeIf { it > 0 }?.let { "HSK3.0-$it" }).joinToString(" ")
            val fields = listOf(w.simp, w.trad, py, w.gloss(), hsk)
            val noteUri = cr.insert(NOTES, ContentValues().apply {
                put("mid", modelId)
                put("flds", fields.joinToString(SEP) { it.replace(SEP, " ") })
                put("tags", "chinese-study " + tag.replace(Regex("\\s+"), "_"))
            }) ?: continue
            // Move the new note's cards into our deck.
            val cardsUri = Uri.withAppendedPath(noteUri, "cards")
            cr.query(cardsUri, null, null, null, null)?.use { c ->
                val ord = c.getColumnIndex("ord")
                while (c.moveToNext()) {
                    cr.update(Uri.withAppendedPath(cardsUri, c.getString(ord)), ContentValues().apply { put("deck_id", deckId) }, null, null)
                }
            }
            added++
        }
        return Result(added, skipped)
    }
}

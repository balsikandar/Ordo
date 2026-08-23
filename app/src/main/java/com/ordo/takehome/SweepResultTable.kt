package com.ordo.takehome

import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.ordo.takehome.databinding.ItemSweepTableRowBinding

object SweepResultTable {
    fun rowsFromSavedRun(run: SavedSweepRun): List<SweepResultRow> {
        val rows = mutableListOf<SweepResultRow>()
        for (slot in run.slots) {
            if (slot.error != null && slot.shortDecodeTps == null && slot.longTtftMs == null) continue
            if (slot.shortTtftMs != null || slot.shortDecodeTps != null) {
                rows.add(
                    SweepResultRow(
                        model = slot.modelFamily,
                        quant = slot.quant,
                        test = "Your prompt",
                        ttft = slot.shortTtftMs?.let { "${it} ms" } ?: "—",
                        prefill = slot.shortPrefillTps?.let { "%.1f tok/s".format(it) } ?: "—",
                        decode = slot.shortDecodeTps?.let { "%.1f tok/s".format(it) } ?: "—",
                        pss = slot.shortPssKb?.div(1024)?.let { "$it MB" } ?: "—",
                        totalMs = slot.shortTotalMs?.let { "${it} ms" } ?: "—",
                    ),
                )
            }
            if (slot.longTtftMs != null || slot.longPrefillTps != null) {
                rows.add(
                    SweepResultRow(
                        model = slot.modelFamily,
                        quant = slot.quant,
                        test = "Long prompt",
                        ttft = slot.longTtftMs?.let { "${it} ms" } ?: "—",
                        prefill = slot.longPrefillTps?.let { "%.1f tok/s".format(it) } ?: "—",
                        decode = slot.longDecodeTps?.let { "%.1f tok/s".format(it) } ?: "—",
                        pss = slot.longPssKb?.div(1024)?.let { "$it MB" } ?: slot.shortPssKb?.div(1024)?.let { "$it MB" } ?: "—",
                        totalMs = slot.longTotalMs?.let { "${it} ms" } ?: "—",
                    ),
                )
            }
        }
        return rows
    }

    fun bindTable(
        parent: LinearLayout,
        inflater: LayoutInflater,
        rows: List<SweepResultRow>,
        emptyHint: String? = null,
    ) {
        parent.removeAllViews()
        if (rows.isEmpty()) {
            if (emptyHint != null) {
                parent.addView(
                    TextView(parent.context).apply {
                        text = emptyHint
                        setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                        textSize = 12f
                    },
                )
            }
            return
        }
        parent.addView(buildRow(inflater, parent, "Model", "Quant", "Test", "TTFT", "Prefill", "Decode", "PSS", "Total", header = true))
        for (row in rows) {
            parent.addView(
                buildRow(
                    inflater,
                    parent,
                    row.model,
                    row.quant,
                    row.test,
                    row.ttft,
                    row.prefill,
                    row.decode,
                    row.pss,
                    row.totalMs,
                ),
            )
        }
    }

    private fun buildRow(
        inflater: LayoutInflater,
        parent: LinearLayout,
        model: String,
        quant: String,
        test: String,
        ttft: String,
        prefill: String,
        decode: String,
        pss: String,
        total: String,
        header: Boolean = false,
    ): View {
        val row = ItemSweepTableRowBinding.inflate(inflater, parent, false)
        row.cellModel.text = model
        row.cellQuant.text = quant
        row.cellTest.text = test
        row.cellTtft.text = ttft
        row.cellPrefill.text = prefill
        row.cellDecode.text = decode
        row.cellPss.text = pss
        row.cellTotal.text = total
        if (header) {
            listOf(row.cellModel, row.cellQuant, row.cellTest, row.cellTtft, row.cellPrefill, row.cellDecode, row.cellPss, row.cellTotal)
                .forEach { it.setTypeface(it.typeface, Typeface.BOLD) }
            row.root.setBackgroundColor(ContextCompat.getColor(parent.context, R.color.card_border))
        }
        return row.root
    }
}

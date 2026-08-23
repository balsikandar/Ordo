package com.ordo.takehome

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ordo.takehome.databinding.FragmentResultsBinding
import com.ordo.takehome.databinding.ItemHistoryRunBinding
import com.ordo.takehome.databinding.ItemOfficialRowBinding
import kotlinx.coroutines.launch

class ResultsFragment : Fragment() {

    private var _binding: FragmentResultsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentResultsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.deviceNote.text = OfficialResults.device
        binding.historyBlurb.text = getString(R.string.history_blurb)
        binding.surprise.text = OfficialResults.SURPRISE
        binding.table.removeAllViews()
        for (row in OfficialResults.rows) {
            val item = ItemOfficialRowBinding.inflate(layoutInflater, binding.table, false)
            item.rowTitle.text = "${row.model}  ·  ${row.quant}"
            item.rowBody.text = buildString {
                appendLine("Prefill: ${row.prefill}")
                appendLine("Decode: ${row.decode}")
                appendLine("TTFT: ${row.ttft}")
                appendLine("Peak RAM (PSS): ${row.pss}")
                append("Load: ${row.load}")
            }
            binding.table.addView(item.root)
        }
        binding.shareButton.setOnClickListener { ordo().shareLog() }
        binding.liveCard.setOnClickListener {
            ResultSheetFragment.show(
                parentFragmentManager,
                "Last live generation",
                ordo().llm.lastResultSheetBody(),
            )
        }
        binding.a11yCard.setOnClickListener {
            A11yDumpSheetFragment.show(parentFragmentManager)
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    ordo().llm.ui.collect { state ->
                        val rec = state.lastRecord
                        binding.livePreview.text = if (rec != null) {
                            "${rec.model}\n${rec.condition}  TTFT ${rec.ttftMs ?: "—"} ms  decode ≈ ${rec.decodeTps?.let { "%.1f".format(it) } ?: "—"} tok/s\nTap for full output."
                        } else {
                            "No live generation on this launch yet. Run a test under Assignment A, or tap to see whatever is in memory."
                        }
                    }
                }
                launch {
                    ordo().llm.sweep.collect { state ->
                        if (state.finished) bindHistory()
                    }
                }
            }
        }
        binding.a11yPreview.text = if (A11yDump.hasDump(requireContext())) {
            "Accessibility trees saved. Tap for log + visual preview of Settings / Bluetooth."
        } else {
            "No Part B dump yet."
        }
        bindHistory()
    }

    override fun onResume() {
        super.onResume()
        bindHistory()
    }

    private fun bindHistory() {
        val history = ordo().llm.sweepHistory()
        val empty = history.isEmpty()
        binding.historyEmpty.visibility = if (empty) View.VISIBLE else View.GONE
        val chartsVisible = if (empty) View.GONE else View.VISIBLE
        binding.chartsCard.visibility = chartsVisible
        binding.chartsSectionHeading.visibility = chartsVisible
        binding.chartsSectionBlurb.visibility = chartsVisible
        binding.winnersCard.visibility = chartsVisible
        binding.historyList.removeAllViews()
        if (empty) return

        val runCount = history.size
        binding.winnersSummary.text = SweepWinners.formatSummary(history)
        binding.decodeChart.chartTitle = getString(R.string.chart_decode_title, runCount)
        binding.decodeChart.unitLabel = "tok/s"
        binding.decodeChart.bars = SweepCharts.avgDecodeBars(requireContext(), history)
        binding.ttftChart.chartTitle = getString(R.string.chart_ttft_title, runCount)
        binding.ttftChart.unitLabel = "seconds"
        binding.ttftChart.bars = SweepCharts.avgLongTtftBars(requireContext(), history)
        binding.trendChart.chartTitle = getString(R.string.chart_trend_title)
        binding.trendChart.yUnit = "tok/s"
        binding.trendChart.series = SweepCharts.decodeTrend(requireContext(), history)
        bindComparisonCharts(history, runCount)

        for ((index, run) in history.withIndex()) {
            val item = ItemHistoryRunBinding.inflate(layoutInflater, binding.historyList, false)
            item.historyTitle.text = if (index == 0) {
                "Latest · ${SweepCharts.formatRunWhen(run.wallIso)}"
            } else {
                SweepCharts.formatRunWhen(run.wallIso)
            }
            val okCount = run.slots.count { it.error == null && it.shortDecodeTps != null }
            item.historyMeta.text =
                "${SweepCharts.formatElapsed(run.elapsedTotalMs)} total · $okCount/4 models measured"
            item.historyPrompt.text = run.prompt
            SweepResultTable.bindTable(
                item.runTable,
                layoutInflater,
                SweepResultTable.rowsFromSavedRun(run),
                emptyHint = "No measurements recorded for this run.",
            )
            val runWinners = SweepWinners.formatRunSummary(run)
            if (runWinners.isBlank()) {
                item.runWinners.visibility = View.GONE
            } else {
                item.runWinners.visibility = View.VISIBLE
                item.runWinners.text = runWinners
            }
            item.root.setOnClickListener {
                ResultSheetFragment.show(
                    parentFragmentManager,
                    "Run ${SweepCharts.formatRunWhen(run.wallIso)}",
                    formatRunDetail(run),
                )
            }
            binding.historyList.addView(item.root)
        }
    }

    private fun bindComparisonCharts(history: List<SavedSweepRun>, runCount: Int) {
        binding.chartCompareHeading.text = getString(R.string.chart_compare_heading, runCount)
        binding.decodeCompareChart.chartTitle = getString(R.string.chart_compare_decode)
        binding.decodeCompareChart.unitLabel = "tok/s"
        binding.decodeCompareChart.groups = SweepCharts.avgDecodeComparison(requireContext(), history)
        binding.ttftCompareChart.chartTitle = getString(R.string.chart_compare_ttft)
        binding.ttftCompareChart.unitLabel = "seconds"
        binding.ttftCompareChart.groups = SweepCharts.avgLongTtftComparison(requireContext(), history)
        binding.prefillCompareChart.chartTitle = getString(R.string.chart_compare_prefill)
        binding.prefillCompareChart.unitLabel = "tok/s"
        binding.prefillCompareChart.groups = SweepCharts.avgLongPrefillComparison(requireContext(), history)
    }

    private fun formatRunDetail(run: SavedSweepRun): String = buildString {
        appendLine(run.deviceLine)
        appendLine("Prompt: ${run.prompt}")
        appendLine("Total: ${SweepCharts.formatElapsed(run.elapsedTotalMs)}")
        appendLine()
        appendLine("Model · Quant · Short TTFT · Short prefill · Short decode · Long TTFT · Long prefill · PSS")
        for (slot in run.slots) {
            appendLine(
                "${slot.title} · ${slot.quant} · " +
                    "${slot.shortTtftMs ?: "—"} ms · " +
                    "${slot.shortPrefillTps?.let { "%.1f tok/s".format(it) } ?: "—"} · " +
                    "${slot.shortDecodeTps?.let { "%.1f tok/s".format(it) } ?: "—"} · " +
                    "${slot.longTtftMs ?: "—"} ms · " +
                    "${slot.longPrefillTps?.let { "%.1f tok/s".format(it) } ?: "—"} · " +
                    "${slot.shortPssKb?.div(1024) ?: "—"} MB",
            )
            if (slot.error != null) appendLine("  ${slot.error}")
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}

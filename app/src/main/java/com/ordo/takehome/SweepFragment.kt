package com.ordo.takehome

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ordo.takehome.databinding.FragmentSweepBinding
import com.ordo.takehome.databinding.ItemOfficialRowBinding
import com.ordo.takehome.databinding.ItemSweepStepBinding
import com.ordo.takehome.databinding.ItemSweepTableRowBinding
import kotlinx.coroutines.launch

class SweepFragment : Fragment() {

    private var _binding: FragmentSweepBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSweepBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val prompt = requireArguments().getString(ARG_PROMPT).orEmpty()
        binding.planIntro.text = SweepPlan.intro
        binding.pickButton.setOnClickListener {
            ordo().requestDownloadAccess()
        }
        binding.shareButton.setOnClickListener {
            val text = ordo().llm.sweep.value.summary.ifBlank { ordo().llm.sweep.value.log }
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(android.content.Intent.EXTRA_SUBJECT, "Ordo Assignment A — all models")
                putExtra(android.content.Intent.EXTRA_TEXT, text)
            }
            startActivity(android.content.Intent.createChooser(send, getString(R.string.share_log)))
        }
        viewLifecycleOwner.lifecycleScope.launch {
            if (!ordo().llm.sweep.value.running) {
                ordo().lifecycleScope.launch { ordo().llm.runSweep(prompt) }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    ordo().llm.sweep.collect { bindSweep(it) }
                }
                launch {
                    ordo().llm.ui.collect { ui ->
                        val live = ui.streamingOutput.ifBlank { ui.status }
                        if (_binding != null && live.isNotBlank()) {
                            binding.liveStream.text = live
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (ordo().llm.sweep.value.waitingForPicker != null && DownloadModels.canReadSharedStorage()) {
            ordo().llm.notifyPickerFinished(true)
        }
    }

    private fun bindSweep(state: SweepUi) {
        binding.promptLabel.text = "Your prompt:\n${state.prompt}"
        binding.current.text = state.current.ifBlank {
            when {
                state.running -> "Starting…"
                state.finished -> getString(R.string.run_all_done)
                else -> ""
            }
        }
        binding.elapsedLine.text = when {
            state.running || state.finished -> "Elapsed: ${formatElapsed(state.elapsedTotalMs)} · ${state.currentStepIndex.coerceAtLeast(0)} / ${state.totalSteps} steps"
            else -> ""
        }
        binding.progressBar.visibility = if (state.running || state.finished) View.VISIBLE else View.GONE
        binding.progressBar.progress = state.currentStepIndex.coerceAtLeast(0)
        binding.progressSpinner.visibility = if (state.running && state.currentStepIndex == 0) View.VISIBLE else View.GONE

        binding.pickButton.visibility = if (state.waitingForPicker != null) View.VISIBLE else View.GONE
        if (state.waitingForPicker != null) {
            binding.pickButton.text = getString(R.string.allow_download_access)
        }

        bindSteps(state.steps, state.prompt)
        bindSlots(state.slots)
        bindTable(state.resultRows, state.finished)
        bindComparison(state.slots, state.finished)
        binding.summary.text = state.summary.ifBlank { "Results appear here when all tests finish." }
        if (state.finished) {
            binding.current.text = "${state.current}\n${getString(R.string.history_saved)} (${ordo().llm.sweepHistory().size} runs on device)"
        }
        binding.log.text = state.log
        binding.shareButton.isEnabled = state.finished || state.log.isNotBlank()
    }

    private fun bindSteps(steps: List<SweepStepUi>, userPrompt: String) {
        if (binding.stepList.childCount == steps.size) {
            for (i in steps.indices) {
                bindStepRow(binding.stepList.getChildAt(i), steps[i], userPrompt)
            }
            return
        }
        binding.stepList.removeAllViews()
        for (step in steps) {
            val row = ItemSweepStepBinding.inflate(layoutInflater, binding.stepList, false)
            bindStepRow(row.root, step, userPrompt)
            binding.stepList.addView(row.root)
        }
    }

    private fun bindStepRow(row: View, step: SweepStepUi, userPrompt: String) {
        val badge = row.findViewById<android.widget.TextView>(R.id.stepBadge)
        val label = row.findViewById<android.widget.TextView>(R.id.stepLabel)
        val meta = row.findViewById<android.widget.TextView>(R.id.stepMeta)
        val spinner = row.findViewById<android.widget.ProgressBar>(R.id.stepSpinner)
        val status = row.findViewById<android.widget.TextView>(R.id.stepStatus)
        badge.text = step.index.toString()
        label.text = step.label
        meta.text = "${step.modelTitle} · ${step.quant} · tap for details"
        row.isClickable = true
        row.setOnClickListener { showStepDetail(step, userPrompt) }
        when (step.status) {
            "running" -> {
                badge.setBackgroundResource(R.drawable.bg_step_running)
                badge.setTextColor(ContextCompat.getColor(requireContext(), R.color.green))
                spinner.visibility = View.VISIBLE
                status.text = "Running…"
                status.setTextColor(ContextCompat.getColor(requireContext(), R.color.green))
            }
            "done" -> {
                badge.setBackgroundResource(R.drawable.bg_step_done)
                badge.setTextColor(ContextCompat.getColor(requireContext(), R.color.green))
                spinner.visibility = View.GONE
                status.text = step.elapsedMs?.let { formatElapsed(it) } ?: "Done"
                status.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary))
            }
            "failed" -> {
                badge.setBackgroundResource(R.drawable.bg_step_pending)
                spinner.visibility = View.GONE
                status.text = "Failed"
                status.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_primary))
            }
            "skipped" -> {
                badge.setBackgroundResource(R.drawable.bg_step_pending)
                spinner.visibility = View.GONE
                status.text = "Skipped"
                status.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary))
            }
            else -> {
                badge.setBackgroundResource(R.drawable.bg_step_pending)
                badge.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_primary))
                spinner.visibility = View.GONE
                status.text = "Queued"
                status.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary))
            }
        }
    }

    private fun showStepDetail(step: SweepStepUi, userPrompt: String) {
        val detail = SweepPlan.stepDetail(step, userPrompt)
        val title = when (step.phase) {
            "load" -> "Test ${step.index}: Load model"
            "short" -> "Test ${step.index}: Your prompt"
            "long" -> "Test ${step.index}: Long prompt"
            else -> step.label
        }
        AlertDialog.Builder(requireContext())
            .setTitle(title)
            .setMessage(
                buildString {
                    appendLine("What this test does")
                    appendLine(detail.what)
                    appendLine()
                    appendLine("Input")
                    appendLine(detail.input)
                    appendLine()
                    appendLine("Output")
                    append(detail.output)
                },
            )
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun bindSlots(slots: List<SweepSlot>) {
        binding.slotList.removeAllViews()
        for (slot in slots) {
            val row = ItemOfficialRowBinding.inflate(layoutInflater, binding.slotList, false)
            row.rowTitle.text = "${slot.title}  ·  ${slot.phase}"
            row.rowBody.text = buildString {
                if (slot.error != null) appendLine(slot.error)
                slot.shortRecord?.let { rec ->
                    appendLine("Your prompt: TTFT ${rec.ttftMs ?: "—"} ms  prefill ≈ ${rec.prefillTpsEst?.let { v -> "%.1f".format(v) } ?: "—"} tok/s  decode ≈ ${rec.decodeTps?.let { v -> "%.1f".format(v) } ?: "—"} tok/s  PSS ${rec.pssKb / 1024} MB  (${rec.totalMs} ms)")
                    appendLine(rec.outputPreview.take(160).replace('\n', ' '))
                }
                slot.longRecord?.let { rec ->
                    appendLine()
                    appendLine("Long prompt: TTFT ${rec.ttftMs ?: "—"} ms  prefill ≈ ${rec.prefillTpsEst?.let { v -> "%.1f".format(v) } ?: "—"} tok/s  decode ≈ ${rec.decodeTps?.let { v -> "%.1f".format(v) } ?: "—"} tok/s  (${rec.totalMs} ms)")
                    append(rec.outputPreview.take(120).replace('\n', ' '))
                }
                if (slot.shortRecord == null && slot.longRecord == null && slot.error == null) {
                    append(
                        when (slot.phase) {
                            "waiting" -> "Queued."
                            "loading" -> "Loading the file into the phone…"
                            "your prompt" -> "Answering your question…"
                            "long prompt" -> "Running the long assignment prompt…"
                            "done" -> "Finished."
                            else -> slot.phase
                        },
                    )
                }
            }
            binding.slotList.addView(row.root)
        }
    }

    private fun bindComparison(slots: List<SweepSlot>, finished: Boolean) {
        binding.comparisonCard.visibility = if (finished && slots.any { it.shortRecord != null || it.longRecord != null }) {
            View.VISIBLE
        } else {
            View.GONE
        }
        if (!finished) return
        binding.decodeCompareChart.chartTitle = getString(R.string.chart_compare_decode)
        binding.decodeCompareChart.unitLabel = "tok/s · higher is faster"
        binding.decodeCompareChart.groups = SweepCharts.decodeComparisonFromSlots(requireContext(), slots)
        binding.ttftCompareChart.chartTitle = getString(R.string.chart_compare_ttft)
        binding.ttftCompareChart.unitLabel = "seconds · lower is faster"
        binding.ttftCompareChart.groups = SweepCharts.longTtftComparisonFromSlots(requireContext(), slots)
        binding.prefillCompareChart.chartTitle = getString(R.string.chart_compare_prefill)
        binding.prefillCompareChart.unitLabel = "tok/s · long prompt"
        binding.prefillCompareChart.groups = SweepCharts.longPrefillComparisonFromSlots(requireContext(), slots)
    }

    private fun bindTable(rows: List<SweepResultRow>, finished: Boolean) {
        binding.resultTable.removeAllViews()
        if (rows.isEmpty()) {
            val hint = android.widget.TextView(requireContext()).apply {
                text = if (finished) "No result rows (models may have been skipped)." else "Table fills in as each test completes."
                setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary))
                textSize = 13f
            }
            binding.resultTable.addView(hint)
            return
        }
        binding.resultTable.addView(buildTableRow("Model", "Quant", "Test", "TTFT", "Prefill", "Decode", "PSS", "Total", bold = true))
        for (row in rows) {
            binding.resultTable.addView(
                buildTableRow(row.model, row.quant, row.test, row.ttft, row.prefill, row.decode, row.pss, row.totalMs),
            )
        }
    }

    private fun buildTableRow(
        model: String,
        quant: String,
        test: String,
        ttft: String,
        prefill: String,
        decode: String,
        pss: String,
        total: String,
        bold: Boolean = false,
    ): View {
        val row = ItemSweepTableRowBinding.inflate(layoutInflater, binding.resultTable, false)
        row.cellModel.text = model
        row.cellQuant.text = quant
        row.cellTest.text = test
        row.cellTtft.text = ttft
        row.cellPrefill.text = prefill
        row.cellDecode.text = decode
        row.cellPss.text = pss
        row.cellTotal.text = total
        if (bold) {
            listOf(row.cellModel, row.cellQuant, row.cellTest, row.cellTtft, row.cellPrefill, row.cellDecode, row.cellPss, row.cellTotal)
                .forEach { it.setTypeface(it.typeface, android.graphics.Typeface.BOLD) }
            row.root.setBackgroundColor(ContextCompat.getColor(requireContext(), R.color.card_border))
        }
        return row.root
    }

    private fun formatElapsed(ms: Long): String {
        val sec = ms / 1000
        val min = sec / 60
        return if (min > 0) "${min}m ${sec % 60}s" else "${sec}s"
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val ARG_PROMPT = "prompt"
        fun newInstance(prompt: String) = SweepFragment().apply {
            arguments = Bundle().apply { putString(ARG_PROMPT, prompt) }
        }
    }
}

package com.ordo.takehome

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ordo.takehome.databinding.FragmentSweepBinding
import com.ordo.takehome.databinding.ItemOfficialRowBinding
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
        binding.current.text = state.current.ifBlank { if (state.running) "Starting…" else "" }
        binding.pickButton.visibility = if (state.waitingForPicker != null) View.VISIBLE else View.GONE
        if (state.waitingForPicker != null) {
            binding.pickButton.text = getString(R.string.allow_download_access)
        }
        binding.summary.text = state.summary.ifBlank { "Results appear here when all four files have finished." }
        binding.log.text = state.log
        binding.slotList.removeAllViews()
        for (slot in state.slots) {
            val row = ItemOfficialRowBinding.inflate(layoutInflater, binding.slotList, false)
            row.rowTitle.text = "${slot.title}  ·  ${slot.phase}"
            row.rowBody.text = buildString {
                if (slot.error != null) appendLine(slot.error)
                slot.shortRecord?.let { rec ->
                    appendLine("Your prompt: TTFT ${rec.ttftMs ?: "—"} ms  decode ≈ ${rec.decodeTps?.let { "%.1f".format(it) } ?: "—"} tok/s  PSS ${rec.pssKb / 1024} MB")
                    appendLine(rec.outputPreview.take(160).replace('\n', ' '))
                }
                slot.longRecord?.let { rec ->
                    appendLine()
                    appendLine("Long prompt: TTFT ${rec.ttftMs ?: "—"} ms  prefill ≈ ${rec.prefillTpsEst?.let { "%.1f".format(it) } ?: "—"} tok/s  decode ≈ ${rec.decodeTps?.let { "%.1f".format(it) } ?: "—"} tok/s")
                    append(rec.outputPreview.take(120).replace('\n', ' '))
                }
                if (slot.shortRecord == null && slot.longRecord == null && slot.error == null) {
                    append(when (slot.phase) {
                        "waiting" -> "Queued."
                        "loading" -> "Loading the file into the phone…"
                        "your prompt" -> "Answering your question…"
                        "long prompt" -> "Running the long assignment prompt…"
                        else -> slot.phase
                    })
                }
            }
            binding.slotList.addView(row.root)
        }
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

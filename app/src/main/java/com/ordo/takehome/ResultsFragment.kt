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
            ResultSheetFragment.show(
                parentFragmentManager,
                "Part B dump",
                A11yDump.format(requireContext()),
            )
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                ordo().llm.ui.collect { state ->
                    val rec = state.lastRecord
                    binding.livePreview.text = if (rec != null) {
                        "${rec.model}\n${rec.condition}  TTFT ${rec.ttftMs ?: "—"} ms  decode ≈ ${rec.decodeTps?.let { "%.1f".format(it) } ?: "—"} tok/s\nTap for full output."
                    } else {
                        "No live generation on this launch yet. Run a test under Assignment A, or tap to see whatever is in memory."
                    }
                }
            }
        }
        binding.a11yPreview.text = if (A11yDump.hasDump(requireContext())) {
            "Last Accessibility dump is on disk. Tap to scroll the trees."
        } else {
            "No Part B dump yet."
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}

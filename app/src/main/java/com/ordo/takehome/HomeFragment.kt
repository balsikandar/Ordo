package com.ordo.takehome

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ordo.takehome.databinding.FragmentHomeBinding
import kotlinx.coroutines.launch

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.deviceLine.text = LlmController.deviceLine()
        binding.intro.text = AssignmentCopy.HOME_INTRO
        binding.runAllBlurb.text = AssignmentCopy.RUN_ALL_BLURB
        binding.cardPartA.setOnClickListener { ordo().openAssignmentA() }
        binding.cardPartB.setOnClickListener { ordo().openAssignmentB(showDump = false) }
        binding.cardResults.setOnClickListener { ordo().openResults() }
        binding.runAllButton.setOnClickListener {
            val prompt = binding.runAllPrompt.text?.toString().orEmpty()
            if (ordo().llm.sweep.value.running) {
                ordo().openSweep(ordo().llm.sweep.value.prompt)
            } else {
                ordo().openSweep(prompt)
            }
        }
        binding.viewProgressButton.setOnClickListener {
            ordo().openSweep(ordo().llm.sweep.value.prompt.ifBlank {
                binding.runAllPrompt.text?.toString().orEmpty()
            })
        }
        binding.storageBannerButton.setOnClickListener { ordo().requestDownloadAccess() }
        syncStorageBanner()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                ordo().llm.sweep.collect { bindSweepProgress(it) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        syncStorageBanner()
        bindSweepProgress(ordo().llm.sweep.value)
    }

    private fun bindSweepProgress(state: SweepUi) {
        val running = state.running
        binding.runAllButton.isEnabled = !running
        binding.runAllButton.text = when {
            running -> getString(R.string.run_all_running)
            state.finished -> getString(R.string.run_all_cta)
            else -> getString(R.string.run_all_cta)
        }
        binding.runAllPrompt.isEnabled = !running
        val showProgress = running || state.finished
        binding.runAllProgress.visibility = if (showProgress) View.VISIBLE else View.GONE
        binding.viewProgressButton.visibility = if (running) View.VISIBLE else View.GONE
        binding.runAllSpinner.visibility = if (running && state.currentStepIndex == 0) View.VISIBLE else View.GONE
        binding.runAllProgressBar.visibility = if (running || state.finished) View.VISIBLE else View.GONE
        binding.runAllProgressBar.progress = state.currentStepIndex.coerceAtLeast(0)
        if (running) {
            binding.runAllProgressStep.text = state.current.ifBlank { "Starting tests…" }
            binding.runAllProgressDetail.text =
                "Step ${state.currentStepIndex.coerceAtLeast(0)} of ${state.totalSteps} · ${formatElapsed(state.elapsedTotalMs)} elapsed · sequential (one model at a time)"
        } else if (state.finished) {
            binding.runAllProgressStep.text = getString(R.string.run_all_done)
            binding.runAllProgressDetail.text = "Total time: ${formatElapsed(state.elapsedTotalMs)} · tap View progress for the full table"
        }
    }

    private fun syncStorageBanner() {
        val show = !AppPermissions.hasDownloadAccess()
        binding.storageBanner.visibility = if (show) View.VISIBLE else View.GONE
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
}

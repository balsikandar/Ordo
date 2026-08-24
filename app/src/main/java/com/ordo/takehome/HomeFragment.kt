package com.ordo.takehome

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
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
        binding.labDrainButton.setOnClickListener {
            confirmLab(
                "Unplug USB (and wireless charging). Keep the screen on. This runs the long prompt 20 times on Qwen 0.5B Q4 (~11 min) and logs battery % before and after.",
                LabScenario.DRAIN20,
            )
        }
        binding.labSaverButton.setOnClickListener {
            confirmLab(
                "Turn on Battery saver / Power saving first, then Start. Three long generations on Qwen 0.5B Q4.",
                LabScenario.SAVER,
            )
        }
        binding.labPressureButton.setOnClickListener {
            confirmLab(
                "Open Chrome, YouTube, and Camera (or other heavy apps) so RAM is busy, then Start. Three long generations.",
                LabScenario.PRESSURE,
            )
        }
        binding.labBackgroundButton.setOnClickListener {
            confirmLab(
                "After Start, press Home within about one second so generation continues in the background. Return to Ordo when you want.",
                LabScenario.BACKGROUND,
            )
        }
        binding.labColdButton.setOnClickListener {
            confirmLab(
                "Let the phone sit idle 10–15 minutes first (cool), then Start one long generation.",
                LabScenario.COLD,
            )
        }
        binding.labHotButton.setOnClickListener {
            confirmLab(
                "Run this right after a 20-run or other heavy load while the phone is still warm.",
                LabScenario.HOT,
            )
        }
        binding.labShareButton.setOnClickListener { ordo().shareLabLog() }
        syncStorageBanner()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                ordo().llm.sweep.collect { bindSweepProgress(it) }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                ordo().llm.lab.collect { bindLab(it) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        syncStorageBanner()
        bindSweepProgress(ordo().llm.sweep.value)
        bindLab(ordo().llm.lab.value)
    }

    private fun confirmLab(message: String, scenario: LabScenario) {
        AlertDialog.Builder(requireContext())
            .setTitle(scenario.title)
            .setMessage(message)
            .setPositiveButton("Start") { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch { ordo().llm.runLab(scenario) }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun bindLab(state: LabUi) {
        binding.labStatus.text = state.status.ifBlank {
            if (state.running) getString(R.string.lab_running) else "No lab run yet this session."
        }
        val idle = !state.running
        binding.labDrainButton.isEnabled = idle
        binding.labSaverButton.isEnabled = idle
        binding.labPressureButton.isEnabled = idle
        binding.labBackgroundButton.isEnabled = idle
        binding.labColdButton.isEnabled = idle
        binding.labHotButton.isEnabled = idle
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

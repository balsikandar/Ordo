package com.ordo.takehome

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.ordo.takehome.databinding.FragmentAssignmentBBinding
import java.io.File

class AssignmentBFragment : Fragment() {

    private var _binding: FragmentAssignmentBBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentAssignmentBBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.what.text = AssignmentCopy.PART_B_WHAT
        binding.permission.text = AssignmentCopy.PART_B_PERMISSION
        binding.steps.text = AssignmentCopy.PART_B_STEPS
        binding.output.text = AssignmentCopy.PART_B_OUTPUT
        binding.enableButton.setOnClickListener { openEnableFlow() }
        binding.runBluetoothButton.setOnClickListener { startDemo(A11yDemoFlow.SETTINGS_BT) }
        binding.runInstagramButton.setOnClickListener { startDemo(A11yDemoFlow.INSTAGRAM_REELS) }
        binding.runCalculatorButton.setOnClickListener { startDemo(A11yDemoFlow.CALCULATOR_SUM) }
        binding.viewDumpButton.setOnClickListener { showDumpSheet() }
        binding.previewUiButton.setOnClickListener { showDumpPreview() }
        binding.resultCard.setOnClickListener { showDumpPreview() }
        if (requireArguments().getBoolean(ARG_SHOW_DUMP, false)) {
            view.post { showDumpSheet() }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    fun showDumpSheet() {
        refreshDumpCard()
        A11yDumpSheetFragment.show(parentFragmentManager)
    }

    fun showDumpPreview() {
        refreshDumpCard()
        A11yDumpSheetFragment.show(parentFragmentManager, startPreview = true)
    }

    private fun openEnableFlow() {
        A11yPermissions.showEnableRationale(requireActivity() as AppCompatActivity)
    }

    private fun refreshStatus() {
        val enabled = OrdoA11yService.isEnabled(requireContext())
        binding.statusText.text = if (enabled) {
            AssignmentCopy.PART_B_STATUS_ON
        } else {
            AssignmentCopy.PART_B_STATUS_OFF
        }
        binding.setupGuideCard.visibility = if (enabled) View.GONE else View.VISIBLE
        binding.runBluetoothButton.isEnabled = enabled
        binding.runInstagramButton.isEnabled = enabled
        binding.runCalculatorButton.isEnabled = enabled
        refreshDumpCard()
    }

    private fun refreshDumpCard() {
        if (!A11yDump.hasDump(requireContext())) {
            binding.resultCard.visibility = View.GONE
            binding.viewDumpButton.visibility = View.GONE
            binding.previewUiButton.visibility = View.GONE
            return
        }
        binding.resultCard.visibility = View.VISIBLE
        binding.viewDumpButton.visibility = View.VISIBLE
        binding.previewUiButton.visibility = View.VISIBLE
        val log = File(A11yDump.dir(requireContext()), "a11y-log.txt")
        val preview = if (log.exists()) log.readText() else "Lists are saved. Tap to read them in plain English, then the raw lines."
        binding.resultPreview.text = OrdoA11yService.lastResult.ifBlank { preview }
    }

    private fun startDemo(flow: A11yDemoFlow) {
        if (!OrdoA11yService.isEnabled(requireContext())) {
            binding.statusText.text = AssignmentCopy.PART_B_STATUS_OFF
            openEnableFlow()
            return
        }
        A11yDump.clearFlow(requireContext(), flow)
        A11yDump.appendLogHeader(requireContext(), flow)
        OrdoA11yService.request(flow)
        binding.statusText.text = flow.startingStatus
        Toast.makeText(requireContext(), R.string.a11y_run_toast, Toast.LENGTH_LONG).show()
        if (flow == A11yDemoFlow.SETTINGS_BT) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val ARG_SHOW_DUMP = "show_dump"
        fun newInstance(showDump: Boolean) = AssignmentBFragment().apply {
            arguments = Bundle().apply { putBoolean(ARG_SHOW_DUMP, showDump) }
        }
    }
}

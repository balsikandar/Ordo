package com.ordo.takehome

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.ordo.takehome.databinding.FragmentHomeBinding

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
            ordo().openSweep(prompt)
        }
        binding.storageBannerButton.setOnClickListener { ordo().requestDownloadAccess() }
        syncStorageBanner()
    }

    override fun onResume() {
        super.onResume()
        syncStorageBanner()
    }

    private fun syncStorageBanner() {
        val show = !AppPermissions.hasDownloadAccess()
        binding.storageBanner.visibility = if (show) View.VISIBLE else View.GONE
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}

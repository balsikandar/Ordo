package com.ordo.takehome

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.ordo.takehome.databinding.FragmentHelpBinding
import com.ordo.takehome.databinding.ItemHelpSectionBinding

class HelpFragment : Fragment() {

    private var _binding: FragmentHelpBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHelpBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.helpIntro.text = HelpGuide.intro
        binding.sectionList.removeAllViews()
        val inflater = layoutInflater
        for (section in HelpGuide.sections) {
            val item = ItemHelpSectionBinding.inflate(inflater, binding.sectionList, false)
            item.sectionTitle.text = section.title
            item.sectionBody.text = section.body
            item.sectionBody.visibility = View.GONE
            item.expandHint.text = getString(R.string.help_tap_expand)
            item.root.setOnClickListener {
                val expanded = item.sectionBody.visibility == View.VISIBLE
                item.sectionBody.visibility = if (expanded) View.GONE else View.VISIBLE
                item.expandHint.text = if (expanded) {
                    getString(R.string.help_tap_expand)
                } else {
                    getString(R.string.help_tap_collapse)
                }
            }
            binding.sectionList.addView(item.root)
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}

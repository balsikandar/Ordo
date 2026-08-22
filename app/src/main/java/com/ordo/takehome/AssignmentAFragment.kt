package com.ordo.takehome

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.ordo.takehome.databinding.FragmentAssignmentABinding
import com.ordo.takehome.databinding.ItemModelCardBinding

class AssignmentAFragment : Fragment() {

    private var _binding: FragmentAssignmentABinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentAssignmentABinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.intro.text = AssignmentCopy.PART_A_INTRO
        binding.vocabBody.text = AssignmentCopy.VOCABULARY
        binding.vocabCard.setOnClickListener {
            val open = binding.vocabBody.visibility != View.VISIBLE
            binding.vocabBody.visibility = if (open) View.VISIBLE else View.GONE
            binding.vocabHint.visibility = if (open) View.GONE else View.VISIBLE
        }
        binding.modelList.removeAllViews()
        for (model in BenchModels.all) {
            val card = ItemModelCardBinding.inflate(layoutInflater, binding.modelList, false)
            card.cardQuant.text = model.quant
            card.cardTitle.text = model.title
            card.cardSubtitle.text = "${model.subtitle}\n${model.sizeLabel()}  ·  expected PSS ${model.expectedPss}"
            card.root.setOnClickListener { ordo().openModelTest(model.id) }
            binding.modelList.addView(card.root)
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}

package com.ordo.takehome

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentManager
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.chip.Chip
import com.ordo.takehome.databinding.ItemA11yPreviewRowBinding
import com.ordo.takehome.databinding.SheetA11yDumpBinding

class A11yDumpSheetFragment : BottomSheetDialogFragment() {

    private var _binding: SheetA11yDumpBinding? = null
    private val binding get() = _binding!!
    private var selectedFlowId: String = A11yDemoFlow.SETTINGS_BT.cmd
    private var selectedScreenId: String = A11yDump.SCREEN_BLUETOOTH

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState) as BottomSheetDialog
        dialog.setOnShowListener {
            val sheet = dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            sheet?.layoutParams?.height = ViewGroup.LayoutParams.MATCH_PARENT
            val behavior = BottomSheetBehavior.from(sheet ?: return@setOnShowListener)
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
            behavior.skipCollapsed = true
        }
        return dialog
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = SheetA11yDumpBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.sheetTitle.text = getString(R.string.a11y_dump_title)
        val flows = A11yDump.availableFlows(requireContext())
        if (flows.isEmpty()) {
            binding.sheetBody.text = getString(R.string.a11y_no_dump)
            binding.viewToggle.visibility = View.GONE
            return
        }
        selectedFlowId = flows.first().cmd
        setupFlowChips(flows)
        setupScreenChips()
        binding.viewToggle.check(if (openPreview) binding.previewButton.id else binding.logButton.id)
        openPreview = false
        binding.viewToggle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val preview = checkedId == binding.previewButton.id
            binding.sheetBody.visibility = if (preview) View.GONE else View.VISIBLE
            binding.previewCard.visibility = if (preview) View.VISIBLE else View.GONE
            if (preview) renderPreview()
        }
        if (binding.previewButton.isChecked) {
            binding.sheetBody.visibility = View.GONE
            binding.previewCard.visibility = View.VISIBLE
            renderPreview()
        }
        renderSelectedScreen()
    }

    private fun setupFlowChips(flows: List<A11yDemoFlow>) {
        binding.flowChips.removeAllViews()
        if (flows.size <= 1) {
            binding.flowChips.visibility = View.GONE
            return
        }
        binding.flowChips.visibility = View.VISIBLE
        for (flow in flows) {
            val chip = Chip(requireContext())
            chip.text = flow.title
            chip.isCheckable = true
            chip.tag = flow.cmd
            chip.setOnClickListener {
                selectedFlowId = flow.cmd
                setupScreenChips()
                renderSelectedScreen()
            }
            binding.flowChips.addView(chip)
            if (flow.cmd == selectedFlowId) chip.isChecked = true
        }
    }

    private fun setupScreenChips() {
        val flow = A11yDemoFlow.fromCmd(selectedFlowId) ?: return
        val screens = A11yDump.screensForFlow(requireContext(), flow)
        if (screens.isEmpty()) return
        selectedScreenId = screens.first().id
        binding.screenChips.removeAllViews()
        for (screen in screens) {
            val chip = Chip(requireContext())
            chip.text = screen.shortTitle
            chip.isCheckable = true
            chip.tag = screen.id
            chip.setOnClickListener {
                selectedScreenId = screen.id
                renderSelectedScreen()
            }
            binding.screenChips.addView(chip)
            if (screen.id == selectedScreenId) chip.isChecked = true
        }
    }

    private fun renderSelectedScreen() {
        val screen = A11yDump.availableScreens(requireContext()).firstOrNull { it.id == selectedScreenId }
            ?: return
        val raw = A11yDump.readScreen(requireContext(), screen.filename).orEmpty()
        binding.sheetBody.text = buildString {
            appendLine(screen.explain)
            appendLine()
            append(raw.ifBlank { "(empty dump)" })
        }
        if (binding.previewCard.visibility == View.VISIBLE) {
            renderPreview()
        }
    }

    private fun renderPreview() {
        val screen = A11yDump.availableScreens(requireContext()).firstOrNull { it.id == selectedScreenId }
            ?: return
        val raw = A11yDump.readScreen(requireContext(), screen.filename).orEmpty()
        val rows = A11yPreviewBuilder.build(raw)
        val frame = A11yPreviewBuilder.sourceFrame(rows)
        val hasSpatial = A11yTreeParser.hasSpatialData(raw) && frame != null
        binding.spatialPreview.setPreview(rows, frame)
        binding.spatialPreview.visibility = if (hasSpatial && binding.spatialPreview.hasContent()) {
            View.VISIBLE
        } else {
            View.GONE
        }
        binding.spatialHint.visibility = if (hasSpatial) View.GONE else View.VISIBLE
        binding.previewList.removeAllViews()
        val titleRow = rows.firstOrNull { it.kind == A11yPreviewKind.SCREEN_TITLE }
        binding.previewScreenTitle.text = titleRow?.title ?: screen.shortTitle
        val inflater = layoutInflater
        for (row in rows) {
            if (row.kind == A11yPreviewKind.SCREEN_TITLE) continue
            val item = ItemA11yPreviewRowBinding.inflate(inflater, binding.previewList, false)
            item.previewTitle.text = row.title
            if (row.subtitle.isNullOrBlank()) {
                item.previewSubtitle.visibility = View.GONE
            } else {
                item.previewSubtitle.visibility = View.VISIBLE
                item.previewSubtitle.text = row.subtitle
            }
            val badge = when (row.kind) {
                A11yPreviewKind.SWITCH -> row.subtitle ?: "Switch"
                A11yPreviewKind.BUTTON -> "Button"
                A11yPreviewKind.SECTION -> "Section"
                A11yPreviewKind.ROW -> if (row.clickable) "Tap" else null
                else -> null
            }
            if (badge.isNullOrBlank()) {
                item.previewBadge.visibility = View.GONE
            } else {
                item.previewBadge.visibility = View.VISIBLE
                item.previewBadge.text = badge
            }
            val stripeColor = when (row.kind) {
                A11yPreviewKind.SWITCH -> R.color.chart_qwen_q8
                A11yPreviewKind.BUTTON -> R.color.chart_llama_q4
                A11yPreviewKind.SECTION -> R.color.text_secondary
                A11yPreviewKind.ROW -> R.color.green
                else -> R.color.card_border
            }
            item.kindStripe.setBackgroundColor(ContextCompat.getColor(requireContext(), stripeColor))
            binding.previewList.addView(item.root)
        }
        if (rows.isEmpty()) {
            val empty = android.widget.TextView(requireContext()).apply {
                text = getString(R.string.a11y_preview_empty)
                setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary))
                textSize = 13f
            }
            binding.previewList.addView(empty)
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        const val TAG = "a11y_dump_sheet"
        private var openPreview = false

        fun show(fm: FragmentManager, startPreview: Boolean = false) {
            openPreview = startPreview
            A11yDumpSheetFragment().show(fm, TAG)
        }
    }
}

package com.ordo.takehome

import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.chip.Chip
import com.ordo.takehome.databinding.FragmentModelTestBinding
import com.ordo.takehome.databinding.ItemChatAssistantBinding
import com.ordo.takehome.databinding.ItemChatUserBinding
import kotlinx.coroutines.launch

class ModelTestFragment : Fragment() {

    private var _binding: FragmentModelTestBinding? = null
    private val binding get() = _binding!!
    private lateinit var model: BenchModel
    private var lastMessageCount = -1
    private var lastBoundModelId: String? = null
    private var pendingAccess = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = requireArguments().getString(ARG_ID) ?: BenchModels.QWEN_Q4
        model = BenchModels.byId(id)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentModelTestBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.aboutTitle.text = getString(R.string.about_this_test)
        binding.aboutBody.text = buildString {
            appendLine(model.description)
            appendLine()
            appendLine(model.whatThisTestDoes)
            appendLine()
            appendLine("File: ${model.filename}")
            appendLine(model.sizeLabel())
            appendLine("Expected peak RAM (PSS): ${model.expectedPss}")
            appendLine()
            appendLine("Short generate: ${model.shortDuration}")
            appendLine("Long prompt (500+ tokens): ${model.longDuration}")
            appendLine("20-run bench: ${model.bench20Duration}")
            appendLine()
            append(AssignmentCopy.NUMBERS_MEAN)
        }
        binding.aboutCard.setOnClickListener {
            binding.aboutBody.visibility =
                if (binding.aboutBody.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }

        val llm = ordo().llm
        binding.loadButton.setOnClickListener {
            viewLifecycleOwner.lifecycleScope.launch { handleLoad() }
        }
        binding.retryButton.setOnClickListener {
            viewLifecycleOwner.lifecycleScope.launch { llm.retryCached() }
        }
        binding.pickButton.setOnClickListener {
            if (pendingAccess) {
                ordo().requestDownloadAccess()
            } else {
                viewLifecycleOwner.lifecycleScope.launch { handleLoad() }
            }
        }
        binding.newChatButton.setOnClickListener {
            viewLifecycleOwner.lifecycleScope.launch { llm.newChat() }
        }
        binding.longButton.setOnClickListener {
            viewLifecycleOwner.lifecycleScope.launch { llm.runLong() }
        }
        binding.bench20Button.setOnClickListener { confirmBench20() }
        binding.shareButton.setOnClickListener { ordo().shareLog() }
        binding.sendButton.setOnClickListener { sendChat() }
        binding.promptInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendChat()
                true
            } else {
                false
            }
        }

        binding.chipRow.removeAllViews()
        val chipHeight = dp(36)
        val chipWidth = dp(112)
        for ((label, prompt) in BenchPrompts.chips) {
            val chip = Chip(requireContext())
            chip.text = label
            chip.isCheckable = false
            chip.maxLines = 1
            chip.ellipsize = TextUtils.TruncateAt.END
            chip.chipMinHeight = chipHeight.toFloat()
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            chip.layoutParams = ViewGroup.MarginLayoutParams(chipWidth, chipHeight).apply {
                marginEnd = dp(8)
            }
            chip.setOnClickListener {
                binding.promptInput.setText(prompt)
                binding.promptInput.setSelection(prompt.length)
            }
            binding.chipRow.addView(chip)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                llm.ui.collect { bindState(it) }
            }
        }
    }

    private suspend fun handleLoad() {
        val llm = ordo().llm
        pendingAccess = false
        when (llm.ensureModel(model)) {
            LoadOutcome.Ready -> {
                binding.pickButton.visibility = View.GONE
            }
            LoadOutcome.NeedsDownloadAccess -> {
                pendingAccess = true
                binding.pickButton.visibility = View.VISIBLE
                binding.pickButton.text = getString(R.string.allow_download_access)
            }
            is LoadOutcome.MissingFromDownload -> {
                binding.pickButton.visibility = View.VISIBLE
                binding.pickButton.text = getString(R.string.try_download_again)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (pendingAccess && DownloadModels.canReadSharedStorage()) {
            pendingAccess = false
            viewLifecycleOwner.lifecycleScope.launch { handleLoad() }
        }
    }

    private fun sendChat() {
        val prompt = binding.promptInput.text?.toString()?.trim().orEmpty()
        if (prompt.isEmpty()) return
        binding.promptInput.setText("")
        viewLifecycleOwner.lifecycleScope.launch {
            ordo().llm.runPrompt(prompt, "chat")
        }
    }

    private fun bindState(state: LlmUiState) {
        val llm = ordo().llm
        binding.statusText.text = state.status
        val loadedHere = llm.isLoadedMatching(model)
        binding.retryButton.visibility =
            if (state.loadFailed && !loadedHere) View.VISIBLE else View.GONE
        val enableLoad = state.engineReady && !state.busy
        binding.loadButton.isEnabled = enableLoad
        binding.pickButton.isEnabled = enableLoad
        binding.retryButton.isEnabled = enableLoad
        val gen = loadedHere && !state.busy
        binding.sendButton.isEnabled = gen
        binding.promptInput.isEnabled = gen
        binding.newChatButton.isEnabled = gen
        binding.longButton.isEnabled = gen
        binding.bench20Button.isEnabled = gen
        for (i in 0 until binding.chipRow.childCount) {
            binding.chipRow.getChildAt(i).isEnabled = gen
        }

        if (lastBoundModelId != model.id) {
            lastBoundModelId = model.id
            lastMessageCount = -1
        }
        val msgs = if (loadedHere) state.messages else llm.chatFor(model.id)
        binding.emptyHint.visibility = if (msgs.isEmpty()) View.VISIBLE else View.GONE
        if (msgs.size != lastMessageCount) {
            rebuildMessages(msgs)
            lastMessageCount = msgs.size
        } else if (msgs.isNotEmpty()) {
            val last = msgs.last()
            if (!last.fromUser) {
                val row = binding.messageList.getChildAt(binding.messageList.childCount - 1)
                row?.findViewById<android.widget.TextView>(R.id.bubbleText)?.text =
                    last.text.ifBlank { if (last.streaming) "…" else "(empty)" }
                val metrics = row?.findViewById<android.widget.TextView>(R.id.bubbleMetrics)
                if (metrics != null) {
                    if (last.metrics.isNullOrBlank()) {
                        metrics.visibility = View.GONE
                    } else {
                        metrics.visibility = View.VISIBLE
                        metrics.text = last.metrics
                    }
                }
            }
        }
        binding.chatScroll.post { binding.chatScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun rebuildMessages(messages: List<ChatMessage>) {
        binding.messageList.removeAllViews()
        val inflater = layoutInflater
        for (msg in messages) {
            if (msg.fromUser) {
                val row = ItemChatUserBinding.inflate(inflater, binding.messageList, false)
                row.bubbleText.text = msg.text
                binding.messageList.addView(row.root)
            } else {
                val row = ItemChatAssistantBinding.inflate(inflater, binding.messageList, false)
                row.bubbleText.text = msg.text.ifBlank { if (msg.streaming) "…" else "(empty)" }
                if (msg.metrics.isNullOrBlank()) {
                    row.bubbleMetrics.visibility = View.GONE
                } else {
                    row.bubbleMetrics.visibility = View.VISIBLE
                    row.bubbleMetrics.text = msg.metrics
                }
                row.root.setOnClickListener {
                    ResultSheetFragment.show(
                        parentFragmentManager,
                        "Reply · ${model.title}",
                        buildString {
                            appendLine(msg.text)
                            appendLine()
                            msg.metrics?.let { appendLine(it) }
                        },
                    )
                }
                binding.messageList.addView(row.root)
            }
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun confirmBench20() {
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.bench20_confirm_title)
            .setMessage("This uses the long prompt 20 times with a reload between runs. It takes ${model.bench20Duration} and will heat the phone. Official numbers are already on Results. Chat messages are not added.")
            .setPositiveButton("Run") { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch { ordo().llm.runSustained20() }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onDestroyView() {
        lastMessageCount = -1
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val ARG_ID = "model_id"
        fun newInstance(id: String) = ModelTestFragment().apply {
            arguments = Bundle().apply { putString(ARG_ID, id) }
        }
    }
}

package com.ordo.takehome

data class A11yBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)

    fun isValid(): Boolean = width > 0 && height > 0

    fun union(other: A11yBounds): A11yBounds = A11yBounds(
        left = minOf(left, other.left),
        top = minOf(top, other.top),
        right = maxOf(right, other.right),
        bottom = maxOf(bottom, other.bottom),
    )
}

data class A11yNode(
    val depth: Int,
    val className: String,
    val clickable: Boolean,
    val label: String,
    val viewId: String?,
    val bounds: A11yBounds? = null,
    val children: MutableList<A11yNode> = mutableListOf(),
)

enum class A11yPreviewKind {
    SCREEN_TITLE,
    SECTION,
    ROW,
    SWITCH,
    BUTTON,
    TEXT,
}

data class A11yPreviewRow(
    val title: String,
    val subtitle: String?,
    val kind: A11yPreviewKind,
    val clickable: Boolean,
    val bounds: A11yBounds? = null,
)

object A11yTreeParser {
    private val lineRegex = Regex(
        """^(\s*)(\S+)\s+click=(true|false)(?:\s+bounds=\[(\d+),(\d+),(\d+),(\d+)\])?\s+(.*)$""",
    )

    fun parse(text: String): List<A11yNode> {
        val roots = mutableListOf<A11yNode>()
        val stack = mutableListOf<A11yNode>()
        for (line in text.lines()) {
            if (line.isBlank()) continue
            val match = lineRegex.matchEntire(line) ?: continue
            val depth = match.groupValues[1].length / 2
            val className = match.groupValues[2].substringAfterLast('.')
            val clickable = match.groupValues[3] == "true"
            val bounds = parseBounds(match)
            val (label, viewId) = parseLabel(match.groupValues[8])
            val node = A11yNode(depth, className, clickable, label, viewId, bounds)
            while (stack.size > depth) stack.removeAt(stack.lastIndex)
            if (stack.isEmpty()) {
                roots.add(node)
            } else {
                stack.last().children.add(node)
            }
            stack.add(node)
        }
        return roots
    }

    fun hasSpatialData(text: String): Boolean = text.contains("bounds=[")

    private fun parseBounds(match: MatchResult): A11yBounds? {
        val left = match.groupValues[4]
        if (left.isEmpty()) return null
        return A11yBounds(
            left = left.toInt(),
            top = match.groupValues[5].toInt(),
            right = match.groupValues[6].toInt(),
            bottom = match.groupValues[7].toInt(),
        )
    }

    private fun parseLabel(rest: String): Pair<String, String?> {
        if (rest == "-") return "-" to null
        val pipe = rest.indexOf(" | ")
        return if (pipe >= 0) {
            rest.substring(0, pipe) to rest.substring(pipe + 3)
        } else {
            rest to null
        }
    }
}

object A11yPreviewBuilder {
    private val skipClasses = setOf("FrameLayout", "ScrollView", "RecyclerView", "ViewGroup", "ProgressBar")

    fun build(text: String): List<A11yPreviewRow> {
        val roots = A11yTreeParser.parse(text)
        val rows = mutableListOf<A11yPreviewRow>()
        for (root in roots) {
            walk(root, rows)
        }
        return dedupe(rows)
    }

    fun sourceFrame(rows: List<A11yPreviewRow>): A11yBounds? {
        var frame: A11yBounds? = null
        for (row in rows) {
            val bounds = row.bounds?.takeIf { it.isValid() } ?: continue
            frame = frame?.union(bounds) ?: bounds
        }
        return frame
    }

    private fun walk(node: A11yNode, out: MutableList<A11yPreviewRow>) {
        val row = toPreviewRow(node)
        if (row != null) out.add(row)
        if (row == null || node.className in skipClasses) {
            for (child in node.children) walk(child, out)
        }
    }

    private fun toPreviewRow(node: A11yNode): A11yPreviewRow? {
        if (node.label == "-") return null
        val bounds = node.bounds?.takeIf { it.isValid() }
        return when {
            node.className == "Switch" -> {
                if (node.label.equals("On", true) || node.label.equals("Off", true)) return null
                val parts = node.label.split(" | ").map { it.trim() }
                val state = parts.lastOrNull()?.takeIf { it.equals("On", true) || it.equals("Off", true) }
                val title = parts.firstOrNull { !it.equals("On", true) && !it.equals("Off", true) } ?: "Switch"
                A11yPreviewRow(title, state, A11yPreviewKind.SWITCH, node.clickable, bounds)
            }
            node.className == "Button" || node.className == "ImageButton" -> {
                A11yPreviewRow(node.label.take(48), null, A11yPreviewKind.BUTTON, true, bounds)
            }
            node.className == "TextView" && node.viewId?.contains("collapsing_appbar") == true -> {
                A11yPreviewRow(node.label, "Screen title", A11yPreviewKind.SCREEN_TITLE, false, bounds)
            }
            node.className == "TextView" && node.viewId?.contains("category") == true -> {
                A11yPreviewRow(node.label, null, A11yPreviewKind.SECTION, false, bounds)
            }
            node.className == "LinearLayout" && node.clickable -> {
                val title = node.children.firstOrNull { it.className == "TextView" && it.viewId?.contains("title") == true }?.label
                    ?: node.label.takeIf { it != "-" }
                val summary = node.children.firstOrNull { it.className == "TextView" && it.viewId?.contains("summary") == true }?.label
                val rowBounds = bounds ?: node.children.mapNotNull { it.bounds?.takeIf { b -> b.isValid() } }
                    .fold(null as A11yBounds?) { acc, b -> acc?.union(b) ?: b }
                if (title != null) {
                    A11yPreviewRow(title, summary, A11yPreviewKind.ROW, true, rowBounds)
                } else {
                    null
                }
            }
            node.className == "TextView" && node.clickable -> {
                A11yPreviewRow(node.label, null, A11yPreviewKind.ROW, true, bounds)
            }
            node.className == "TextView" && node.label.length <= 80 -> {
                val kind = if (node.label.endsWith("?") || node.label.contains("Looking for")) {
                    A11yPreviewKind.TEXT
                } else if (node.label.length < 28 && node.children.isEmpty()) {
                    A11yPreviewKind.SECTION
                } else {
                    A11yPreviewKind.TEXT
                }
                A11yPreviewRow(node.label.take(120), null, kind, node.clickable, bounds)
            }
            else -> null
        }
    }

    private fun dedupe(rows: List<A11yPreviewRow>): List<A11yPreviewRow> {
        val seen = mutableSetOf<String>()
        return rows.filter { row ->
            val key = "${row.kind}:${row.title}:${row.subtitle}"
            seen.add(key)
        }
    }
}

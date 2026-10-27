package com.cyh128.hikari_novel.data.source.remote

import org.jsoup.nodes.Element

/**
 * Restores the deterministic paragraph permutation used by bilinovel's
 * chapterlog.js.
 *
 * The first N paragraphs stay in place. The remaining paragraph slots are
 * shuffled with an LCG seeded from the chapter id. Non-paragraph nodes are left
 * untouched, matching the browser script.
 */
object BiliNovelRestore {
    private const val DEFAULT_FIXED_LENGTH = 20

    fun restore(content: Element, params: ShuffleParams? = null) {
        val effective = params ?: ShuffleParams(
            fixedLength = DEFAULT_FIXED_LENGTH,
            seed = 0,
            multiplier = 0,
            increment = 0,
            modulus = 0
        )
        if (effective.modulus <= 0) return

        val childNodes = content.childNodes().toList()
        val slots = mutableListOf<Int>()
        val paragraphs = mutableListOf<Element>()
        childNodes.forEachIndexed { index, node ->
            if (node is Element && node.normalName() == "p" &&
                node.html().replace(Regex("""\s+"""), "").isNotEmpty()
            ) {
                slots += index
                paragraphs.add(node)
            }
        }
        if (paragraphs.isEmpty()) return

        val order = restoreOrder(paragraphs.size, effective)
        val restored = arrayOfNulls<Element>(paragraphs.size)
        order.forEachIndexed { sourceIndex, targetIndex ->
            restored[targetIndex] = paragraphs[sourceIndex]
        }
        slots.forEachIndexed { index, slot ->
            restored[index]?.let { content.replaceChildAt(slot, it) }
        }
    }

    fun restoreOrder(count: Int, params: ShuffleParams): List<Int> {
        if (count <= 0) return emptyList()
        val fixed = (0 until count).take(params.fixedLength.coerceAtLeast(0))
        val shuffled = (params.fixedLength.coerceAtLeast(0) until count).toMutableList()
        if (shuffled.size > 1 && params.modulus > 0) {
            var seed = params.seed
            for (index in shuffled.indices.reversed()) {
                seed = ((seed.toLong() * params.multiplier + params.increment) % params.modulus).toInt()
                val target = (seed.toDouble() / params.modulus * (index + 1)).toInt()
                    .coerceIn(0, index)
                val temporary = shuffled[index]
                shuffled[index] = shuffled[target]
                shuffled[target] = temporary
            }
        }
        return fixed + shuffled
    }

    data class ShuffleParams(
        val fixedLength: Int,
        val seed: Int,
        val multiplier: Int,
        val increment: Int,
        val modulus: Int
    )

    private fun Element.replaceChildAt(index: Int, child: Element) {
        val current = childNodes().getOrNull(index)
        if (current === child) return
        if (current != null) current.replaceWith(child) else appendChild(child)
    }
}

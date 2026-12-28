package com.gregmking.modemade.voice

import android.content.Context
import androidx.core.graphics.ColorUtils

/** The selected skin names these colors in its own resources, with a dark set beside the light one. */
data class PillColors(val bar: Int, val onBar: Int, val mark: Int, val end: Int, val onEnd: Int) {
    fun mix(other: PillColors, part: Float): PillColors {
        fun mix(from: Int, to: Int) = ColorUtils.blendARGB(from, to, part)
        return PillColors(
            mix(bar, other.bar), mix(onBar, other.onBar), mix(mark, other.mark),
            mix(end, other.end), mix(onEnd, other.onEnd),
        )
    }

    companion object {
        fun of(context: Context, problem: Boolean): PillColors {
            fun of(bar: Int, onBar: Int, mark: Int, end: Int, onEnd: Int) =
                PillColors(context.getColor(bar), context.getColor(onBar), context.getColor(mark), context.getColor(end), context.getColor(onEnd))
            return if (problem) of(R.color.problem, R.color.on_problem, R.color.on_problem, R.color.problem_action, R.color.on_problem_action)
            else of(R.color.capsule, R.color.on_capsule, R.color.capsule_mark, R.color.capsule_action, R.color.on_capsule_action)
        }
    }
}

/** Over whatever is being pressed. */
internal const val PRESSED = 0x40808080

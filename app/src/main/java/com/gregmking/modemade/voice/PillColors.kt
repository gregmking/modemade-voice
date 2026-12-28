package com.gregmking.modemade.voice

import android.content.Context
import androidx.core.graphics.ColorUtils

/** The selected skin names these colors in its own resources, with a dark set beside the light one. */
data class PillColors(val bar: Int, val onBar: Int, val action: Int, val onAction: Int) {
    fun mix(other: PillColors, part: Float): PillColors {
        fun mix(from: Int, to: Int) = ColorUtils.blendARGB(from, to, part)
        return PillColors(mix(bar, other.bar), mix(onBar, other.onBar), mix(action, other.action), mix(onAction, other.onAction))
    }

    companion object {
        fun of(context: Context, problem: Boolean): PillColors {
            fun of(bar: Int, onBar: Int, action: Int, onAction: Int) =
                PillColors(context.getColor(bar), context.getColor(onBar), context.getColor(action), context.getColor(onAction))
            return if (problem) of(R.color.problem, R.color.on_problem, R.color.problem_action, R.color.on_problem_action)
            else of(R.color.capsule, R.color.on_capsule, R.color.capsule_action, R.color.on_capsule_action)
        }
    }
}

/** Over whatever is being pressed. */
internal const val PRESSED = 0x40808080

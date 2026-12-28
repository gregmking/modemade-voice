package com.gregmking.modemade.voice

import org.json.JSONArray
import org.json.JSONObject

internal data class SpeechOptions(val verbatim: Boolean = false, val terms: List<String> = emptyList()) {
    fun config() = JSONObject().apply {
        put("mode", if (verbatim) "VERBATIM" else "SMART")
        if (terms.isNotEmpty()) put("customVocabulary", JSONArray(terms))
    }

    companion object {
        fun parse(input: String): List<String>? {
            val terms = input.lineSequence().map(String::trim).filter(String::isNotEmpty).distinct().toList()
            return terms.takeIf { it.size <= 1000 && it.all { term -> term.length <= 128 } }
        }
    }
}

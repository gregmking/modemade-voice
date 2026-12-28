package com.gregmking.modemade.voice

import android.content.Context
import com.gregmking.modemade.design.material.MaterialNotices

internal val skinLicenses: List<Pair<String, (Context) -> String>> = listOf(
    "Google Sans Flex" to MaterialNotices::googleSansFlexLicense,
    "Material Symbols" to MaterialNotices::materialSymbolsLicense,
    "MaterialKolor" to MaterialNotices::materialKolorLicense,
)

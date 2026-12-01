package com.timat.repartfin.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle

val Typography = Typography()

/** Tabular figures so amounts line up in columns. */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum")

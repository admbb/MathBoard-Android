package com.mathboard.nativeapp.ui.gemini

import androidx.compose.ui.geometry.Rect

interface MediaWindowState {
    var geoBounds: Rect?
    var geoGebraOpen: Boolean
    var geoGebraWindowMode: AiWindowMode
    var geoGebraMode: String
    var videoWindowMode: AiWindowMode
}

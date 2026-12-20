package com.mathboard.nativeapp.model

interface InkPageCodec {
    fun compact(page: NotePage): NotePage
    fun expand(page: NotePage): NotePage
}

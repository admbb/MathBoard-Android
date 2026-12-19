package com.mathboard.nativeapp.network

import okhttp3.OkHttpClient

/** Derived clients inherit the dispatcher and connection pool while retaining their own policies. */
internal object SharedHttpClient {
    val base: OkHttpClient = OkHttpClient.Builder().build()
}

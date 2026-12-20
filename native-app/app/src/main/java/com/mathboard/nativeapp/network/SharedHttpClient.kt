package com.mathboard.nativeapp.network

import okhttp3.OkHttpClient

/** Derived clients inherit the dispatcher and connection pool while retaining their own policies. */
object SharedHttpClient {
    val base: OkHttpClient = OkHttpClient.Builder().build()
}

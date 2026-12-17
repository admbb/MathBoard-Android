package com.mathboard.nativeapp.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import com.mathboard.nativeapp.MainActivity

/**
 * Stage 4: System-level VoiceInteractionService for global assistant invocation on Android 15.
 * Users can optionally set "MathBoard Orca AI" as the Digital Assistant App in Android Settings
 * to invoke the Gemini-style Orca AI overlay from anywhere on the tablet.
 */
class MathBoardVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
    }
}

class MathBoardVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return MathBoardVoiceInteractionSession(this)
    }
}

class MathBoardVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {
    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(MainActivity.EXTRA_OPEN_GEMINI_OVERLAY, true)
        }
        runCatching { context.startActivity(launchIntent) }
        finish()
    }
}

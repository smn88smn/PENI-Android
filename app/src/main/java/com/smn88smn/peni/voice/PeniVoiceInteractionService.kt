package com.smn88smn.peni.voice

import android.service.voice.VoiceInteractionService

/**
 * Lightweight system-owned entry point for PENI's assistant role.
 * Keep this service small; heavy work belongs in the session/app process.
 */
class PeniVoiceInteractionService : VoiceInteractionService()

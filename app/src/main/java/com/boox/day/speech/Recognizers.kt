package com.boox.day.speech

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognitionService

/**
 * Which speech recognizer BooxDay can use (Dec 2026). Android's default is whatever the tablet set,
 * and SpeechRecognizer.isRecognitionAvailable() only says that some recognizer exists. On the
 * owner's Note Air the only one was Home Assistant's Assist, guarded by BIND_VOICE_INTERACTION (a
 * permission only the system holds): binding to it threw a SecurityException and closed BooxDay.
 * So only a recognizer BooxDay may bind to counts, Google's first.
 */
internal object Recognizers {
    /** A recognizer the tablet offers: its service, and the permission a client needs to bind to it. */
    data class Candidate(val packageName: String, val className: String, val exported: Boolean, val permission: String?)

    /** Google's recognizers, in the order they are preferred. */
    private val GOOGLE = listOf("com.google.android.googlequicksearchbox", "com.google.android.tts", "com.google.android.as")

    /** The recognizer to use among [candidates], [granted] telling whether BooxDay holds a permission; null for none. */
    fun choose(candidates: List<Candidate>, granted: (String) -> Boolean): ComponentName? =
        candidates
            .filter { it.exported && (it.permission == null || granted(it.permission)) }
            .sortedBy { GOOGLE.indexOf(it.packageName).let { i -> if (i < 0) GOOGLE.size else i } }
            .firstOrNull()
            ?.let { ComponentName(it.packageName, it.className) }

    /** The recognizer to use on this tablet; null when it has none BooxDay may use. */
    fun usable(context: Context): ComponentName? {
        val services = runCatching {
            context.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), PackageManager.GET_META_DATA)
        }.getOrDefault(emptyList())
        val candidates = services.mapNotNull { it.serviceInfo }.map {
            Candidate(it.packageName, it.name, it.exported, it.permission)
        }
        return choose(candidates) { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }
}

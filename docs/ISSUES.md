# Known issues (for later)

## Voice recording crashes the app (found 2026-12-22, Note Air)

Starting a voice recording (Voice event dialog) closes BooxDay.

```
java.lang.SecurityException: Not allowed to bind to service Intent { act=android.speech.RecognitionService
    cmp=io.homeassistant.companion.android/.assist.service.AssistRecognitionService }
  at android.speech.SpeechRecognizer.startListening(SpeechRecognizer.java:288)
  at com.boox.day.speech.VoiceInputService.startListening(VoiceInputService.kt:156)
  at com.boox.day.speech.TranscriptionService.startTranscribing(TranscriptionService.kt:229)
  at com.boox.day.ui.dialogs.VoiceEventDialogKt$VoiceEventDialog$startRecording$1.invokeSuspend(VoiceEventDialog.kt:195)
```

Cause: the tablet's default speech recognizer is Home Assistant's Assist service, which doesn't let other apps
bind to it. `SpeechRecognizer.createSpeechRecognizer(context)` picks the system default, and the
`SecurityException` from `startListening` isn't caught.

To do: catch it (show "speech recognition isn't available" instead of crashing), and prefer a recognizer that
allows binding, e.g. `SpeechRecognizer.createSpeechRecognizer(context, ComponentName)` with Google's service when
installed, or BooxDay's own transcription (the AI endpoint) when one is set.

## Nextcloud doesn't connect (phase 10a)

Adding a Nextcloud account (calendar, maybe tasks) fails with "Couldn't connect. Try again". Not looked into yet;
see `OBSIDIAN_VAULT_PLAN.md`, phase 10a.

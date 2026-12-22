# Known issues (for later)

## Voice recording crashes the app (found 2026-12-22, Note Air): fixed 2026-12-22, tested on the Note Air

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

Fixed: Assist requires `android.permission.BIND_VOICE_INTERACTION`, which only the system can hold, and it is the
tablet's only recognizer (no Google app). `Recognizers` now counts only a recognizer BooxDay may bind to (exported,
no permission it lacks), Google's first, and `VoiceInputService` creates exactly that one; a start that still fails
shows "Speech recognition isn't available on this tablet" instead of closing the app. Without a usable recognizer,
voice input asks to be set up (AI transcription on the AI endpoint). Tests in `RecognizersTest`.

## Nextcloud doesn't connect (phase 10a): solved 2026-12-22

"Couldn't connect. Try again" is the sign-in's catch-all. The cause: `https://nc.unifile.nl/.well-known/caldav`
answers `301 -> http://nc.unifile.nl/remote.php/dav/` (https to http: Nextcloud behind a proxy without
`'overwriteprotocol' => 'https'`). dav4jvm refuses that redirect with a plain `DavException` ("Received redirect from
HTTPS to HTTP"), which BooxDay neither caught in discovery (only `HttpException`) nor mapped to a message. Checked
with one unauthenticated request per server: dc.unifile.nl and vve-gaasperdam.suite.soverin.nl redirect to https
correctly.

Fixed in BooxDay (`CalDavConnection`): a same-server well-known redirect to http is followed over https; an unusable
answer (not WebDAV, redirect to http) moves on to the typed address and then `/remote.php/dav/` instead of failing;
if nothing works, the message says what happened (for https→http it names `overwriteprotocol`); a failed sign-in is
logged. Tests in `CalDavConnectionTest`, `CalDavSignInOutcomeTest`.

Server side (recommended anyway): in nc.unifile.nl's `config/config.php`, `'overwriteprotocol' => 'https',`.

Solved: Nextcloud sync works since the owner added `proxy_hide_header Upgrade;` to the reverse proxy. So a second
cause: the proxy passed the backend's `Upgrade` header (HTTP/2 offered as h2/h2c) on ordinary HTTP/1.1 answers,
which OkHttp can't use; browsers and Nextcloud's own apps ignore it. The well-known redirect still goes to http
(checked after the fix); BooxDay's same-server https retry handles that, `overwriteprotocol` would still tidy it.

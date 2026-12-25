package vn.kiwi

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/** Nhờ dịch vụ này Kiwi chọn được làm "Trợ lý kỹ thuật số", và nút bên hông gọi được Kiwi. */
class KiwiAssist : VoiceInteractionService() {
    // Kiwi không cần biết màn hình đang hiện gì, nên bảo Android đừng chụp gửi sang.
    override fun onReady() { super.onReady(); setDisabledShowContext(VoiceInteractionSession.SHOW_WITH_ASSIST or VoiceInteractionSession.SHOW_WITH_SCREENSHOT) }
    override fun onLaunchVoiceAssistFromKeyguard() { if (Prefs(this).on("lock")) startActivity(listenIntent(this)) }
}

class KiwiSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(b: Bundle?): VoiceInteractionSession = object : VoiceInteractionSession(this) {
        override fun onShow(args: Bundle?, flags: Int) { super.onShow(args, flags); startAssistantActivity(listenIntent(context)); hide() }
    }
}

fun listenIntent(c: Context): Intent = Intent(c, ListenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

/**
 * Android buộc trợ lý phải khai báo một máy nghe. Kiwi không tự nghe mà chuyển cho máy nghe của Google,
 * để các app khác lỡ được trỏ vào đây vẫn gõ bằng giọng nói bình thường.
 */
class KiwiRecognizer : RecognitionService() {
    private var r: SpeechRecognizer? = null
    override fun onStartListening(i: Intent, cb: Callback) {
        val who = recognizerOf(this) ?: return cb.error(SpeechRecognizer.ERROR_CLIENT)
        r?.destroy()
        r = SpeechRecognizer.createSpeechRecognizer(this, who).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(b: Bundle) = cb.readyForSpeech(b)
                override fun onBeginningOfSpeech() = cb.beginningOfSpeech()
                override fun onRmsChanged(v: Float) = cb.rmsChanged(v)
                override fun onBufferReceived(b: ByteArray) = cb.bufferReceived(b)
                override fun onEndOfSpeech() = cb.endOfSpeech()
                override fun onError(e: Int) = cb.error(e)
                override fun onResults(b: Bundle) = cb.results(b)
                override fun onPartialResults(b: Bundle) = cb.partialResults(b)
                override fun onEvent(t: Int, b: Bundle?) {}
            })
            startListening(i)
        }
    }
    override fun onStopListening(cb: Callback) { r?.stopListening() }
    override fun onCancel(cb: Callback) { r?.cancel() }
    override fun onDestroy() { r?.destroy(); super.onDestroy() }
}

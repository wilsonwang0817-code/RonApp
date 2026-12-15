package com.eb210.rfinal;

import android.media.MediaRecorder;
import android.os.SystemClock;
import android.util.Log;

import com.maple.recorder.recording.AudioRecordConfig;
import com.maple.recorder.recording.MsRecorder;
import com.maple.recorder.recording.PullTransport;
import com.maple.recorder.recording.Recorder;

import java.io.File;

/**
 * 調音器與送氣練習共用的錄音：VOICE_RECOGNITION 錄音來源、麥克風暖機、偵測「提示出現前就開始念」。
 * (原本寫在 PronunciationTunerActivity 裡，送氣練習也需要一模一樣的錄音方式，抽出來共用。)
 */
final class TunerRecorder {

    private static final String TAG = "TunerRecorder";

    /**
     * 麥克風從 startRecording() 到真正收到聲音之間有硬體暖機延遲，一按下就念的話開頭的爆破音會被吃掉
     * (實測「ㄅㄛ」只收到「ㄛ」)。先錄一小段暖機，暖機結束才提示「現在請念」。
     */
    static final long MIC_WARMUP_MS = 300;
    /** 麥克風回報的音量(類似 dB)：背景約 40~48、說話約 70~80；暖機期間超過這個值就視為太早開始念。 */
    static final double EARLY_SPEECH_AMPLITUDE = 60;

    private Recorder recorder;
    private File file;
    private volatile long startMs;
    private volatile long promptDelayMs = MIC_WARMUP_MS;
    private volatile boolean spokeTooEarly;
    /** 每段(chunk)的最大音量，判斷有沒有說話用；錄音執行緒寫、主執行緒讀。 */
    private final java.util.List<Double> levels = java.util.Collections.synchronizedList(new java.util.ArrayList<>());

    /** 開始錄到 file；失敗回傳 false(呼叫端顯示錯誤訊息)。 */
    boolean start(File file) {
        return start(file, MIC_WARMUP_MS);
    }

    /** 同上，但提示「請說」要等 promptDelayMs 才出現；這段時間內有說話音量就算太早開始念。 */
    boolean start(File file, long promptDelayMs) {
        this.promptDelayMs = Math.max(MIC_WARMUP_MS, promptDelayMs);
        try {
            this.file = file;
            // 預設的 AudioSource.MIC 在不少手機上會套用系統降噪，容易把短促的塞音爆破聲當成雜訊濾掉。
            // 注意：改用四個參數都自訂的建構子時，這個函式庫寫出來的 wav 檔頭取樣率會壞掉，
            // 所以維持用預設建構子(已知檔頭正常)，只用 setAudioSource() 單獨改錄音來源。
            AudioRecordConfig config = new AudioRecordConfig();
            config.setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION);
            recorder = MsRecorder.wav(file, config, new PullTransport.Default()
                    .setOnAudioChunkPulledListener(chunk -> {
                        levels.add(chunk.maxAmplitude());
                        // 提示「現在請念」出現前就有說話音量：太早念的話爆破會落在麥克風還沒啟動的空白裡
                        if (SystemClock.elapsedRealtime() - startMs < promptDelayMs
                                && chunk.maxAmplitude() > EARLY_SPEECH_AMPLITUDE) {
                            spokeTooEarly = true;
                        }
                    }));
            spokeTooEarly = false;
            levels.clear();
            startMs = SystemClock.elapsedRealtime();
            recorder.startRecording();
            return true;
        } catch (Exception e) {
            Log.e(TAG, "開始錄音失敗", e);
            recorder = null;
            return false;
        }
    }

    boolean isRecording() {
        return recorder != null;
    }

    /** 停止錄音；回傳錄好的檔案，沒錄到(檔案不存在或是空的)時回傳 null。 */
    File stop() {
        if (recorder == null) {
            return null;
        }
        try {
            recorder.pauseRecording();
            recorder.stopRecording();
        } catch (Exception e) {
            Log.e(TAG, "停止錄音失敗", e);
        }
        recorder = null;
        return file != null && file.exists() && file.length() > 0 ? file : null;
    }

    /** 這次錄音有沒有人說話(最大音量比背景高夠多，見 SpeechPresence)。 */
    boolean heardSpeech() {
        synchronized (levels) {
            return SpeechPresence.heard(levels);
        }
    }

    /** 這次錄音是否在提示出現前就開始念(開頭可能沒錄到)。 */
    boolean spokeTooEarly() {
        return spokeTooEarly;
    }

    /** Activity 關閉時呼叫，錄音中就直接停掉。 */
    void release() {
        if (recorder != null) {
            try {
                recorder.stopRecording();
            } catch (Exception ignored) {
                // Activity 已在關閉
            }
            recorder = null;
        }
    }
}

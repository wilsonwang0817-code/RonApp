package com.eb210.rfinal;

import android.content.Context;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;
import android.speech.tts.TextToSpeech;
import android.util.Log;
import android.widget.Toast;

import java.io.File;
import java.util.Locale;

/**
 * 練習畫面共用的聲音小工具：
 * - 慢速播放標準音(0.6 倍速、音高不變；SoundPool 的速率會連音高一起變，所以改用 MediaPlayer)
 * - 播放自己剛剛的錄音(「▶ 聽我念的」)
 * - 用手機內建語音把結果念出來(不識字的小朋友也聽得懂)
 * 一次只播一個聲音；離開畫面時呼叫 release。
 */
final class PracticeAudio {

    private static final String TAG = "PracticeAudio";
    static final float SLOW_SPEED = 0.6f;

    private final Context context;
    private MediaPlayer player;
    private TextToSpeech tts;
    private boolean ttsReady;

    PracticeAudio(Context context) {
        this.context = context.getApplicationContext();
    }

    /** 播放 res/raw 的標準音；slow 為 true 時 0.6 倍速。 */
    void playResource(int resId, boolean slow) {
        play(Uri.parse("android.resource://" + context.getPackageName() + "/" + resId), slow);
    }

    /** 播放檔案(補償後的標準音或自己的錄音)。 */
    void playFile(File file, boolean slow) {
        if (file == null || !file.exists() || file.length() == 0) {
            Toast.makeText(context, "還沒有錄音，先按麥克風念一次", Toast.LENGTH_SHORT).show();
            return;
        }
        play(Uri.fromFile(file), slow);
    }

    private void play(Uri uri, boolean slow) {
        stop();
        try {
            player = new MediaPlayer();
            player.setDataSource(context, uri);
            player.prepare();
            if (slow) {
                player.setPlaybackParams(new PlaybackParams().setSpeed(SLOW_SPEED).setPitch(1f));
            }
            player.setOnCompletionListener(mp -> stop());
            player.start();
        } catch (Exception e) {
            Log.e(TAG, "播放失敗：" + uri, e);
            stop();
            Toast.makeText(context, "播放失敗，請再試一次", Toast.LENGTH_SHORT).show();
        }
    }

    void stop() {
        if (player != null) {
            try {
                player.release();
            } catch (Exception ignored) {
            }
            player = null;
        }
    }

    /** 把結果念出來；符號(✓、⚠ 等)先拿掉，換行當停頓。 */
    void speak(CharSequence text) {
        if (text == null || text.length() == 0) {
            return;
        }
        final String clean = text.toString().replaceAll("[✓✔⚠▸▾▶🔊]", "").replace('\n', '，').trim();
        if (tts == null) {
            tts = new TextToSpeech(context, status -> {
                ttsReady = status == TextToSpeech.SUCCESS;
                if (ttsReady) {
                    tts.setLanguage(Locale.TAIWAN);
                    tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "result");
                } else {
                    Toast.makeText(context, "這支手機沒有中文語音，無法念出結果", Toast.LENGTH_SHORT).show();
                }
            });
            return;
        }
        if (ttsReady) {
            tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "result");
        }
    }

    interface TextSource {
        CharSequence get();
    }

    interface FileSource {
        File get();
    }

    /**
     * 在 anchor(結果文字)正下方插入一排「🔊 念結果」「▶ 聽我念的」按鈕，不用改各畫面的 layout。
     * anchor 的父層要是 LinearLayout。回傳這一排，有結果時設 VISIBLE、清掉結果時設 GONE。
     */
    android.view.View addResultRow(android.view.View anchor, TextSource verdict, FileSource recording) {
        Context c = anchor.getContext();
        android.widget.LinearLayout row = new android.widget.LinearLayout(c);
        row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER);
        android.widget.Button speakBtn = new android.widget.Button(c);
        speakBtn.setText("🔊 念結果");
        speakBtn.setOnClickListener(v -> speak(verdict.get()));
        android.widget.Button mineBtn = new android.widget.Button(c);
        mineBtn.setText("▶ 聽我念的");
        mineBtn.setOnClickListener(v -> playFile(recording.get(), false));
        int m = (int) (6 * c.getResources().getDisplayMetrics().density);
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(m, m, m, 0);
        row.addView(speakBtn, lp);
        row.addView(mineBtn, new android.widget.LinearLayout.LayoutParams(lp));
        row.setVisibility(android.view.View.GONE);
        android.view.ViewGroup parent = (android.view.ViewGroup) anchor.getParent();
        parent.addView(row, parent.indexOfChild(anchor) + 1, new android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
        ((android.widget.LinearLayout.LayoutParams) row.getLayoutParams()).gravity = android.view.Gravity.CENTER_HORIZONTAL;
        return row;
    }

    void release() {
        stop();
        if (tts != null) {
            tts.shutdown();
            tts = null;
        }
    }
}

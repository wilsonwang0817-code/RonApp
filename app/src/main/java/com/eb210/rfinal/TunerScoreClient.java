package com.eb210.rfinal;

import android.util.Log;

import java.io.BufferedReader;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * 把錄音送到後端 /tuner_score 評分(調音器與送氣練習共用)。回傳的 JSON 含整字分數 score，
 * 以及 ㄅㄆㄉㄊㄍㄎ 開頭的字才有的 plosive(送氣長度 vot_ms、判斷 feedback)。
 * 會連網，必須在背景執行緒呼叫。
 */
final class TunerScoreClient {

    private static final String TAG = "TunerScoreClient";
    static final String TUNER_SCORE_URL = BuildConfig.SERVER_URL + "/tuner_score";
    private static final String BOUNDARY = "-------------tunerscore";

    private TunerScoreClient() {
    }

    /** target 是這個字正確的完整注音(例如「ㄆㄚˋ」)；失敗(網路、伺服器錯誤)回傳 null。 */
    static String score(File file, String target) {
        try {
            HttpURLConnection connection = (HttpURLConnection) new URL(TUNER_SCORE_URL).openConnection();
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(30000);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + BOUNDARY);
            connection.setDoOutput(true);

            try (DataOutputStream os = new DataOutputStream(connection.getOutputStream())) {
                writeTextParameter(os, "target", target);
                writeFileParameter(os, "file", file);
                os.writeBytes("--" + BOUNDARY + "--");
            }

            int responseCode = connection.getResponseCode();
            InputStreamReader streamReader = responseCode == HttpURLConnection.HTTP_OK
                    ? new InputStreamReader(connection.getInputStream())
                    : new InputStreamReader(connection.getErrorStream());
            try (BufferedReader in = new BufferedReader(streamReader)) {
                StringBuilder response = new StringBuilder();
                String line;
                while ((line = in.readLine()) != null) {
                    response.append(line);
                }
                if (responseCode != HttpURLConnection.HTTP_OK) {
                    Log.e(TAG, "HTTP " + responseCode + ": " + response);
                    return null;
                }
                return response.toString();
            }
        } catch (IOException e) {
            Log.e(TAG, "評分請求失敗", e);
            return null;
        }
    }

    private static void writeTextParameter(DataOutputStream os, String name, String value) throws IOException {
        String lineEnd = "\r\n";
        String parameter = "--" + BOUNDARY + lineEnd
                + "Content-Disposition: form-data; name=\"" + name + "\"" + lineEnd
                + lineEnd
                + value + lineEnd;
        os.write(parameter.getBytes("UTF-8"));
    }

    private static void writeFileParameter(DataOutputStream os, String name, File file) throws IOException {
        os.writeBytes("--" + BOUNDARY + "\r\n");
        os.writeBytes("Content-Disposition: form-data; name=\"" + name + "\"; filename=\"" + file.getName() + "\"\r\n");
        os.writeBytes("Content-Type: application/octet-stream\r\n\r\n");
        byte[] buffer = new byte[4096];
        int bytesRead;
        try (FileInputStream fis = new FileInputStream(file)) {
            while ((bytesRead = fis.read(buffer)) != -1) {
                os.write(buffer, 0, bytesRead);
            }
        }
        os.writeBytes("\r\n");
    }
}

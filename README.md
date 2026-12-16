# Ron App：結合聽力補償之國台語發音矯正系統（Android）

國立雲林科技大學資訊工程系實務專題。手機 App 先用耳機量測使用者的聽力，再依聽力把國語、台語的標準音調整到聽得清楚，讓使用者跟著念並取得回饋。

## 功能

| 功能 | 說明 |
|---|---|
| 聽力測試 | 環境噪音檢測 → 二分法粗估 → 1 dB 滑軌微調，六個頻率（250～8000 Hz） |
| 耳機校正 | 以聽力正常者為基準，每副耳機、每個音量各一份校正檔 |
| 聽力補償 | 現行／半增益／NAL-R 三種處方、PCHIP 增益曲線、WDRC 動態壓縮、峰值限幅 |
| 單詞練習 | 國語、台語課程；個人化補償播放、慢速 0.6 倍、語音辨識評分 |
| 錯題練習 | 自動收集念錯的字，可排序、單字整音節評分 |
| 送氣練習 | ㄅㄆ／ㄉㄊ／ㄍㄎ 對比字，以 VOT（送氣時間）回饋 |
| 念讀流暢 | 比較念讀時間與停頓，依個人起點逐步設定目標 |
| 其他 | 多使用者、說明卡、三段字體大小、練習報告分享、連續練習天數與每日提醒 |

- **接手／第一次執行請先看：[`changelog/交接指南_從GitHub執行.md`](changelog/交接指南_從GitHub執行.md)**（要拿到哪些東西、`local.properties` 怎麼設、怎麼確認連上伺服器、常見問題）
- 詳細說明（每個功能的程式位置、方法與參數）：[`changelog/交接報告_2026-12.md`](changelog/交接報告_2026-12.md)

## 建置

需要 Android Studio、JDK 17 以上（AGP 8.6、Gradle 8.7、compileSdk 34、minSdk 23）。完整步驟見[交接指南](changelog/交接指南_從GitHub執行.md)。

```bash
./gradlew assembleDebug          # 編譯 debug APK
./gradlew testDebugUnitTest      # 87 項單元測試
```

### 伺服器設定（選填）

語音辨識評分、送氣分析、聲調圖、台語語音合成需要另外的後端伺服器，**伺服器程式與位址不包含在本倉庫**。
在專案根目錄的 `local.properties`（不進 git）加入：

```properties
server.host=<伺服器 IP 或網域>
server.port=<連接埠>
server.cert=secrets/server_cert.pem   # 伺服器的公開憑證（App 會釘選這張憑證；不是私鑰）
```

沒有設定時 App 仍可編譯與執行，聽力測試、聽力補償、念讀流暢、錯題清單等手機端功能可正常使用，需要伺服器的功能則無法連線。

正式版簽章同樣放在 `local.properties`：`release.storeFile`、`release.storePassword`、`release.keyAlias`、`release.keyPassword`。

## 第三方資源

- 字型：注音粉圓 Bpmf Huninn（Apache License 2.0），授權文字在 `app/src/main/assets/licenses/`
- 套件：AndroidX、Material Components、Glide、Gson、Volley、Apache Commons Math、RecordWav、JUnit

# 交接指南：從 GitHub 下載到 App 跑起來

> 寫給接手的人。照順序做完，就能從 GitHub 下載程式、編譯、裝到手機，並連上評分伺服器。
> 功能細節（每個功能的程式位置、方法與參數）請看 [`交接報告_2026-12.md`](交接報告_2026-12.md)。

GitHub：<https://github.com/wilsonwang0817-code/RonApp>

---

## 一、交接清單：要拿到哪些東西

GitHub 上的程式**刻意不含**伺服器位址、憑證和簽章金鑰。以下東西要另外跟前一屆或指導老師拿：

| # | 項目 | 在 GitHub 上嗎 | 放到哪裡 | 沒有會怎樣 |
|---|---|---|---|---|
| 1 | App 程式碼 | ✅ | `git clone` 下來 | — |
| 2 | 交接報告、變更總整理 | ✅ | `changelog/` | — |
| 3 | 伺服器 IP 與連接埠 | ❌ | `local.properties` 的 `server.host`、`server.port` | 能編譯、能用手機端功能，但評分功能連不上 |
| 4 | 伺服器憑證 `server_cert.pem`（**公開憑證，不是私鑰**） | ❌ | 專案根目錄 `secrets/server_cert.pem` | 同上，HTTPS 連線會被 Android 拒絕 |
| 5 | 校內網路或 VPN | — | 手機連校內 Wi-Fi 或 VPN | 連不到伺服器 |
| 6 | 伺服器帳號（要改後端或重啟時才需要） | ❌ | 向指導老師申請 | 不能改後端程式 |
| 7 | 正式版簽章金鑰（要發布 release 版才需要） | ❌ | 自己保管，路徑寫在 `local.properties` | debug 版不受影響 |

> 伺服器的私鑰（`key.pem`）只留在伺服器上，**不要**複製到 App 專案、不要傳到聊天軟體或放進 git。App 只需要公開憑證。

---

## 二、需要安裝的軟體

| 軟體 | 版本 | 說明 |
|---|---|---|
| Android Studio | 2024.2（Ladybug）以後 | 內建 JDK 與 Android SDK 管理 |
| JDK | 17 以上 | Android Studio 內建的即可；用命令列編譯時才要另外裝 |
| Android SDK | Platform 34 | Android Studio 第一次開專案會提示安裝 |
| Git | 任意 | 下載程式用 |
| 手機 | Android 6.0（API 23）以上 | 要開「開發人員選項 → USB 偵錯」 |

專案本身的版本已經寫死在檔案裡，不用改：AGP 8.6（`build.gradle`）、Gradle 8.7（`gradle/wrapper/gradle-wrapper.properties`）、compileSdk 34、minSdk 23（`app/build.gradle`）。

---

## 三、步驟

### 步驟 1：下載程式

```bash
git clone https://github.com/wilsonwang0817-code/RonApp.git
cd RonApp
```

### 步驟 2：用 Android Studio 開啟

1. Android Studio → **Open** → 選 `RonApp` 資料夾。
2. 等右下角 Gradle Sync 跑完（第一次會下載套件，約 5～10 分鐘）。
3. Android Studio 會自動在專案根目錄建立 `local.properties`，裡面只有一行 `sdk.dir=...`。

> 如果 Sync 出現「requires Java 17」：**File → Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK** 選 17 以上（例如內建的 `jbr-17` 或 `jbr-21`）。
> 用命令列編譯時，則是把環境變數 `JAVA_HOME` 設成 JDK 17，或在 `gradle.properties` 加一行 `org.gradle.java.home=你的 JDK 路徑`（這行是個人電腦路徑，**不要提交**）。

### 步驟 3：設定伺服器（這一步決定能不能評分）

打開專案根目錄的 `local.properties`（這個檔案在 `.gitignore` 裡，不會被提交），在 `sdk.dir` 下面加三行：

```properties
sdk.dir=C\:\\Users\\你的帳號\\AppData\\Local\\Android\\Sdk
server.host=伺服器 IP
server.port=伺服器連接埠
server.cert=secrets/server_cert.pem
```

| 設定 | 意思 | 注意 |
|---|---|---|
| `server.host` | 伺服器 IP 或網域 | 必須和憑證上的 CN／SAN 一模一樣，否則 HTTPS 會失敗 |
| `server.port` | App 連的連接埠 | 沒寫時預設 443 |
| `server.cert` | 憑證檔路徑，相對於專案根目錄 | 沒寫時不會釘選憑證，自簽憑證會被拒絕 |

接著建立資料夾並放入憑證：

```
RonApp/
├─ secrets/
│   └─ server_cert.pem     ← 拿到的伺服器公開憑證（已列入 .gitignore）
├─ local.properties        ← 剛剛加的三行
└─ app/
```

憑證檔的內容應該以 `-----BEGIN CERTIFICATE-----` 開頭。如果手上沒有這個檔案，但能連到伺服器，可以直接從伺服器抓：

```bash
openssl s_client -connect 伺服器IP:連接埠 -showcerts </dev/null | openssl x509 > secrets/server_cert.pem
```

### 步驟 4：編譯並裝到手機

- **Android Studio**：手機用 USB 接上電腦 → 上方裝置選手機 → 按 ▶ Run。
- **命令列**：

```bash
./gradlew assembleDebug           # 產生 app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug            # 直接裝到接上的手機
./gradlew testDebugUnitTest       # 87 項單元測試，應全部通過
```

### 步驟 5：確認有連上伺服器

1. 手機連校內 Wi-Fi 或 VPN，打開 App。
2. 主畫面**沒有**跳出「連不上伺服器」就代表連線成功（App 一打開會自動呼叫 `/test_connection`）。
3. 進「單詞練習」念一個詞，有出現分數就代表評分正常。

還是連不上的話，檢查編譯時產生的兩個檔案：

| 檔案 | 應該看到 |
|---|---|
| `app/build/generated/source/buildConfig/debug/com/eb210/rfinal/BuildConfig.java` | `SERVER_URL = "https://你的IP:連接埠"`；如果是 `https://server.invalid`，代表 `server.host` 沒讀到 |
| `app/build/generated/serverRes/xml/network_security_config.xml` | `<domain>你的IP</domain>` 和 `@raw/server_cert`；如果只有 `base-config`，代表 host 或 cert 沒設好 |

---

## 四、這些設定在程式裡是怎麼運作的

設定集中在 `app/build.gradle`，Java 程式不需要改。

```
local.properties
  ├─ server.host + server.port ──▶ BuildConfig.SERVER_URL ──▶ 7 支 Java 程式組網址
  │                                                           （MainActivity、MainActivitya、MainActivity2、
  │                                                             MainActivity3、MainActivityc、PreTestPage、
  │                                                             TunerScoreClient）
  ├─ server.cert ──▶ generateServerRes（Gradle task，每次編譯前執行）
  │                   ├─ build/generated/serverRes/raw/server_cert.pem
  │                   └─ build/generated/serverRes/xml/network_security_config.xml
  │                        （只對這台主機信任這張憑證，其他網站照系統預設）
  └─ release.*  ──▶ signingConfigs.release（沒設定時 release 版不簽章）
```

| 要改什麼 | 改哪裡 | 要不要改 Java |
|---|---|---|
| 伺服器換 IP 或連接埠 | `local.properties` 的 `server.host`／`server.port`，重新編譯安裝 | 不用 |
| 伺服器換憑證 | 換掉 `secrets/server_cert.pem`，重新編譯安裝 | 不用 |
| 新增一個 API | Java 裡寫 `BuildConfig.SERVER_URL + "/新路徑"` | 要 |
| 發布正式版 | `local.properties` 加簽章四行（見第五章） | 不用 |

> 伺服器換 IP 時，伺服器憑證也要重發，CN 和 SAN 都要寫新 IP；舊憑證上的 IP 對不上，Android 會直接拒絕連線。換憑證後，**舊版 App 會全部連不上**，要重新安裝新版。

---

## 五、發布正式版（選做）

原本寫死在程式裡的簽章密碼已經移除，簽章金鑰也沒有放在 GitHub 上。要發布 release 版時，建議**自己建一把新的金鑰**：

```bash
keytool -genkeypair -v -keystore ronapp-release.jks -alias ronapp -keyalg RSA -keysize 2048 -validity 10000
```

然後在 `local.properties` 加（金鑰檔請放在專案外，或放在 `secrets/`）：

```properties
release.storeFile=secrets/ronapp-release.jks
release.storePassword=你的密碼
release.keyAlias=ronapp
release.keyPassword=你的密碼
```

```bash
./gradlew assembleRelease     # 或 bundleRelease 產生 .aab
```

> 用新金鑰簽的 App 無法「覆蓋安裝」在舊版上，要先移除舊版（手機上的練習紀錄會一起清掉）。

---

## 六、常見問題

| 狀況 | 原因 | 解法 |
|---|---|---|
| Gradle Sync 失敗：requires Java 17 | Gradle 用到舊 JDK | 步驟 2 的 Gradle JDK 設定 |
| `SDK location not found` | `local.properties` 沒有 `sdk.dir` | 用 Android Studio 開一次，或手動加 `sdk.dir` |
| 主畫面跳「連不上伺服器」 | 沒連校內網路、`server.host` 沒設、伺服器沒開 | 依步驟 5 檢查兩個產生檔；用瀏覽器開 `https://IP:埠/test_connection` 看伺服器有沒有回應 |
| Logcat 出現 `SSLHandshakeException`／`Trust anchor not found` | 憑證檔不對或沒放 | 重新取得 `server_cert.pem`，確認路徑和 `server.cert` 一致 |
| Logcat 出現 `Hostname ... not verified` | 憑證上的 IP 和 `server.host` 不同 | 伺服器重發憑證，或改用憑證上的位址 |
| 改了 `local.properties` 沒反應 | 舊的產生檔還在 | Build → Clean Project 後再編譯 |
| 安裝時 `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | 手機上的舊版用不同金鑰簽章 | 先移除手機上的舊版 |
| 聽力測試聲音大小怪怪的 | 換了耳機或沒校正 | 聽力結果頁長按標題「測試結果」做耳機校正（見交接報告 4.3） |

---

## 七、不需要伺服器就能用的功能

沒設定伺服器時 App 照樣能編譯和執行，以下功能完全在手機上計算：聽力測試、耳機校正、聽力補償與試聽、念讀流暢、錯題清單、發音指導、多使用者、練習報告、連續天數與提醒。

需要伺服器的功能：單詞練習評分（國語 `/call4`、台語 `/call`）、單字練習評分與送氣分析（`/tuner_score`）、聲調練習（`/call2`、`/call3`）、台語 TTS（`/tts_android`、`/call5`）。

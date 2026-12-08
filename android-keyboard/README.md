# 說寫鍵盤（Android）

注音＋英文的 Android 鍵盤，多一個 🎤 鍵：講話之後自動去贅字、處理改口、理順脈絡、選對字，再打進輸入框。

## 功能

- **注音鍵盤**：台灣標準大千式排列，空白鍵＝一聲，按聲調完成一個字
- **整句選字**：15 萬筆詞庫，依詞頻自動挑整句最合理的字；候選列可以改選，選過的詞會記住、下次優先
- **聯想詞**：打完一個詞會建議下一個字詞
- **英文鍵盤**（Shift 點兩下＝大寫鎖定）、**數字符號頁**（全形中文標點）
- **🎤 說寫**：按下開始錄音，按「完成」後送去辨識＋整理，結果直接打進輸入框
  - 辨識：Gemini（用免費額度）
  - 整理：預設由 Gemini 一起完成（免費）；可改用 Claude Haiku 5.5 或 Claude Sonnet 5.5
  - 整理方式：自然整理／只修字／條列重點／正式書面／訊息口吻（鍵盤上方 ✨ 可快速切換）
  - 會依照正在用的 App（例如 LINE、Gmail）決定語氣
  - 個人詞庫：人名、術語、「錯字 => 正確」
  - 密碼欄位不會啟用語音

## 安裝

1. 把 `SayWriteKeyboard.apk` 傳到手機安裝（要允許「安裝不明來源的應用程式」）
2. 打開「說寫鍵盤」App，依序按：啟用鍵盤 → 切換成說寫鍵盤 → 允許使用麥克風
3. 到 https://aistudio.google.com/apikey 免費申請 Gemini 金鑰，貼到設定裡
4. （選用）想用 Claude 整理，到 platform.claude.com 申請 Claude 金鑰並選擇 Haiku 5.5 或 Sonnet 5.5

## 費用

- Gemini 免費額度：不用錢，但有次數限制，而且 Google 可能用免費額度的資料改進產品
- Claude Haiku 5.5：每次整理通常只有幾百個 token，大約 US$0.0005 以下
- Claude Sonnet 5.5：大約貴 20 倍，品質較好

## 自己編譯

需要 JDK 17+、Android SDK（platform 35、build-tools 35）、Gradle 8.14：

```
cd android-keyboard
gradle assembleDebug        # APK 在 app/build/outputs/apk/debug/
gradle testDebugUnitTest    # 注音選字的測試
```

## 程式結構

| 檔案 | 內容 |
|---|---|
| `SayWriteIME.kt` | 輸入法主體：按鍵處理、組字、候選列、語音面板 |
| `KeyboardView.kt` | 鍵盤排列與繪製 |
| `ZhuyinComposer.kt` | 注音音節（聲母／介音／韻母／聲調） |
| `ZhuyinDict.kt` | 詞庫載入、整句選字、學習、聯想詞 |
| `VoiceEngine.kt` | 錄音、Gemini 辨識、Claude 整理 |
| `SettingsActivity.kt` | 設定頁 |

## 詞庫來源

`app/src/main/assets/zhuyin.tsv.gz` 由 [jszhuyin](https://github.com/timdream/jszhuyin)（MIT）所附的詞庫轉出，
原始資料來自[小麥注音](https://github.com/openvanilla/McBopomofo)（MIT）。轉換程式：`tools/extract_jszhuyin.js`。

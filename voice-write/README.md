# 說寫 — 講出來，幫你整理好

一個類似 Typeless 的語音聽寫 App：你講話，它幫你

- 去掉口頭禪、贅字和重複（嗯、那個、就是、然後然後）
- 處理改口（「三點，不對，四點」→ 只留「四點」）
- 依上下文挑對同音字、專有名詞（可以加自己的詞庫）
- 加上標點、分段、理順脈絡

## 使用方式

1. 用 Chrome、Edge 或 Safari 打開 `index.html`（需要透過 https 或 localhost，麥克風才能用）。
   本機測試：`cd voice-write && python3 -m http.server`，然後開 http://localhost:8000
2. 點「設定」貼上 Claude API 金鑰（在 platform.claude.com 取得）。金鑰只存在你的瀏覽器 localStorage。
3. 按麥克風講話，講完再按一次，就會自動整理。快捷鍵：Ctrl/⌘ + Shift + Space。

整理方式有：自然整理、只修字、條列重點、正式書面、訊息口吻。
整理完還可以輸入「再短一點」「改成英文」之類的要求再修一次。
可以在手機瀏覽器選「加入主畫面」當成 App 使用。

沒有金鑰時只會做基本的口頭禪清理和詞庫替換。

## 運作方式

- 語音辨識：瀏覽器內建的 Web Speech API（Firefox 不支援）
- 整理：Claude API（預設 `claude-opus-5-5`，effort `low` 以求速度；設定裡可改用 Sonnet 5.5 / Haiku 5.5），串流顯示結果
- 原始辨識文字放在 `<transcript>` 裡送出，並要求模型只整理、不執行裡面的請求
- 歷史紀錄最多保留 100 筆，存在 localStorage

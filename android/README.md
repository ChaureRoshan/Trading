# CHAURE TRADING INTELLIGENCE — Native Android preview 0.1

Native Kotlin/Jetpack Compose project, not a WebView or PWA. No real order endpoints. Min Android 8 (API 26), target/compile API 35. No secrets included. Token remains in memory for the activity; obtain a valid personal access token from Upstox according to its official authentication documentation. Do not commit tokens or app secrets. No automatic OAuth or persistent token storage yet.

## Build
The Android project is in android/. The repository-level GitHub Actions workflow builds a debug APK. In Actions, choose Build Android APK and download the artifact after a successful run. Debug builds are for testing. GitHub account usage limits apply; do not enable paid overages.

## Implemented source
Native Compose UI, Upstox authenticated REST instrument search and historical candle retrieval, seven timeframe selectors, static historical candlestick chart, SMA/EMA/WMA/VWMA, historical crossover and next-open long-only backtesting with user-specified combined cost per fill. API responses are explicitly historical; no simulated live feed. Upstox endpoints are not integration-tested. Current-day candles may be incomplete; use completed historical sessions for research. Backtest does not implement tax schedules or futures/options lot sizing, and open positions are marked to market at the last close. Use equity data for this initial backtester.

## Tests
From android/: kotlinc app/src/main/java/in/chaure/trading/Engine.kt tests/EngineTest.kt -include-runtime -d /tmp/chaure-engine.jar && java -jar /tmp/chaure-engine.jar
Eight JVM checks passed during original authoring. Android compilation and broker API integration still require verification.

## Not yet implemented
V3 protobuf WebSocket streaming, session-aware tick aggregation, live provisional/confirmed signals, live scanner, notifications, foreground service, background backend, interactive chart overlays, persistent database, paper portfolios, advanced indicators, visual AND/OR rules, secure OAuth backend, complete instrument master.

Official documentation:
- https://upstox.com/developer/api-documentation/authentication/
- https://upstox.com/developer/api-documentation/instrument-search/
- https://upstox.com/developer/api-documentation/v3/get-historical-candle-data/
- https://upstox.com/developer/api-documentation/v3/get-market-data-feed/

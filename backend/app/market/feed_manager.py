from __future__ import annotations
import asyncio
import json
import logging
import time
from datetime import datetime, timezone
from typing import Callable, Dict, List, Optional, Set

import httpx

from backend.app.market.candle_aggregator import (
    CandleAggregator, TIMEFRAME_MINUTES,
)
from backend.app.indicators.moving_averages import compute_ma
from backend.app.signals.crossover import CrossoverEngine, CrossoverSignal

logger = logging.getLogger("chaure.feed")

WS_AUTH_URL = "https://api.upstox.com/v3/feed/market-data-feed/authorize"


class FeedStatus:
    DISCONNECTED = "DISCONNECTED"
    CONNECTING = "CONNECTING"
    CONNECTED = "CONNECTED"
    LIVE = "LIVE"
    DELAYED = "DELAYED"
    ERROR = "ERROR"


class FeedManager:
    def __init__(self):
        self.status = FeedStatus.DISCONNECTED
        self.last_tick_time: Optional[float] = None
        self.last_error: Optional[str] = None
        self._token: Optional[str] = None
        self._subs: Set[str] = set()
        self._aggs: Dict[str, Dict[str, CandleAggregator]] = {}
        self._strategies: List[dict] = []
        self._ws = None
        self._running = False
        self._signal_cbs: List[Callable] = []
        self._tick_cbs: List[Callable] = []
        self._intrabar = CrossoverEngine()
        self._confirmed = CrossoverEngine()

    def set_access_token(self, token: str):
        self._token = token

    def subscribe(self, keys: List[str]):
        for k in keys:
            self._subs.add(k)
            if k not in self._aggs:
                self._aggs[k] = {
                    tf: CandleAggregator(k, tf) for tf in TIMEFRAME_MINUTES
                }

    def add_signal_callback(self, cb: Callable):
        self._signal_cbs.append(cb)

    def add_tick_callback(self, cb: Callable):
        self._tick_cbs.append(cb)

    def set_strategies(self, strategies: List[dict]):
        self._strategies = strategies

    def get_status(self) -> dict:
        age = None
        shown = self.status
        if self.last_tick_time:
            age = round(time.time() - self.last_tick_time, 1)
            if self.status in (FeedStatus.LIVE, FeedStatus.CONNECTED):
                shown = FeedStatus.LIVE if age <= 5 else FeedStatus.DELAYED
        return {
            "status": shown,
            "last_tick_seconds_ago": age,
            "last_error": self.last_error,
            "subscribed_instruments": sorted(self._subs),
        }

    async def start(self):
        self._running = True
        await self._connect_loop()

    async def stop(self):
        self._running = False
        if self._ws:
            await self._ws.close()
        self.status = FeedStatus.DISCONNECTED

    async def _connect_loop(self):
        import websockets
        backoff = 1
        while self._running:
            try:
                self.status = FeedStatus.CONNECTING
                url = await self._get_ws_url()
                async with websockets.connect(
                    url, ping_interval=20, ping_timeout=10
                ) as ws:
                    self._ws = ws
                    self.status = FeedStatus.CONNECTED
                    self.last_error = None
                    backoff = 1
                    await self._send_subscription()
                    async for msg in ws:
                        await self._handle_message(msg)
                self.status = FeedStatus.DISCONNECTED
            except Exception as exc:
                self.status = FeedStatus.ERROR
                self.last_error = str(exc)[:200]
                logger.warning("Feed error: %s (retry %ss)", exc, backoff)
                await asyncio.sleep(backoff)
                backoff = min(backoff * 2, 60)

    async def _get_ws_url(self) -> str:
        if not self._token:
            raise RuntimeError("Upstox token nahi hai. Pehle login karein.")
        async with httpx.AsyncClient(timeout=20) as c:
            r = await c.get(
                WS_AUTH_URL,
                headers={
                    "Authorization": f"Bearer {self._token}",
                    "Accept": "application/json",
                },
            )
            r.raise_for_status()
            return r.json()["data"]["authorized_redirect_uri"]

    async def _send_subscription(self):
        if not self._subs or not self._ws:
            return
        msg = {
            "guid": "chaure-sub",
            "method": "sub",
            "data": {"mode": "ltpc", "instrumentKeys": sorted(self._subs)},
        }
        await self._ws.send(json.dumps(msg).encode("utf-8"))

    async def _handle_message(self, raw):
        ticks = self._decode(raw)
        for t in ticks:
            self.last_tick_time = time.time()
            await self._process_tick(t)

    def _decode(self, raw) -> List[dict]:
        # Phase 2 mein verified Protobuf decoder yahan lagega.
        # Tab tak koi tick nahi banaya jaata: fake data kabhi nahi.
        try:
            from backend.app.market.decoder import decode_feed
        except ImportError:
            if not getattr(self, "_warned", False):
                logger.warning("Decoder missing: Phase 2 pending.")
                self._warned = True
            return []
        return decode_feed(raw)

    def _mas(self, closes: List[float], s: dict):
        f = compute_ma(closes, int(s["fast_period"]), s["fast_indicator"])
        sl = compute_ma(closes, int(s["slow_period"]), s["slow_indicator"])
        return (f[-1] if f else None), (sl[-1] if sl else None)

    async def _process_tick(self, tick: dict):
        key = tick["instrument_key"]
        price = float(tick["ltp"])
        vol = float(tick.get("volume", 0) or 0)
        ts = tick.get("ts") or datetime.now(timezone.utc)

        for cb in self._tick_cbs:
            try:
                await cb({
                    "instrument_key": key,
                    "price": price,
                    "ts": ts.isoformat(),
                })
            except Exception as e:
                logger.debug("Tick cb error: %s", e)

        for tf, agg in self._aggs.get(key, {}).items():
            res = agg.process_tick(price, vol, ts)
            cur = res["current_candle"]
            closed = res["closed_candle"]
            for s in self._strategies:
                if not s.get("enabled", True):
                    continue
                tfs = s.get("timeframes") or []
                if tfs and tf not in tfs:
                    continue
                f, sl = self._mas(agg.get_closes(True), s)
                sig = self._intrabar.evaluate(
                    key, key, s["id"], s["name"], tf, f, sl,
                    price, cur.open_time, "INTRABAR",
                )
                if sig:
                    await self._emit(sig)
                if closed:
                    f2, s2 = self._mas(agg.get_closes(False), s)
                    sig2 = self._confirmed.evaluate(
                        key, key, s["id"], s["name"], tf, f2, s2,
                        closed.close, closed.open_time, "CONFIRMED",
                    )
                    if sig2:
                        await self._emit(sig2)

    async def _emit(self, s: CrossoverSignal):
        payload = {
            "instrument_key": s.instrument_key,
            "instrument_name": s.instrument_name,
            "strategy_id": s.strategy_id,
            "strategy_name": s.strategy_name,
            "timeframe": s.timeframe,
            "signal_type": s.signal_type,
            "signal_kind": s.signal_kind,
            "price": s.price,
            "fast_ma_value": s.fast_ma_value,
            "slow_ma_value": s.slow_ma_value,
            "candle_open_time": s.candle_open_time.isoformat(),
            "detected_at": s.detected_at.isoformat(),
        }
        for cb in self._signal_cbs:
            try:
                await cb(payload)
            except Exception as e:
                logger.debug("Signal cb error: %s", e)


_feed_manager = FeedManager()


def get_feed_manager() -> FeedManager:
    return _feed_manager

from __future__ import annotations
from dataclasses import dataclass
from datetime import datetime, timezone, timedelta
from typing import Dict, Optional, List

IST = timezone(timedelta(hours=5, minutes=30))

TIMEFRAME_MINUTES: Dict[str, int] = {
    "1m": 1, "3m": 3, "5m": 5,
    "15m": 15, "30m": 30, "1h": 60, "1D": 375,
}

@dataclass
class Candle:
    open_time: datetime
    open: float
    high: float
    low: float
    close: float
    volume: float = 0.0
    is_closed: bool = False

    def to_dict(self) -> dict:
        return {
            "time": int(self.open_time.timestamp()),
            "open": self.open, "high": self.high,
            "low": self.low, "close": self.close,
            "volume": self.volume, "is_closed": self.is_closed,
        }

class CandleAggregator:
    def __init__(self, instrument_key: str, timeframe: str):
        self.instrument_key = instrument_key
        self.timeframe = timeframe
        self._tf_minutes = TIMEFRAME_MINUTES.get(timeframe, 1)
        self._current: Optional[Candle] = None
        self._history: List[Candle] = []

    def _candle_open_time(self, ts: datetime) -> datetime:
        ts_ist = ts.astimezone(IST)
        session_start = ts_ist.replace(
            hour=9, minute=15, second=0, microsecond=0
        )
        elapsed = int((ts_ist - session_start).total_seconds() / 60)
        if elapsed < 0:
            elapsed = 0
        offset = (elapsed // self._tf_minutes) * self._tf_minutes
        open_ist = session_start + timedelta(minutes=offset)
        return open_ist.astimezone(timezone.utc)

    def process_tick(
        self, price: float, volume: float, ts: datetime
    ) -> dict:
        candle_open = self._candle_open_time(ts)
        closed_candle = None
        if self._current is None:
            self._current = Candle(
                open_time=candle_open,
                open=price, high=price,
                low=price, close=price,
                volume=volume,
            )
        elif candle_open > self._current.open_time:
            self._current.is_closed = True
            closed_candle = self._current
            self._history.append(closed_candle)
            self._current = Candle(
                open_time=candle_open,
                open=price, high=price,
                low=price, close=price,
                volume=volume,
            )
        else:
            c = self._current
            c.high = max(c.high, price)
            c.low = min(c.low, price)
            c.close = price
            c.volume += volume
        return {
            "current_candle": self._current,
            "closed_candle": closed_candle,
        }

    def get_closes(self, include_current: bool = True) -> List[float]:
        closes = [c.close for c in self._history]
        if include_current and self._current:
            closes.append(self._current.close)
        return closes

    def get_candles(self, include_current: bool = True) -> List[dict]:
        candles = [c.to_dict() for c in self._history]
        if include_current and self._current:
            candles.append(self._current.to_dict())
        return candles

    def load_history(self, historical_candles: List[dict]):
        self._history = []
        for c in historical_candles:
            ts = datetime.fromtimestamp(c["time"], tz=timezone.utc)
            self._history.append(Candle(
                open_time=ts,
                open=c["open"], high=c["high"],
                low=c["low"], close=c["close"],
                volume=c.get("volume", 0),
                is_closed=True,
            ))

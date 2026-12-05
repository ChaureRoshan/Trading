from __future__ import annotations
from dataclasses import dataclass, field
from typing import Dict, Optional, Tuple
from datetime import datetime

@dataclass
class CrossoverState:
    prev_fast: Optional[float] = None
    prev_slow: Optional[float] = None
    last_signal: Optional[str] = None
    last_signal_candle_time: Optional[datetime] = None

@dataclass
class CrossoverSignal:
    instrument_key: str
    instrument_name: str
    strategy_id: int
    strategy_name: str
    timeframe: str
    signal_type: str
    signal_kind: str
    price: float
    fast_ma_value: float
    slow_ma_value: float
    candle_open_time: datetime
    detected_at: datetime = field(default_factory=datetime.utcnow)

class CrossoverEngine:
    def __init__(self):
        self._states: Dict[Tuple, CrossoverState] = {}

    def _key(self, ik: str, sid: int, tf: str) -> Tuple:
        return (ik, sid, tf)

    def evaluate(
        self,
        instrument_key: str,
        instrument_name: str,
        strategy_id: int,
        strategy_name: str,
        timeframe: str,
        fast_ma_current: Optional[float],
        slow_ma_current: Optional[float],
        price: float,
        candle_open_time: datetime,
        signal_kind: str = "INTRABAR",
    ) -> Optional[CrossoverSignal]:
        if fast_ma_current is None or slow_ma_current is None:
            return None
        k = self._key(instrument_key, strategy_id, timeframe)
        state = self._states.setdefault(k, CrossoverState())
        pf, ps = state.prev_fast, state.prev_slow
        signal_type: Optional[str] = None
        if pf is not None and ps is not None:
            if pf <= ps and fast_ma_current > slow_ma_current:
                signal_type = "BUY"
            elif pf >= ps and fast_ma_current < slow_ma_current:
                signal_type = "SELL"
        state.prev_fast = fast_ma_current
        state.prev_slow = slow_ma_current
        if signal_type is None:
            return None
        if (state.last_signal == signal_type and
                state.last_signal_candle_time == candle_open_time):
            return None
        state.last_signal = signal_type
        state.last_signal_candle_time = candle_open_time
        return CrossoverSignal(
            instrument_key=instrument_key,
            instrument_name=instrument_name,
            strategy_id=strategy_id,
            strategy_name=strategy_name,
            timeframe=timeframe,
            signal_type=signal_type,
            signal_kind=signal_kind,
            price=price,
            fast_ma_value=fast_ma_current,
            slow_ma_value=slow_ma_current,
            candle_open_time=candle_open_time,
        )

_engine = CrossoverEngine()

def get_crossover_engine() -> CrossoverEngine:
    return _engine

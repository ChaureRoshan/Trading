from datetime import datetime, timezone, timedelta
from backend.app.market.candle_aggregator import CandleAggregator

IST = timezone(timedelta(hours=5, minutes=30))

def _u(h, m, s=0):
    return datetime(2024, 1, 2, h, m, s, tzinfo=IST).astimezone(timezone.utc)

def test_first_tick():
    a = CandleAggregator("K", "5m")
    r = a.process_tick(100.0, 1000, _u(9, 15))
    assert r["current_candle"].open == 100.0 and r["closed_candle"] is None

def test_high_low():
    a = CandleAggregator("K", "5m")
    a.process_tick(100.0, 1, _u(9, 15))
    a.process_tick(105.0, 1, _u(9, 15, 30))
    a.process_tick(98.0, 1, _u(9, 16))
    assert a._current.high == 105.0 and a._current.low == 98.0

def test_new_candle():
    a = CandleAggregator("K", "5m")
    a.process_tick(100.0, 1, _u(9, 15))
    r = a.process_tick(102.0, 1, _u(9, 20))
    assert r["closed_candle"] is not None
    assert r["current_candle"].open == 102.0

def test_closes_len():
    a = CandleAggregator("K", "1m")
    for i in range(5):
        a.process_tick(100.0 + i, 1, _u(9, 15 + i))
    assert len(a.get_closes(True)) == 5

from datetime import datetime, timezone
from backend.app.signals.crossover import CrossoverEngine, CrossoverState

def _t(h=9, m=15):
    return datetime(2024, 1, 2, h, m, tzinfo=timezone.utc)

def test_buy():
    e = CrossoverEngine()
    e._states[("K", 1, "5m")] = CrossoverState(prev_fast=100.0, prev_slow=105.0)
    s = e.evaluate("K", "K", 1, "T", "5m", 106.0, 105.0, 106.5, _t())
    assert s and s.signal_type == "BUY"

def test_sell():
    e = CrossoverEngine()
    e._states[("K", 1, "5m")] = CrossoverState(prev_fast=110.0, prev_slow=105.0)
    s = e.evaluate("K", "K", 1, "T", "5m", 104.0, 105.0, 104.0, _t())
    assert s and s.signal_type == "SELL"

def test_duplicate():
    e = CrossoverEngine()
    e._states[("K", 1, "1m")] = CrossoverState(prev_fast=95.0, prev_slow=100.0)
    s1 = e.evaluate("K", "K", 1, "T", "1m", 101.0, 100.0, 101.0, _t())
    s2 = e.evaluate("K", "K", 1, "T", "1m", 102.0, 100.0, 102.0, _t())
    assert s1 and s2 is None

def test_no_signal():
    e = CrossoverEngine()
    e._states[("K", 1, "15m")] = CrossoverState(prev_fast=100.0, prev_slow=90.0)
    s = e.evaluate("K", "K", 1, "T", "15m", 101.0, 90.0, 101.0, _t())
    assert s is None

import pytest
from backend.app.indicators.moving_averages import sma, ema, wma, compute_ma
from backend.app.indicators.oscillators import rsi, macd, bollinger_bands

def test_sma():
    c = list(range(1, 11))
    r = sma(c, 3)
    assert r[0] is None and r[2] == pytest.approx(2.0)
    assert r[9] == pytest.approx(9.0)

def test_ema_flat():
    r = ema([10.0]*10, 3)
    assert r[2] == pytest.approx(10.0) and r[9] == pytest.approx(10.0)

def test_ema_rising():
    r = ema(list(range(1, 21)), 5)
    assert r[-1] is not None and r[-1] < 20

def test_wma():
    r = wma([1.0, 2.0, 3.0], 3)
    assert r[2] == pytest.approx((1+4+9)/6)

def test_dispatch():
    c = [float(i) for i in range(1, 30)]
    assert compute_ma(c, 5, "EMA") == ema(c, 5)
    assert compute_ma(c, 5, "SMA") == sma(c, 5)

def test_rsi_range():
    import random
    random.seed(1)
    c = [100 + random.uniform(-2, 2) for _ in range(50)]
    for v in rsi(c, 14):
        if v is not None:
            assert 0 <= v <= 100

def test_macd_shape():
    c = [float(i) for i in range(1, 100)]
    r = macd(c)
    assert len(r["macd"]) == len(c)

def test_bollinger_flat():
    r = bollinger_bands([100.0]*30, 20)
    assert r["upper"][25] == pytest.approx(100.0)

from __future__ import annotations
from typing import List, Optional

def sma(closes: List[float], period: int) -> List[Optional[float]]:
    result: List[Optional[float]] = [None] * len(closes)
    for i in range(period - 1, len(closes)):
        result[i] = sum(closes[i - period + 1:i + 1]) / period
    return result

def ema(closes: List[float], period: int) -> List[Optional[float]]:
    result: List[Optional[float]] = [None] * len(closes)
    if len(closes) < period:
        return result
    k = 2.0 / (period + 1)
    result[period - 1] = sum(closes[:period]) / period
    for i in range(period, len(closes)):
        result[i] = closes[i] * k + result[i - 1] * (1 - k)
    return result

def wma(closes: List[float], period: int) -> List[Optional[float]]:
    result: List[Optional[float]] = [None] * len(closes)
    denom = period * (period + 1) / 2
    for i in range(period - 1, len(closes)):
        weighted = sum(
            closes[i - period + 1 + j] * (j + 1)
            for j in range(period)
        )
        result[i] = weighted / denom
    return result

def compute_ma(
    closes: List[float], period: int, kind: str
) -> List[Optional[float]]:
    k = kind.upper()
    if k == "EMA":
        return ema(closes, period)
    if k == "SMA":
        return sma(closes, period)
    if k == "WMA":
        return wma(closes, period)
    raise ValueError(f"Unknown MA kind: {k}")

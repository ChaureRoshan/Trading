from datetime import datetime
from urllib.parse import quote

import httpx
from fastapi import APIRouter, HTTPException, Query
from sqlalchemy import select

from backend.app import models
from backend.app.database import AsyncSessionLocal

router = APIRouter()

# Chaure timeframe -> Upstox V3 (unit, interval)
TF_MAP = {
    "1m":  ("minutes", "1"),
    "3m":  ("minutes", "3"),
    "5m":  ("minutes", "5"),
    "15m": ("minutes", "15"),
    "30m": ("minutes", "30"),
    "1h":  ("hours", "1"),
    "1D":  ("days", "1"),
}


async def _token() -> str:
    async with AsyncSessionLocal() as db:
        t = (await db.execute(select(models.UpstoxToken))).scalars().first()
    if not t:
        raise HTTPException(
            status_code=401,
            detail="Upstox se connect nahi hai. Settings se login karein.",
        )
    return t.access_token


def _parse_candle(row):
    # row = [timestamp_iso, open, high, low, close, volume, oi]
    ts = datetime.fromisoformat(row[0])
    return {
        "time": int(ts.timestamp()),
        "open": float(row[1]),
        "high": float(row[2]),
        "low": float(row[3]),
        "close": float(row[4]),
        "volume": float(row[5]) if len(row) > 5 else 0.0,
    }


@router.get("/candles")
async def get_candles(
    instrument_key: str = Query(...),
    timeframe: str = Query("5m"),
    from_date: str = Query(None),
    to_date: str = Query(None),
):
    if timeframe not in TF_MAP:
        raise HTTPException(status_code=400, detail="Unknown timeframe")
    unit, interval = TF_MAP[timeframe]
    token = await _token()

    end = to_date or datetime.today().strftime("%Y-%m-%d")
    if not from_date:
        from datetime import timedelta
        days_back = 7 if timeframe in ("1m", "3m", "5m") else 60
        from_date_calc = (
            datetime.today() - timedelta(days=days_back)
        ).strftime("%Y-%m-%d")
    else:
        from_date_calc = from_date

    enc_key = quote(instrument_key, safe="")
    url = (
        f"https://api.upstox.com/v3/historical-candle/"
        f"{enc_key}/{unit}/{interval}/{end}/{from_date_calc}"
    )

    async with httpx.AsyncClient(timeout=30) as c:
        r = await c.get(
            url,
            headers={
                "Authorization": f"Bearer {token}",
                "Accept": "application/json",
            },
        )
    if r.status_code != 200:
        raise HTTPException(
            status_code=400, detail=f"Upstox error: {r.text[:300]}"
        )

    raw = r.json().get("data", {}).get("candles", [])
    candles = sorted(
        (_parse_candle(row) for row in raw), key=lambda c: c["time"]
    )
    return {
        "instrument_key": instrument_key,
        "timeframe": timeframe,
        "data_label": "HISTORICAL",
        "candles": candles,
    }

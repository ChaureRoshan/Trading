from datetime import datetime
from urllib.parse import quote

import httpx
from fastapi import APIRouter, HTTPException
from sqlalchemy import select

from backend.app import models
from backend.app.database import AsyncSessionLocal
from backend.app.indicators.moving_averages import compute_ma

router = APIRouter()

BROKERAGE = 0.0003
STT = 0.001
SLIPPAGE = 0.0002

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


@router.post("/run")
async def run_backtest(body: dict):
    key = body["instrument_key"]
    tf = body.get("timeframe", "5m")
    if tf not in TF_MAP:
        raise HTTPException(status_code=400, detail="Unknown timeframe")
    fp = int(body.get("fast_period", 9))
    sp = int(body.get("slow_period", 21))
    fi = body.get("fast_indicator", "EMA")
    si = body.get("slow_indicator", "EMA")
    start = body.get("start_date", "2024-01-01")
    end = body.get("end_date", datetime.today().strftime("%Y-%m-%d"))

    unit, interval = TF_MAP[tf]
    token = await _token()
    enc_key = quote(key, safe="")
    url = (
        f"https://api.upstox.com/v3/historical-candle/"
        f"{enc_key}/{unit}/{interval}/{end}/{start}"
    )

    async with httpx.AsyncClient(timeout=60) as c:
        resp = await c.get(
            url,
            headers={
                "Authorization": f"Bearer {token}",
                "Accept": "application/json",
            },
        )
    if resp.status_code != 200:
        raise HTTPException(
            status_code=400, detail=f"Upstox error: {resp.text[:300]}"
        )

    raw = resp.json().get("data", {}).get("candles", [])
    if not raw:
        raise HTTPException(
            status_code=404,
            detail="Historical data nahi mila. Date range ya instrument check karein.",
        )

    # Upstox rows: [iso_timestamp, open, high, low, close, volume, oi]
    rows = sorted(raw, key=lambda r: r[0])
    closes = [float(r[4]) for r in rows]
    times = [r[0] for r in rows]

    if len(closes) < sp + 2:
        raise HTTPException(
            status_code=400,
            detail=(
                f"Sirf {len(closes)} candles mile, slow period {sp} ke liye "
                "kaafi nahi. Date range badhayein."
            ),
        )

    fast = compute_ma(closes, fp, fi)
    slow = compute_ma(closes, sp, si)

    trades, equity_curve = [], []
    in_trade = False
    entry = 0.0
    equity = 100000.0
    peak = equity
    max_dd = 0.0

    for i in range(1, len(closes)):
        f0, s0 = fast[i - 1], slow[i - 1]
        f1, s1 = fast[i], slow[i]
        if None not in (f0, s0, f1, s1):
            up = f0 <= s0 and f1 > s1
            down = f0 >= s0 and f1 < s1
            if up and not in_trade:
                entry = closes[i] * (1 + SLIPPAGE)
                in_trade = True
                trades.append({
                    "type": "BUY",
                    "entry": round(entry, 2),
                    "candle": times[i],
                })
            elif down and in_trade:
                exit_p = closes[i] * (1 - SLIPPAGE)
                costs = entry * BROKERAGE + exit_p * (BROKERAGE + STT)
                net = (exit_p - entry) - costs
                equity += net
                trades[-1]["exit"] = round(exit_p, 2)
                trades[-1]["pnl"] = round(net, 2)
                in_trade = False
                peak = max(peak, equity)
                max_dd = max(max_dd, (peak - equity) / peak * 100)
        equity_curve.append(round(equity, 2))

    closed = [t for t in trades if "pnl" in t]
    wins = [t for t in closed if t["pnl"] > 0]
    losses = [t for t in closed if t["pnl"] <= 0]
    loss_sum = sum(t["pnl"] for t in losses)
    note = None
    if in_trade:
        note = (
            "Ek trade date-range ke end par open reh gayi, usko P&L mein "
            "nahi gina gaya (look-ahead bias se bachne ke liye)."
        )

    return {
        "instrument_key": key,
        "timeframe": tf,
        "strategy": f"{fi}{fp}/{si}{sp}",
        "start_date": start,
        "end_date": end,
        "candles_used": len(closes),
        "total_trades": len(closed),
        "win_trades": len(wins),
        "loss_trades": len(losses),
        "win_rate": round(len(wins) / len(closed) * 100, 2) if closed else 0,
        "total_pnl": round(sum(t["pnl"] for t in closed), 2),
        "max_drawdown_pct": round(max_dd, 2),
        "profit_factor": (
            round(sum(t["pnl"] for t in wins) / abs(loss_sum), 2)
            if loss_sum else 0
        ),
        "avg_profit": (
            round(sum(t["pnl"] for t in wins) / len(wins), 2) if wins else 0
        ),
        "avg_loss": round(loss_sum / len(losses), 2) if losses else 0,
        "equity_curve": equity_curve[-500:],
        "trade_log": closed[-100:],
        "data_label": "HISTORICAL",
        "note": note,
    }

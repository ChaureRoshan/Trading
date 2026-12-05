from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy import select
from datetime import datetime, timezone
from backend.app.database import get_db
from backend.app.config import get_settings
from backend.app import models

router = APIRouter()

BROKERAGE_RATE = 0.0003
STT_RATE = 0.001

def _trade(t: models.PaperTrade) -> dict:
    return {
        "id": t.id,
        "instrument_key": t.instrument_key,
        "instrument_name": t.instrument_name,
        "action": t.action,
        "quantity": t.quantity,
        "entry_price": t.entry_price,
        "exit_price": t.exit_price,
        "realized_pnl": t.realized_pnl,
        "brokerage": t.brokerage,
        "status": t.status,
        "entry_time": (
            t.entry_time.isoformat() if t.entry_time else None
        ),
        "exit_time": (
            t.exit_time.isoformat() if t.exit_time else None
        ),
    }

async def _get_portfolio(db: AsyncSession) -> models.PaperPortfolio:
    pf = (await db.execute(
        select(models.PaperPortfolio)
    )).scalars().first()
    if not pf:
        cap = get_settings().default_virtual_capital
        pf = models.PaperPortfolio(
            virtual_capital=cap, current_cash=cap
        )
        db.add(pf)
        await db.commit()
        await db.refresh(pf)
    return pf

@router.get("/portfolio")
async def get_portfolio(db: AsyncSession = Depends(get_db)):
    pf = await _get_portfolio(db)
    open_trades = (await db.execute(
        select(models.PaperTrade).where(
            models.PaperTrade.portfolio_id == pf.id,
            models.PaperTrade.status == "OPEN",
        )
    )).scalars().all()
    return {
        "id": pf.id,
        "virtual_capital": pf.virtual_capital,
        "current_cash": round(pf.current_cash, 2),
        "open_positions": [_trade(t) for t in open_trades],
    }

@router.post("/order")
async def place_order(body: dict, db: AsyncSession = Depends(get_db)):
    pf = await _get_portfolio(db)
    action = str(body.get("action", "")).upper()
    price = float(body["price"])
    qty = int(body.get("quantity", 1))
    key = body["instrument_key"]
    name = body.get("instrument_name", key)

    if price <= 0 or qty <= 0:
        raise HTTPException(
            status_code=400, detail="price and quantity must be > 0"
        )

    if action == "BUY":
        brokerage = round(price * qty * BROKERAGE_RATE, 2)
        cost = price * qty + brokerage
        if pf.current_cash < cost:
            raise HTTPException(
                status_code=400, detail="Insufficient virtual cash."
            )
        pf.current_cash -= cost
        t = models.PaperTrade(
            portfolio_id=pf.id,
            instrument_key=key,
            instrument_name=name,
            action="BUY",
            quantity=qty,
            entry_price=price,
            brokerage=brokerage,
            status="OPEN",
        )
        db.add(t)
        await db.commit()
        await db.refresh(t)
        return {"status": "BUY placed", "trade_id": t.id}

    if action == "SELL":
        t = (await db.execute(
            select(models.PaperTrade).where(
                models.PaperTrade.portfolio_id == pf.id,
                models.PaperTrade.instrument_key == key,
                models.PaperTrade.status == "OPEN",
                models.PaperTrade.action == "BUY",
            )
        )).scalars().first()
        if not t:
            raise HTTPException(
                status_code=400, detail="No open BUY position."
            )
        sell_qty = min(qty, t.quantity)
        stt = round(price * sell_qty * STT_RATE, 2)
        brk = round(price * sell_qty * BROKERAGE_RATE, 2)
        gross = (price - t.entry_price) * sell_qty
        net = gross - t.brokerage - brk - stt
        t.exit_price = price
        t.exit_time = datetime.now(timezone.utc)
        t.realized_pnl = round(net, 2)
        t.status = "CLOSED"
        pf.current_cash += price * sell_qty - brk - stt
        await db.commit()
        return {
            "status": "SELL closed",
            "realized_pnl": t.realized_pnl,
        }

    raise HTTPException(
        status_code=400, detail="action must be BUY or SELL"
    )

@router.get("/trades")
async def trade_history(db: AsyncSession = Depends(get_db)):
    rows = (await db.execute(select(models.PaperTrade))).scalars().all()
    return [_trade(t) for t in rows]

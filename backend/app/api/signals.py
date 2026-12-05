from fastapi import APIRouter, Depends, Query
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy import select, desc
from backend.app.database import get_db
from backend.app import models

router = APIRouter()

@router.get("/")
async def list_signals(
    limit: int = Query(100, le=500),
    signal_type: str = Query(None),
    timeframe: str = Query(None),
    instrument_key: str = Query(None),
    db: AsyncSession = Depends(get_db),
):
    stmt = select(models.Signal).order_by(desc(models.Signal.detected_at))
    if signal_type:
        stmt = stmt.where(models.Signal.signal_type == signal_type)
    if timeframe:
        stmt = stmt.where(models.Signal.timeframe == timeframe)
    if instrument_key:
        stmt = stmt.where(models.Signal.instrument_key == instrument_key)
    rows = (await db.execute(stmt.limit(limit))).scalars().all()
    return [
        {
            "id": r.id,
            "instrument_key": r.instrument_key,
            "instrument_name": r.instrument_name,
            "strategy_name": r.strategy_name,
            "timeframe": r.timeframe,
            "signal_type": r.signal_type,
            "signal_kind": r.signal_kind,
            "price": r.price,
            "fast_ma_value": r.fast_ma_value,
            "slow_ma_value": r.slow_ma_value,
            "detected_at": (
                r.detected_at.isoformat() if r.detected_at else None
            ),
        }
        for r in rows
    ]

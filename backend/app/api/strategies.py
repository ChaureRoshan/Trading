from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.ext.asyncio import AsyncSession
from sqlalchemy import select
from backend.app.database import get_db, AsyncSessionLocal
from backend.app import models

router = APIRouter()

def _dict(s: models.Strategy) -> dict:
    return {
        "id": s.id,
        "name": s.name,
        "fast_indicator": s.fast_indicator,
        "fast_period": s.fast_period,
        "slow_indicator": s.slow_indicator,
        "slow_period": s.slow_period,
        "timeframes": s.timeframes or [],
        "instruments": s.instruments or [],
        "enabled": s.enabled,
    }

async def reload_strategies():
    async with AsyncSessionLocal() as db:
        rows = (await db.execute(
            select(models.Strategy).where(
                models.Strategy.enabled.is_(True)
            )
        )).scalars().all()
        data = [_dict(r) for r in rows]
    from backend.app.market.feed_manager import get_feed_manager
    get_feed_manager().set_strategies(data)
    return data

@router.get("/")
async def list_strategies(db: AsyncSession = Depends(get_db)):
    rows = (await db.execute(select(models.Strategy))).scalars().all()
    return [_dict(r) for r in rows]

@router.post("/")
async def create_strategy(body: dict, db: AsyncSession = Depends(get_db)):
    s = models.Strategy(
        name=body.get("name", "Unnamed"),
        fast_indicator=body.get("fast_indicator", "EMA"),
        fast_period=int(body.get("fast_period", 9)),
        slow_indicator=body.get("slow_indicator", "EMA"),
        slow_period=int(body.get("slow_period", 21)),
        timeframes=body.get("timeframes", ["5m", "15m"]),
        instruments=body.get("instruments", []),
        enabled=bool(body.get("enabled", True)),
    )
    db.add(s)
    await db.commit()
    await db.refresh(s)
    await reload_strategies()
    return _dict(s)

@router.put("/{strategy_id}")
async def update_strategy(
    strategy_id: int, body: dict, db: AsyncSession = Depends(get_db)
):
    s = (await db.execute(
        select(models.Strategy).where(models.Strategy.id == strategy_id)
    )).scalars().first()
    if not s:
        raise HTTPException(status_code=404, detail="Strategy not found")
    for f in [
        "name", "fast_indicator", "fast_period", "slow_indicator",
        "slow_period", "timeframes", "instruments", "enabled",
    ]:
        if f in body:
            setattr(s, f, body[f])
    await db.commit()
    await db.refresh(s)
    await reload_strategies()
    return _dict(s)

@router.delete("/{strategy_id}")
async def delete_strategy(
    strategy_id: int, db: AsyncSession = Depends(get_db)
):
    s = (await db.execute(
        select(models.Strategy).where(models.Strategy.id == strategy_id)
    )).scalars().first()
    if not s:
        raise HTTPException(status_code=404, detail="Strategy not found")
    await db.delete(s)
    await db.commit()
    await reload_strategies()
    return {"deleted": strategy_id}

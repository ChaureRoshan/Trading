import asyncio, os, sys
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
from sqlalchemy import select
from backend.app.database import AsyncSessionLocal
from backend.app import models
from backend.app.market.feed_manager import get_feed_manager

async def main():
    feed = get_feed_manager()
    async with AsyncSessionLocal() as db:
        t = (await db.execute(select(models.UpstoxToken))).scalars().first()
    if not t:
        print("Upstox token nahi mila. Pehle /auth/login karein.")
        return
    feed.set_access_token(t.access_token)
    async with AsyncSessionLocal() as db:
        strats = (await db.execute(
            select(models.Strategy).where(models.Strategy.enabled.is_(True))
        )).scalars().all()
    feed.set_strategies([{
        "id": s.id, "name": s.name,
        "fast_indicator": s.fast_indicator, "fast_period": s.fast_period,
        "slow_indicator": s.slow_indicator, "slow_period": s.slow_period,
        "timeframes": s.timeframes or [], "enabled": s.enabled,
    } for s in strats])
    async with AsyncSessionLocal() as db:
        wl = (await db.execute(select(models.Watchlist))).scalars().first()
    if wl and wl.instruments:
        keys = [i["instrument_key"] for i in wl.instruments
                if isinstance(i, dict) and i.get("instrument_key")]
        feed.subscribe(keys)
        print(f"Subscribed {len(keys)} instruments.")
    print("Feed starting... Ctrl+C to stop.")
    await feed.start()

asyncio.run(main())

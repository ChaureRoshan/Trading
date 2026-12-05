import asyncio, os, sys
sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
from sqlalchemy import select
from backend.app.database import init_db, AsyncSessionLocal
from backend.app import models
from backend.app.config import get_settings

async def seed():
    await init_db()
    async with AsyncSessionLocal() as db:
        if not (await db.execute(select(models.Strategy))).scalars().first():
            db.add(models.Strategy(
                name="EMA 9/21 Crossover",
                fast_indicator="EMA", fast_period=9,
                slow_indicator="EMA", slow_period=21,
                timeframes=["1m","3m","5m","15m","30m","1h","1D"],
                instruments=[], enabled=True,
            ))
            db.add(models.Strategy(
                name="SMA 20/50 Crossover",
                fast_indicator="SMA", fast_period=20,
                slow_indicator="SMA", slow_period=50,
                timeframes=["5m","15m","1h","1D"],
                instruments=[], enabled=True,
            ))
            await db.commit()
            print("Seeded default strategies.")
        if not (await db.execute(select(models.PaperPortfolio))).scalars().first():
            cap = get_settings().default_virtual_capital
            db.add(models.PaperPortfolio(virtual_capital=cap, current_cash=cap))
            await db.commit()
            print(f"Created paper portfolio: Rs {cap:,.0f}")
    print("Database ready.")

asyncio.run(seed())

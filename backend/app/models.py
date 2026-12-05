from sqlalchemy import (
    Column, Integer, String, Float,
    Boolean, DateTime, JSON, ForeignKey, Text
)
from sqlalchemy.sql import func
from backend.app.database import Base

class Watchlist(Base):
    __tablename__ = "watchlists"
    id           = Column(Integer, primary_key=True, index=True)
    name         = Column(String(100), default="Default")
    instruments  = Column(JSON, default=list)
    created_at   = Column(DateTime(timezone=True), server_default=func.now())

class Strategy(Base):
    __tablename__ = "strategies"
    id             = Column(Integer, primary_key=True, index=True)
    name           = Column(String(100), nullable=False)
    fast_indicator = Column(String(10), default="EMA")
    fast_period    = Column(Integer, default=9)
    slow_indicator = Column(String(10), default="EMA")
    slow_period    = Column(Integer, default=21)
    timeframes     = Column(JSON, default=list)
    instruments    = Column(JSON, default=list)
    enabled        = Column(Boolean, default=True)
    created_at     = Column(DateTime(timezone=True), server_default=func.now())

class Signal(Base):
    __tablename__ = "signals"
    id               = Column(Integer, primary_key=True, index=True)
    instrument_key   = Column(String(100), nullable=False, index=True)
    instrument_name  = Column(String(100))
    strategy_id      = Column(Integer, ForeignKey("strategies.id"), nullable=True)
    strategy_name    = Column(String(100))
    timeframe        = Column(String(10), nullable=False)
    signal_type      = Column(String(10), nullable=False)
    signal_kind      = Column(String(20), default="INTRABAR")
    price            = Column(Float, nullable=False)
    fast_ma_value    = Column(Float)
    slow_ma_value    = Column(Float)
    candle_open_time = Column(DateTime(timezone=True))
    detected_at      = Column(DateTime(timezone=True), server_default=func.now())
    notified         = Column(Boolean, default=False)

class PaperTrade(Base):
    __tablename__ = "paper_trades"
    id              = Column(Integer, primary_key=True, index=True)
    portfolio_id    = Column(Integer, default=1)
    instrument_key  = Column(String(100), nullable=False)
    instrument_name = Column(String(100))
    strategy_id     = Column(Integer, nullable=True)
    action          = Column(String(10), nullable=False)
    quantity        = Column(Integer, default=1)
    entry_price     = Column(Float, nullable=False)
    exit_price      = Column(Float, nullable=True)
    entry_time      = Column(DateTime(timezone=True), server_default=func.now())
    exit_time       = Column(DateTime(timezone=True), nullable=True)
    realized_pnl    = Column(Float, nullable=True)
    brokerage       = Column(Float, default=0.0)
    status          = Column(String(20), default="OPEN")

class PaperPortfolio(Base):
    __tablename__ = "paper_portfolios"
    id              = Column(Integer, primary_key=True, index=True)
    name            = Column(String(100), default="Default Portfolio")
    virtual_capital = Column(Float, nullable=False)
    current_cash    = Column(Float, nullable=False)
    created_at      = Column(DateTime(timezone=True), server_default=func.now())

class BacktestResult(Base):
    __tablename__ = "backtest_results"
    id            = Column(Integer, primary_key=True, index=True)
    strategy_name = Column(String(100))
    instrument_key= Column(String(100))
    timeframe     = Column(String(10))
    start_date    = Column(String(20))
    end_date      = Column(String(20))
    total_trades  = Column(Integer, default=0)
    win_trades    = Column(Integer, default=0)
    loss_trades   = Column(Integer, default=0)
    win_rate      = Column(Float, default=0.0)
    total_pnl     = Column(Float, default=0.0)
    max_drawdown  = Column(Float, default=0.0)
    profit_factor = Column(Float, default=0.0)
    equity_curve  = Column(JSON, default=list)
    trade_log     = Column(JSON, default=list)
    created_at    = Column(DateTime(timezone=True), server_default=func.now())

class PushSubscription(Base):
    __tablename__ = "push_subscriptions"
    id         = Column(Integer, primary_key=True, index=True)
    endpoint   = Column(Text, unique=True, nullable=False)
    p256dh     = Column(Text, nullable=False)
    auth       = Column(Text, nullable=False)
    created_at = Column(DateTime(timezone=True), server_default=func.now())

class UpstoxToken(Base):
    __tablename__ = "upstox_tokens"
    id           = Column(Integer, primary_key=True, index=True)
    access_token = Column(Text, nullable=False)
    token_type   = Column(String(50), default="Bearer")
    expires_at   = Column(DateTime(timezone=True), nullable=True)
    created_at   = Column(DateTime(timezone=True), server_default=func.now())

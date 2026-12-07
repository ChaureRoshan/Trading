package `in`.chaure.trading

data class Candle(val time: String, val open: Double, val high: Double, val low: Double, val close: Double, val volume: Double)
enum class Average { SMA, EMA, WMA, VWMA }
object Engine {
 fun average(c: List<Candle>, n: Int, type: Average): Double? {
  require(n > 0); if(c.size < n) return null
  val w=c.takeLast(n)
  return when(type) {
   Average.SMA -> w.map{it.close}.average()
   Average.EMA -> c.drop(n).fold(c.take(n).map{it.close}.average()){ a,b -> a+(b.close-a)*2.0/(n+1) }
   Average.WMA -> w.mapIndexed{i,b -> (i+1)*b.close}.sum()/(n.toDouble()*(n+1)/2)
   Average.VWMA -> w.sumOf{it.volume}.let{if(it>0) w.sumOf{b -> b.close*b.volume}/it else null}
  }
 }
 fun cross(c: List<Candle>, fast: Int, slow: Int, type: Average, slowType: Average=type): String {
  require(fast in 1 until slow)
  val p=c.dropLast(1); val a=average(p,fast,type)?:return "Insufficient data"; val b=average(p,slow,slowType)?:return "Insufficient data"
  val x=average(c,fast,type)?:return "Insufficient data"; val y=average(c,slow,slowType)?:return "Insufficient data"
  return if(a<=b && x>y) "BUY" else if(a>=b && x<y) "SELL" else "No crossover"
 }
 data class Result(val cash: Double,val trades:Int,val drawdown:Double)
 fun backtest(c:List<Candle>,fast:Int,slow:Int,type:Average,capital:Double,costPct:Double):Result {
  require(capital>0 && costPct in 0.0..10.0); var cash=capital;var qty=0;var trades=0;var peak=capital;var dd=0.0
  for(i in 1 until c.size){val p=c[i].open;require(p>0);val fee=costPct/100;when(cross(c.take(i),fast,slow,type)){
   "BUY" -> if(qty==0){qty=(cash/(p*(1+fee))).toInt();if(qty>0){cash-=qty*p*(1+fee);trades++}}
   "SELL" -> if(qty>0){cash+=qty*p*(1-fee);qty=0;trades++}
  };val equity=cash+qty*c[i].close;peak=maxOf(peak,equity);dd=maxOf(dd,(peak-equity)/peak*100)}
  return Result(cash+qty*(c.lastOrNull()?.close?:0.0),trades,dd)
 }
}

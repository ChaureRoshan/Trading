package `in`.chaure.trading
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.*
import java.time.OffsetDateTime

object Technical {
 fun ema(v:List<Double>,n:Int):Double?{require(n>0);if(v.size<n)return null;return v.drop(n).fold(v.take(n).average()){a,b->a+2.0*(b-a)/(n+1)}}
 fun wilder(v:List<Double>,n:Int):List<Double>{if(v.size<n)return emptyList();var a=v.take(n).average();val out=mutableListOf(a);for(b in v.drop(n)){a=(a*(n-1)+b)/n;out.add(a)};return out}
 fun ranges(c:List<Candle>)=c.zipWithNext{a,b->maxOf(b.high-b.low,abs(b.high-a.close),abs(b.low-a.close))}
 fun atr(c:List<Candle>,n:Int)=wilder(ranges(c),n).lastOrNull()
 fun rsi(c:List<Candle>,n:Int):Double?{val d=c.zipWithNext{a,b->b.close-a.close};val u=wilder(d.map{max(0.0,it)},n).lastOrNull()?:return null;val l=wilder(d.map{max(0.0,-it)},n).lastOrNull()?:return null;return if(l==0.0){if(u==0.0)50.0 else 100.0}else 100-100/(1+u/l)}
 fun macd(c:List<Candle>):Triple<Double,Double?,Double?>?{val v=c.map{it.close};val series=(26..v.size).mapNotNull{i->val x=ema(v.take(i),12);val y=ema(v.take(i),26);if(x!=null&&y!=null)x-y else null};val x=series.lastOrNull()?:return null;val s=ema(series,9);return Triple(x,s,s?.let{x-it})}
 fun bands(c:List<Candle>,n:Int):Triple<Double,Double,Double>?{if(c.size<n)return null;val a=c.takeLast(n).map{it.close};val m=a.average();val sd=sqrt(a.map{(it-m).pow(2)}.average());return Triple(m-2*sd,m,m+2*sd)}
 fun vwap(c:List<Candle>):Double?{val day=c.lastOrNull()?.time?.take(10)?:return null;val v=c.filter{it.time.take(10)==day};val total=v.sumOf{it.volume};return if(total>0)v.sumOf{(it.high+it.low+it.close)/3*it.volume}/total else null}
 fun adx(c:List<Candle>,n:Int):Double?{val tr=wilder(ranges(c),n);val up=wilder(c.zipWithNext{a,b->val u=b.high-a.high;val d=a.low-b.low;if(u>d&&u>0)u else 0.0},n);val down=wilder(c.zipWithNext{a,b->val u=b.high-a.high;val d=a.low-b.low;if(d>u&&d>0)d else 0.0},n);val dx=tr.indices.map{i->val sum=up[i]+down[i];if(tr[i]==0.0||sum==0.0)0.0 else 100*abs(up[i]-down[i])/sum};return wilder(dx,n).lastOrNull()}
 fun supertrend(c:List<Candle>,n:Int,m:Double):Double?{val atr=wilder(ranges(c),n);if(atr.isEmpty())return null;var upper=0.0;var lower=0.0;var bullish=false;for(j in atr.indices){val i=j+n;val b=c[i];val mid=(b.high+b.low)/2;val u=mid+m*atr[j];val l=mid-m*atr[j];if(j==0){upper=u;lower=l;bullish=b.close>=mid}else{val p=c[i-1].close;upper=if(u<upper||p>upper)u else upper;lower=if(l>lower||p<lower)l else lower;bullish=if(bullish)b.close>=lower else b.close>upper}};return if(bullish)lower else upper}
}
private fun fmt(x:Double?)=x?.let{String.format("%.2f",it)}?:"Insufficient data"
@Composable fun IndicatorPage(c:List<Candle>){var period by remember{mutableStateOf("14")};Text("Historical indicators • load candles on Markets");OutlinedTextField(period,{period=it},label={Text("Period")});val n=period.toIntOrNull();if(n==null||n !in 2..500)return
 val bands=Technical.bands(c,n);val macd=Technical.macd(c)
 listOf("RSI" to fmt(Technical.rsi(c,n)),"ATR" to fmt(Technical.atr(c,n)),"ADX" to fmt(Technical.adx(c,n)),"MACD 12/26/9" to "${fmt(macd?.first)} / ${fmt(macd?.second)} / ${fmt(macd?.third)}","Bollinger ±2σ" to "${fmt(bands?.first)} / ${fmt(bands?.second)} / ${fmt(bands?.third)}","Supertrend ×3" to fmt(Technical.supertrend(c,n,3.0)),"Session VWAP (candle approximation)" to if(c.size>1&&c.last().time.take(10)==c[c.lastIndex-1].time.take(10))fmt(Technical.vwap(c))else "Requires intraday volume").forEach{(name,value)->ElevatedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp)){Text(name);Text(value,style=MaterialTheme.typography.titleLarge)}}}
}
data class SavedRule(val name:String,val instrument:String,val timeframe:String,val fast:Int,val slow:Int,val average:Average)
@Composable fun SavedRules(key:String,tf:String,fast:String,slow:String,type:Average,onLoad:(SavedRule)->Unit){val context=LocalContext.current;val p=remember{context.getSharedPreferences("strategies",0)};var rules by remember{mutableStateOf(runCatching{val a=JSONArray(p.getString("rules","[]"));(0 until a.length()).map{val r=a.getJSONObject(it);SavedRule(r.getString("name"),r.getString("key"),r.getString("tf"),r.getInt("fast"),r.getInt("slow"),Average.valueOf(r.getString("average")))}}.getOrDefault(emptyList()))};var name by remember{mutableStateOf("EMA crossover")}
 fun persist(v:List<SavedRule>){rules=v;val a=JSONArray();v.forEach{r->a.put(JSONObject().put("name",r.name).put("key",r.instrument).put("tf",r.timeframe).put("fast",r.fast).put("slow",r.slow).put("average",r.average.name))};p.edit().putString("rules",a.toString()).apply()}
 OutlinedTextField(name,{name=it},label={Text("Strategy name")});val f=fast.toIntOrNull();val s=slow.toIntOrNull();Button(enabled=name.isNotBlank()&&key.isNotBlank()&&f!=null&&s!=null&&f in 1 until s&&s<=500,onClick={persist(rules.filterNot{it.name==name}+SavedRule(name,key,tf,f!!,s!!,type))}){Text("Save strategy preset")}
 rules.forEach{r->ElevatedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){Text(r.name,style=MaterialTheme.typography.titleMedium);Text("${r.instrument} • ${r.timeframe} • ${r.average} ${r.fast}/${r.slow}");Row{TextButton(onClick={onLoad(r)}){Text("Apply")};TextButton(onClick={persist(rules-r)}){Text("Delete")}}}}}
 Text("Saved presets are applied individually; concurrent strategy execution is not enabled here.")
}
@Composable fun SignalPage(){val c=LocalContext.current;var filter by remember{mutableStateOf("ALL")};var items by remember{mutableStateOf(SignalJournal.read(c))};Row{listOf("ALL","BUY","SELL").forEach{v->FilterChip(selected=filter==v,onClick={filter=v},label={Text(v)})}};TextButton(onClick={items=SignalJournal.read(c)}){Text("Refresh")};items.filter{filter=="ALL"||it.contains(filter)}.forEach{v->ElevatedCard(Modifier.fillMaxWidth()){Text(v,Modifier.padding(14.dp))}};if(items.isEmpty())Text("No recorded signals")}
@Composable fun ScannerPage(token:String){val c=LocalContext.current;val p=remember{c.getSharedPreferences("watchlist",0)};var raw by remember{mutableStateOf(p.getString("keys","")?:"")};var active by remember{mutableStateOf(false)};var prices by remember{mutableStateOf<Map<String,String>>(emptyMap())}
 val keys=raw.split('\n',',').map{it.trim()}.filter{it.isNotBlank()}.distinct().take(2)
 LaunchedEffect(active,token,keys){if(!active)return@LaunchedEffect;prices=emptyMap();coroutineScope{keys.forEach{k->launch{var wait=1000L;while(isActive){try{LiveFeed.stream(token,k).collect{e->when(e){is FeedEvent.Status->prices=prices+(k to e.message);is FeedEvent.Price->{val t=e.tick;val change=if(t.previousClose>0)100*(t.price/t.previousClose-1)else null;prices=prices+(k to "₹${t.price} • ${fmt(change)}% • exchange ${java.time.Instant.ofEpochMilli(t.time).atZone(zone).toLocalTime()} • quote snapshot");wait=1000}}}}catch(e:CancellationException){throw e}catch(e:Exception){prices=prices+(k to "Disconnected");delay(wait);wait=(wait*2).coerceAtMost(60000)}}}}}}
 Text("Watchlist scanner • two quote streams maximum • prices only, not crossover scanner")
 OutlinedTextField(raw,{raw=it},enabled=!active,label={Text("Instrument keys, one per line")},modifier=Modifier.fillMaxWidth());Row{Button(enabled=active||(token.isNotBlank()&&keys.isNotEmpty()),onClick={active=!active}){Text(if(active)"Stop" else "Scan")};TextButton(onClick={p.edit().putString("keys",raw).apply()}){Text("Save watchlist")}}
 keys.forEach{k->ElevatedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp)){Text(k);Text(if(active)prices[k]?:"Connecting" else "Stopped")}}}
 Text("Open scanner page to monitor; stop before leaving. Quote time shown; historical or stale data may be returned.")
}
@Composable fun AdvancedBacktestPage(c:List<Candle>,fast:Int,slow:Int,type:Average){var result by remember{mutableStateOf("")};var cost by remember{mutableStateOf("0.1")};var slippage by remember{mutableStateOf("0.05")};var busy by remember{mutableStateOf(false)};val scope=rememberCoroutineScope()
 Text("Extended backtest",style=MaterialTheme.typography.titleLarge);Text("₹100,000 initial capital • equity units • long only • next open")
 OutlinedTextField(cost,{cost=it},label={Text("Combined charges %")});OutlinedTextField(slippage,{slippage=it},label={Text("Slippage %")})
 Button(enabled=!busy,onClick={busy=true;scope.launch{try{val f=cost.toDouble()/100;val slip=slippage.toDouble()/100;require(f in 0.0..0.1&&slip in 0.0..0.1);result=withContext(Dispatchers.Default){var cash=100000.0;var qty=0;var basis=0.0;var wins=0;var losses=0;var gain=0.0;var loss=0.0;var peak=cash;var dd=0.0;for(i in 1 until c.size){val bar=c[i];require(bar.open>0);when(Engine.cross(c.take(i),fast,slow,type)){"BUY"->if(qty==0){val p=bar.open*(1+slip)*(1+f);qty=(cash/p).toInt();basis=qty*p;cash-=basis};"SELL"->if(qty>0){val proceeds=qty*bar.open*(1-slip)*(1-f);val pnl=proceeds-basis;cash+=proceeds;qty=0;if(pnl>0){wins++;gain+=pnl}else{losses++;loss-=pnl}}};val equity=cash+qty*bar.close;peak=max(peak,equity);dd=max(dd,100*(peak-equity)/peak)};val count=wins+losses;val equity=cash+qty*(c.lastOrNull()?.close?:0.0);"Equity ₹${fmt(equity)}\nClosed trades $count • win rate ${if(count>0)fmt(100.0*wins/count)else "N/A"}%\nProfit factor ${if(loss>0)fmt(gain/loss)else if(gain>0)"∞" else "N/A"}\nMaximum drawdown ${fmt(dd)}%\nAverage closed P&L ${if(count>0)fmt((gain-loss)/count)else "N/A"}\nOpen units $qty"}}catch(e:Exception){result="Invalid inputs or candles"}finally{busy=false}}}){Text(if(busy)"Calculating" else "Run extended test")};Text(result)
}

package `in`.chaure.trading
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.time.*
import kotlin.math.*

data class AnnualResult(val first:String,val last:String,val bars:Int,val wins:Int,val losses:Int,val flat:Int,val profit:Double,val equity:Double,val drawdown:Double,val gain:Double,val loss:Double,val held:Int)
object AnnualEngine {
 // O(n) moving-average series, warm-up before the measured window.
 fun series(c:List<Candle>,n:Int,t:Average):DoubleArray{
 require(n>0);val out=DoubleArray(c.size){Double.NaN};var sum=0.0;var weighted=0.0;var pv=0.0;var vol=0.0;var ema=0.0
 for(i in c.indices){val p=c[i].close;val v=c[i].volume;weighted+=if(i<n)(i+1)*p else n*p-sum;sum+=p;pv+=p*v;vol+=v
 if(i>=n){val old=c[i-n];sum-=old.close;pv-=old.close*old.volume;vol-=old.volume}
 if(i==n-1)ema=sum/n else if(i>=n)ema+=2*(p-ema)/(n+1)
 if(i>=n-1)out[i]=when(t){Average.SMA->sum/n;Average.EMA->ema;Average.WMA->weighted/(n.toDouble()*(n+1)/2);Average.VWMA->if(vol>0)pv/vol else Double.NaN}
 };return out
 }
 fun run(c:List<Candle>,start:LocalDate,f:Int,s:Int,t:Average,capital:Double,quantity:Int,fee:Double,slip:Double,slowType:Average=t):AnnualResult{
 require(f in 1 until s&&capital.isFinite()&&capital>0&&quantity>0&&fee in 0.0..0.1&&slip in 0.0..0.1)
 val a=series(c,f,t);val b=series(c,s,slowType);val first=c.indexOfFirst{OffsetDateTime.parse(it.time).toLocalDate()>=start};require(first>=0&&c.size-first>1){"Insufficient historical data"}
 var cash=capital;var held=0;var basis=0.0;var wins=0;var losses=0;var flat=0;var gain=0.0;var loss=0.0;var peak=capital;var dd=0.0
 for(i in maxOf(first,2) until c.size){val bar=c[i];val x=a[i-2]-b[i-2];val y=a[i-1]-b[i-1]
 if(x<=0&&y>0&&held==0){val cost=bar.open*(1+slip)*(1+fee)*quantity;if(cost<=cash){cash-=cost;held=quantity;basis=cost}}
 else if(x>=0&&y<0&&held>0){val proceeds=bar.open*(1-slip)*(1-fee)*held;val pnl=proceeds-basis;cash+=proceeds;held=0;when{pnl>0.000001->{wins++;gain+=pnl};pnl< -0.000001->{losses++;loss-=pnl};else->flat++}}
 val eq=cash+held*bar.close;peak=max(peak,eq);dd=max(dd,100*(peak-eq)/peak)
 };val equity=cash+held*c.last().close
 return AnnualResult(c[first].time,c.last().time,c.size-first,wins,losses,flat,equity-capital,equity,dd,gain,loss,held)
 }
}
@Composable fun AnnualReport(token:String,key:String,name:String,tf:String,f:Int,s:Int,t:Average,onActivate:()->Unit,canActivate:Boolean,slowType:Average=t,onChoose:(MixedChoice)->Unit={}){
 val ctx=LocalContext.current;val scope=rememberCoroutineScope();val today=LocalDate.now(ZoneId.of("Asia/Kolkata"));val end=today.minusDays(1);val start=end.minusYears(1).plusDays(1)
 var capital by remember{mutableStateOf("100000")};var qty by remember{mutableStateOf("10")};var fee by remember{mutableStateOf("0.1")};var slip by remember{mutableStateOf("0.05")};var details by remember{mutableStateOf(false)};var busy by remember{mutableStateOf(false)};var status by remember{mutableStateOf("")};var report by remember(key,tf,f,s,t,slowType,capital,qty,fee,slip){mutableStateOf<AnnualResult?>(null)}
 var ranked by remember(key,tf,capital,qty,fee,slip){mutableStateOf<List<RankedChoice>>(emptyList())};var compare by remember{mutableStateOf(true)};var loaded by remember(key,tf){mutableStateOf<List<Candle>>(emptyList())}
 Text(name.ifBlank{key},style=MaterialTheme.typography.headlineSmall);Text("${t.name} $f × ${slowType.name} $s • $tf");Text("$start to $end • completed days")
 OutlinedTextField(capital,{capital=it},enabled=!busy,label={Text("Starting capital (₹)")},modifier=Modifier.fillMaxWidth())
 OutlinedTextField(qty,{qty=it},enabled=!busy,label={Text("Units per trade")},modifier=Modifier.fillMaxWidth())
 TextButton(onClick={details=!details}){Text(if(details)"Hide costs" else "Trading costs & slippage")}
 if(details){OutlinedTextField(fee,{fee=it},enabled=!busy,label={Text("Combined costs % per fill")});OutlinedTextField(slip,{slip=it},enabled=!busy,label={Text("Slippage % per fill")})}
 Row{Checkbox(checked=compare,onCheckedChange={compare=it},enabled=!busy);Text("Compare popular crossover strategies")}
 Button(enabled=!busy,onClick={busy=true;report=null;ranked=emptyList();scope.launch{try{
 val cap=capital.toDouble();val q=qty.toInt();val cost=fee.toDouble()/100;val sl=slip.toDouble()/100;require(cap.isFinite()&&cap>0&&q>0&&cost in 0.0..0.1&&sl in 0.0..0.1)
 val unit=when(tf){"1D"->"days";"1h"->"hours";else->"minutes"};val interval=if(tf=="1D"||tf=="1h")1 else tf.dropLast(1).toInt()
 val all=mutableListOf<Candle>();var cursor=start.minusDays(if(tf=="1D")maxOf(420,s*2).toLong() else 30L)
 while(!cursor.isAfter(end)){val to=minOf(cursor.plusDays(24),end);status="Downloading $cursor to $to";val from=cursor;all+=withContext(Dispatchers.IO){Upstox.history(key,unit,interval,from.toString(),to.toString(),token)};cursor=to.plusDays(1);delay(250)}
 status="Calculating strategy performance";val sorted=all.filter{it.open.isFinite()&&it.close.isFinite()&&it.open>0&&it.close>0}.associateBy{OffsetDateTime.parse(it.time).toInstant()}.toSortedMap().values.toList()
 report=withContext(Dispatchers.Default){AnnualEngine.run(sorted,start,f,s,t,cap,q,cost,sl,slowType)};if(compare){status="Comparing strategies";ranked=withContext(Dispatchers.Default){MixedRanking.rank(sorted,start,cap,q,cost,sl)}};status="Historical report ready"
 }catch(e:CancellationException){throw e}catch(e:Exception){status=e.message?:"Backtest failed"}finally{busy=false}}},modifier=Modifier.fillMaxWidth()){Text(if(busy)"Analysing one year…" else "Run 1-year backtest")}
 if(ranked.isNotEmpty()){Text("Strategy ranking",style=MaterialTheme.typography.titleLarge);Text("Same instrument, timeframe, capital, quantity and costs. Ranked by historical net return, not predicted profit.");ranked.forEachIndexed{i,row->val result=row.result;val count=result.wins+result.losses+result.flat;ElevatedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(14.dp)){Text("#${i+1}  ${row.choice.label}",style=MaterialTheme.typography.titleMedium);Text("Return %+.2f%% • P&L ₹%,.2f".format(100*result.profit/capital.toDouble(),result.profit),color=if(result.profit>0)Color(0xFF49D9A0)else Color(0xFFF66C78));Text("Win ${if(count>0)"%.1f%%".format(100.0*result.wins/count)else "N/A"} • $count closed trades • DD %.2f%%".format(result.drawdown));TextButton(onClick={onChoose(row.choice)},enabled=!busy){Text("Use this strategy")}}}};Text("Selecting a winner from past results can overfit. Test on a separate period before relying on it.")}
 if(busy)LinearProgressIndicator(Modifier.fillMaxWidth());if(status.isNotBlank())Text(status)
 report?.let{r->val count=r.wins+r.losses+r.flat;val win=if(count>0)100.0*r.wins/count else 0.0;val lose=if(count>0)100.0*r.losses/count else 0.0
 ElevatedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){Text("NET SIMULATED P&L",style=MaterialTheme.typography.labelMedium);Text("₹%,.2f".format(r.profit),style=MaterialTheme.typography.headlineLarge,color=if(r.profit>=0)Color(0xFF49D9A0)else Color(0xFFF66C78));Text("Return %.2f%% • Final equity ₹%,.2f".format(100*r.profit/capital.toDouble(),r.equity));HorizontalDivider();Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Column{Text("WIN RATE");Text(if(count>0)"%.1f%%".format(win)else "N/A",style=MaterialTheme.typography.headlineMedium,color=Color(0xFF49D9A0));Text("${r.wins} trades")};Column{Text("LOSS RATE");Text(if(count>0)"%.1f%%".format(lose)else "N/A",style=MaterialTheme.typography.headlineMedium,color=Color(0xFFF66C78));Text("${r.losses} trades")}};if(count>0)LinearProgressIndicator(progress={ (win/100).toFloat() },modifier=Modifier.fillMaxWidth(),color=Color(0xFF49D9A0));Text("Closed trades $count • Break-even ${r.flat}");Text("Maximum drawdown %.2f%%".format(r.drawdown));Text("Gross winning P&L ₹%,.2f • Losing P&L ₹%,.2f".format(r.gain,r.loss));Text("Open units at end: ${r.held}");Text("Actual data: ${r.first.take(10)} – ${r.last.take(10)} • ${r.bars} candles",style=MaterialTheme.typography.labelSmall)}}
 Text("Historical frequencies, not future probabilities. Next-bar open fills; fees and slippage included. Open positions marked to last close. Intrabar alerts may differ. Missing broker data or corporate actions can affect results.")
 Button(enabled=canActivate&&key.startsWith("NSE_EQ|")&&t!=Average.VWMA&&slowType!=Average.VWMA,onClick={try{AutoLedger.setup(ctx,key,tf,f,s,t,capital.toDouble(),qty.toInt(),fee.toDouble()/100,slip.toDouble()/100,slowType);onActivate()}catch(e:Exception){status=e.message?:"Cannot activate"}},modifier=Modifier.fillMaxWidth()){Text("Start paper trading with this strategy")}
 Text("Automated paper trading: equity only. No real orders.")
 }
}

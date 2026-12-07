package `in`.chaure.trading
import android.os.Bundle
import androidx.compose.ui.platform.LocalContext
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
class MainActivity:ComponentActivity(){override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);setContent{MaterialTheme(colorScheme=darkColorScheme(primary=Color(0xFF63E6BE),secondary=Color(0xFF90CAF9),background=Color(0xFF0B101B),surface=Color(0xFF141C2B),surfaceVariant=Color(0xFF202C3D))){Screen()}}}}
@Composable fun Screen(){
 var page by remember{mutableStateOf("Markets")}; val context=LocalContext.current; var token by remember{mutableStateOf(runCatching{TokenVault.load(context)}.getOrDefault(""))};var query by remember{mutableStateOf("NIFTY")};var key by remember{mutableStateOf("")};var results by remember{mutableStateOf<List<Pair<String,String>>>(emptyList())};var candles by remember{mutableStateOf<List<Candle>>(emptyList())};var status by remember{mutableStateOf("DISCONNECTED — no live feed")};var busy by remember{mutableStateOf(false)};var fast by remember{mutableStateOf("9")};var slow by remember{mutableStateOf("21")};var type by remember{mutableStateOf(Average.EMA)};var tf by remember{mutableStateOf("5m")};val today=LocalDate.now(ZoneId.of("Asia/Kolkata"));var from by remember{mutableStateOf(today.minusDays(7).toString())};var to by remember{mutableStateOf(today.toString())};var report by remember{mutableStateOf("")};var capital by remember{mutableStateOf("100000")};var fee by remember{mutableStateOf("0.1")};val scope=rememberCoroutineScope()
 fun work(action:suspend ()->Unit){busy=true;scope.launch{try{action()}catch(e:Exception){status="Error: ${e.message?.take(120)}"}finally{busy=false}}}
 Column(Modifier.fillMaxSize().systemBarsPadding()){ Surface(Modifier.fillMaxWidth(),color=MaterialTheme.colorScheme.surface){Column(Modifier.padding(16.dp)){Text("CHAURE",style=MaterialTheme.typography.headlineMedium,color=MaterialTheme.colorScheme.primary);Text("TRADING INTELLIGENCE  /  v0.4",style=MaterialTheme.typography.labelSmall)}}; Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal=16.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
 Text(page,style=MaterialTheme.typography.headlineMedium); if(page=="More"){listOf("Scanner","Indicators","Signals","Backtest","Settings").forEach{p->ElevatedCard(onClick={page=p},modifier=Modifier.fillMaxWidth()){Column(Modifier.padding(20.dp)){Text(p,style=MaterialTheme.typography.titleLarge);Text("Open $p",style=MaterialTheme.typography.bodySmall)}}}}; if(page=="Markets"||page=="Settings") Text(status,color=Color(0xFFFFC56D)); if(page=="Settings"){
 OutlinedTextField(token,{token=it},label={Text("Upstox access token")},visualTransformation=PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth(),singleLine=true)
 Row { Button(onClick={status=runCatching{TokenVault.save(context,token.trim());"Encrypted token saved"}.getOrElse{"Unable to save token"}}){Text("Save token")}; TextButton(onClick={TokenVault.clear(context);token=""}){Text("Forget token")} }
 Text("Your token is encrypted on this device. No broker order execution."); }; if(page=="Markets"){
 OutlinedTextField(query,{query=it},label={Text("NSE instrument search")},modifier=Modifier.fillMaxWidth());Button(enabled=!busy&&token.isNotBlank()&&query.isNotBlank(),onClick={work{results=withContext(Dispatchers.IO){Upstox.search(query,token)};status="Instrument search complete; live feed disconnected"}}){Text("Find instruments")}
 results.forEach{(name,id)->TextButton(enabled=!busy,onClick={key=id;candles=emptyList();report=""}){Text(name)}}
 OutlinedTextField(key,{key=it;candles=emptyList();report=""},enabled=!busy,label={Text("Instrument key")},modifier=Modifier.fillMaxWidth())
 Text("Timeframe: $tf");Row{listOf("1m","3m","5m","15m").forEach{v->TextButton(enabled=!busy,onClick={tf=v;candles=emptyList();report=""}){Text(v)}}};Row{listOf("30m","1h","1D").forEach{v->TextButton(enabled=!busy,onClick={tf=v;candles=emptyList();report=""}){Text(v)}}}
 OutlinedTextField(from,{from=it},label={Text("From YYYY-MM-DD")});OutlinedTextField(to,{to=it},label={Text("To YYYY-MM-DD")})
 Button(enabled=!busy&&token.isNotBlank()&&key.isNotBlank(),onClick={work{val unit=if(tf=="1D")"days" else if(tf=="1h")"hours" else "minutes";val n=if(tf=="1D"||tf=="1h")1 else tf.dropLast(1).toInt();candles=withContext(Dispatchers.IO){Upstox.history(key,unit,n,from,to,token)};report="";status="HISTORICAL — ${candles.size} candles; not live"}}){Text(if(busy)"Loading…" else "Load historical chart")}
 if(candles.isNotEmpty()){Text("Last historical close: ₹${candles.last().close}");ChartView(candles)}
 }; if(page=="Strategy"){ Text("Crossover strategy",style=MaterialTheme.typography.titleLarge);Row{Average.entries.forEach{v->TextButton(onClick={type=v;report=""}){Text(v.name,color=if(v==type)Color(0xFF68DBC3) else Color.LightGray)}}}
 Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){OutlinedTextField(fast,{fast=it;report=""},label={Text("Fast")},modifier=Modifier.weight(1f));OutlinedTextField(slow,{slow=it;report=""},label={Text("Slow")},modifier=Modifier.weight(1f))}
 SavedRules(key,tf,fast,slow,type){r->fast=r.fast.toString();slow=r.slow.toString();type=r.average;tf=r.timeframe;key=r.instrument;candles=emptyList();report=""}; }; val f=fast.toIntOrNull();val s=slow.toIntOrNull();val valid=f!=null&&s!=null&&f>0&&s>f
 if(page=="Strategy"&&valid&&candles.isNotEmpty()){Text("Historical signal: ${Engine.cross(candles,f!!,s!!,type)}");Text("Fast: ${Engine.average(candles,f!!,type)} | Slow: ${Engine.average(candles,s!!,type)}")}
 if(page=="Paper") PaperPanel(key,candles.lastOrNull()?.close)
 if(page=="Signals") SignalPage()
 if(page=="Scanner") ScannerPage(token.trim())
 if(page=="Indicators") IndicatorPage(candles)
 if(valid) LivePanel(token.trim(),key,tf,f!!,s!!,type,candles,visible=page=="Live")
 if(page=="Backtest"){ Text("Backtesting",style=MaterialTheme.typography.titleLarge);OutlinedTextField(capital,{capital=it},label={Text("Virtual capital ₹")});OutlinedTextField(fee,{fee=it},label={Text("Cost per fill (%)")});Button(enabled=valid&&candles.isNotEmpty(),onClick={try{val r=Engine.backtest(candles,f!!,s!!,type,capital.toDouble(),fee.toDouble());report="Marked-to-market equity: ₹%.2f\nExecuted fills: %d\nMax close-based drawdown: %.2f%%".format(r.cash,r.trades,r.drawdown)}catch(e:Exception){report="Invalid backtest settings"}}){Text("Run historical backtest")};Text(report);Text("Next-bar open execution; configurable combined costs; long-only. Not tick-level or investment advice.")
 if(valid&&candles.isNotEmpty()) AdvancedBacktestPage(candles,f!!,s!!,type); } }
 NavigationBar { listOf("Markets","Live","Strategy","Paper","More").forEach{p->NavigationBarItem(selected=page==p||(p=="More"&&page in listOf("Scanner","Indicators","Signals","Backtest","Settings")),onClick={page=p},icon={Text(when(p){"Markets"->"▥";"Live"->"↗";"Strategy"->"ƒ";"Paper"->"₹";else->"•••"},style=MaterialTheme.typography.titleLarge)},label={Text(p)})} }; }
}
@Composable fun ChartView(all:List<Candle>,fast:Int=9,slow:Int=21,type:Average=Average.EMA){
 if(all.isEmpty())return
 var count by remember{mutableIntStateOf(80)};var offset by remember(all.size){mutableIntStateOf(0)}
 val end=(all.size-offset).coerceAtLeast(1);val begin=(end-count).coerceAtLeast(0)
 val c=all.subList(begin,end)
 val lines=remember(all,begin,end,fast,slow,type){listOf(fast,slow).map{n->(begin until end).map{i->Engine.average(all.subList(0,i+1),n,type)}}}
 Row{TextButton(onClick={count=(count-20).coerceAtLeast(20)}){Text("Zoom +")};TextButton(onClick={count=(count+20).coerceAtMost(200)}){Text("Zoom −")};TextButton(onClick={offset=0}){Text("Latest")}}
 Text("Fast $fast (cyan) • Slow $slow (amber)")
 Canvas(Modifier.fillMaxWidth().height(260.dp).pointerInput(all.size,count){detectHorizontalDragGestures{change,amount->change.consume();val delta=(amount/5).toInt();offset=(offset+delta).coerceIn(0,(all.size-1).coerceAtLeast(0))}}){
 val values=lines.flatten().filterNotNull();val lo=minOf(c.minOf{it.low},values.minOrNull()?:Double.MAX_VALUE);val hi=maxOf(c.maxOf{it.high},values.maxOrNull()?:-Double.MAX_VALUE);val range=(hi-lo).coerceAtLeast(0.0001);val y:(Double)->Float={p->size.height*(1-((p-lo)/range).toFloat())};val step=size.width/c.size
 c.forEachIndexed{i,b->val x=step*(i+0.5f);val color=if(b.close>=b.open)Color(0xFF49D9A0)else Color(0xFFF66C78);drawLine(color,Offset(x,y(b.high)),Offset(x,y(b.low)),1f);drawLine(color,Offset(x,y(b.open)),Offset(x,y(b.close)),(step*.65f).coerceAtLeast(1f))}
 lines.forEachIndexed{j,line->for(i in 1 until line.size){val p=line[i-1];val q=line[i];if(p!=null&&q!=null)drawLine(if(j==0)Color.Cyan else Color(0xFFFFC56D),Offset(step*(i-.5f),y(p)),Offset(step*(i+.5f),y(q)),2f)}}
 for(i in 1 until c.size){val a=lines[0][i-1];val b=lines[1][i-1];val x=lines[0][i];val z=lines[1][i];if(a!=null&&b!=null&&x!=null&&z!=null){if(a<=b&&x>z)drawCircle(Color.Green,4f,Offset(step*(i+.5f),y(c[i].low)));else if(a>=b&&x<z)drawCircle(Color.Red,4f,Offset(step*(i+.5f),y(c[i].high)))}}
 }
 Text("Green/red dots: candle-series crossovers; final live candle is provisional.")
}

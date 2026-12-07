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
 val context=LocalContext.current;val scope=rememberCoroutineScope()
 var page by remember{mutableStateOf("Home")};var token by remember{mutableStateOf(runCatching{TokenVault.load(context)}.getOrDefault(""))};var draft by remember{mutableStateOf(token)}
 var query by remember{mutableStateOf("")};var key by remember{mutableStateOf("")};var name by remember{mutableStateOf("")};var results by remember{mutableStateOf<List<Pair<String,String>>>(emptyList())}
 var candles by remember{mutableStateOf<List<Candle>>(emptyList())};var tf by remember{mutableStateOf("5m")};var fast by remember{mutableStateOf("9")};var slow by remember{mutableStateOf("21")};var type by remember{mutableStateOf(Average.EMA)}
 var status by remember{mutableStateOf("")};var busy by remember{mutableStateOf(false)};var checked by remember{mutableStateOf(false)};var refresh by remember{mutableIntStateOf(0)}
 val f=fast.toIntOrNull();val s=slow.toIntOrNull();val valid=f!=null&&s!=null&&f in 1 until s&&s<=500
 fun select(label:String,id:String){if(busy)return;name=label;key=id;candles=emptyList();status="";page="Chart";refresh++}
 LaunchedEffect(key,tf,token,refresh){
  if(key.isBlank()||token.isBlank())return@LaunchedEffect
  busy=true;candles=emptyList();status="Loading market candles…"
  try{val unit=when(tf){"1D"->"days";"1h"->"hours";else->"minutes"};val n=if(tf=="1D"||tf=="1h")1 else tf.dropLast(1).toInt();candles=withContext(Dispatchers.IO){Upstox.recent(key,unit,n,token)};checked=true;status=if(candles.isEmpty())"No candles returned. Try a different instrument." else "Historical and intraday candles loaded"}
  catch(e:kotlinx.coroutines.CancellationException){throw e}catch(e:Exception){status=e.message?:"Unable to load market data"}finally{busy=false}
 }
 fun search(){if(busy||query.isBlank())return;if(token.isBlank()){page="Settings";return};scope.launch{busy=true;status="Searching…";try{results=withContext(Dispatchers.IO){Upstox.search(query.trim(),token)};checked=true;status=if(results.isEmpty())"No matching instruments" else ""}catch(e:Exception){status=e.message?:"Search failed"}finally{busy=false}}}
 val tabs=listOf("Home","Chart","Signals","Paper","More")
 Surface(Modifier.fillMaxSize()){Column(Modifier.fillMaxSize().systemBarsPadding()){
 Row(Modifier.fillMaxWidth().padding(16.dp),horizontalArrangement=Arrangement.SpaceBetween){Column{Text("CHAURE",style=MaterialTheme.typography.headlineSmall,color=MaterialTheme.colorScheme.primary);Text("Trading Intelligence",style=MaterialTheme.typography.labelMedium)};TextButton(onClick={page="Settings"}){Text(if(checked)"API ready" else if(token.isBlank())"Connect" else "Token saved")}}
 Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal=16.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
 when(page){
 "Home"->{Text("Market overview",style=MaterialTheme.typography.headlineMedium);if(token.isBlank()){ElevatedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp)){Text("Connect your Upstox account",style=MaterialTheme.typography.titleLarge);Text("One-time setup to access your market data.");Button(onClick={page="Settings"}){Text("Connect Upstox")}}}}
 OutlinedTextField(query,{query=it},label={Text("Search stocks, Nifty or Bank Nifty")},singleLine=true,modifier=Modifier.fillMaxWidth());Button(enabled=!busy&&query.isNotBlank(),onClick={search()},modifier=Modifier.fillMaxWidth()){Text("Search instruments")}
 if(status.isNotBlank())Text(status)
 results.forEach{(label,id)->ElevatedCard(onClick={select(label,id)},enabled=!busy,modifier=Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp)){Text(label,style=MaterialTheme.typography.titleMedium);Text("Open chart  ›",color=MaterialTheme.colorScheme.primary)}}}
 Text("Research tools",style=MaterialTheme.typography.titleLarge);listOf("Scanner" to "Watch market quotes","Strategy" to "Configure crossover rules","Backtest" to "Test on historical data").forEach{(p,desc)->ElevatedCard(onClick={page=p},modifier=Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp)){Text(p,style=MaterialTheme.typography.titleMedium);Text(desc)}}}
 }
 "Chart"->{Text(if(name.isBlank())"Market chart" else name,style=MaterialTheme.typography.headlineMedium);if(key.isBlank()){Text("Choose an instrument from Home.");Button(onClick={page="Home"}){Text("Find instrument")}}else{Row{listOf("1m","3m","5m","15m").forEach{v->FilterChip(selected=tf==v,onClick={tf=v},label={Text(v)})}};Row{listOf("30m","1h","1D").forEach{v->FilterChip(selected=tf==v,onClick={tf=v},label={Text(v)})};TextButton(onClick={refresh++},enabled=!busy){Text("Reload")}}
 if(busy)LinearProgressIndicator(Modifier.fillMaxWidth());Text(status);if(candles.isNotEmpty()){Text("₹%.2f".format(candles.last().close),style=MaterialTheme.typography.headlineLarge);Text("Latest fetched candle • not a live quote");ChartView(candles,f?:9,s?:21,type)}
 TextButton(onClick={page="Strategy"}){Text("Strategy: ${type.name} $fast/$slow  ›")};if(!valid)Text("Choose valid moving-average periods in Strategy.")}}
 "Settings"->{Text("Broker connection",style=MaterialTheme.typography.headlineMedium);Text("Paste your Upstox access or analytics token. Never share it with anyone.");OutlinedTextField(draft,{draft=it},label={Text("Access token")},visualTransformation=PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth(),singleLine=true)
 Button(enabled=draft.isNotBlank()&&!busy,onClick={scope.launch{busy=true;try{val t=draft.trim();withContext(Dispatchers.IO){Upstox.search("RELIANCE",t);TokenVault.save(context,t)};token=t;checked=true;status="Upstox connection verified";page="Home"}catch(e:Exception){status=e.message?:"Connection failed"}finally{busy=false}}},modifier=Modifier.fillMaxWidth()){Text(if(busy)"Checking…" else "Connect and save")}
 Text(status);TextButton(onClick={TokenVault.clear(context);token="";draft="";checked=false;candles=emptyList();status="Disconnected"}){Text("Disconnect")};Text("Encrypted local storage • paper trading only")}
 "Strategy"->{Text("Crossover strategy",style=MaterialTheme.typography.headlineMedium);Text("Select moving average and periods.");Row{Average.entries.forEach{v->TextButton(onClick={type=v}){Text(v.name,color=if(type==v)MaterialTheme.colorScheme.primary else Color.LightGray)}}};Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){OutlinedTextField(fast,{fast=it},label={Text("Fast period")},modifier=Modifier.weight(1f));OutlinedTextField(slow,{slow=it},label={Text("Slow period")},modifier=Modifier.weight(1f))};SavedRules(key,tf,fast,slow,type){r->fast=r.fast.toString();slow=r.slow.toString();type=r.average;tf=r.timeframe;key=r.instrument;name=r.instrument;page="Chart"};Button(enabled=valid,onClick={page="Chart"}){Text("Apply to chart")}}
 "Signals"->SignalPage()
 "Paper"->{Text("Paper portfolio",style=MaterialTheme.typography.headlineMedium);Text("Selected instrument: "+name.ifBlank{"None — choose on Home"});PaperPanel(key,candles.lastOrNull()?.close)}
 "Scanner"->ScannerPage(token)
 "Indicators"->IndicatorPage(candles)
 "Backtest"->{Text("Strategy backtest",style=MaterialTheme.typography.headlineMedium);if(valid&&candles.isNotEmpty())AdvancedBacktestPage(candles,f!!,s!!,type)else Text("Choose an instrument and load its chart first.")}
 "More"->{Text("Research & settings",style=MaterialTheme.typography.headlineMedium);listOf("Scanner","Strategy","Indicators","Backtest","Settings").forEach{p->ElevatedCard(onClick={page=p},modifier=Modifier.fillMaxWidth()){Text(p,Modifier.padding(20.dp),style=MaterialTheme.typography.titleMedium)}}}
 }
 if(valid) LivePanel(token,key,tf,f!!,s!!,type,candles,visible=page=="Chart"&&key.isNotBlank())
 Spacer(Modifier.height(12.dp))
 }
 NavigationBar{tabs.forEach{p->NavigationBarItem(selected=page==p||(p=="More"&&page !in tabs),onClick={page=p},icon={Text(when(p){"Home"->"⌂";"Chart"->"▥";"Signals"->"↗";"Paper"->"₹";else->"•••"},style=MaterialTheme.typography.titleLarge)},label={Text(p)})}}
 }}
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

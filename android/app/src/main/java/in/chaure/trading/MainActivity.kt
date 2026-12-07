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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.graphics.nativeCanvas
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
 var page by remember{mutableStateOf("Home")}; var auto by remember{mutableStateOf(false)};var launchMonitor by remember{mutableIntStateOf(0)};var token by remember{mutableStateOf(runCatching{TokenVault.load(context)}.getOrDefault(""))};var draft by remember{mutableStateOf(token)}
 var query by remember{mutableStateOf("")};var key by remember{mutableStateOf("")};var name by remember{mutableStateOf("")};var results by remember{mutableStateOf<List<Pair<String,String>>>(emptyList())}
 var candles by remember{mutableStateOf<List<Candle>>(emptyList())};var tf by remember{mutableStateOf("5m")};var fast by remember{mutableStateOf("9")};var slow by remember{mutableStateOf("21")};var type by remember{mutableStateOf(Average.EMA)};var slowType by remember{mutableStateOf(Average.EMA)}
 var status by remember{mutableStateOf("")};var busy by remember{mutableStateOf(false)};var checked by remember{mutableStateOf(false)};var refresh by remember{mutableIntStateOf(0)}
 val f=fast.toIntOrNull();val s=slow.toIntOrNull();val valid=f!=null&&s!=null&&f in 1 until s&&s<=500
 fun select(label:String,id:String){if(busy)return;auto=false;name=label;key=id;candles=emptyList();status="";page="Chart";refresh++}
 LaunchedEffect(key,tf,token,refresh){
  auto=false;
  if(key.isBlank()||token.isBlank())return@LaunchedEffect
  busy=true;candles=emptyList();status="Loading market candles…"
  try{val unit=when(tf){"1D"->"days";"1h"->"hours";else->"minutes"};val n=if(tf=="1D"||tf=="1h")1 else tf.dropLast(1).toInt();val loaded=withContext(Dispatchers.IO){Upstox.recent(key,unit,n,token)};candles=loaded.candles;checked=true;status=if(candles.isEmpty())"No candles returned." else if(loaded.warning!=null)"Historical data only: "+loaded.warning else "Broker candles loaded"}
  catch(e:kotlinx.coroutines.CancellationException){throw e}catch(e:Exception){status=e.message?:"Unable to load market data"}finally{busy=false}
 }
 fun search(){if(busy||query.isBlank())return;if(token.isBlank()){page="Settings";return};scope.launch{busy=true;status="Searching…";try{results=withContext(Dispatchers.IO){Upstox.search(query.trim(),token)};checked=true;status=if(results.isEmpty())"No matching instruments" else ""}catch(e:Exception){status=e.message?:"Search failed"}finally{busy=false}}}
 LaunchedEffect(fast,slow,type,slowType){auto=false}
 val tabs=listOf("Home","Chart","Backtest","Signals","Paper")
 Surface(Modifier.fillMaxSize()){Column(Modifier.fillMaxSize().systemBarsPadding()){
 Row(Modifier.fillMaxWidth().padding(16.dp),horizontalArrangement=Arrangement.SpaceBetween){Column{Text("CHAURE",style=MaterialTheme.typography.headlineSmall,color=MaterialTheme.colorScheme.primary);Text("TRADING INTELLIGENCE",style=MaterialTheme.typography.labelSmall)};TextButton(onClick={page="Settings"}){Text(if(checked)"API ready" else if(token.isBlank())"Connect" else "Token saved")}}
 Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal=16.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
 when(page){
 "Home"->{Text("Market overview",style=MaterialTheme.typography.headlineMedium);if(token.isBlank()){ElevatedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp)){Text("Connect your Upstox account",style=MaterialTheme.typography.titleLarge);Text("One-time setup to access your market data.");Button(onClick={page="Settings"}){Text("Connect Upstox")}}}}
 OutlinedTextField(query,{query=it},label={Text("Search stocks, Nifty or Bank Nifty")},singleLine=true,modifier=Modifier.fillMaxWidth());Button(enabled=!busy&&query.isNotBlank(),onClick={search()},modifier=Modifier.fillMaxWidth()){Text("Search instruments")}
 if(status.isNotBlank())Text(status)
 results.forEach{(label,id)->ElevatedCard(onClick={select(label,id)},enabled=!busy,modifier=Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp)){Text(label,style=MaterialTheme.typography.titleMedium);Text("Open chart  ›",color=MaterialTheme.colorScheme.primary)}}}
 Text("Your workflow",style=MaterialTheme.typography.titleLarge);Text("1. Choose a stock   2. Set crossover   3. Enable alerts");ElevatedCard(onClick={page="Strategy"},modifier=Modifier.fillMaxWidth()){Column(Modifier.padding(20.dp)){Text("Crossover settings",style=MaterialTheme.typography.titleLarge);Text("${type.name} $fast × ${slowType.name} $slow · $tf")}}
 }
 "Chart"->{Text(if(name.isBlank())"Market chart" else name,style=MaterialTheme.typography.headlineMedium);if(key.isBlank()){Text("Choose an instrument from Home.");Button(onClick={page="Home"}){Text("Find instrument")}}else{Row{listOf("1m","3m","5m","15m").forEach{v->FilterChip(selected=tf==v,onClick={tf=v},label={Text(v)})}};Row{listOf("30m","1h","1D").forEach{v->FilterChip(selected=tf==v,onClick={tf=v},label={Text(v)})};TextButton(onClick={refresh++},enabled=!busy){Text("Reload")}}
 if(busy)LinearProgressIndicator(Modifier.fillMaxWidth());Text(status);if(candles.isNotEmpty()&&!valid){ChartView(candles)}
 Row{TextButton(onClick={page="Strategy"}){Text("${type.name} $fast × ${slowType.name} $slow ›")};TextButton(onClick={page="Backtest"},enabled=valid&&candles.isNotEmpty()){Text("Backtest ›")}};if(!valid)Text("Choose valid moving-average periods in Strategy.")}}
 "Settings"->{Text("Broker connection",style=MaterialTheme.typography.headlineMedium);Text("Paste your Upstox access or analytics token. Never share it with anyone.");OutlinedTextField(draft,{draft=it},label={Text("Access token")},visualTransformation=PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth(),singleLine=true)
 Button(enabled=draft.isNotBlank()&&!busy,onClick={scope.launch{busy=true;try{val t=draft.trim();withContext(Dispatchers.IO){Upstox.search("RELIANCE",t);TokenVault.save(context,t)};token=t;checked=true;status="Upstox connection verified";page="Home"}catch(e:Exception){status=e.message?:"Connection failed"}finally{busy=false}}},modifier=Modifier.fillMaxWidth()){Text(if(busy)"Checking…" else "Connect and save")}
 Text(status);TextButton(onClick={TokenVault.clear(context);token="";draft="";checked=false;candles=emptyList();status="Disconnected"}){Text("Disconnect")};Text("Encrypted local storage • paper trading only")}
 "Strategy"->{Text("Crossover strategy",style=MaterialTheme.typography.headlineMedium);Text("Fast moving average");Row{Average.entries.forEach{v->FilterChip(selected=type==v,onClick={type=v},label={Text(v.name)})}};Text("Slow moving average");Row{Average.entries.forEach{v->FilterChip(selected=slowType==v,onClick={slowType=v},label={Text(v.name)})}};Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){OutlinedTextField(fast,{fast=it},label={Text("Fast period")},modifier=Modifier.weight(1f));OutlinedTextField(slow,{slow=it},label={Text("Slow period")},modifier=Modifier.weight(1f))};MixedPresets(key,tf,fast,slow,type,slowType){r->fast=r.fast.toString();slow=r.slow.toString();type=r.a;slowType=r.b;tf=r.tf;key=r.key;name=r.key;page="Chart"};Button(enabled=valid,onClick={page="Chart"}){Text("Apply to chart")}}
 "Signals"->SignalPage()
 "Paper"->{Text("Paper portfolio",style=MaterialTheme.typography.headlineMedium);Text("Selected instrument: "+name.ifBlank{"None — choose on Home"});AutoPortfolio(auto,{auto=false});PaperPanel(key,candles.lastOrNull()?.close)}
 "Scanner"->ScannerPage(token)
 "Indicators"->IndicatorPage(candles)
 "Backtest"->{Text("Strategy backtest",style=MaterialTheme.typography.headlineMedium);if(valid&&key.isNotBlank()&&token.isNotBlank()){AnnualReport(token,key,name,tf,f!!,s!!,type,onActivate={auto=true;launchMonitor++;page="Chart"},canActivate=candles.size>=(s?:Int.MAX_VALUE),slowType=slowType,onChoose={choice->fast=choice.fast.toString();slow=choice.slow.toString();type=choice.a;slowType=choice.b})}else {Text("Select an instrument and connect Upstox first.");Button(onClick={page="Home"}){Text("Choose instrument")}}}
 "More"->{Text("Research & settings",style=MaterialTheme.typography.headlineMedium);listOf("Scanner","Strategy","Indicators","Backtest","Settings").forEach{p->ElevatedCard(onClick={page=p},modifier=Modifier.fillMaxWidth()){Text(p,Modifier.padding(20.dp),style=MaterialTheme.typography.titleMedium)}}}
 }
 if(valid) LivePanel(token,key,tf,f!!,s!!,type,candles,visible=page=="Chart"&&key.isNotBlank(),autoPaper=auto,startRequest=launchMonitor,onStopped={auto=false},slowType=slowType)
 Spacer(Modifier.height(12.dp))
 }
 NavigationBar{tabs.forEach{p->NavigationBarItem(selected=page==p||(p=="Home"&&page !in tabs),onClick={page=p},icon={Text(when(p){"Home"->"⌂";"Chart"->"▥";"Backtest"->"▤";"Signals"->"↗";"Paper"->"₹";else->"•••"},style=MaterialTheme.typography.titleLarge)},label={Text(p)})}}
 }}
}
@Composable fun ChartView(all:List<Candle>,fast:Int=9,slow:Int=21,type:Average=Average.EMA,slowType:Average=type){
 if(all.isEmpty())return
 var count by remember{mutableIntStateOf(50)};var offset by remember{mutableIntStateOf(0)};var picked by remember{mutableIntStateOf(-1)}
 val end=(all.size-offset).coerceIn(1,all.size);val begin=(end-count).coerceAtLeast(0);val c=all.subList(begin,end)
 val lines=remember(all,begin,end,fast,slow,type,slowType){listOf(fast to type,slow to slowType).map{(n,t)->(begin until end).map{i->Engine.average(all.subList(0,i+1),n,t)}}}
 val selected=c.getOrNull(picked)?:c.last()
 Text("₹%.2f".format(selected.close),style=MaterialTheme.typography.headlineLarge)
 Text(selected.time.replace("T"," ").take(16)+" IST",style=MaterialTheme.typography.labelMedium)
 Text("O %.2f  H %.2f  L %.2f  C %.2f".format(selected.open,selected.high,selected.low,selected.close),style=MaterialTheme.typography.labelSmall)
 Row{TextButton(onClick={count=(count-10).coerceAtLeast(10);picked=-1}){Text("Zoom +")};TextButton(onClick={count=(count+10).coerceAtMost(200);picked=-1}){Text("Zoom −")};TextButton(onClick={offset=0;picked=-1}){Text("Latest")}}
 Text("${type.name} $fast • cyan   /   ${slowType.name} $slow • amber",style=MaterialTheme.typography.labelMedium)
 Canvas(Modifier.fillMaxWidth().height(330.dp).pointerInput(all.size,count){var remainder=0f;detectHorizontalDragGestures{change,amount->change.consume();remainder+=amount;val delta=(remainder/8).toInt();remainder-=delta*8;offset=(offset+delta).coerceIn(0,all.lastIndex);picked=-1}}.pointerInput(begin,end){detectTapGestures{p->val width=(size.width-76.dp.toPx()).coerceAtLeast(1f);picked=(p.x/width*c.size).toInt().coerceIn(0,c.lastIndex)}}){
 val axis=76.dp.toPx();val plot=(size.width-axis).coerceAtLeast(1f);val top=12.dp.toPx();val bottom=size.height-28.dp.toPx()
 val values=lines.flatten().filterNotNull();val min=minOf(c.minOf{it.low},values.minOrNull()?:Double.MAX_VALUE);val max=maxOf(c.maxOf{it.high},values.maxOrNull()?:-Double.MAX_VALUE);val pad=((max-min)*0.08).coerceAtLeast(max*0.0001);val lo=min-pad;val hi=max+pad;val range=hi-lo;val y:(Double)->Float={p->bottom-(bottom-top)*((p-lo)/range).toFloat()};val step=plot/c.size
 val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{color=android.graphics.Color.LTGRAY;textSize=10.dp.toPx()}
 for(i in 0..5){val p=lo+range*i/5;val yy=y(p);drawLine(Color(0xFF293448),Offset(0f,yy),Offset(plot,yy),1f);drawContext.canvas.nativeCanvas.drawText("%.2f".format(p),plot+4.dp.toPx(),yy+4.dp.toPx(),paint)}
 c.forEachIndexed{i,b->val x=step*(i+.5f);val color=if(b.close>=b.open)Color(0xFF49D9A0)else Color(0xFFF66C78);drawLine(color,Offset(x,y(b.high)),Offset(x,y(b.low)),1.5f);drawLine(color,Offset(x,y(b.open)),Offset(x,y(b.close)),(step*.65f).coerceAtLeast(1f));if(i%(c.size/4).coerceAtLeast(1)==0){val text=if(b.time.length>=16)b.time.substring(5,10)+" "+b.time.substring(11,16)else b.time;drawContext.canvas.nativeCanvas.drawText(text,x.coerceAtMost((plot-65.dp.toPx()).coerceAtLeast(0f)),size.height-5.dp.toPx(),paint)}}
 lines.forEachIndexed{j,line->for(i in 1 until line.size){val p=line[i-1];val q=line[i];if(p!=null&&q!=null)drawLine(if(j==0)Color.Cyan else Color(0xFFFFC56D),Offset(step*(i-.5f),y(p)),Offset(step*(i+.5f),y(q)),2f)}}
 for(i in 1 until c.size){val p=lines[0][i-1];val q=lines[1][i-1];val r=lines[0][i];val s=lines[1][i];if(p!=null&&q!=null&&r!=null&&s!=null){if(p<=q&&r>s)drawCircle(Color.Green,4f,Offset(step*(i+.5f),y(c[i].low)));else if(p>=q&&r<s)drawCircle(Color.Red,4f,Offset(step*(i+.5f),y(c[i].high)))}}
 if(picked in c.indices){val x=step*(picked+.5f);drawLine(Color.LightGray,Offset(x,top),Offset(x,bottom),1f);drawLine(Color.LightGray,Offset(0f,y(selected.close)),Offset(plot,y(selected.close)),1f)}
 }
 Text("Tap a candle for OHLC • drag to navigate • latest live bar is provisional",style=MaterialTheme.typography.labelSmall)
}

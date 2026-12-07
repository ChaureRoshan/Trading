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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
class MainActivity:ComponentActivity(){override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);setContent{MaterialTheme(colorScheme=darkColorScheme()){Screen()}}}}
@Composable fun Screen(){
 val context=LocalContext.current; var token by remember{mutableStateOf(runCatching{TokenVault.load(context)}.getOrDefault(""))};var query by remember{mutableStateOf("NIFTY")};var key by remember{mutableStateOf("")};var results by remember{mutableStateOf<List<Pair<String,String>>>(emptyList())};var candles by remember{mutableStateOf<List<Candle>>(emptyList())};var status by remember{mutableStateOf("DISCONNECTED — no live feed")};var busy by remember{mutableStateOf(false)};var fast by remember{mutableStateOf("9")};var slow by remember{mutableStateOf("21")};var type by remember{mutableStateOf(Average.EMA)};var tf by remember{mutableStateOf("5m")};val today=LocalDate.now(ZoneId.of("Asia/Kolkata"));var from by remember{mutableStateOf(today.minusDays(7).toString())};var to by remember{mutableStateOf(today.toString())};var report by remember{mutableStateOf("")};var capital by remember{mutableStateOf("100000")};var fee by remember{mutableStateOf("0.1")};val scope=rememberCoroutineScope()
 fun work(action:suspend ()->Unit){busy=true;scope.launch{try{action()}catch(e:Exception){status="Error: ${e.message?.take(120)}"}finally{busy=false}}}
 Surface(Modifier.fillMaxSize()){Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
 Text("CHAURE",style=MaterialTheme.typography.headlineLarge,color=Color(0xFF68DBC3));Text("TRADING INTELLIGENCE • Android preview");Text(status,color=Color(0xFFFFC56D));Text("Historical analysis and live single-instrument monitor")
 OutlinedTextField(token,{token=it},label={Text("Upstox access token")},visualTransformation=PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth(),singleLine=true)
 Row { Button(onClick={status=runCatching{TokenVault.save(context,token.trim());"Encrypted token saved"}.getOrElse{"Unable to save token"}}){Text("Save token")}; TextButton(onClick={TokenVault.clear(context);token=""}){Text("Forget token")} }
 OutlinedTextField(query,{query=it},label={Text("NSE instrument search")},modifier=Modifier.fillMaxWidth());Button(enabled=!busy&&token.isNotBlank()&&query.isNotBlank(),onClick={work{results=withContext(Dispatchers.IO){Upstox.search(query,token)};status="Instrument search complete; live feed disconnected"}}){Text("Find instruments")}
 results.forEach{(name,id)->TextButton(enabled=!busy,onClick={key=id;candles=emptyList();report=""}){Text(name)}}
 OutlinedTextField(key,{key=it;candles=emptyList();report=""},enabled=!busy,label={Text("Instrument key")},modifier=Modifier.fillMaxWidth())
 Text("Timeframe: $tf");Row{listOf("1m","3m","5m","15m").forEach{v->TextButton(enabled=!busy,onClick={tf=v;candles=emptyList();report=""}){Text(v)}}};Row{listOf("30m","1h","1D").forEach{v->TextButton(enabled=!busy,onClick={tf=v;candles=emptyList();report=""}){Text(v)}}}
 OutlinedTextField(from,{from=it},label={Text("From YYYY-MM-DD")});OutlinedTextField(to,{to=it},label={Text("To YYYY-MM-DD")})
 Button(enabled=!busy&&token.isNotBlank()&&key.isNotBlank(),onClick={work{val unit=if(tf=="1D")"days" else if(tf=="1h")"hours" else "minutes";val n=if(tf=="1D"||tf=="1h")1 else tf.dropLast(1).toInt();candles=withContext(Dispatchers.IO){Upstox.history(key,unit,n,from,to,token)};report="";status="HISTORICAL — ${candles.size} candles; not live"}}){Text(if(busy)"Loading…" else "Load historical chart")}
 if(candles.isNotEmpty()){Text("Last historical close: ₹${candles.last().close}");ChartView(candles)}
 Text("Crossover strategy",style=MaterialTheme.typography.titleLarge);Row{Average.entries.forEach{v->TextButton(onClick={type=v;report=""}){Text(v.name,color=if(v==type)Color(0xFF68DBC3) else Color.LightGray)}}}
 Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){OutlinedTextField(fast,{fast=it;report=""},label={Text("Fast")},modifier=Modifier.weight(1f));OutlinedTextField(slow,{slow=it;report=""},label={Text("Slow")},modifier=Modifier.weight(1f))}
 val f=fast.toIntOrNull();val s=slow.toIntOrNull();val valid=f!=null&&s!=null&&f>0&&s>f
 if(valid&&candles.isNotEmpty()){Text("Historical signal: ${Engine.cross(candles,f!!,s!!,type)}");Text("Fast: ${Engine.average(candles,f!!,type)} | Slow: ${Engine.average(candles,s!!,type)}")}
 if(valid) LivePanel(token.trim(),key,tf,f!!,s!!,type,candles)
 Text("Backtesting",style=MaterialTheme.typography.titleLarge);OutlinedTextField(capital,{capital=it},label={Text("Virtual capital ₹")});OutlinedTextField(fee,{fee=it},label={Text("Cost per fill (%)")});Button(enabled=valid&&candles.isNotEmpty(),onClick={try{val r=Engine.backtest(candles,f!!,s!!,type,capital.toDouble(),fee.toDouble());report="Marked-to-market equity: ₹%.2f\nExecuted fills: %d\nMax close-based drawdown: %.2f%%".format(r.cash,r.trades,r.drawdown)}catch(e:Exception){report="Invalid backtest settings"}}){Text("Run historical backtest")};Text(report);Text("Next-bar open execution; configurable combined costs; long-only. Not tick-level or investment advice.")
 }}}
@Composable fun ChartView(all:List<Candle>){val c=all.takeLast(80);Canvas(Modifier.fillMaxWidth().height(220.dp)){val lo=c.minOf{it.low};val hi=c.maxOf{it.high};val range=(hi-lo).coerceAtLeast(0.0001);val y: (Double)->Float = { p -> size.height*(1-((p-lo)/range).toFloat()) };val step=size.width/c.size; c.forEachIndexed{i,b->val x=step*(i+0.5f);val color=if(b.close>=b.open)Color(0xFF49D9A0)else Color(0xFFF66C78);drawLine(color,Offset(x,y(b.high)),Offset(x,y(b.low)),1f);drawLine(color,Offset(x,y(b.open)),Offset(x,y(b.close)),(step*0.65f).coerceAtLeast(1f))}}}

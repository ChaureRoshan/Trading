package `in`.chaure.trading
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import org.json.JSONArray
import kotlin.math.*
object AutoLedger {
 private fun prefs(c:Context)=c.getSharedPreferences("auto_paper",0)
 fun read(c:Context):JSONObject=JSONObject(prefs(c).getString("account","{}")?:"{}")
 @Synchronized fun setup(c:Context,key:String,tf:String,f:Int,s:Int,t:Average,capital:Double,qty:Int,fee:Double,slip:Double,slowType:Average=t){
 require(key.startsWith("NSE_EQ|")&&capital.isFinite()&&capital>0&&qty>0&&fee in 0.0..0.1&&slip in 0.0..0.1)
 val old=read(c);require(old.optInt("held")==0){"Existing auto position must be closed or reset explicitly"}
 val b=JSONObject().put("key",key).put("tf",tf).put("fast",f).put("slow",s).put("type",t.name).put("slowType",slowType.name).put("initial",capital).put("cash",capital).put("quantity",qty).put("fee",fee).put("slippage",slip).put("held",0).put("basis",0.0).put("realized",0.0).put("trades",JSONArray())
 check(prefs(c).edit().putString("account",b.toString()).commit())
 }
 @Synchronized fun execute(c:Context,key:String,tf:String,f:Int,s:Int,t:Average,buy:Boolean,q:Tick,slowType:Average=t):String{
 val b=read(c)
 if(b.optString("key")!=key||b.optString("tf")!=tf||b.optInt("fast")!=f||b.optInt("slow")!=s||b.optString("type")!=t.name||b.optString("slowType",b.optString("type"))!=slowType.name)return "Skipped: strategy mismatch"
 if(!q.price.isFinite()||q.price<=0||System.currentTimeMillis()-q.time !in -5000L..30000L)return "Skipped: stale or invalid quote"
 val id="${q.time}:${q.price}:$buy";if(b.optString("last")==id)return "Skipped duplicate signal"
 val held=b.optInt("held");val qty=if(buy)b.getInt("quantity")else held
 if((buy&&held>0)||(!buy&&held==0))return "No fill: position already in requested state"
 val fee=b.getDouble("fee");val slip=b.getDouble("slippage");val price=q.price*(if(buy)1+slip else 1-slip);val total=price*qty;val charges=total*fee;val cash=b.getDouble("cash");var pnl=0.0
 if(buy){if(total+charges>cash)return "BUY skipped: insufficient virtual cash";b.put("cash",cash-total-charges).put("held",qty).put("basis",total+charges)}
 else{pnl=total-charges-b.getDouble("basis");b.put("cash",cash+total-charges).put("held",0).put("basis",0.0).put("realized",b.getDouble("realized")+pnl)}
 b.put("last",id);b.getJSONArray("trades").put(JSONObject().put("time",q.time).put("side",if(buy)"BUY" else "SELL").put("price",price).put("qty",qty).put("fee",charges).put("pnl",pnl))
 if(!prefs(c).edit().putString("account",b.toString()).commit())return "Storage error"
 return "Virtual ${if(buy)"BUY" else "SELL"} $qty × ₹%.2f".format(price)
 }
 @Synchronized fun reset(c:Context){prefs(c).edit().clear().commit()}
}
@Composable fun AutoSetup(key:String,tf:String,f:Int,s:Int,t:Average,candles:List<Candle>,onActivate:()->Unit){
 val c=LocalContext.current;var capital by remember{mutableStateOf("100000")};var qty by remember{mutableStateOf("1")};var fee by remember{mutableStateOf("0.1")};var slip by remember{mutableStateOf("0.05")};var tested by remember(key,tf,f,s,t,candles,capital,qty,fee,slip){mutableStateOf(false)};var result by remember(key,tf,f,s,t,candles,capital,qty,fee,slip){mutableStateOf("")}
 ElevatedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
 Text("Test → Auto paper",style=MaterialTheme.typography.titleLarge);Text("$key • $tf • ${t.name} $f/$s");Text("Equity only • long-only • provisional live signals. Historical test uses next candle open, not intrabar tick replay.")
 OutlinedTextField(capital,{capital=it},label={Text("Virtual capital ₹")});OutlinedTextField(qty,{qty=it},label={Text("Fixed quantity")});OutlinedTextField(fee,{fee=it},label={Text("Combined fee %")});OutlinedTextField(slip,{slip=it},label={Text("Slippage %")})
 Button(onClick={try{val init=capital.toDouble();val amount=qty.toInt();val cost=fee.toDouble()/100;val sl=slip.toDouble()/100;require(init.isFinite()&&init>0&&amount>0&&cost in 0.0..0.1&&sl in 0.0..0.1);val now=System.currentTimeMillis();val mins=if(tf=="1D")375L else if(tf=="1h")60L else tf.dropLast(1).toLong();val bars=candles.filter{bar->runCatching{val stamp=java.time.OffsetDateTime.parse(bar.time).toInstant().toEpochMilli();stamp+mins*60000<=now}.getOrDefault(false)};require(bars.size>s+1);var cash=init;var held=0;var basis=0.0;var wins=0;var closed=0;var peak=init;var dd=0.0
 for(i in 1 until bars.size){val bar=bars[i];when(Engine.cross(bars.take(i),f,s,t)){"BUY"->if(held==0){val v=bar.open*(1+sl)*(1+cost)*amount;if(v<=cash){cash-=v;basis=v;held=amount}};"SELL"->if(held>0){val v=bar.open*(1-sl)*(1-cost)*held;cash+=v;closed++;if(v>basis)wins++;held=0}};val equity=cash+held*bar.close;peak=max(peak,equity);dd=max(dd,100*(peak-equity)/peak)}
 val equity=cash+held*bars.last().close;result="Completed candles: ${bars.size}\nEquity ₹%.2f • Return %.2f%%\nClosed trades $closed • Win rate ${if(closed>0)"%.1f%%".format(100.0*wins/closed)else "N/A"}\nDrawdown %.2f%%".format(equity,100*(equity/init-1),dd);tested=true}catch(e:Exception){tested=false;result="Check capital, quantity, costs and candle history"}}){Text("Test this paper configuration")}
 Text(result)
 Button(enabled=tested&&key.startsWith("NSE_EQ|")&&t!=Average.VWMA,onClick={try{AutoLedger.setup(c,key,tf,f,s,t,capital.toDouble(),qty.toInt(),fee.toDouble()/100,slip.toDouble()/100);onActivate()}catch(e:Exception){result=e.message?:"Unable to activate"}}){Text("Start automated paper trading")}
 Text("Starts a new virtual account when flat. Live alerts require notification permission. No real orders. Keep app active; stopping monitoring does not liquidate virtual positions.")
 }}
}
@Composable fun AutoPortfolio(active:Boolean,onStop:()->Unit){
 val c=LocalContext.current;var b by remember{mutableStateOf(AutoLedger.read(c))};var confirm by remember{mutableStateOf(false)}
 LaunchedEffect(Unit){while(true){b=AutoLedger.read(c);kotlinx.coroutines.delay(1000)}}
 ElevatedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
 Text("Automated portfolio",style=MaterialTheme.typography.titleLarge);Text(if(active)"Monitoring requested" else "Inactive")
 if(b.has("cash")){Text("Cash ₹%.2f".format(b.getDouble("cash")),style=MaterialTheme.typography.headlineSmall);Text("Realized P&L ₹%.2f • Held ${b.optInt("held")} units".format(b.optDouble("realized",0.0)));Text(b.optString("key"));val trades=b.optJSONArray("trades")?:JSONArray();for(i in trades.length()-1 downTo maxOf(0,trades.length()-20)){val t=trades.getJSONObject(i);Text("${t.getString("side")} ${t.getInt("qty")} @ ₹%.2f".format(t.getDouble("price")))}}
 else Text("Run a backtest on an equity instrument to activate.")
 if(active)Button(onClick=onStop){Text("Disable automatic fills")}
 TextButton(onClick={confirm=true}){Text("Reset automated portfolio")};if(confirm)AlertDialog(onDismissRequest={confirm=false},title={Text("Erase virtual positions and history?")},confirmButton={TextButton(onClick={onStop();AutoLedger.reset(c);b=AutoLedger.read(c);confirm=false}){Text("Reset")}},dismissButton={TextButton(onClick={confirm=false}){Text("Cancel")}})
 }}
}

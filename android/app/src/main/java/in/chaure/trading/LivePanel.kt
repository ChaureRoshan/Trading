package `in`.chaure.trading
import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.time.*
import kotlin.math.sign

internal val zone=ZoneId.of("Asia/Kolkata")
internal fun bucket(ts:Long,tf:String):ZonedDateTime? {
 val t=Instant.ofEpochMilli(ts).atZone(zone);val start=t.toLocalDate().atTime(9,15).atZone(zone);val end=t.toLocalDate().atTime(15,30).atZone(zone)
 if(t.isBefore(start)||!t.isBefore(end))return null
 val mins=if(tf=="1D")375L else if(tf=="1h")60L else tf.dropLast(1).toLong()
 return start.plusMinutes(Duration.between(start,t).toMinutes()/mins*mins)
}
internal fun notifySignal(c:Context,text:String){if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return;val n=c.getSystemService(NotificationManager::class.java);n.createNotificationChannel(NotificationChannel("crossovers","Trading crossover alerts",NotificationManager.IMPORTANCE_HIGH));n.notify((System.currentTimeMillis()%Int.MAX_VALUE).toInt(),Notification.Builder(c,"crossovers").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(if(text.contains("BUY"))"BUY • CHAURE" else if(text.contains("SELL"))"SELL • CHAURE" else "CHAURE • Crossover").setContentText(text).setStyle(Notification.BigTextStyle().bigText(text)).setAutoCancel(true).build())}
@Composable fun LivePanel(token:String,key:String,tf:String,fast:Int,slow:Int,type:Average,history:List<Candle>,visible:Boolean=true,autoPaper:Boolean=false,startRequest:Int=0,onStopped:()->Unit={},slowType:Average=type){
 val c=LocalContext.current
 var running by remember(token,key,tf,fast,slow,type,slowType,history){mutableStateOf(false)}
 var status by remember(token,key,tf,fast,slow,type,slowType,history){mutableStateOf("Stopped")}
 var tick by remember(token,key,tf,history){mutableStateOf<Tick?>(null)}
 var bars by remember(token,key,tf,history){mutableStateOf<List<Candle>>(emptyList())}
 var events by remember{mutableStateOf<List<String>>(emptyList())}
 var alerts by remember{mutableStateOf(true)}
 var now by remember{mutableLongStateOf(System.currentTimeMillis())}
 val autoEnabled by rememberUpdatedState(autoPaper);val alertEnabled by rememberUpdatedState(alerts)
 var fillStatus by remember{mutableStateOf("")}
 LaunchedEffect(startRequest){if(startRequest>0&&autoPaper&&token.isNotBlank()&&key.isNotBlank()&&history.size>=slow&&type!=Average.VWMA&&slowType!=Average.VWMA)running=true}
 val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){}
 LaunchedEffect(running){while(running){now=System.currentTimeMillis();delay(1000)}}
 LaunchedEffect(running,token,key,tf,fast,slow,type,slowType,history){
  if(!running){status="Stopped";bars=emptyList();tick=null;return@LaunchedEffect}
  bars=emptyList();tick=null;events=emptyList()
  var delayMs=1000L
  var closed=emptyList<Candle>();var current:Candle?=null;var start:ZonedDateTime?=null;var prior:Double?=null;var lastTs=0L;var lastPrice=0.0;var complete=false
  fun relation(data:List<Candle>):Double? {val a=Engine.average(data,fast,type)?:return null;val b=Engine.average(data,slow,slowType)?:return null;return (a-b).sign}
  fun emitSignal(label:String,q:Tick){val line="$key • $tf • ${type.name} $fast × ${slowType.name} $slow • $label • ₹${q.price} • ${Instant.ofEpochMilli(q.time).atZone(zone).toLocalTime()}";events=(listOf(line)+events).take(30);SignalJournal.add(c,line);if(alertEnabled)notifySignal(c,line);if(autoEnabled&&label.startsWith("PROVISIONAL")){fillStatus=AutoLedger.execute(c,key,tf,fast,slow,type,label.endsWith("BUY"),q,slowType);SignalJournal.add(c,"PAPER • "+fillStatus)}}
  while(isActive){
   try{
    status="Connecting";prior=null;current=null;start=null;lastTs=0L;complete=false
    LiveFeed.stream(token,key).collect{e->when(e){
     is FeedEvent.Status->status=e.message
     is FeedEvent.Price->{val q=e.tick;tick=q;now=System.currentTimeMillis();status=if(now-q.time>30000||e.initial)"Snapshot / stale quote" else "Receiving live quotes";if(e.initial||now-q.time !in -5000L..30000L)return@collect
      val b=bucket(q.time,tf)?:return@collect
      if(q.time<lastTs||(q.time==lastTs&&q.price==lastPrice))return@collect
      lastTs=q.time;lastPrice=q.price;delayMs=1000L
      if(start==null){closed=history.filter{h->runCatching{OffsetDateTime.parse(h.time).toInstant().isBefore(b.toInstant())}.getOrDefault(false)};start=b;val seed=history.lastOrNull{h->runCatching{bucket(OffsetDateTime.parse(h.time).toInstant().toEpochMilli(),tf)==b}.getOrDefault(false)};current=seed?.copy(high=maxOf(seed.high,q.price),low=minOf(seed.low,q.price),close=q.price)?:Candle(b.toOffsetDateTime().toString(),q.price,q.price,q.price,q.price,0.0);prior=relation(closed+current!!)}
      else if(b.isAfter(start)){val old=start!!;val minutes=if(tf=="1D")375L else if(tf=="1h")60L else tf.dropLast(1).toLong();val contiguous=old.toLocalDate()==b.toLocalDate()&&old.plusMinutes(minutes)==b;current?.let{closed=(closed+it).takeLast(2000);if(complete&&contiguous){val direction=Engine.cross(closed,fast,slow,type,slowType);if(direction=="BUY"||direction=="SELL")emitSignal("OBSERVED CLOSE $direction",Tick(it.close,old.plusMinutes(minutes).toInstant().toEpochMilli(),q.previousClose))}};complete=contiguous;start=b;current=Candle(b.toOffsetDateTime().toString(),q.price,q.price,q.price,q.price,0.0)}
      else if(b==start){current=current!!.let{it.copy(high=maxOf(it.high,q.price),low=minOf(it.low,q.price),close=q.price)}}else return@collect
      bars=closed+current!!;val r=relation(bars);val p=prior
      if(r!=null&&p!=null){if(p<=0&&r>0)emitSignal("PROVISIONAL BUY",q);else if(p>=0&&r<0)emitSignal("PROVISIONAL SELL",q)}
      prior=r
     }
    }}
   }catch(e:CancellationException){throw e}catch(e:Exception){status=(e.message?:"Disconnected")+" — retrying";prior=null;delay(delayMs);delayMs=(delayMs*2).coerceAtMost(60000)}
  }
 }
 if(!visible)return
 Text("Crossover alerts",style=MaterialTheme.typography.titleLarge)
 if(autoPaper)Text("AUTO PAPER ACTIVE • simulated only",color=MaterialTheme.colorScheme.primary)
 if(fillStatus.isNotBlank())Text(fillStatus)
 Text("${type.name} $fast × ${slowType.name} $slow • $tf")
 Text(if(running&&tick!=null&&now-tick!!.time>30000)"STALE / no recent trade" else status)
 tick?.let{Text("Last traded price ₹${it.price}");Text("Exchange time: ${Instant.ofEpochMilli(it.time).atZone(zone)}")}
 Row{Button(enabled=running|| (token.isNotBlank()&&key.isNotBlank()&&history.size>=slow&&type!=Average.VWMA&&slowType!=Average.VWMA),onClick={if(running){running=false;onStopped()}else {running=true;if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)permission.launch(Manifest.permission.POST_NOTIFICATIONS)}}){Text(if(running)"Stop alerts" else "Start alerts")};TextButton(onClick={if(Build.VERSION.SDK_INT>=33)permission.launch(Manifest.permission.POST_NOTIFICATIONS)}){Text("Enable alerts")}}
 Row{Checkbox(checked=alerts,onCheckedChange={alerts=it});Text("Crossover notifications")}
 Text("Alerts trigger on new observed crossovers. Keep the app running. Live VWMA is unavailable.")
 val shown=if(running&&bars.isNotEmpty())bars else history
 if(shown.isNotEmpty()){ChartView(shown,fast,slow,type,slowType);val a=Engine.average(shown,fast,type);val b=Engine.average(shown,slow,slowType);Text("Fast: ${a?.let{String.format("%.2f",it)}} • Slow: ${b?.let{String.format("%.2f",it)}}")}
 events.firstOrNull()?.let{latest->ElevatedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){Text("LATEST SIGNAL",style=MaterialTheme.typography.labelSmall);Text(latest,style=MaterialTheme.typography.titleMedium)}}}
 events.forEach{Text(it,color=if(it.contains("BUY"))Color(0xFF49D9A0)else Color(0xFFF66C78))}
}

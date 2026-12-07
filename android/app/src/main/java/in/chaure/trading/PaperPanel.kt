package `in`.chaure.trading
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import org.json.JSONObject
import org.json.JSONArray
import java.time.Instant
object SignalJournal {
 @Synchronized fun add(c:Context,line:String){val p=c.getSharedPreferences("signals",0);val old=JSONArray(p.getString("history","[]"));val a=JSONArray().put(line);for(i in 0 until minOf(old.length(),199))a.put(old.getString(i));p.edit().putString("history",a.toString()).apply()}
 fun read(c:Context):List<String>{val a=JSONArray(c.getSharedPreferences("signals",0).getString("history","[]"));return (0 until a.length()).map{a.getString(it)}}
}
@Composable fun PaperPanel(key:String,historical:Double?){
 val context=LocalContext.current;val prefs=remember{context.getSharedPreferences("paper",0)}
 var book by remember{mutableStateOf(JSONObject(prefs.getString("book","{\"cash\":100000,\"positions\":{},\"trades\":[]}")))}
 var qty by remember{mutableStateOf("1")};var price by remember(key,historical){mutableStateOf(historical?.toString()?:"")};var fee by remember{mutableStateOf("0.1")};var starting by remember{mutableStateOf("100000")};var message by remember{mutableStateOf("")};var reset by remember{mutableStateOf(false)};var show by remember{mutableStateOf(false)};var journal by remember{mutableStateOf<List<String>>(emptyList())}
 fun save(b:JSONObject){prefs.edit().putString("book",b.toString()).apply();book=b}
 fun fill(buy:Boolean){try{
 require(key.isNotBlank());val q=qty.toInt();val p=price.toDouble();val f=fee.toDouble()/100;require(q>0&&p.isFinite()&&p>0&&f in 0.0..0.1)
 val next=JSONObject(book.toString());val positions=next.getJSONObject("positions");val pos=positions.optJSONObject(key)?:JSONObject().put("qty",0).put("basis",0.0);val held=pos.getInt("qty");val basis=pos.getDouble("basis");val cash=next.getDouble("cash");val gross=q*p;require(gross.isFinite());val charge=gross*f;var pnl=0.0
 if(buy){require(cash>=gross+charge&&held<=Int.MAX_VALUE-q);pos.put("qty",held+q).put("basis",basis+gross+charge);next.put("cash",cash-gross-charge)}else{require(q<=held);val removed=basis*q/held;pnl=gross-charge-removed;pos.put("qty",held-q).put("basis",basis-removed);next.put("cash",cash+gross-charge);next.put("realized",next.optDouble("realized",0.0)+pnl)}
 if(pos.getInt("qty")==0)positions.remove(key)else positions.put(key,pos)
 next.getJSONArray("trades").put(JSONObject().put("instrument",key).put("side",if(buy)"BUY" else "SELL").put("qty",q).put("price",p).put("fee",charge).put("pnl",pnl).put("time",Instant.now().toString()))
 save(next);message="Virtual fill saved"
 }catch(e:Exception){message="Invalid order, insufficient virtual cash or quantity"}}
 Text("Paper trading",style=MaterialTheme.typography.titleLarge);Text("SIMULATED • manual fill price • equity units only; no broker orders")
 Text("Cash ₹%.2f • Realized P&L ₹%.2f".format(book.getDouble("cash"),book.optDouble("realized",0.0)))
 val positions=book.getJSONObject("positions");positions.keys().forEach{id->val pos=positions.getJSONObject(id);Text("$id: ${pos.getInt("qty")} units • cost ₹%.2f".format(pos.getDouble("basis")));if(id==key){val mark=price.toDoubleOrNull();if(mark!=null&&mark.isFinite()&&mark>0)Text("Estimated unrealized P&L ₹%.2f (manual mark)".format(mark*pos.getInt("qty")-pos.getDouble("basis")))}}
 OutlinedTextField(qty,{qty=it},label={Text("Quantity")});OutlinedTextField(price,{price=it},label={Text("Manual simulated execution price")});OutlinedTextField(fee,{fee=it},label={Text("Combined fee % per fill")})
 Row{Button(onClick={fill(true)}){Text("Virtual BUY")};Spacer(androidx.compose.ui.Modifier.weight(1f));Button(onClick={fill(false)}){Text("Virtual SELL")}}
 Text(message);TextButton(onClick={show=!show}){Text("Trade history")};if(show){val trades=book.getJSONArray("trades");for(i in trades.length()-1 downTo maxOf(0,trades.length()-30)){val t=trades.getJSONObject(i);Text("${t.getString("side")} ${t.getString("instrument")} ×${t.getInt("qty")} @ ₹${t.getDouble("price")} | ${t.getString("time")}")}}
 OutlinedTextField(starting,{starting=it},label={Text("New virtual capital")});TextButton(onClick={reset=true}){Text("Reset paper account")};if(reset)AlertDialog(onDismissRequest={reset=false},title={Text("Erase virtual trades?")},confirmButton={TextButton(onClick={val v=starting.toDoubleOrNull();if(v!=null&&v.isFinite()&&v>0){save(JSONObject().put("cash",v).put("positions",JSONObject()).put("trades",JSONArray()));message="Account reset"};reset=false}){Text("Reset")}},dismissButton={TextButton(onClick={reset=false}){Text("Cancel")}})
 TextButton(onClick={journal=SignalJournal.read(context)}){Text("Load saved signal history")};journal.forEach{Text(it)}
}

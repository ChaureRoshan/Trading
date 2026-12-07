package `in`.chaure.trading
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject
data class MixedChoice(val fast:Int,val slow:Int,val a:Average,val b:Average){val label:String get()="${a.name} $fast × ${b.name} $slow"}
data class RankedChoice(val choice:MixedChoice,val result:AnnualResult)
object MixedRanking{
 val candidates=listOf(5 to 20,9 to 21,10 to 50,20 to 50,50 to 200).flatMap{(f,s)->listOf(Average.EMA,Average.SMA,Average.WMA).flatMap{a->listOf(Average.EMA,Average.SMA,Average.WMA).map{b->MixedChoice(f,s,a,b)}}}
 fun rank(c:List<Candle>,start:LocalDate,capital:Double,qty:Int,fee:Double,slip:Double):List<RankedChoice>{
 val first=c.indexOfFirst{java.time.OffsetDateTime.parse(it.time).toLocalDate()>=start}
 return candidates.filter{first>=it.slow+2}.map{choice->RankedChoice(choice,AnnualEngine.run(c,start,choice.fast,choice.slow,choice.a,capital,qty,fee,slip,choice.b))}.filter{it.result.wins+it.result.losses+it.result.flat>0}.sortedByDescending{it.result.profit}
 }
}
data class MixedPreset(val name:String,val key:String,val tf:String,val fast:Int,val slow:Int,val a:Average,val b:Average)
@Composable fun MixedPresets(key:String,tf:String,fast:String,slow:String,a:Average,b:Average,onLoad:(MixedPreset)->Unit){
 val c=LocalContext.current;val p=remember{c.getSharedPreferences("mixed_strategies",0)};var name by remember{mutableStateOf("")};var saved by remember{mutableStateOf(runCatching{val arr=JSONArray(p.getString("items","[]"));(0 until arr.length()).map{val o=arr.getJSONObject(it);MixedPreset(o.getString("name"),o.getString("key"),o.getString("tf"),o.getInt("fast"),o.getInt("slow"),Average.valueOf(o.getString("a")),Average.valueOf(o.getString("b")))}}.getOrDefault(emptyList()))}
 fun save(v:List<MixedPreset>){saved=v;val arr=JSONArray();v.forEach{r->arr.put(JSONObject().put("name",r.name).put("key",r.key).put("tf",r.tf).put("fast",r.fast).put("slow",r.slow).put("a",r.a.name).put("b",r.b.name))};p.edit().putString("items",arr.toString()).apply()}
 val f=fast.toIntOrNull();val s=slow.toIntOrNull();OutlinedTextField(name,{name=it},label={Text("Strategy name")});Button(enabled=name.isNotBlank()&&key.isNotBlank()&&f!=null&&s!=null&&f in 1 until s&&s<=500,onClick={save(saved.filterNot{it.name==name}+MixedPreset(name,key,tf,f!!,s!!,a,b))}){Text("Save strategy")}
 saved.forEach{r->ElevatedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){Text(r.name);Text("${r.a.name} ${r.fast} × ${r.b.name} ${r.slow} • ${r.tf}");Row{TextButton(onClick={onLoad(r)}){Text("Apply")};TextButton(onClick={save(saved-r)}){Text("Delete")}}}}}
}

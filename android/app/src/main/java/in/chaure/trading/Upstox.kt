package `in`.chaure.trading
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject
object Upstox {
 private fun encode(s:String)=URLEncoder.encode(s,"UTF-8").replace("+","%20")
 private fun get(path:String,token:String):JSONObject {
  val c=URL("https://api.upstox.com$path").openConnection() as HttpsURLConnection
  c.connectTimeout=15000;c.readTimeout=20000;c.instanceFollowRedirects=false;c.setRequestProperty("Authorization","Bearer $token");c.setRequestProperty("Accept","application/json")
  try { if(c.responseCode!=200) error(when(c.responseCode){401->"Token expired or invalid. Reconnect in Settings.";403->"Token has insufficient market-data permissions.";429->"Upstox rate limit. Retry shortly.";else->"Upstox HTTP ${c.responseCode}"});return JSONObject(c.inputStream.bufferedReader().use{it.readText()}) } finally { c.disconnect() }
 }
 fun history(key:String,unit:String,interval:Int,from:String,to:String,token:String):List<Candle>{
  val a=get("/v3/historical-candle/${encode(key)}/$unit/$interval/$to/$from",token).getJSONObject("data").getJSONArray("candles")
  return (0 until a.length()).map{val r=a.getJSONArray(it);Candle(r.getString(0),r.getDouble(1),r.getDouble(2),r.getDouble(3),r.getDouble(4),r.getDouble(5))}.sortedBy{it.time}
 }
 fun recent(key:String,unit:String,interval:Int,token:String):List<Candle>{
 val today=java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"))
 val days=if(unit=="days")450L else if(unit=="hours")80L else 25L
 val old=history(key,unit,interval,today.minusDays(days).toString(),today.minusDays(1).toString(),token)
 val a=get("/v3/historical-candle/intraday/${encode(key)}/$unit/$interval",token).getJSONObject("data").getJSONArray("candles")
 val current=(0 until a.length()).map{val r=a.getJSONArray(it);Candle(r.getString(0),r.getDouble(1),r.getDouble(2),r.getDouble(3),r.getDouble(4),r.getDouble(5))}
 return (old+current).distinctBy{it.time}.sortedBy{it.time}
 }
 fun search(query:String,token:String):List<Pair<String,String>> {
  val a=get("/v2/instruments/search?query=${encode(query)}&exchanges=NSE&records=20&page_number=1",token).getJSONArray("data")
  return (0 until a.length()).map{val r=a.getJSONObject(it);r.optString("trading_symbol",r.optString("name")) to r.getString("instrument_key")}
 }
}

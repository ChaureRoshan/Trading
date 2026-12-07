package `in`.chaure.trading
import com.google.protobuf.CodedInputStream
import okhttp3.*
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import org.json.JSONArray
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow

data class Tick(val price:Double,val time:Long,val previousClose:Double)
sealed interface FeedEvent { data class Price(val tick:Tick,val initial:Boolean):FeedEvent;data class Status(val message:String):FeedEvent }
object LiveFeed {
 private val client=OkHttpClient.Builder().connectTimeout(15,TimeUnit.SECONDS).readTimeout(20,TimeUnit.SECONDS).pingInterval(20,TimeUnit.SECONDS).build()
 // LTPC-only decoder using field numbers in Upstox V3 public protobuf schema.
 fun decode(bytes:ByteArray,key:String):Pair<Int,Tick?> {
  val input=CodedInputStream.newInstance(bytes);var type=0;var tick:Tick?=null
  while(!input.isAtEnd){val tag=input.readTag();when(tag){8->type=input.readEnum();18->{val entry=CodedInputStream.newInstance(input.readByteArray());var id="";var feed:ByteArray?=null;while(!entry.isAtEnd){when(val t=entry.readTag()){10->id=entry.readString();18->feed=entry.readByteArray();else->entry.skipField(t)}};if(id==key&&feed!=null){val f=CodedInputStream.newInstance(feed);while(!f.isAtEnd){when(val t=f.readTag()){10->{val q=CodedInputStream.newInstance(f.readByteArray());var p=0.0;var ts=0L;var cp=0.0;while(!q.isAtEnd){when(val z=q.readTag()){9->p=q.readDouble();16->ts=q.readInt64();33->cp=q.readDouble();else->q.skipField(z)}};if(p.isFinite()&&p>0&&ts>0)tick=Tick(p,ts,cp)};else->f.skipField(t)}}}};else->input.skipField(tag)}}
  return type to tick
 }
 fun stream(token:String,key:String)=callbackFlow<FeedEvent>{
  val auth=client.newCall(Request.Builder().url("https://api.upstox.com/v3/feed/market-data-feed/authorize").header("Authorization","Bearer $token").header("Accept","application/json").build())
  var socket:WebSocket?=null
  auth.enqueue(object:Callback{
   override fun onFailure(call:Call,e:java.io.IOException){close(java.io.IOException("Authorization connection failed"))}
   override fun onResponse(call:Call,response:Response){try{response.use{r->
    if(!r.isSuccessful){close(java.io.IOException("Upstox authorization HTTP "+r.code));return}
    val url=JSONObject(r.body!!.string()).getJSONObject("data").getString("authorized_redirect_uri")
    require(url.startsWith("wss://"))
    if(!isClosedForSend)socket=client.newWebSocket(Request.Builder().url(url).build(),object:WebSocketListener(){
     override fun onOpen(ws:WebSocket,response:Response){trySend(FeedEvent.Status("Connected — awaiting quote"));val req=JSONObject().put("guid",UUID.randomUUID().toString()).put("method","sub").put("data",JSONObject().put("mode","ltpc").put("instrumentKeys",JSONArray().put(key)));ws.send(req.toString().toByteArray().toByteString())}
     override fun onMessage(ws:WebSocket,bytes:ByteString){try{val(t,q)=decode(bytes.toByteArray(),key);if(q!=null&&t in 0..1)trySend(FeedEvent.Price(q,t==0))}catch(e:Exception){close(java.io.IOException("Invalid market feed message"));ws.cancel()}}
     override fun onFailure(ws:WebSocket,t:Throwable,response:Response?){close(java.io.IOException("WebSocket disconnected"))}
     override fun onClosed(ws:WebSocket,code:Int,reason:String){close(java.io.IOException("WebSocket closed"))}
    })
   }}catch(e:Exception){close(java.io.IOException("Invalid authorization response"))}}
  })
  awaitClose{auth.cancel();socket?.cancel()}
 }
}

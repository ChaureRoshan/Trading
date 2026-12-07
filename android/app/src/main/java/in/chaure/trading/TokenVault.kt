package `in`.chaure.trading
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
object TokenVault {
 private const val alias="chaure_token_v1"
 private fun key():SecretKey { val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)};return (ks.getKey(alias,null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())}.generateKey() }
 private fun prefs(c:Context)=c.getSharedPreferences("broker_vault",Context.MODE_PRIVATE)
 fun save(c:Context,t:String){require(t.isNotBlank());val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key());val blob=cipher.doFinal(t.toByteArray(Charsets.UTF_8));prefs(c).edit().putString("iv",Base64.encodeToString(cipher.iv,Base64.NO_WRAP)).putString("token",Base64.encodeToString(blob,Base64.NO_WRAP)).apply()}
 fun load(c:Context):String{val p=prefs(c);val blob=p.getString("token",null)?:return "";val iv=p.getString("iv",null)?:return "";val cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,Base64.decode(iv,Base64.DEFAULT)));return String(cipher.doFinal(Base64.decode(blob,Base64.DEFAULT)),Charsets.UTF_8)}
 fun clear(c:Context){prefs(c).edit().clear().apply()}
}

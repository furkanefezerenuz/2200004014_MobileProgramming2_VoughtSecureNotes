package com.example.voughtsecurenotes.security

import android.content.Context
import android.util.Base64
import com.example.voughtsecurenotes.crypto.NativeCrypto

class MasterKeyManager(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("vought_prefs", Context.MODE_PRIVATE)

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)

    fun getOrCreateMasterKey(): ByteArray {
        val ivS = prefs.getString("mk_iv", null)
        val ctS = prefs.getString("mk_ct", null)

        if (ivS != null && ctS != null) {
            // ✅ Daha önce üretilmiş key’i geri aç
            return KeyStoreWrap.unwrap(unb64(ivS), unb64(ctS))
        }

        // ✅ İlk kez: NDK’den üret
        val mk = NativeCrypto.generateMasterKey()
        val wrapped = KeyStoreWrap.wrap(mk)

        prefs.edit()
            .putString("mk_iv", b64(wrapped.iv))
            .putString("mk_ct", b64(wrapped.ct))
            .apply()

        return mk
    }
}

package com.zhixing.timetable.network

import android.util.Base64
import java.math.BigInteger
import java.security.KeyFactory
import java.security.spec.RSAPublicKeySpec
import javax.crypto.Cipher

/**
 * 教务系统登录密码加密：
 * 正方教务返回 modulus / exponent（Base64），前端用 RSA(PKCS#1 v1.5) 加密后
 * 再以 Base64 提交（对应页面里的 hex2b64(rsaKey.encrypt(...))）。
 *
 * 注意：modulus 的首字节可能是 0x00（Base64 前导 A），必须用 BigInteger(1, bytes)
 * 去掉符号位，否则加密出来的密文长度多 1 字节，服务端解密会失败，
 * 最终表现为「用户名或密码不正确」。
 */
object RsaCrypto {

    fun encryptToBase64(password: String, modulusBase64: String, exponentBase64: String): String {
        val modulusBytes = Base64.decode(modulusBase64.replace("\\/", "/"), Base64.DEFAULT)
        val exponentBytes = Base64.decode(exponentBase64.replace("\\/", "/"), Base64.DEFAULT)

        val modulus = BigInteger(1, modulusBytes)
        val exponent = BigInteger(1, exponentBytes)

        val publicKey = KeyFactory.getInstance("RSA")
            .generatePublic(RSAPublicKeySpec(modulus, exponent))

        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, publicKey)
        val encrypted = cipher.doFinal(password.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(encrypted, Base64.NO_WRAP)
    }
}

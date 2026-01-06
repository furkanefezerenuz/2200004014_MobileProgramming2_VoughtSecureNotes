package com.example.voughtsecurenotes.crypto

import android.util.Base64

fun ByteArray.toB64(): String =
    Base64.encodeToString(this, Base64.NO_WRAP)

fun String.fromB64(): ByteArray =
    Base64.decode(this, Base64.NO_WRAP)

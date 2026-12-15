package com.wingrdp.main

import android.content.Context

/** Android-backed storage for [CertificateTrust]. */
object CertificateTrustStore {

    private const val PREFS = "wingrdp_certificate_trust"
    private const val KEY_ENTRIES = "trusted_certificates_json"

    fun from(context: Context): CertificateTrust.Store {
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return object : CertificateTrust.Store {
            override fun read(): String? = prefs.getString(KEY_ENTRIES, null)

            override fun write(value: String): Boolean =
                prefs.edit().putString(KEY_ENTRIES, value).commit()
        }
    }
}

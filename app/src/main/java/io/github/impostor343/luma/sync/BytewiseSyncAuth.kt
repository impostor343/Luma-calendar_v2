package io.github.impostor343.luma.sync

import android.content.Context
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Build
import android.os.Process
import java.security.MessageDigest
import java.util.Locale

/**
 * Mutual signature + SHA-256 certificate verification for offline Bytewise <-> Luma IPC.
 */
object BytewiseSyncAuth {

    fun enforceTrustedBytewiseCaller(context: Context?) {
        val ctx = context ?: throw SecurityException("Missing context for caller authentication")
        val callingUid = Binder.getCallingUid()
        if (callingUid == Process.myUid()) return

        val pm = ctx.packageManager
        val packages = pm.getPackagesForUid(callingUid)
        if (packages.isNullOrEmpty() || BytewiseSyncContract.BYTEWISE_PACKAGE !in packages) {
            throw SecurityException("Caller package is not authorized for Luma sync ingest")
        }
        if (!isTrustedBytewiseSignature(ctx)) {
            throw SecurityException("Caller signing certificate does not match Luma")
        }
    }

    fun isBytewiseInstalled(context: Context): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(BytewiseSyncContract.BYTEWISE_PACKAGE, 0)
            true
        }.getOrDefault(false)
    }

    fun isTrustedBytewiseInstalled(context: Context): Boolean {
        return runCatching {
            val provider = context.packageManager.resolveContentProvider(
                BytewiseSyncContract.BYTEWISE_AUTHORITY,
                0
            )
            if (provider == null || provider.packageName != BytewiseSyncContract.BYTEWISE_PACKAGE) {
                return false
            }
            isTrustedBytewiseSignature(context)
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    fun isTrustedBytewiseSignature(context: Context): Boolean {
        return runCatching {
            val pm = context.packageManager
            if (pm.checkSignatures(context.packageName, BytewiseSyncContract.BYTEWISE_PACKAGE)
                != PackageManager.SIGNATURE_MATCH
            ) {
                return false
            }
            val selfCerts = getCertSha256Set(pm, context.packageName)
            val peerCerts = getCertSha256Set(pm, BytewiseSyncContract.BYTEWISE_PACKAGE)
            selfCerts.isNotEmpty() && peerCerts.any { it in selfCerts }
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    private fun getCertSha256Set(pm: PackageManager, packageName: String): Set<String> {
        val out = mutableSetOf<String>()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                val si = info.signingInfo ?: return out
                val sigs = if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
                sigs?.forEach { sig -> sha256Hex(sig.toByteArray())?.let(out::add) }
            } else {
                val info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
                info.signatures?.forEach { sig -> sha256Hex(sig.toByteArray())?.let(out::add) }
            }
        }
        return out
    }

    private fun sha256Hex(bytes: ByteArray): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        digest.joinToString("") { String.format(Locale.US, "%02x", it.toInt() and 0xff) }
    }.getOrNull()
}

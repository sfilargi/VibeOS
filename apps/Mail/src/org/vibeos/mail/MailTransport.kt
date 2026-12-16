/*
 * Copyright (C) 2026 The VibeOS Project
 * SPDX-License-Identifier: Apache-2.0
 */
package org.vibeos.mail

import java.io.BufferedInputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Abstract byte-stream connection supporting mandatory TLS (either implicit TLS on
 * connect or STARTTLS upgrade before any credentials are transmitted).
 */
interface MailConnection : Closeable {
    val input: InputStream
    val output: OutputStream
    val isTlsActive: Boolean

    @Throws(IOException::class)
    fun upgradeToTls(host: String, port: Int)
}

/**
 * Factory creating [MailConnection] instances; injectable for pure-JVM protocol tests.
 */
fun interface MailConnector {
    @Throws(IOException::class)
    fun connect(host: String, port: Int, tlsMode: TlsMode, timeoutMillis: Int): MailConnection
}

/**
 * Production TLS socket connector enforcing TLS 1.2/1.3 and RFC 2818/6125 hostname
 * verification via `SSLParameters.setEndpointIdentificationAlgorithm("HTTPS")`.
 */
object TlsSocketConnector : MailConnector {

    override fun connect(
        host: String,
        port: Int,
        tlsMode: TlsMode,
        timeoutMillis: Int,
    ): MailConnection {
        val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
        return when (tlsMode) {
            TlsMode.ImplicitTls -> {
                val raw = Socket()
                raw.connect(InetSocketAddress(host, port), timeoutMillis)
                raw.soTimeout = timeoutMillis
                val tls = wrapWithHostnameVerification(sslFactory, raw, host, port)
                tls.startHandshake()
                SocketMailConnection(tls, sslFactory, tlsActive = true)
            }
            TlsMode.StartTls -> {
                val raw = Socket()
                raw.connect(InetSocketAddress(host, port), timeoutMillis)
                raw.soTimeout = timeoutMillis
                SocketMailConnection(raw, sslFactory, tlsActive = false)
            }
        }
    }

    internal fun wrapWithHostnameVerification(
        factory: SSLSocketFactory,
        plain: Socket,
        host: String,
        port: Int,
    ): SSLSocket {
        val ssl = factory.createSocket(plain, host, port, true) as SSLSocket
        val params: SSLParameters = ssl.sslParameters
        params.endpointIdentificationAlgorithm = "HTTPS"
        ssl.sslParameters = params
        return ssl
    }
}

private class SocketMailConnection(
    private var socket: Socket,
    private val sslFactory: SSLSocketFactory,
    private var tlsActive: Boolean,
) : MailConnection {

    private var bufferedIn: InputStream = BufferedInputStream(socket.getInputStream(), 8192)
    private var rawOut: OutputStream = socket.getOutputStream()

    override val input: InputStream get() = bufferedIn
    override val output: OutputStream get() = rawOut
    override val isTlsActive: Boolean get() = tlsActive

    override fun upgradeToTls(host: String, port: Int) {
        if (tlsActive) return
        val tls = TlsSocketConnector.wrapWithHostnameVerification(sslFactory, socket, host, port)
        tls.soTimeout = socket.soTimeout
        tls.startHandshake()
        socket = tls
        bufferedIn = BufferedInputStream(tls.getInputStream(), 8192)
        rawOut = tls.getOutputStream()
        tlsActive = true
    }

    override fun close() {
        try {
            socket.close()
        } catch (_: IOException) {
            // ignore close error
        }
    }
}

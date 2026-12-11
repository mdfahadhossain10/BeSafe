package com.pureshield.blocker.vpn

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.pureshield.blocker.BeSafeApp
import com.pureshield.blocker.MainActivity
import com.pureshield.blocker.R
import com.pureshield.blocker.data.BlockReason
import com.pureshield.blocker.data.UpstreamDnsMode
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class ShieldVpnService : VpnService() {

    @Volatile
    private var isRunning = false

    private var vpnInterface: ParcelFileDescriptor? = null
    private var readerThread: Thread? = null
    private var workerPool: ExecutorService? = null
    private val tunWriteLock = Any()

    private val repository by lazy { (application as BeSafeApp).repository }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                repository.setVpnShouldRun(false)
                stopVpn()
                return START_NOT_STICKY
            }
            else -> {
                startVpn()
                return START_STICKY
            }
        }
    }

    override fun onRevoke() {
        repository.setVpnShouldRun(false)
        stopVpn()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopVpn()
        super.onDestroy()
    }

    private fun startVpn() {
        if (isRunning) return

        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val builder = Builder()
            .setSession("BeSafe Filter")
            .setMtu(1500)
            // Route ONLY virtual local DNS servers through TUN so all HTTPS/video traffic stays direct
            .addAddress("10.111.222.1", 32)
            .addDnsServer("10.111.222.2")
            .addDnsServer("10.111.222.3")
            .addRoute("10.111.222.2", 32)
            .addRoute("10.111.222.3", 32)
            // IPv6 local DNS sink so dual-stack networks also route DNS through BeSafe
            .addAddress("fd00:111:222::1", 128)
            .addDnsServer("fd00:111:222::2")
            .addRoute("fd00:111:222::2", 128)

        runCatching {
            builder.addDisallowedApplication(packageName)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        val pfd = builder.establish()
        if (pfd == null) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        vpnInterface = pfd
        isRunning = true
        repository.setVpnShouldRun(true)
        repository.setVpnActive(true)

        workerPool = Executors.newFixedThreadPool(10)
        readerThread = Thread({ runTunnelLoop(pfd) }, "BeSafe-TUN-Reader").apply {
            start()
        }
    }

    private fun stopVpn() {
        isRunning = false
        repository.setVpnActive(false)

        readerThread?.interrupt()
        readerThread = null

        workerPool?.shutdownNow()
        workerPool = null

        runCatching { vpnInterface?.close() }
        vpnInterface = null

        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun runTunnelLoop(pfd: ParcelFileDescriptor) {
        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)
        val buffer = ByteArray(32767)

        try {
            while (isRunning && !Thread.currentThread().isInterrupted) {
                val bytesRead = input.read(buffer)
                if (bytesRead <= 0) {
                    if (bytesRead < 0) break
                    continue
                }

                val udpInfo = PacketUtils.parseUdpPacket(buffer, bytesRead) ?: continue
                if (udpInfo.dstPort != 53) continue

                val dnsQueryBytes = buffer.copyOfRange(
                    udpInfo.payloadOffset,
                    udpInfo.payloadOffset + udpInfo.payloadLength
                )
                val parsedQuery = DnsPacket.parseQuery(dnsQueryBytes, dnsQueryBytes.size) ?: continue

                workerPool?.execute {
                    handleDnsQuery(udpInfo, dnsQueryBytes, parsedQuery, output)
                }
            }
        } catch (_: Exception) {
            // Normal exit when TUN descriptor is closed on stopVpn()
        } finally {
            runCatching { input.close() }
            runCatching { output.close() }
        }
    }

    private fun handleDnsQuery(
        udpInfo: UdpPacketInfo,
        dnsQueryBytes: ByteArray,
        parsedQuery: ParsedDnsQuery,
        tunOutput: FileOutputStream
    ) {
        if (!isRunning) return

        val prefs = repository.prefs
        val decision = repository.blocklistEngine.evaluateDomain(
            rawDomain = parsedQuery.domain,
            adEnabled = prefs.adBlockingEnabled,
            adultEnabled = prefs.adultBlockingEnabled,
            strictBypassEnabled = prefs.strictAntiBypassEnabled
        )

        if (decision != BlockReason.NONE) {
            val blockedDnsResp = DnsPacket.buildBlockedResponse(dnsQueryBytes, parsedQuery)
            writePacketToTun(tunOutput, PacketUtils.buildUdpResponsePacket(udpInfo, blockedDnsResp))
            repository.recordQuery(parsedQuery.domain, decision)
            return
        }

        val upstreamMode = prefs.upstreamDnsMode
        // Try primary & secondary UDP DNS, then fallback to HTTPS DoH (in case ISP blocks UDP port 53),
        // then Cloudflare standard UDP fallback so normal websites never break.
        val upstreamResp = forwardToUpstream(dnsQueryBytes, upstreamMode.primaryIp)
            ?: forwardToUpstream(dnsQueryBytes, upstreamMode.secondaryIp)
            ?: forwardViaDoh(dnsQueryBytes, upstreamMode)
            ?: forwardToUpstream(dnsQueryBytes, "1.1.1.1")
            ?: forwardToUpstream(dnsQueryBytes, "8.8.8.8")

        if (upstreamResp != null) {
            val sinkholed = prefs.adultBlockingEnabled &&
                DnsPacket.isUpstreamSinkholed(upstreamResp, upstreamResp.size, parsedQuery.qtype)

            writePacketToTun(tunOutput, PacketUtils.buildUdpResponsePacket(udpInfo, upstreamResp))
            repository.recordQuery(
                parsedQuery.domain,
                if (sinkholed) BlockReason.UPSTREAM_FAMILY else BlockReason.NONE
            )
        } else {
            val failResp = DnsPacket.buildServFailResponse(dnsQueryBytes, parsedQuery)
            writePacketToTun(tunOutput, PacketUtils.buildUdpResponsePacket(udpInfo, failResp))
        }
    }

    private fun forwardToUpstream(queryBytes: ByteArray, upstreamIp: String): ByteArray? {
        var socket: DatagramSocket? = null
        return try {
            socket = DatagramSocket()
            protect(socket)
            socket.soTimeout = 2500

            val address = InetAddress.getByName(upstreamIp)
            val requestPacket = DatagramPacket(queryBytes, queryBytes.size, address, 53)
            socket.send(requestPacket)

            val respBuffer = ByteArray(4096)
            val respPacket = DatagramPacket(respBuffer, respBuffer.size)
            socket.receive(respPacket)

            respBuffer.copyOfRange(0, respPacket.length)
        } catch (_: Exception) {
            null
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun forwardViaDoh(queryBytes: ByteArray, mode: UpstreamDnsMode): ByteArray? {
        // Use direct DoH IP URLs to avoid circular DNS resolution
        val dohUrl = when (mode) {
            UpstreamDnsMode.ADGUARD_FAMILY -> "https://family.adguard-dns.com/dns-query"
            UpstreamDnsMode.CLOUDFLARE_FAMILY -> "https://1.1.1.3/dns-query"
            UpstreamDnsMode.CLEANBROWSING_ADULT -> "https://doh.cleanbrowsing.org/doh/adult-filter/"
            UpstreamDnsMode.CLOUDFLARE_STANDARD -> "https://1.1.1.1/dns-query"
        }
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(dohUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 3000
                readTimeout = 3000
                doOutput = true
                setRequestProperty("Content-Type", "application/dns-message")
                setRequestProperty("Accept", "application/dns-message")
            }
            conn.outputStream.use { it.write(queryBytes) }
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.use { it.readBytes() }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun writePacketToTun(output: FileOutputStream, packet: ByteArray) {
        if (!isRunning) return
        synchronized(tunWriteLock) {
            runCatching {
                output.write(packet)
            }
        }
    }

    private fun buildNotification(): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, BeSafeApp.VPN_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_shield_status)
            .setContentTitle(getString(R.string.vpn_notification_title))
            .setContentText(getString(R.string.vpn_notification_text))
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        const val ACTION_START = "com.pureshield.blocker.ACTION_START"
        const val ACTION_STOP = "com.pureshield.blocker.ACTION_STOP"
        private const val NOTIFICATION_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, ShieldVpnService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, ShieldVpnService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}

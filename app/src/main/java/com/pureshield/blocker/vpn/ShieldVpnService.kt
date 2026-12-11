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
import com.pureshield.blocker.MainActivity
import com.pureshield.blocker.PureShieldApp
import com.pureshield.blocker.R
import com.pureshield.blocker.data.BlockReason
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class ShieldVpnService : VpnService() {

    @Volatile
    private var isRunning = false

    private var vpnInterface: ParcelFileDescriptor? = null
    private var readerThread: Thread? = null
    private var workerPool: ExecutorService? = null
    private val tunWriteLock = Any()

    private val repository by lazy { (application as PureShieldApp).repository }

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
            .setSession("PureShield Filter")
            .setMtu(1500)
            // IPv4 virtual interface & local DNS sink
            .addAddress("10.111.222.1", 32)
            .addDnsServer("10.111.222.2")
            .addDnsServer("10.111.222.3")
            .addRoute("10.111.222.2", 32)
            .addRoute("10.111.222.3", 32)
            // Intercept common hardcoded public DNS IPs if apps try to bypass system DNS
            .addRoute("8.8.8.8", 32)
            .addRoute("8.8.4.4", 32)
            .addRoute("1.1.1.1", 32)
            .addRoute("1.0.0.1", 32)
            .addRoute("9.9.9.9", 32)
            // IPv6 local DNS sink so dual-stack networks also route DNS through PureShield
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

        workerPool = Executors.newFixedThreadPool(8)
        readerThread = Thread({ runTunnelLoop(pfd) }, "PureShield-TUN-Reader").apply {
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

                // Drop DNS-over-TLS (port 853) when strict mode is enabled
                if (repository.prefs.strictAntiBypassEnabled &&
                    PacketUtils.isTcpPort853(buffer, bytesRead)
                ) {
                    continue
                }

                val udpInfo = PacketUtils.parseUdpPacket(buffer, bytesRead) ?: continue

                if (udpInfo.dstPort == 853 && repository.prefs.strictAntiBypassEnabled) {
                    continue
                }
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
        val upstreamResp = forwardToUpstream(dnsQueryBytes, upstreamMode.primaryIp)
            ?: forwardToUpstream(dnsQueryBytes, upstreamMode.secondaryIp)

        if (upstreamResp != null) {
            val sinkholed = prefs.adultBlockingEnabled &&
                DnsPacket.isUpstreamSinkholed(upstreamResp, upstreamResp.size, parsedQuery.qtype)

            writePacketToTun(tunOutput, PacketUtils.buildUdpResponsePacket(udpInfo, upstreamResp))
            repository.recordQuery(
                parsedQuery.domain,
                if (sinkholed) BlockReason.UPSTREAM_FAMILY else BlockReason.NONE
            )
        }
    }

    private fun forwardToUpstream(queryBytes: ByteArray, upstreamIp: String): ByteArray? {
        var socket: DatagramSocket? = null
        return try {
            socket = DatagramSocket()
            protect(socket)
            socket.soTimeout = 3500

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

        return NotificationCompat.Builder(this, PureShieldApp.VPN_CHANNEL_ID)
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

package app.iduanju.core.util

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/** Plugin network guard (iOS NetGuard): no IP literals, nothing resolving to loopback/private ranges. */
object NetGuard {
    @Volatile var resolverOverride: ((String) -> List<String>)? = null
    private val cache = HashMap<String, Pair<Long, Boolean>>()

    fun isIPLiteral(host: String): Boolean {
        val h = host.trim('[', ']')
        if (Regex("""^\d{1,3}(\.\d{1,3}){3}""").matches(h)) return true
        return h.contains(':') && Regex("""^[0-9a-fA-F:.]+$""").matches(h)
    }

    fun isBlockedIP(ip: String): Boolean {
        val a = try { InetAddress.getByName(ip) } catch (_: Exception) { return true }
        return isBlockedAddress(a)
    }

    /**
     * 按已解析地址判定。拆出来是为让 isBlockedIP 的字符串解析与地址判定分离：
     * 映射分支的字节判定见 embeddedIPv4Bytes（PluginLanGuard 在 Dns/Interceptor 层按地址过滤时复用）。
     */
    internal fun isBlockedAddress(a: InetAddress): Boolean {
        if (a.isLoopbackAddress || a.isSiteLocalAddress || a.isLinkLocalAddress || a.isAnyLocalAddress || a.isMulticastAddress) return true
        val v4: ByteArray? = when (a) {
            is Inet4Address -> a.address
            is Inet6Address -> embeddedIPv4Bytes(a.address)
            else -> null
        }
        if (v4 != null) {
            val b = v4.map { it.toInt() and 0xff }
            if (b[0] == 127 || b[0] == 10 || (b[0] == 172 && b[1] in 16..31) || (b[0] == 192 && b[1] == 168)) return true // loopback / 私网
            if (b[0] == 169 && b[1] == 254) return true // link-local
            if (b[0] in 224..239) return true // multicast
            if (b[0] in 240..255) return true // 240.0.0.0/4 保留段 + 255.255.255.255 有限广播
            if (b[0] == 100 && b[1] in 64..127) return true // CGNAT
            if (b[0] == 0) return true
            // 文档网段（RFC 5737，不可路由）：192.0.2.0/24、198.51.100.0/24、203.0.113.0/24
            if ((b[0] == 192 && b[1] == 0 && b[2] == 2) ||
                (b[0] == 198 && b[1] == 51 && b[2] == 100) ||
                (b[0] == 203 && b[1] == 0 && b[2] == 113)) return true
        }
        if (a is Inet6Address) {
            val raw = a.address
            if ((raw[0].toInt() and 0xfe) == 0xfc) return true // ULA
            // IPv6 文档网段 2001:db8::/32（RFC 3849，不可路由）
            if (raw[0] == 0x20.toByte() && raw[1] == 0x01.toByte() && raw[2] == 0x0d.toByte() && raw[3] == 0xb8.toByte()) return true
        }
        return false
    }

    /**
     * IPv4-mapped IPv6（::ffff:0:0/96）与 IPv4-compatible IPv6（::/96）内嵌的 IPv4；其他 16 字节返回 null。
     */
    internal fun embeddedIPv4Bytes(raw: ByteArray): ByteArray? {
        if (raw.size != 16) return null
        val mapped = raw.slice(0..9).all { it == 0.toByte() } && raw[10] == 0xff.toByte() && raw[11] == 0xff.toByte()
        val compatible = raw.slice(0..11).all { it == 0.toByte() }
        return if (mapped || compatible) raw.copyOfRange(12, 16) else null
    }

    private fun isIPv6ULA(ip: String): Boolean {
        val a = try { InetAddress.getByName(ip) } catch (_: Exception) { return false }
        return a is Inet6Address && (a.address[0].toInt() and 0xfe) == 0xfc
    }

    fun resolvesToBlocked(host: String): Boolean {
        val h = host.lowercase()
        if (h == "localhost" || h.endsWith(".localhost") || h.endsWith(".local")) return true
        synchronized(cache) { cache[h]?.let { (t, v) -> if (!v && System.currentTimeMillis() - t < 300_000) return false } }
        val addrs = resolverOverride?.invoke(h) ?: try { InetAddress.getAllByName(h).map { it.hostAddress ?: "" } } catch (_: Exception) { emptyList() }
        val hasAllowed = addrs.any { !isBlockedIP(it) }
        // Proxy Fake-IP (Clash / sing-box) often returns a 198.18.x.x IPv4 paired with an fc00::/18 IPv6;
        // do not block the whole host for the companion Fake-IPv6 when an allowed address is present.
        val blocked = addrs.any { isBlockedIP(it) && !(hasAllowed && isIPv6ULA(it)) }
        if (!blocked && addrs.isNotEmpty()) {
            synchronized(cache) { cache[h] = System.currentTimeMillis() to false }
        }
        return blocked
    }
}
